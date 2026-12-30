package com.Plumbiller.publicaddon.chat;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.modules.Ignore;
import com.Plumbiller.publicaddon.modules.PlumbillerChat;
import com.Plumbiller.publicaddon.ui.PlumbillerChatScreen;
import com.Plumbiller.publicaddon.ui.PlumbillerChatSetupScreen;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.google.gson.*;
import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.event.TickEvent;
import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.core.util.ChatUtils;
import com.Plumbiller.publicaddon.core.event.EventHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;


public final class PlumbillerChatManager {
    private static final Gson GSON = new GsonBuilder().create();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .build();
    private static final ScheduledExecutorService SCHEDULER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "PlumbillerChat-Worker");
        t.setDaemon(true);
        return t;
    });
    private static final ExecutorService HISTORY_WRITER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "PlumbillerChat-History");
        t.setDaemon(true);
        return t;
    });
    private static volatile Map<String, ChatStorage.StoredChat> pendingHistorySnapshot = null;
    private static final Object HISTORY_WRITE_LOCK = new Object();

    private static boolean initialized = false;
    private static final Object STATE_LOCK = new Object();

    private static ChatStorage.LocalIdentity identity;
    private static PrivateKey myPrivateKey;
    private static PublicKey myPublicKey;

    private static final Map<String, ChatStorage.TrustedKeyEntry> trustedKeys = new ConcurrentHashMap<>();
    private static final Map<String, ChatStorage.StoredChat> chats = new LinkedHashMap<>();
    private static final List<DirectoryUser> directory = Collections.synchronizedList(new ArrayList<>());
    private static final List<DirectoryUser> friends = Collections.synchronizedList(new ArrayList<>());
    private static final List<DirectoryUser> incomingRequests = Collections.synchronizedList(new ArrayList<>());
    private static final List<DirectoryUser> outgoingRequests = Collections.synchronizedList(new ArrayList<>());
    private static final List<GroupInfo> groups = Collections.synchronizedList(new ArrayList<>());
    private static final List<Runnable> listeners = Collections.synchronizedList(new ArrayList<>());
    private static final Map<String, List<String>> typingByChat = new ConcurrentHashMap<>();
    private static final Map<String, ShareChunkBuffer> incomingShareChunks = new ConcurrentHashMap<>();
    private static final Set<String> blockedUsers = ConcurrentHashMap.newKeySet();

    private static final int MAX_HELD_MESSAGES = 200;
    private static final int MAX_SHARE_PARTS = 6_000;
    private static final int MAX_SHARE_PART_CHARS = 131_072;
    private static final long MAX_SHARE_CHARS = 24_000_000L;
    private static final long MAX_ALL_SHARE_CHARS = 64_000_000L;
    private static final int MAX_SHARES_PER_SENDER = 4;
    private static final long SHARE_IDLE_MS = 30 * 60_000L;
    private static volatile long lastMessageWarningMs = 0L;

    private static final class ShareChunkBuffer {
        final int total;
        String senderLower;
        long chars;
        long lastPartMs;
        final Map<Integer, String> parts = new ConcurrentHashMap<>();
        String captionText;

        ShareChunkBuffer(int total) {
            this.total = total;
        }
    }

    private static volatile boolean fastSync = false;
    private static volatile String activeChatId = null;
    private static volatile long lastSyncAtMs = 0L;
    private static volatile long serverClockOffsetMs = 0L;
    private static volatile String lastRelayError = null;
    private static volatile boolean relayConnected = false;
    private static volatile long lastTypingSentMs = 0L;
    private static volatile String lastTypingSentChatId = null;
    private static volatile String lastPresencePayloadJson = null;
    private static volatile long lastPresenceSentMs = 0L;


    private enum KeygenPhase {
        IDLE,
        COLLECTING_ENTROPY,
        GENERATING_RSA,
        REGISTERING
    }

    private static volatile KeygenPhase keygenPhase = KeygenPhase.IDLE;
    private static String keygenUsername;
    private static int keygenTargetSamples = 60;
    private static int keygenKeyBits = 2048;
    private static ChatCrypto.EntropyCollector entropyCollector;
    private static double prevCursorX = Double.NaN;
    private static double prevCursorY = Double.NaN;
    private static float prevYaw = Float.NaN;
    private static float prevPitch = Float.NaN;
    private static int keygenSpinnerTick = 0;
    private static long lastTitlePushMs = 0L;

    public static class DirectoryUser {
        public String username;
        public String usernameLower;
        public String publicKey;
        public String fingerprint;
        public boolean online;
        public String presenceState;
        public boolean showOnline;
        public boolean showServer;
        public String currentServer;
        public boolean acceptFriendRequests;
        public boolean allowNonFriendDms;
        public Long lastSeen;
        public String chatId;
        public boolean keyChangedWarning;
        public String displayName;
        public String customStatus;
        public String bio;
        public String pronouns;
        public String bannerColor;
        public String avatarMode;
        public String avatarValue;

        public String getDisplayLabel() {
            return (displayName != null && !displayName.isBlank()) ? displayName : username;
        }
    }

    public static class GroupInfo {
        public String id;
        public String name;
        public String createdBy;
        public long createdAt;
        public List<DirectoryUser> members = new ArrayList<>();
    }

    public static class UsernameCheckResult {
        public boolean valid;
        public boolean available;
        public String reason;
    }

    public static class ActionResult {
        public final boolean ok;
        public final String message;

        public ActionResult(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    private static final PlumbillerChatManager EVENT_LISTENER = new PlumbillerChatManager();

    private PlumbillerChatManager() {
    }

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;

        CoreBus.EVENT_BUS.subscribe(EVENT_LISTENER);

        loadLocalState();

        SCHEDULER.scheduleWithFixedDelay(() -> {
            try {
                PlumbillerChat mod = getModule();
                if (mod == null || !isConfigured()) return;

                String url = getRelayBaseUrl();
                if (url.isEmpty()) return;

                long intervalMs = (fastSync ? mod.fastSyncIntervalSeconds.get() : mod.syncIntervalSeconds.get()) * 1000L;
                long now = System.currentTimeMillis();
                if (now - lastSyncAtMs >= intervalMs) {
                    syncBlocking();
                }
            } catch (Throwable t) {
                Main.LOG.debug("PlumbillerChat background sync error: {}", t.getMessage());
            }
        }, 1, 1, TimeUnit.SECONDS);
    }

    private static void loadLocalState() {
        synchronized (STATE_LOCK) {
            identity = ChatStorage.loadIdentity();
            if (identity != null) {
                try {
                    myPrivateKey = ChatCrypto.decodePrivateKey(identity.privateKey);
                    myPublicKey = ChatCrypto.decodePublicKey(identity.publicKey);
                } catch (Exception e) {
                    Main.LOG.error("Failed to decode local PlumbillerChat RSA keys", e);
                    identity = null;
                    myPrivateKey = null;
                    myPublicKey = null;
                }
            }

            trustedKeys.clear();
            trustedKeys.putAll(ChatStorage.loadTrustedKeys());
            trustedKeys.values().removeIf(e -> e.publicKey == null);
            trustedKeys.values().forEach(e -> e.fingerprint = ChatCrypto.fingerprint(e.publicKey));

            chats.clear();
            chats.putAll(ChatStorage.loadHistory());

            blockedUsers.clear();
            blockedUsers.addAll(ChatStorage.loadBlockedUsers());
        }
    }

    public static PlumbillerChat getModule() {
        return Modules.get() != null ? Modules.get().get(PlumbillerChat.class) : null;
    }

    public static boolean isConfigured() {
        return identity != null && myPrivateKey != null && myPublicKey != null;
    }

    public static ChatStorage.LocalIdentity getIdentity() {
        return identity;
    }

    public static String getRelayBaseUrl() {
        PlumbillerChat mod = getModule();
        if (mod == null) return "";
        String raw = mod.relayUrl.get();
        if (raw == null) return "";
        raw = raw.trim();
        while (raw.endsWith("/")) {
            raw = raw.substring(0, raw.length() - 1);
        }
        if (!raw.isEmpty() && !ChatSafety.isRelayUrl(raw)) {
            relayConnected = false;
            lastRelayError = "The relay URL must start with https://";
            return "";
        }
        return raw;
    }

    public static boolean isRelayConnected() {
        return relayConnected;
    }

    public static String getLastRelayError() {
        return lastRelayError;
    }

    public static void setFastSync(boolean enabled) {
        fastSync = enabled;
        if (enabled) {
            lastSyncAtMs = 0L;
        }
    }

    public static void setActiveChatId(String chatId) {
        activeChatId = chatId;
        if (chatId != null) {
            markChatReadInternal(chatId, false);
        }
    }

    public static void addListener(Runnable listener) {
        listeners.add(listener);
    }

    public static void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    private static void notifyListeners() {
        List<Runnable> copy;
        synchronized (listeners) {
            copy = new ArrayList<>(listeners);
        }
        for (Runnable r : copy) {
            try {
                r.run();
            } catch (Exception ignored) {
            }
        }
    }

    public static void openChatOrSetup(PlumbillerChat mod) {
        init();
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        PlumbillerChat resolved = mod != null ? mod : getModule();
        mc.schedule(() -> {
            if (isConfigured()) {
                MultiVersionCompat.setScreen(mc, new PlumbillerChatScreen(resolved));
            } else {
                MultiVersionCompat.setScreen(mc, new PlumbillerChatSetupScreen(resolved));
            }
        });
    }


    public static boolean isKeygenRunning() {
        return keygenPhase != KeygenPhase.IDLE;
    }

    public static void beginMouseEntropyKeygen(String username, PlumbillerChat mod) {
        init();
        if (keygenPhase != KeygenPhase.IDLE) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;

        PlumbillerChat resolved = mod != null ? mod : getModule();
        keygenUsername = username.trim();
        keygenTargetSamples = resolved != null ? resolved.mouseEntropySamples.get() : 60;
        keygenKeyBits = resolved != null ? resolved.rsaKeySize.get().getBits() : 2048;
        entropyCollector = new ChatCrypto.EntropyCollector();
        prevCursorX = Double.NaN;
        prevCursorY = Double.NaN;
        prevYaw = mc.player != null ? mc.player.getYRot() : Float.NaN;
        prevPitch = mc.player != null ? mc.player.getXRot() : Float.NaN;
        keygenSpinnerTick = 0;
        lastTitlePushMs = 0L;
        keygenPhase = KeygenPhase.COLLECTING_ENTROPY;

        mc.schedule(() -> {
            MultiVersionCompat.setScreen(mc, null);
            pushKeygenTitle(mc, 0, "Collecting mouse randomness (0/" + keygenTargetSamples + ")");
        });
    }

    @EventHandler
    private void onClientTick(TickEvent.Post event) {
        if (keygenPhase == KeygenPhase.IDLE) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;

        if (keygenPhase == KeygenPhase.COLLECTING_ENTROPY) {
            double[] cursor = new double[2];
            MultiVersionCompat.getCursorPos(cursor);
            double cx = cursor[0];
            double cy = cursor[1];

            if (Double.isNaN(prevCursorX)) {
                prevCursorX = cx;
                prevCursorY = cy;
            }
            double dx = cx - prevCursorX;
            double dy = cy - prevCursorY;
            prevCursorX = cx;
            prevCursorY = cy;

            float yawDelta = 0f;
            float pitchDelta = 0f;
            if (mc.player != null) {
                float y = mc.player.getYRot();
                float p = mc.player.getXRot();
                if (!Float.isNaN(prevYaw)) {
                    yawDelta = y - prevYaw;
                    pitchDelta = p - prevPitch;
                }
                prevYaw = y;
                prevPitch = p;
            }

            double mag = Math.hypot(dx, dy) + Math.hypot(yawDelta, pitchDelta) * 5.0;
            if (mag > 0.35) {
                int addCount = mag > 35.0 ? 2 : 1;
                for (int i = 0; i < addCount; i++) {
                    entropyCollector.addMouseSample(cx + yawDelta, cy + pitchDelta, dx, dy);
                }
            }

            int samples = Math.min(keygenTargetSamples, entropyCollector.getSampleCount());
            int pct = (int) Math.round((samples * 75.0) / Math.max(1, keygenTargetSamples));

            long now = System.currentTimeMillis();
            if (now - lastTitlePushMs >= 100 || samples >= keygenTargetSamples) {
                lastTitlePushMs = now;
                pushKeygenTitle(mc, pct, "Collecting randomness: " + pct + "% (" + samples + "/" + keygenTargetSamples + ")");
            }

            if (samples >= keygenTargetSamples) {
                keygenPhase = KeygenPhase.GENERATING_RSA;
                keygenSpinnerTick = 0;
                startAsyncKeypairAndRegister();
            }
        } else if (keygenPhase == KeygenPhase.GENERATING_RSA) {
            keygenSpinnerTick++;
            int pct = Math.min(94, 76 + (keygenSpinnerTick / 2));
            if (keygenSpinnerTick % 3 == 0) {
                pushKeygenTitle(mc, pct, "Generating " + keygenKeyBits + "-bit RSA keys... " + pct + "%");
            }
        } else if (keygenPhase == KeygenPhase.REGISTERING) {
            keygenSpinnerTick++;
            if (keygenSpinnerTick % 4 == 0) {
                pushKeygenTitle(mc, 97, "Registering on PlumbillerChat relay... 97%");
            }
        }
    }

    private static void startAsyncKeypairAndRegister() {
        final String targetUsername = keygenUsername;
        final int bits = keygenKeyBits;
        final ChatCrypto.EntropyCollector collector = entropyCollector;

        CompletableFuture.runAsync(() -> {
            Minecraft mc = Minecraft.getInstance();
            try {
                KeyPair kp = ChatCrypto.generateRsaKeyPair(bits, collector.buildSeededRandom());
                keygenPhase = KeygenPhase.REGISTERING;

                String pubB64 = ChatCrypto.encodePublicKey(kp.getPublic());
                String privB64 = ChatCrypto.encodePrivateKey(kp.getPrivate());
                String fp = ChatCrypto.fingerprint(pubB64);

                ActionResult regResult = registerOnRelayBlocking(targetUsername, pubB64, kp.getPrivate());
                if (!regResult.ok) {
                    keygenPhase = KeygenPhase.IDLE;
                    if (mc != null) {
                        mc.execute(() -> {
                            MultiVersionCompat.showTitle(mc,
                                    Component.literal("RSA Keygen / Registration Failed").withStyle(ChatFormatting.RED),
                                    Component.literal(regResult.message).withStyle(ChatFormatting.GRAY),
                                    5, 60, 15);
                            ChatUtils.error("PlumbillerChat", "Setup failed: %s", regResult.message);
                            MultiVersionCompat.setScreen(mc, new PlumbillerChatSetupScreen(getModule()));
                        });
                    }
                    return;
                }

                ChatStorage.LocalIdentity newId = new ChatStorage.LocalIdentity();
                newId.username = targetUsername;
                newId.usernameLower = targetUsername.toLowerCase(Locale.ROOT);
                newId.publicKey = pubB64;
                newId.privateKey = privB64;
                newId.fingerprint = fp;
                newId.keyBits = bits;
                newId.createdAt = System.currentTimeMillis();

                synchronized (STATE_LOCK) {
                    identity = newId;
                    myPrivateKey = kp.getPrivate();
                    myPublicKey = kp.getPublic();
                    ChatStorage.saveIdentity(newId);
                }

                syncBlocking();
                keygenPhase = KeygenPhase.IDLE;

                if (mc != null) {
                    mc.execute(() -> {
                        MultiVersionCompat.showTitle(mc,
                                Component.literal("PlumbillerChat Ready!").withStyle(ChatFormatting.GREEN),
                                Component.literal(buildProgressBar(100) + " 100% - Keys saved!").withStyle(ChatFormatting.AQUA),
                                5, 35, 10);
                        if (mc.getSoundManager() != null) {
                            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.1f));
                        }
                        ChatUtils.info("PlumbillerChat", "Configured as (highlight)%s(default) (Fingerprint: (highlight)%s(default))",
                                newId.username, ChatCrypto.formatSafetyNumber(newId.fingerprint));
                        MultiVersionCompat.setScreen(mc, new PlumbillerChatScreen(getModule()));
                    });
                }
            } catch (Exception e) {
                Main.LOG.error("RSA key generation failed", e);
                keygenPhase = KeygenPhase.IDLE;
                if (mc != null) {
                    mc.execute(() -> {
                        MultiVersionCompat.showTitle(mc,
                                Component.literal("RSA Key Generation Error").withStyle(ChatFormatting.RED),
                                Component.literal(String.valueOf(e.getMessage())).withStyle(ChatFormatting.GRAY),
                                5, 60, 15);
                        ChatUtils.error("PlumbillerChat", "RSA keygen error: %s", e.getMessage());
                    });
                }
            }
        });
    }

    private static void pushKeygenTitle(Minecraft mc, int pct, String status) {
        if (mc == null || mc.gui == null) return;
        MultiVersionCompat.showTitle(mc,
                Component.literal("Generating RSA keys. Move your mouse to generate randomness")
                        .withStyle(ChatFormatting.GOLD),
                Component.literal(buildProgressBar(pct) + " " + status)
                        .withStyle(ChatFormatting.AQUA),
                0, 25, 10);
    }

    private static String buildProgressBar(int pct) {
        int clamped = Math.max(0, Math.min(100, pct));
        int filled = clamped / 10;
        return "[" + "█".repeat(filled) + "░".repeat(10 - filled) + "]";
    }


    public static CompletableFuture<UsernameCheckResult> checkUsernameAvailability(String username) {
        return CompletableFuture.supplyAsync(() -> {
            UsernameCheckResult out = new UsernameCheckResult();
            String base = getRelayBaseUrl();
            if (base.isEmpty()) {
                out.valid = false;
                out.available = false;
                out.reason = "Relay URL is not set. Enter your Cloudflare Worker URL above.";
                return out;
            }
            try {
                String encoded = URLEncoder.encode(username == null ? "" : username.trim(), StandardCharsets.UTF_8);
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(base + "/users/check?username=" + encoded))
                        .timeout(Duration.ofSeconds(8))
                        .GET()
                        .build();
                HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() == 200) {
                    UsernameCheckResult parsed = GSON.fromJson(resp.body(), UsernameCheckResult.class);
                    return parsed != null ? parsed : out;
                }
                out.valid = false;
                out.available = false;
                out.reason = "Relay returned HTTP " + resp.statusCode();
                return out;
            } catch (Exception e) {
                out.valid = false;
                out.available = false;
                out.reason = "Cannot reach relay: " + e.getMessage();
                return out;
            }
        });
    }

    private static ActionResult registerOnRelayBlocking(String username, String publicKeyB64, PrivateKey privKey) {
        String base = getRelayBaseUrl();
        if (base.isEmpty()) {
            return new ActionResult(false, "Relay URL is empty or does not start with https://");
        }
        try {
            PlumbillerChat mod = getModule();
            JsonObject body = new JsonObject();
            body.addProperty("username", username);
            body.addProperty("publicKey", publicKeyB64);
            body.addProperty("showOnline", mod == null || mod.showOnlineStatus.get());
            boolean showServer = mod != null && mod.showOnlineStatus.get() && mod.showCurrentServer.get();
            body.addProperty("showServer", showServer);
            body.addProperty("acceptFriendRequests", mod == null || mod.acceptFriendRequests.get());
            body.addProperty("allowNonFriendDms", mod != null && mod.allowNonFriendDms.get());
            String serverStr = showServer ? resolveCurrentServerLabel(mod) : null;
            if (serverStr != null) {
                body.addProperty("currentServer", serverStr);
            }

            String jsonBody = GSON.toJson(body);
            HttpResponse<String> resp = sendSigned("POST", "/users/register", jsonBody,
                    username.toLowerCase(Locale.ROOT), privKey);
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                return new ActionResult(true, "Registered");
            }
            return new ActionResult(false, extractError(resp.body(), "HTTP " + resp.statusCode()));
        } catch (Exception e) {
            return new ActionResult(false, e.getMessage());
        }
    }

    public static CompletableFuture<Void> syncNowAsync() {
        return CompletableFuture.runAsync(PlumbillerChatManager::syncBlocking);
    }

    private static synchronized void syncBlocking() {
        if (!isConfigured()) return;
        String base = getRelayBaseUrl();
        if (base.isEmpty()) return;

        lastSyncAtMs = System.currentTimeMillis();
        PlumbillerChat mod = getModule();

        try {

            JsonObject presence = new JsonObject();
            String statusApi = mod != null ? mod.presenceState.get().getApiValue() : "ONLINE";
            boolean showOnline = (mod == null || mod.showOnlineStatus.get()) && !"INVISIBLE".equals(statusApi);
            boolean showServer = mod != null && mod.showCurrentServer.get();
            presence.addProperty("presenceState", statusApi);
            presence.addProperty("showOnline", mod == null || mod.showOnlineStatus.get());
            presence.addProperty("showServer", showServer);
            presence.addProperty("acceptFriendRequests", mod == null || mod.acceptFriendRequests.get());
            presence.addProperty("allowNonFriendDms", mod != null && mod.allowNonFriendDms.get());
            presence.addProperty("showTyping", mod == null || mod.sendTypingIndicator.get());
            String serverLabel = (showOnline && showServer) ? resolveCurrentServerLabel(mod) : null;
            if (serverLabel != null) {
                presence.addProperty("currentServer", serverLabel);
            }
            String presenceJson = GSON.toJson(presence);
            long nowMs = System.currentTimeMillis();
            if (!presenceJson.equals(lastPresencePayloadJson) || nowMs - lastPresenceSentMs >= 25_000L) {
                HttpResponse<String> presResp = sendSigned("POST", "/presence", presenceJson,
                        identity.usernameLower, myPrivateKey);
                if (presResp.statusCode() >= 200 && presResp.statusCode() < 300) {
                    lastPresencePayloadJson = presenceJson;
                    lastPresenceSentMs = nowMs;
                }
            }


            HttpResponse<String> syncResp = sendSigned("GET", "/sync", "", identity.usernameLower, myPrivateKey);
            if (syncResp.statusCode() != 200) {
                relayConnected = false;
                lastRelayError = extractError(syncResp.body(), "HTTP " + syncResp.statusCode());
                notifyListeners();
                return;
            }

            relayConnected = true;
            lastRelayError = null;

            JsonObject root = JsonParser.parseString(syncResp.body()).getAsJsonObject();

            long serverNow = System.currentTimeMillis();
            if (root.has("serverTime") && root.get("serverTime").isJsonPrimitive()) {
                try {
                    long srv = root.get("serverTime").getAsLong();
                    if (srv > 0L) {
                        serverNow = srv;
                        serverClockOffsetMs = srv - System.currentTimeMillis();
                    }
                } catch (Exception ignored) {
                }
            }

            Map<String, DirectoryUser> byLower = new HashMap<>();
            List<DirectoryUser> newDir = parseUserArray(root.getAsJsonArray("directory"), byLower);
            List<DirectoryUser> newFriends = parseUserArray(root.getAsJsonArray("friends"), null);
            List<DirectoryUser> newIncoming = parseUserArray(root.getAsJsonArray("incomingRequests"), null);
            List<DirectoryUser> newOutgoing = parseUserArray(root.getAsJsonArray("outgoingRequests"), null);
            List<GroupInfo> newGroups = parseGroupArray(root.getAsJsonArray("groups"));


            newIncoming.removeIf(u -> isBlocked(u.usernameLower)
                    || (mod != null && mod.respectIgnoreList.get() && Ignore.isIgnored(u.username)));


            Set<String> prevIncoming = new HashSet<>();
            synchronized (incomingRequests) {
                for (DirectoryUser u : incomingRequests) prevIncoming.add(u.usernameLower);
            }
            for (DirectoryUser u : newIncoming) {
                if (!prevIncoming.contains(u.usernameLower)) {
                    alertFriendRequest(u.username);
                }
            }


            boolean keyStoreDirty = false;
            for (DirectoryUser u : newDir) keyStoreDirty |= pinKey(u);
            for (DirectoryUser u : newFriends) keyStoreDirty |= pinKey(u);
            for (GroupInfo g : newGroups) {
                for (DirectoryUser u : g.members) keyStoreDirty |= pinKey(u);
            }
            if (keyStoreDirty) {
                ChatStorage.saveTrustedKeys(new HashMap<>(trustedKeys));
            }

            Set<String> groupSenders = new HashSet<>();
            synchronized (groups) {
                for (GroupInfo g : groups) addGroupSenders(g, groupSenders);
            }
            for (GroupInfo g : newGroups) addGroupSenders(g, groupSenders);

            synchronized (directory) {
                directory.clear();
                directory.addAll(newDir);
            }
            synchronized (friends) {
                friends.clear();
                friends.addAll(newFriends);
            }
            synchronized (incomingRequests) {
                incomingRequests.clear();
                incomingRequests.addAll(newIncoming);
            }
            synchronized (outgoingRequests) {
                outgoingRequests.clear();
                outgoingRequests.addAll(newOutgoing);
            }
            synchronized (groups) {
                groups.clear();
                groups.addAll(newGroups);
            }

            if (root.has("blockedUsers") && root.get("blockedUsers").isJsonArray()) {
                Set<String> serverBlocked = new LinkedHashSet<>();
                for (JsonElement el : root.getAsJsonArray("blockedUsers")) {
                    if (el.isJsonPrimitive()) {
                        String b = el.getAsString().trim().toLowerCase(Locale.ROOT);
                        if (!b.isEmpty()) serverBlocked.add(b);
                    }
                }
                if (!blockedUsers.equals(serverBlocked)) {
                    blockedUsers.clear();
                    blockedUsers.addAll(serverBlocked);
                    ChatStorage.saveBlockedUsers(blockedUsers);
                }
            }


            boolean historyDirty = false;
            Set<String> activeGroupIds = new HashSet<>();
            for (GroupInfo g : newGroups) {
                if (g != null && g.id != null) {
                    activeGroupIds.add(g.id);
                }
            }

            synchronized (STATE_LOCK) {
                for (DirectoryUser f : newFriends) {
                    String cid = canonicalDirectChatId(identity.usernameLower, f.usernameLower);
                    boolean existed = chats.containsKey(cid);
                    ChatStorage.StoredChat chat = chats.computeIfAbsent(cid, id -> {
                        ChatStorage.StoredChat c = new ChatStorage.StoredChat();
                        c.chatId = id;
                        c.chatType = "DIRECT";
                        c.title = f.username;
                        c.otherUsernameLower = f.usernameLower;
                        return c;
                    });
                    if (!existed || !Objects.equals(chat.title, f.username)
                            || !Objects.equals(chat.otherUsernameLower, f.usernameLower)) {
                        historyDirty = true;
                    }
                    chat.title = f.username;
                    chat.otherUsernameLower = f.usernameLower;
                }
                for (GroupInfo g : newGroups) {
                    boolean existed = chats.containsKey(g.id);
                    ChatStorage.StoredChat chat = chats.computeIfAbsent(g.id, id -> {
                        ChatStorage.StoredChat c = new ChatStorage.StoredChat();
                        c.chatId = id;
                        c.chatType = "GROUP";
                        c.title = g.name;
                        c.createdBy = g.createdBy;
                        return c;
                    });
                    if (!existed || !Objects.equals(chat.title, g.name)
                            || !Objects.equals(chat.createdBy, g.createdBy)) {
                        historyDirty = true;
                    }
                    chat.title = g.name;
                    chat.createdBy = g.createdBy;
                }
                boolean pruned = chats.entrySet().removeIf(e -> {
                    ChatStorage.StoredChat c = e.getValue();
                    if (c == null || !"GROUP".equalsIgnoreCase(c.chatType)) {
                        return false;
                    }
                    if (!activeGroupIds.contains(e.getKey())) {
                        String prefix = "|" + e.getKey() + "|";
                        incomingShareChunks.keySet().removeIf(k -> k.contains(prefix));
                        return true;
                    }
                    return false;
                });
                if (pruned) {
                    historyDirty = true;
                }
            }


            List<String> ackIds = new ArrayList<>();
            int heldMessages = 0;
            int droppedMessages = 0;
            JsonArray msgArr = root.getAsJsonArray("messages");
            if (msgArr != null && !msgArr.isEmpty()) {
                for (JsonElement el : msgArr) {
                    JsonObject obj = el.getAsJsonObject();
                    String msgId = getStr(obj, "id");
                    String chatType = getStr(obj, "chat_type");
                    String chatId = getStr(obj, "chat_id");
                    String senderLower = getStr(obj, "sender");
                    String recipientLower = getStr(obj, "recipient");
                    String encKey = getStr(obj, "encrypted_key");
                    String iv = getStr(obj, "iv");
                    String ciphertext = getStr(obj, "ciphertext");
                    String signature = getStr(obj, "signature");
                    long timestamp = obj.has("timestamp") ? obj.get("timestamp").getAsLong() : serverNow;
                    long serverCreatedAt = (obj.has("created_at") && obj.get("created_at").isJsonPrimitive())
                            ? obj.get("created_at").getAsLong()
                            : Math.min(timestamp, serverNow);

                    DirectoryUser senderUser = byLower.get(senderLower);
                    String senderDisplay = senderUser != null ? senderUser.username : ChatSafety.line(senderLower);

                    if (isBlocked(senderLower)
                            || (mod != null && mod.respectIgnoreList.get() && Ignore.isIgnored(senderDisplay))) {
                        ackIds.add(msgId);
                        continue;
                    }

                    try {
                        if (!isForMe(chatType, chatId, senderLower, recipientLower, groupSenders)) {
                            throw new SecurityException("Sender, recipient and chat do not fit together");
                        }
                        String plainJson;
                        try {
                            plainJson = ChatCrypto.decryptMessage(
                                    chatType, chatId, senderLower, recipientLower, timestamp,
                                    encKey, iv, ciphertext, signature,
                                    myPrivateKey, pinnedKey(senderLower)
                            );
                        } catch (SecurityException e) {
                            if (hasChangedKey(senderLower) && heldMessages < MAX_HELD_MESSAGES) {
                                // Signed with a key the user has not trusted yet: it stays on the relay until then.
                                heldMessages++;
                                continue;
                            }
                            throw e;
                        }
                        ackIds.add(msgId);

                        String msgText = plainJson;
                        String replySender = null;
                        String replyPreview = null;
                        String mapShareJson = null;
                        boolean waitingMoreChunks = false;
                        try {
                            JsonObject inner = JsonParser.parseString(plainJson).getAsJsonObject();
                            if (inner.has("text")) {
                                msgText = inner.get("text").getAsString();
                            }
                            if (inner.has("replyToSender") && !inner.get("replyToSender").isJsonNull()) {
                                replySender = inner.get("replyToSender").getAsString();
                            }
                            if (inner.has("replyToPreview") && !inner.get("replyToPreview").isJsonNull()) {
                                replyPreview = inner.get("replyToPreview").getAsString();
                            }
                            if (inner.has("mapShare") && inner.get("mapShare").isJsonObject()) {
                                mapShareJson = inner.get("mapShare").getAsJsonObject().toString();
                            } else if (inner.has("mapShareChunk") && inner.get("mapShareChunk").isJsonObject()) {
                                JsonObject chk = inner.getAsJsonObject("mapShareChunk");
                                String transferId = getStr(chk, "transferId");
                                int idx = chk.has("index") ? chk.get("index").getAsInt() : 0;
                                int total = chk.has("total") ? chk.get("total").getAsInt() : 1;
                                waitingMoreChunks = true;
                                String partData = getStr(chk, "data");
                                String key = senderLower + "|" + chatId + "|" + transferId;
                                ShareChunkBuffer buf = addShareChunk(key, senderLower, idx, total, partData);
                                if (buf == null) {
                                    continue;
                                }
                                if (msgText != null && !msgText.isBlank()) {
                                    buf.captionText = msgText;
                                }
                                if (buf.parts.size() >= buf.total) {
                                    incomingShareChunks.remove(key);
                                    StringBuilder joined = new StringBuilder();
                                    for (int ci = 0; ci < buf.total; ++ci) {
                                        joined.append(buf.parts.getOrDefault(ci, ""));
                                    }
                                    mapShareJson = MapShareCodec.gunzipFromB64(joined.toString());
                                    waitingMoreChunks = false;
                                    if (buf.captionText != null && !buf.captionText.isBlank()) {
                                        msgText = buf.captionText;
                                    }
                                }
                            }
                        } catch (Exception ignored) {
                        }

                        if (waitingMoreChunks) {
                            continue;
                        }

                        ChatStorage.StoredMessage stored = new ChatStorage.StoredMessage();
                        stored.id = msgId;
                        stored.chatId = chatId;
                        stored.chatType = chatType;
                        stored.sender = senderDisplay;
                        stored.senderLower = senderLower;
                        stored.content = ChatSafety.text(msgText);
                        stored.mapShareJson = mapShareJson;
                        stored.timestamp = serverCreatedAt > 0L ? serverCreatedAt : timestamp;
                        stored.displayOrder = stored.timestamp;
                        stored.replyToSender = ChatSafety.line(replySender);
                        stored.replyToPreview = ChatSafety.line(replyPreview);
                        stored.signatureVerified = true;
                        stored.signatureHash = ChatCrypto.sha256Hex(Base64.getDecoder().decode(signature));
                        stored.fromMe = senderLower.equals(identity.usernameLower);

                        boolean inserted = insertMessageIntoChat(stored, senderDisplay, senderLower);
                        if (inserted) {
                            historyDirty = true;
                            if (!stored.fromMe) {
                                alertIncomingMessage(stored);
                            }
                        }
                    } catch (Exception e) {
                        if (!ackIds.contains(msgId)) ackIds.add(msgId);
                        droppedMessages++;
                        Main.LOG.warn("Dropped a PlumbillerChat message: {}", ChatSafety.line(e.getMessage()));
                    }
                }
            }
            warnAboutMessages(heldMessages, droppedMessages);

            if (!ackIds.isEmpty()) {
                JsonObject ack = new JsonObject();
                JsonArray arr = new JsonArray();
                for (String id : ackIds) arr.add(id);
                ack.add("ids", arr);
                sendSigned("POST", "/messages/ack", GSON.toJson(ack), identity.usernameLower, myPrivateKey);
            }

            if (historyDirty && (mod == null || mod.saveLocalHistory.get())) {
                synchronized (STATE_LOCK) {
                    scheduleSaveHistoryLocked();
                }
            }


            typingByChat.clear();
            if (root.has("typing") && root.get("typing").isJsonObject()) {
                JsonObject typingObj = root.getAsJsonObject("typing");
                for (Map.Entry<String, JsonElement> entry : typingObj.entrySet()) {
                    if (entry.getValue().isJsonArray()) {
                        List<String> names = new ArrayList<>();
                        for (JsonElement n : entry.getValue().getAsJsonArray()) {
                            if (n.isJsonPrimitive()) {
                                String nameStr = ChatSafety.line(n.getAsString());
                                if (!isBlocked(nameStr)) {
                                    names.add(nameStr);
                                }
                            }
                        }
                        if (!names.isEmpty()) {
                            typingByChat.put(entry.getKey(), names);
                        }
                    }
                }
            }

            notifyListeners();
        } catch (Exception e) {
            relayConnected = false;
            lastRelayError = e.getMessage();
            notifyListeners();
        }
    }

    private static long syncedNowMs() {
        return System.currentTimeMillis() + serverClockOffsetMs;
    }

    private static long messageOrderKey(ChatStorage.StoredMessage m) {
        if (m == null) return 0L;
        return m.displayOrder > 0L ? m.displayOrder : m.timestamp;
    }

    private static void scheduleSaveHistoryLocked() {
        Map<String, ChatStorage.StoredChat> snap = new LinkedHashMap<>(chats.size());
        for (Map.Entry<String, ChatStorage.StoredChat> e : chats.entrySet()) {
            snap.put(e.getKey(), copyChatSnapshot(e.getValue()));
        }
        synchronized (HISTORY_WRITE_LOCK) {
            boolean alreadyQueued = pendingHistorySnapshot != null;
            pendingHistorySnapshot = snap;
            if (!alreadyQueued) {
                HISTORY_WRITER.execute(() -> {
                    while (true) {
                        Map<String, ChatStorage.StoredChat> toWrite;
                        synchronized (HISTORY_WRITE_LOCK) {
                            toWrite = pendingHistorySnapshot;
                            pendingHistorySnapshot = null;
                        }
                        if (toWrite == null) break;
                        ChatStorage.saveHistory(toWrite);
                    }
                });
            }
        }
    }

    private static boolean insertMessageIntoChat(ChatStorage.StoredMessage msg, String senderDisplay, String senderLower) {
        synchronized (STATE_LOCK) {
            ChatStorage.StoredChat chat = chats.get(msg.chatId);
            if (chat == null) {
                chat = new ChatStorage.StoredChat();
                chat.chatId = msg.chatId;
                chat.chatType = msg.chatType;
                chat.title = "DIRECT".equalsIgnoreCase(msg.chatType) ? senderDisplay : "Group";
                if ("DIRECT".equalsIgnoreCase(msg.chatType)) {
                    chat.otherUsernameLower = senderLower;
                }
                chats.put(msg.chatId, chat);
            }

            for (ChatStorage.StoredMessage existing : chat.messages) {
                if (Objects.equals(existing.id, msg.id)
                        || msg.signatureHash != null && msg.signatureHash.equals(existing.signatureHash)) {
                    return false;
                }
            }

            long maxOrder = 0L;
            if (!chat.messages.isEmpty()) {
                maxOrder = messageOrderKey(chat.messages.getLast());
            }
            if (msg.fromMe) {
                msg.displayOrder = Math.max(msg.timestamp, maxOrder + 1L);
            } else if (msg.displayOrder <= 0L) {
                msg.displayOrder = msg.timestamp;
            }

            chat.messages.add(msg);
            chat.messages.sort(Comparator.comparingLong(PlumbillerChatManager::messageOrderKey));
            chat.lastActivity = Math.max(chat.lastActivity, messageOrderKey(msg));

            Minecraft mc = Minecraft.getInstance();
            boolean screenOpenAndViewingThis = mc != null
                    && MultiVersionCompat.getScreen(mc) instanceof PlumbillerChatScreen
                    && Objects.equals(activeChatId, msg.chatId);

            if (!msg.fromMe && !screenOpenAndViewingThis) {
                chat.unreadCount++;
            }
            return true;
        }
    }


    public static CompletableFuture<ActionResult> sendFriendRequest(String targetUsername) {
        return CompletableFuture.supplyAsync(() -> {
            if (!isConfigured()) return new ActionResult(false, "Not configured.");
            try {
                JsonObject body = new JsonObject();
                body.addProperty("targetUsername", targetUsername);
                HttpResponse<String> resp = sendSigned("POST", "/friends/request", GSON.toJson(body),
                        identity.usernameLower, myPrivateKey);
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    syncBlocking();
                    JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
                    String status = obj.has("status") ? obj.get("status").getAsString() : "PENDING";
                    return new ActionResult(true, "ACCEPTED".equals(status)
                            ? "Friend added!"
                            : "Friend request sent to " + targetUsername + ".");
                }
                return new ActionResult(false, extractError(resp.body(), "HTTP " + resp.statusCode()));
            } catch (Exception e) {
                return new ActionResult(false, e.getMessage());
            }
        });
    }

    public static CompletableFuture<ActionResult> respondFriendRequest(String username, boolean accept) {
        return CompletableFuture.supplyAsync(() -> {
            if (!isConfigured()) return new ActionResult(false, "Not configured.");
            try {
                JsonObject body = new JsonObject();
                body.addProperty("username", username);
                body.addProperty("accept", accept);
                HttpResponse<String> resp = sendSigned("POST", "/friends/respond", GSON.toJson(body),
                        identity.usernameLower, myPrivateKey);
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    syncBlocking();
                    return new ActionResult(true, accept ? "Friend request accepted." : "Friend request declined.");
                }
                return new ActionResult(false, extractError(resp.body(), "HTTP " + resp.statusCode()));
            } catch (Exception e) {
                return new ActionResult(false, e.getMessage());
            }
        });
    }

    public static CompletableFuture<ActionResult> removeFriend(String username) {
        return CompletableFuture.supplyAsync(() -> {
            if (!isConfigured()) return new ActionResult(false, "Not configured.");
            try {
                JsonObject body = new JsonObject();
                body.addProperty("username", username);
                HttpResponse<String> resp = sendSigned("POST", "/friends/remove", GSON.toJson(body),
                        identity.usernameLower, myPrivateKey);
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    syncBlocking();
                    return new ActionResult(true, "Removed " + username + ".");
                }
                return new ActionResult(false, extractError(resp.body(), "HTTP " + resp.statusCode()));
            } catch (Exception e) {
                return new ActionResult(false, e.getMessage());
            }
        });
    }

    public static CompletableFuture<ActionResult> createGroup(String name, List<String> memberUsernames) {
        return CompletableFuture.supplyAsync(() -> {
            if (!isConfigured()) return new ActionResult(false, "Not configured.");
            try {
                JsonObject body = new JsonObject();
                body.addProperty("name", name);
                JsonArray arr = new JsonArray();
                for (String m : memberUsernames) arr.add(m);
                body.add("members", arr);
                HttpResponse<String> resp = sendSigned("POST", "/groups/create", GSON.toJson(body),
                        identity.usernameLower, myPrivateKey);
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    syncBlocking();
                    JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
                    String groupId = obj.has("groupId") ? obj.get("groupId").getAsString() : "";
                    return new ActionResult(true, groupId);
                }
                return new ActionResult(false, extractError(resp.body(), "HTTP " + resp.statusCode()));
            } catch (Exception e) {
                return new ActionResult(false, e.getMessage());
            }
        });
    }

    public static boolean isBlocked(String usernameOrLower) {
        if (usernameOrLower == null || usernameOrLower.isBlank()) return false;
        return blockedUsers.contains(usernameOrLower.trim().toLowerCase(Locale.ROOT));
    }

    public static Set<String> getBlockedUsersSnapshot() {
        return new LinkedHashSet<>(blockedUsers);
    }

    public static CompletableFuture<ActionResult> blockUser(String username) {
        return CompletableFuture.supplyAsync(() -> {
            if (!isConfigured() || username == null || username.isBlank()) {
                return new ActionResult(false, "Invalid username.");
            }
            String lower = username.trim().toLowerCase(Locale.ROOT);
            if (identity != null && lower.equals(identity.usernameLower)) {
                return new ActionResult(false, "You cannot block yourself.");
            }
            blockedUsers.add(lower);
            ChatStorage.saveBlockedUsers(blockedUsers);

            synchronized (incomingRequests) {
                incomingRequests.removeIf(u -> lower.equals(u.usernameLower));
            }
            synchronized (outgoingRequests) {
                outgoingRequests.removeIf(u -> lower.equals(u.usernameLower));
            }
            synchronized (STATE_LOCK) {
                String cid = canonicalDirectChatId(identity.usernameLower, lower);
                ChatStorage.StoredChat chat = chats.get(cid);
                if (chat != null) {
                    chat.unreadCount = 0;
                    PlumbillerChat mod = getModule();
                    if (mod == null || mod.saveLocalHistory.get()) {
                        scheduleSaveHistoryLocked();
                    }
                }
            }

            try {
                JsonObject body = new JsonObject();
                body.addProperty("username", username.trim());
                sendSigned("POST", "/users/block", GSON.toJson(body), identity.usernameLower, myPrivateKey);
            } catch (Exception ignored) {
            }

            notifyListeners();
            return new ActionResult(true, "Blocked " + username.trim() + ".");
        });
    }

    public static CompletableFuture<ActionResult> unblockUser(String username) {
        return CompletableFuture.supplyAsync(() -> {
            if (!isConfigured() || username == null || username.isBlank()) {
                return new ActionResult(false, "Invalid username.");
            }
            String lower = username.trim().toLowerCase(Locale.ROOT);
            blockedUsers.remove(lower);
            ChatStorage.saveBlockedUsers(blockedUsers);

            try {
                JsonObject body = new JsonObject();
                body.addProperty("username", username.trim());
                sendSigned("POST", "/users/unblock", GSON.toJson(body), identity.usernameLower, myPrivateKey);
            } catch (Exception ignored) {
            }

            notifyListeners();
            return new ActionResult(true, "Unblocked " + username.trim() + ".");
        });
    }

    public static boolean isGroupOwner(GroupInfo grp) {
        return identity != null && grp != null && grp.createdBy != null
                && grp.createdBy.equalsIgnoreCase(identity.usernameLower);
    }

    public static CompletableFuture<ActionResult> addGroupMember(String groupId, String username) {
        return CompletableFuture.supplyAsync(() -> {
            if (!isConfigured()) return new ActionResult(false, "Not configured.");
            if (groupId == null || groupId.isBlank() || username == null || username.isBlank()) {
                return new ActionResult(false, "Invalid group or username.");
            }
            GroupInfo grp = getGroupById(groupId);
            if (grp == null) return new ActionResult(false, "Group not synced yet.");
            if (!isGroupOwner(grp)) return new ActionResult(false, "Only the group owner can add members.");
            try {
                JsonObject body = new JsonObject();
                body.addProperty("groupId", groupId);
                body.addProperty("username", username.trim());
                HttpResponse<String> resp = sendSigned("POST", "/groups/add", GSON.toJson(body),
                        identity.usernameLower, myPrivateKey);
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    syncBlocking();
                    return new ActionResult(true, "Added " + username.trim() + " to group.");
                }
                if (resp.statusCode() == 404) {
                    return new ActionResult(false, "Relay does not support /groups/add yet (worker update needed).");
                }
                return new ActionResult(false, extractError(resp.body(), "HTTP " + resp.statusCode()));
            } catch (Exception e) {
                return new ActionResult(false, e.getMessage());
            }
        });
    }

    public static CompletableFuture<ActionResult> kickGroupMember(String groupId, String username) {
        return CompletableFuture.supplyAsync(() -> {
            if (!isConfigured()) return new ActionResult(false, "Not configured.");
            if (groupId == null || groupId.isBlank() || username == null || username.isBlank()) {
                return new ActionResult(false, "Invalid group or username.");
            }
            GroupInfo grp = getGroupById(groupId);
            if (grp == null) return new ActionResult(false, "Group not synced yet.");
            if (!isGroupOwner(grp)) return new ActionResult(false, "Only the group owner can kick members.");
            if (username.trim().equalsIgnoreCase(identity.usernameLower)) {
                return new ActionResult(false, "Use Leave Group to leave your own group.");
            }
            try {
                JsonObject body = new JsonObject();
                body.addProperty("groupId", groupId);
                body.addProperty("username", username.trim());
                HttpResponse<String> resp = sendSigned("POST", "/groups/kick", GSON.toJson(body),
                        identity.usernameLower, myPrivateKey);
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    syncBlocking();
                    return new ActionResult(true, "Removed " + username.trim() + " from group.");
                }
                if (resp.statusCode() == 404) {
                    return new ActionResult(false, "Relay does not support /groups/kick yet (worker update needed).");
                }
                return new ActionResult(false, extractError(resp.body(), "HTTP " + resp.statusCode()));
            } catch (Exception e) {
                return new ActionResult(false, e.getMessage());
            }
        });
    }

    public static CompletableFuture<ActionResult> leaveGroup(String groupId) {
        return CompletableFuture.supplyAsync(() -> {
            if (!isConfigured()) return new ActionResult(false, "Not configured.");
            try {
                JsonObject body = new JsonObject();
                body.addProperty("groupId", groupId);
                HttpResponse<String> resp = sendSigned("POST", "/groups/leave", GSON.toJson(body),
                        identity.usernameLower, myPrivateKey);
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    synchronized (STATE_LOCK) {
                        chats.remove(groupId);
                        PlumbillerChat mod = getModule();
                        if (mod == null || mod.saveLocalHistory.get()) {
                            scheduleSaveHistoryLocked();
                        }
                    }
                    syncBlocking();
                    return new ActionResult(true, "Left group.");
                }
                return new ActionResult(false, extractError(resp.body(), "HTTP " + resp.statusCode()));
            } catch (Exception e) {
                return new ActionResult(false, e.getMessage());
            }
        });
    }

    public static CompletableFuture<ActionResult> sendMessage(
            ChatStorage.StoredChat chat,
            String text,
            ChatStorage.StoredMessage replyTo
    ) {
        return CompletableFuture.supplyAsync(() -> {
            if (!isConfigured() || chat == null || text == null || text.isBlank()) {
                return new ActionResult(false, "Invalid message");
            }

            long ts = syncedNowMs();
            String trimmed = text.trim();

            JsonObject inner = new JsonObject();
            inner.addProperty("text", trimmed);
            if (replyTo != null) {
                inner.addProperty("replyToSender", replyTo.sender);
                String preview = replyTo.content != null && replyTo.content.length() > 60
                        ? replyTo.content.substring(0, 57) + "..."
                        : (replyTo.content != null ? replyTo.content : "");
                inner.addProperty("replyToPreview", preview);
            }
            String innerJson = GSON.toJson(inner);

            List<DirectoryUser> recipients = new ArrayList<>();
            if ("GROUP".equalsIgnoreCase(chat.chatType)) {
                GroupInfo grp = getGroupById(chat.chatId);
                if (grp == null) return new ActionResult(false, "Group not synced yet.");
                for (DirectoryUser m : grp.members) {
                    if (!m.usernameLower.equals(identity.usernameLower)) {
                        recipients.add(m);
                    }
                }
            } else {
                if (isBlocked(chat.otherUsernameLower)) {
                    return new ActionResult(false, "User is blocked. Unblock them first to send messages.");
                }
                DirectoryUser target = findUserByLower(chat.otherUsernameLower);
                if (target == null) return new ActionResult(false, "Recipient not found in relay directory.");
                recipients.add(target);
            }

            ActionResult refused = leaveOutChangedKeys(recipients);
            if (refused != null) return refused;


            ChatStorage.StoredMessage localMsg = new ChatStorage.StoredMessage();
            localMsg.id = UUID.randomUUID().toString();
            localMsg.chatId = chat.chatId;
            localMsg.chatType = chat.chatType;
            localMsg.sender = identity.username;
            localMsg.senderLower = identity.usernameLower;
            localMsg.content = trimmed;
            localMsg.timestamp = ts;
            localMsg.replyToSender = replyTo != null ? replyTo.sender : null;
            localMsg.replyToPreview = inner.has("replyToPreview") ? inner.get("replyToPreview").getAsString() : null;
            localMsg.signatureVerified = true;
            localMsg.fromMe = true;

            insertMessageIntoChat(localMsg, identity.username, identity.usernameLower);
            PlumbillerChat mod = getModule();
            if (mod == null || mod.saveLocalHistory.get()) {
                synchronized (STATE_LOCK) {
                    scheduleSaveHistoryLocked();
                }
            }
            notifyListeners();

            if (recipients.isEmpty()) {
                return new ActionResult(true, "Saved locally (no other members in group).");
            }

            try {
                JsonObject reqBody = new JsonObject();
                reqBody.addProperty("chatType", chat.chatType);
                reqBody.addProperty("chatId", chat.chatId);
                JsonArray envelopes = new JsonArray();

                for (DirectoryUser recipient : recipients) {
                    PublicKey recPub = pinnedKey(recipient.usernameLower);
                    ChatCrypto.EncryptedPayload enc = ChatCrypto.encryptMessage(
                            chat.chatType,
                            chat.chatId,
                            identity.usernameLower,
                            recipient.usernameLower,
                            ts,
                            innerJson,
                            recPub,
                            myPrivateKey
                    );
                    JsonObject env = new JsonObject();
                    env.addProperty("id", UUID.randomUUID().toString());
                    env.addProperty("recipient", recipient.usernameLower);
                    env.addProperty("encryptedKey", enc.encryptedKey);
                    env.addProperty("iv", enc.iv);
                    env.addProperty("ciphertext", enc.ciphertext);
                    env.addProperty("signature", enc.signature);
                    env.addProperty("timestamp", ts);
                    envelopes.add(env);
                }

                reqBody.add("envelopes", envelopes);
                HttpResponse<String> resp = sendSigned("POST", "/messages/send", GSON.toJson(reqBody),
                        identity.usernameLower, myPrivateKey);

                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    return new ActionResult(true, "Sent");
                }
                if (resp.statusCode() == 403 && "GROUP".equalsIgnoreCase(chat.chatType)) {
                    syncNowAsync();
                }
                return new ActionResult(false, extractError(resp.body(), "HTTP " + resp.statusCode()));
            } catch (Exception e) {
                return new ActionResult(false, e.getMessage());
            }
        });
    }

    public static CompletableFuture<ActionResult> sendMapShare(
            ChatStorage.StoredChat chat,
            String caption,
            MapShareCodec.MapSharePayload payload,
            ChatStorage.StoredMessage replyTo
    ) {
        return sendMapShare(chat, caption, payload, replyTo, null);
    }

    public static CompletableFuture<ActionResult> sendMapShare(
            ChatStorage.StoredChat chat,
            String caption,
            MapShareCodec.MapSharePayload payload,
            ChatStorage.StoredMessage replyTo,
            Consumer<String> progressCallback
    ) {
        return CompletableFuture.supplyAsync(() -> {
            if (!isConfigured() || chat == null || payload == null || payload.tiles.isEmpty()) {
                return new ActionResult(false, "Invalid mapart share payload");
            }

            long ts = syncedNowMs();
            String trimmedCaption = caption != null ? caption.trim() : "";
            String shareJson = MapShareCodec.toJson(payload);
            String dimTag = payload.isGroup() ? (" (" + payload.width + "x" + payload.height + ")") : "";
            String displayContent = trimmedCaption.isEmpty()
                    ? ("Shared MapArt: " + payload.title + dimTag)
                    : trimmedCaption;

            List<DirectoryUser> recipients = new ArrayList<>();
            if ("GROUP".equalsIgnoreCase(chat.chatType)) {
                GroupInfo grp = getGroupById(chat.chatId);
                if (grp == null) return new ActionResult(false, "Group not synced yet.");
                for (DirectoryUser m : grp.members) {
                    if (!m.usernameLower.equals(identity.usernameLower)) {
                        recipients.add(m);
                    }
                }
            } else {
                if (isBlocked(chat.otherUsernameLower)) {
                    return new ActionResult(false, "User is blocked. Unblock them first to send messages.");
                }
                DirectoryUser target = findUserByLower(chat.otherUsernameLower);
                if (target == null) return new ActionResult(false, "Recipient not found in relay directory.");
                recipients.add(target);
            }

            ActionResult refused = leaveOutChangedKeys(recipients);
            if (refused != null) return refused;

            ChatStorage.StoredMessage localMsg = new ChatStorage.StoredMessage();
            localMsg.id = UUID.randomUUID().toString();
            localMsg.chatId = chat.chatId;
            localMsg.chatType = chat.chatType;
            localMsg.sender = identity.username;
            localMsg.senderLower = identity.usernameLower;
            localMsg.content = displayContent;
            localMsg.mapShareJson = shareJson;
            localMsg.timestamp = ts;
            localMsg.replyToSender = replyTo != null ? replyTo.sender : null;
            localMsg.replyToPreview = replyTo != null && replyTo.content != null
                    ? (replyTo.content.length() > 60 ? replyTo.content.substring(0, 57) + "..." : replyTo.content)
                    : null;
            localMsg.signatureVerified = true;
            localMsg.fromMe = true;

            PlumbillerChat mod = getModule();
            if (recipients.isEmpty()) {
                insertMessageIntoChat(localMsg, identity.username, identity.usernameLower);
                if (mod == null || mod.saveLocalHistory.get()) {
                    synchronized (STATE_LOCK) {
                        scheduleSaveHistoryLocked();
                    }
                }
                notifyListeners();
                return new ActionResult(true, "Saved locally (no other members in group).");
            }

            try {
                boolean singleInline = shareJson.length() <= 2_400;
                String gzB64 = singleInline ? null : MapShareCodec.gzipToB64(shareJson);
                String transferId = UUID.randomUUID().toString();
                int[] chunkSizesToTry = { 64_000, 32_000, 12_000, 6_000, 2_400 };
                int sizeIdx = 0;

                while (true) {
                    int chunkSize = chunkSizesToTry[sizeIdx];
                    List<String> innerPayloads = buildShareInnerPayloads(
                            singleInline, shareJson, gzB64, transferId, chunkSize,
                            displayContent, localMsg.replyToSender, localMsg.replyToPreview);

                    boolean tooLargeOnFirst = false;
                    int total = innerPayloads.size();

                    for (int pi = 0; pi < total; ++pi) {
                        if (pi > 0) {
                            Thread.sleep(total > 1 ? 150L : 25L);
                        }
                        if (total > 1 && progressCallback != null) {
                            progressCallback.accept(
                                    "Sharing '" + payload.title + "' (" + (pi + 1) + "/" + total + ")...");
                        }

                        long msgTs = ts + pi;
                        String payloadJson = innerPayloads.get(pi);
                        JsonObject reqBody = new JsonObject();
                        reqBody.addProperty("chatType", chat.chatType);
                        reqBody.addProperty("chatId", chat.chatId);
                        JsonArray envelopes = new JsonArray();

                        for (DirectoryUser recipient : recipients) {
                            PublicKey recPub = pinnedKey(recipient.usernameLower);
                            ChatCrypto.EncryptedPayload enc = ChatCrypto.encryptMessage(
                                    chat.chatType,
                                    chat.chatId,
                                    identity.usernameLower,
                                    recipient.usernameLower,
                                    msgTs,
                                    payloadJson,
                                    recPub,
                                    myPrivateKey
                            );
                            JsonObject env = new JsonObject();
                            env.addProperty("id", UUID.randomUUID().toString());
                            env.addProperty("recipient", recipient.usernameLower);
                            env.addProperty("encryptedKey", enc.encryptedKey);
                            env.addProperty("iv", enc.iv);
                            env.addProperty("ciphertext", enc.ciphertext);
                            env.addProperty("signature", enc.signature);
                            env.addProperty("timestamp", msgTs);
                            envelopes.add(env);
                        }

                        reqBody.add("envelopes", envelopes);
                        String bodyStr = GSON.toJson(reqBody);

                        int attempts = 0;
                        final int maxRateLimitRetries = 8;
                        while (true) {
                            HttpResponse<String> resp = sendSigned("POST", "/messages/send", bodyStr,
                                    identity.usernameLower, myPrivateKey);
                            int code = resp.statusCode();
                            if (code >= 200 && code < 300) {
                                break;
                            }
                            String errMsg = extractError(resp.body(), "HTTP " + code);
                            String errLower = errMsg.toLowerCase(Locale.ROOT);
                            boolean isTooLarge = code == 413 || (code == 400 && (errLower.contains("large")
                                    || errLower.contains("size") || errLower.contains("length") || errLower.contains("limit")));
                            if (!singleInline && pi == 0 && isTooLarge && sizeIdx + 1 < chunkSizesToTry.length) {
                                sizeIdx++;
                                tooLargeOnFirst = true;
                                break;
                            }
                            boolean isRateLimited = code == 429 || errLower.contains("rate limit") || errLower.contains("slow down");
                            if (isRateLimited && attempts < maxRateLimitRetries) {
                                long waitMs = resolveRetryDelayMs(resp, attempts);
                                attempts++;
                                if (progressCallback != null) {
                                    progressCallback.accept("Rate limited sending '" + payload.title + "' — waiting "
                                            + ((waitMs + 999L) / 1000L)
                                            + "s (chunk " + (pi + 1) + "/" + total + ")...");
                                }
                                Thread.sleep(waitMs);
                                continue;
                            }
                            if (code == 403 && "GROUP".equalsIgnoreCase(chat.chatType)) {
                                syncNowAsync();
                            }
                            return new ActionResult(false, errMsg);
                        }
                        if (tooLargeOnFirst) {
                            break;
                        }
                    }
                    if (!tooLargeOnFirst) {
                        break;
                    }
                }

                insertMessageIntoChat(localMsg, identity.username, identity.usernameLower);
                if (mod == null || mod.saveLocalHistory.get()) {
                    synchronized (STATE_LOCK) {
                        scheduleSaveHistoryLocked();
                    }
                }
                notifyListeners();
                return new ActionResult(true, "Shared MapArt via E2E Chat!");
            } catch (Exception e) {
                return new ActionResult(false, e.getMessage());
            }
        });
    }

    private static List<String> buildShareInnerPayloads(
            boolean singleInline,
            String shareJson,
            String gzB64,
            String transferId,
            int chunkSize,
            String displayContent,
            String replyToSender,
            String replyToPreview
    ) {
        List<String> innerPayloads = new ArrayList<>();
        if (singleInline) {
            JsonObject inner = new JsonObject();
            inner.addProperty("text", displayContent);
            if (replyToSender != null) {
                inner.addProperty("replyToSender", replyToSender);
                inner.addProperty("replyToPreview", replyToPreview);
            }
            inner.add("mapShare", JsonParser.parseString(shareJson));
            innerPayloads.add(GSON.toJson(inner));
            return innerPayloads;
        }
        int total = Math.max(1, (gzB64.length() + chunkSize - 1) / chunkSize);
        for (int ci = 0; ci < total; ++ci) {
            int start = ci * chunkSize;
            int end = Math.min(gzB64.length(), start + chunkSize);
            JsonObject inner = new JsonObject();
            inner.addProperty("text", ci == 0 ? displayContent : "");
            if (ci == 0 && replyToSender != null) {
                inner.addProperty("replyToSender", replyToSender);
                inner.addProperty("replyToPreview", replyToPreview);
            }
            JsonObject chk = new JsonObject();
            chk.addProperty("transferId", transferId);
            chk.addProperty("index", ci);
            chk.addProperty("total", total);
            chk.addProperty("data", gzB64.substring(start, end));
            inner.add("mapShareChunk", chk);
            innerPayloads.add(GSON.toJson(inner));
        }
        return innerPayloads;
    }

    private static long resolveRetryDelayMs(HttpResponse<String> resp, int attempt) {
        Optional<String> retryAfter = resp.headers().firstValue("Retry-After");
        if (retryAfter.isPresent()) {
            try {
                long sec = Long.parseLong(retryAfter.get().trim());
                if (sec > 0) {
                    return Math.min(30_000L, sec * 1000L + 250L);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        long[] schedule = { 2000L, 4000L, 8000L, 12000L, 16000L, 20000L, 25000L, 30000L };
        return schedule[Math.min(attempt, schedule.length - 1)];
    }

    public static ChatStorage.StoredChat openOrCreateLocalDirectChat(DirectoryUser user) {
        if (user == null || identity == null) return null;
        String cid = canonicalDirectChatId(identity.usernameLower, user.usernameLower);
        synchronized (STATE_LOCK) {
            ChatStorage.StoredChat chat = chats.computeIfAbsent(cid, id -> {
                ChatStorage.StoredChat c = new ChatStorage.StoredChat();
                c.chatId = id;
                c.chatType = "DIRECT";
                c.title = user.username;
                c.otherUsernameLower = user.usernameLower;
                return c;
            });
            chat.title = user.username;
            chat.otherUsernameLower = user.usernameLower;
            return copyChatSnapshot(chat);
        }
    }

    public static void markChatRead(String chatId) {
        markChatReadInternal(chatId, true);
    }

    private static void markChatReadInternal(String chatId, boolean notify) {
        boolean changed = false;
        synchronized (STATE_LOCK) {
            ChatStorage.StoredChat chat = chats.get(chatId);
            if (chat != null && chat.unreadCount > 0) {
                chat.unreadCount = 0;
                changed = true;
                PlumbillerChat mod = getModule();
                if (mod == null || mod.saveLocalHistory.get()) {
                    scheduleSaveHistoryLocked();
                }
            }
        }
        if (notify && changed) {
            notifyListeners();
        }
    }

    public static void deleteMessageLocally(String chatId, String msgId) {
        synchronized (STATE_LOCK) {
            ChatStorage.StoredChat chat = chats.get(chatId);
            if (chat != null) {
                chat.messages.removeIf(m -> Objects.equals(m.id, msgId));
                PlumbillerChat mod = getModule();
                if (mod == null || mod.saveLocalHistory.get()) {
                    scheduleSaveHistoryLocked();
                }
            }
        }
        notifyListeners();
    }

    public static void clearChatLocally(String chatId) {
        synchronized (STATE_LOCK) {
            ChatStorage.StoredChat chat = chats.get(chatId);
            if (chat != null) {
                chat.messages.clear();
                chat.unreadCount = 0;
                PlumbillerChat mod = getModule();
                if (mod == null || mod.saveLocalHistory.get()) {
                    scheduleSaveHistoryLocked();
                }
            }
        }
        notifyListeners();
    }

    /**
     * Remembers a user's key the first time it is seen. A different key later only raises the warning:
     * messages keep using the remembered key until the user presses Trust.
     */
    private static boolean pinKey(DirectoryUser u) {
        if (u.publicKey == null || u.usernameLower.equals(identity.usernameLower)) return false;
        ChatStorage.TrustedKeyEntry prev = trustedKeys.get(u.usernameLower);
        if (prev == null) {
            try {
                ChatCrypto.decodePublicKey(u.publicKey);
            } catch (Exception e) {
                return false;
            }
            ChatStorage.TrustedKeyEntry entry = new ChatStorage.TrustedKeyEntry();
            entry.usernameLower = u.usernameLower;
            entry.publicKey = u.publicKey;
            entry.fingerprint = u.fingerprint;
            entry.firstSeen = System.currentTimeMillis();
            trustedKeys.put(u.usernameLower, entry);
            return true;
        }
        boolean changed = !prev.publicKey.equals(u.publicKey);
        u.keyChangedWarning = changed;
        if (prev.keyChangedWarning == changed) return false;
        prev.keyChangedWarning = changed;
        if (changed) {
            warnInChat("Security Notice: %s's RSA public key changed! Messages to and from them wait until you"
                    + " compare the fingerprint in their profile and press Trust.", u.username);
        }
        return true;
    }

    private static boolean hasChangedKey(String usernameLower) {
        ChatStorage.TrustedKeyEntry entry = trustedKeys.get(usernameLower);
        return entry != null && entry.keyChangedWarning;
    }

    private static PublicKey pinnedKey(String usernameLower) throws GeneralSecurityException {
        if (usernameLower.equals(identity.usernameLower)) return myPublicKey;
        ChatStorage.TrustedKeyEntry entry = trustedKeys.get(usernameLower);
        if (entry == null) throw new SecurityException("No known key for " + usernameLower);
        return ChatCrypto.decodePublicKey(entry.publicKey);
    }

    /** Takes recipients without a trusted key off the list; returns the error when nobody is left. */
    private static ActionResult leaveOutChangedKeys(List<DirectoryUser> recipients) {
        List<String> left = new ArrayList<>();
        recipients.removeIf(u -> {
            boolean out = !trustedKeys.containsKey(u.usernameLower) || hasChangedKey(u.usernameLower);
            if (out) left.add(u.username);
            return out;
        });
        if (left.isEmpty()) return null;
        String names = String.join(", ", left);
        if (recipients.isEmpty()) {
            return new ActionResult(false, "Not sent: the key of " + names
                    + " changed or is unknown. Check the fingerprint in the profile and press Trust.");
        }
        warnInChat("Not sent to %s: their key changed or is unknown. Check the fingerprint in the profile"
                + " and press Trust.", names);
        return null;
    }

    private static void addGroupSenders(GroupInfo g, Set<String> out) {
        for (DirectoryUser u : g.members) {
            out.add(g.id + "|" + u.usernameLower);
        }
    }

    private static boolean isForMe(String chatType, String chatId, String senderLower, String recipientLower,
            Set<String> groupSenders) {
        if (!identity.usernameLower.equals(recipientLower)) return false;
        if ("GROUP".equals(chatType)) return groupSenders.contains(chatId + "|" + senderLower);
        return "DIRECT".equals(chatType) && chatId.equals(canonicalDirectChatId(identity.usernameLower, senderLower));
    }

    /** Files a part of a shared artwork. Null when the part breaks the limits. */
    private static ShareChunkBuffer addShareChunk(String key, String senderLower, int index, int total, String data) {
        long now = System.currentTimeMillis();
        incomingShareChunks.values().removeIf(b -> now - b.lastPartMs > SHARE_IDLE_MS);
        if (total < 1 || total > MAX_SHARE_PARTS || index < 0 || index >= total
                || data.length() > MAX_SHARE_PART_CHARS) {
            return null;
        }
        ShareChunkBuffer buf = incomingShareChunks.get(key);
        if (buf == null) {
            if (incomingShareChunks.values().stream().filter(b -> b.senderLower.equals(senderLower)).count()
                    >= MAX_SHARES_PER_SENDER) {
                dropOldestShare(senderLower);
            }
            buf = new ShareChunkBuffer(total);
            buf.senderLower = senderLower;
            buf.lastPartMs = now;
            incomingShareChunks.put(key, buf);
        }
        if (buf.total != total) return null;
        String before = buf.parts.put(index, data);
        buf.chars += data.length() - (before != null ? before.length() : 0);
        buf.lastPartMs = now;
        if (buf.chars > MAX_SHARE_CHARS) {
            incomingShareChunks.remove(key);
            return null;
        }
        while (incomingShareChunks.size() > 1
                && incomingShareChunks.values().stream().mapToLong(b -> b.chars).sum() > MAX_ALL_SHARE_CHARS) {
            dropOldestShare(null);
        }
        return buf;
    }

    private static void dropOldestShare(String senderLower) {
        incomingShareChunks.entrySet().stream()
                .filter(e -> senderLower == null || e.getValue().senderLower.equals(senderLower))
                .min(Comparator.comparingLong(e -> e.getValue().lastPartMs))
                .ifPresent(e -> incomingShareChunks.remove(e.getKey()));
    }

    private static void warnAboutMessages(int held, int dropped) {
        long now = System.currentTimeMillis();
        if (held + dropped == 0 || now - lastMessageWarningMs < 60_000L) return;
        lastMessageWarningMs = now;
        if (held > 0) {
            warnInChat("%s message(s) wait for you: the sender's key changed. Check the fingerprint in their profile"
                    + " and press Trust to read them.", String.valueOf(held));
        }
        if (dropped > 0) {
            warnInChat("%s message(s) thrown away: the sender could not be verified.", String.valueOf(dropped));
        }
    }

    private static void warnInChat(String message, String arg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.execute(() -> {
                if (mc.player != null) ChatUtils.warning("PlumbillerChat", message, ChatUtils.plain(arg));
            });
        }
    }

    public static void acknowledgeKeyChange(String usernameLower) {
        ChatStorage.TrustedKeyEntry entry = trustedKeys.get(usernameLower);
        DirectoryUser current = findUserByLower(usernameLower);
        if (entry != null && current != null) {
            entry.publicKey = current.publicKey;
            entry.fingerprint = current.fingerprint;
            entry.keyChangedWarning = false;
            current.keyChangedWarning = false;
            ChatStorage.saveTrustedKeys(new HashMap<>(trustedKeys));
            notifyListeners();
        }
    }


    public static List<ChatStorage.StoredChat> getAllChats() {
        synchronized (STATE_LOCK) {
            List<ChatStorage.StoredChat> list = new ArrayList<>(chats.size());
            for (ChatStorage.StoredChat c : chats.values()) {
                list.add(copyChatSummarySnapshot(c));
            }
            list.sort((a, b) -> Long.compare(b.lastActivity, a.lastActivity));
            return list;
        }
    }

    public static ChatStorage.StoredChat getChatById(String chatId) {
        if (chatId == null) return null;
        synchronized (STATE_LOCK) {
            ChatStorage.StoredChat c = chats.get(chatId);
            return c != null ? copyChatSummarySnapshot(c) : null;
        }
    }

    private static ChatStorage.StoredChat copyChatSummarySnapshot(ChatStorage.StoredChat src) {
        ChatStorage.StoredChat copy = new ChatStorage.StoredChat();
        copy.chatId = src.chatId;
        copy.chatType = src.chatType;
        copy.title = src.title;
        copy.otherUsernameLower = src.otherUsernameLower;
        copy.createdBy = src.createdBy;
        copy.lastActivity = src.lastActivity;
        copy.unreadCount = src.unreadCount;
        return copy;
    }

    public static List<ChatStorage.StoredMessage> getMessagesSnapshot(String chatId) {
        if (chatId == null) return Collections.emptyList();
        synchronized (STATE_LOCK) {
            ChatStorage.StoredChat c = chats.get(chatId);
            if (c == null || c.messages == null) return Collections.emptyList();
            return new ArrayList<>(c.messages);
        }
    }

    private static ChatStorage.StoredChat copyChatSnapshot(ChatStorage.StoredChat src) {
        ChatStorage.StoredChat copy = new ChatStorage.StoredChat();
        copy.chatId = src.chatId;
        copy.chatType = src.chatType;
        copy.title = src.title;
        copy.otherUsernameLower = src.otherUsernameLower;
        copy.createdBy = src.createdBy;
        copy.lastActivity = src.lastActivity;
        copy.unreadCount = src.unreadCount;
        copy.messages = src.messages != null ? new ArrayList<>(src.messages) : new ArrayList<>();
        return copy;
    }

    public static List<DirectoryUser> getDirectory() {
        synchronized (directory) {
            return new ArrayList<>(directory);
        }
    }

    public static List<DirectoryUser> getFriends() {
        synchronized (friends) {
            return new ArrayList<>(friends);
        }
    }

    public static List<DirectoryUser> getIncomingRequests() {
        synchronized (incomingRequests) {
            return new ArrayList<>(incomingRequests);
        }
    }

    public static List<DirectoryUser> getOutgoingRequests() {
        synchronized (outgoingRequests) {
            return new ArrayList<>(outgoingRequests);
        }
    }

    public static List<GroupInfo> getGroups() {
        synchronized (groups) {
            return new ArrayList<>(groups);
        }
    }

    public static GroupInfo getGroupById(String groupId) {
        synchronized (groups) {
            for (GroupInfo g : groups) {
                if (Objects.equals(g.id, groupId)) return g;
            }
            return null;
        }
    }

    public static DirectoryUser findUserByLower(String usernameLower) {
        if (usernameLower == null) return null;
        synchronized (directory) {
            for (DirectoryUser u : directory) {
                if (usernameLower.equals(u.usernameLower)) return u;
            }
        }
        return null;
    }

    public static boolean isFriend(String usernameLower) {
        if (usernameLower == null) return false;
        synchronized (friends) {
            for (DirectoryUser u : friends) {
                if (usernameLower.equals(u.usernameLower)) return true;
            }
        }
        return false;
    }

    public static boolean hasIncomingRequestFrom(String usernameLower) {
        synchronized (incomingRequests) {
            for (DirectoryUser u : incomingRequests) {
                if (Objects.equals(usernameLower, u.usernameLower)) return true;
            }
        }
        return false;
    }

    public static boolean hasOutgoingRequestTo(String usernameLower) {
        synchronized (outgoingRequests) {
            for (DirectoryUser u : outgoingRequests) {
                if (Objects.equals(usernameLower, u.usernameLower)) return true;
            }
        }
        return false;
    }

    public static int getTotalUnreadMessages() {
        int sum = 0;
        synchronized (STATE_LOCK) {
            for (ChatStorage.StoredChat c : chats.values()) {
                sum += Math.max(0, c.unreadCount);
            }
        }
        return sum;
    }

    public static int getPendingRequestCount() {
        synchronized (incomingRequests) {
            return incomingRequests.size();
        }
    }

    public static List<String> getTypingUsers(String chatId) {
        if (chatId == null) return Collections.emptyList();
        List<String> list = typingByChat.get(chatId);
        return list != null ? new ArrayList<>(list) : Collections.emptyList();
    }

    public static void notifyLocalTyping(String chatId) {
        if (!isConfigured() || chatId == null || chatId.isBlank()) return;
        PlumbillerChat mod = getModule();
        if (mod != null && (!mod.sendTypingIndicator.get() || mod.presenceState.get() == PlumbillerChat.PresenceState.INVISIBLE)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (chatId.equals(lastTypingSentChatId) && now - lastTypingSentMs < 2500L) {
            return;
        }
        lastTypingSentChatId = chatId;
        lastTypingSentMs = now;
        CompletableFuture.runAsync(() -> {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("chatId", chatId);
                body.addProperty("typing", true);
                sendSigned("POST", "/typing", GSON.toJson(body), identity.usernameLower, myPrivateKey);
            } catch (Exception ignored) {
            }
        });
    }

    public static void clearLocalTyping(String chatId) {
        if (!isConfigured() || chatId == null || chatId.isBlank()) return;
        lastTypingSentChatId = null;
        lastTypingSentMs = 0L;
        CompletableFuture.runAsync(() -> {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("chatId", chatId);
                body.addProperty("typing", false);
                sendSigned("POST", "/typing", GSON.toJson(body), identity.usernameLower, myPrivateKey);
            } catch (Exception ignored) {
            }
        });
    }

    public static CompletableFuture<ActionResult> saveAndSyncProfile(PlumbillerChat mod) {
        return CompletableFuture.supplyAsync(() -> {
            if (!isConfigured() || mod == null) return new ActionResult(false, "Not configured.");
            try {
                JsonObject body = new JsonObject();
                body.addProperty("displayName", mod.profileDisplayName.get().trim());
                body.addProperty("customStatus", mod.profileCustomStatus.get().trim());
                body.addProperty("bio", mod.profileBio.get().trim());
                body.addProperty("pronouns", mod.profilePronouns.get().trim());
                body.addProperty("bannerColor", mod.profileBannerColor.get().trim());
                body.addProperty("avatarMode", mod.profileAvatarMode.get().getApiValue());
                body.addProperty("avatarValue", mod.profileAvatarValue.get().trim());
                body.addProperty("presenceState", mod.presenceState.get().getApiValue());

                HttpResponse<String> resp = sendSigned("POST", "/profile", GSON.toJson(body),
                        identity.usernameLower, myPrivateKey);
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    syncBlocking();
                    return new ActionResult(true, "Profile saved!");
                }
                return new ActionResult(false, extractError(resp.body(), "HTTP " + resp.statusCode()));
            } catch (Exception e) {
                return new ActionResult(false, e.getMessage());
            }
        });
    }

    public static int getStatusColor(String presenceState, PlumbillerChatTheme.Palette pal) {
        if (presenceState == null) return pal.offlineDot;
        return switch (presenceState.toUpperCase(Locale.ROOT)) {
            case "ONLINE" -> pal.onlineDot;
            case "IDLE" -> 0xFFF0B232;
            case "DND" -> 0xFFF23F43;
            default -> pal.offlineDot;
        };
    }

    public static String getStatusLabel(String presenceState) {
        if (presenceState == null) return "Offline";
        return switch (presenceState.toUpperCase(Locale.ROOT)) {
            case "ONLINE" -> "Online";
            case "IDLE" -> "Idle";
            case "DND" -> "Do Not Disturb";
            case "INVISIBLE" -> "Invisible";
            default -> "Offline";
        };
    }


    public static String formatTimestamp(long epochMs, PlumbillerChat mod) {
        if (epochMs <= 0) return "";
        boolean use24h = mod == null || mod.use24HourTime.get();
        PlumbillerChat.DateFormatMode dateMode = mod != null ? mod.dateFormat.get() : PlumbillerChat.DateFormatMode.DD_MM_YYYY;

        ZoneId zone = ZoneId.systemDefault();
        ZonedDateTime msgTime = Instant.ofEpochMilli(epochMs).atZone(zone);
        LocalDate msgDate = msgTime.toLocalDate();
        LocalDate today = LocalDate.now(zone);

        DateTimeFormatter timeFmt = DateTimeFormatter.ofPattern(use24h ? "HH:mm" : "h:mm a");
        String timePart = msgTime.format(timeFmt);

        if (msgDate.equals(today)) {
            return "Today at " + timePart;
        }
        if (msgDate.equals(today.minusDays(1))) {
            return "Yesterday at " + timePart;
        }
        DateTimeFormatter fullFmt = DateTimeFormatter.ofPattern(dateMode.getPattern() + (use24h ? " HH:mm" : " h:mm a"));
        return msgTime.format(fullFmt);
    }


    private static void alertIncomingMessage(ChatStorage.StoredMessage msg) {
        Minecraft mc = Minecraft.getInstance();
        PlumbillerChat mod = getModule();
        if (mc == null || mod == null) return;
        if (mod.presenceState.get() == PlumbillerChat.PresenceState.DND) return;

        mc.execute(() -> {
            if (mc.player == null) return;
            if (mod.toastNotifications.get()) {
                if (mod.privacyHidePreview.get()) {
                    ChatUtils.info("PlumbillerChat", "New encrypted message from (highlight)%s(default).",
                            ChatUtils.plain(msg.sender));
                } else {
                    String fullPreview = msg.mapShareJson != null
                            ? ("[MapArt] " + (msg.content != null ? msg.content : "Shared MapArt"))
                            : (msg.content != null ? msg.content : "");
                    String rawPreview = ChatUtils.plain(fullPreview);
                    String snippet = rawPreview.length() > 70 ? rawPreview.substring(0, 67) + "..." : rawPreview;
                    ChatUtils.info("PlumbillerChat", "(highlight)%s(default): %s", ChatUtils.plain(msg.sender), snippet);
                }
            }
            if (mod.soundNotifications.get() && mc.level != null) {
                mc.level.playSound(
                        mc.player,
                        mc.player.blockPosition(),
                        SoundEvents.EXPERIENCE_ORB_PICKUP,
                        SoundSource.PLAYERS,
                        mod.soundVolume.get().floatValue(),
                        mod.soundPitch.get().floatValue()
                );
            }
        });
    }

    private static void alertFriendRequest(String fromUser) {
        Minecraft mc = Minecraft.getInstance();
        PlumbillerChat mod = getModule();
        if (mc == null || mod == null) return;
        if (mod.presenceState.get() == PlumbillerChat.PresenceState.DND) return;

        mc.execute(() -> {
            if (mc.player == null) return;
            if (mod.friendRequestAlerts.get()) {
                ChatUtils.info("PlumbillerChat", "New friend request from (highlight)%s(default)! Open PlumbillerChat to accept.",
                        ChatUtils.plain(fromUser));
            }
            if (mod.soundNotifications.get() && mc.level != null) {
                mc.level.playSound(
                        mc.player,
                        mc.player.blockPosition(),
                        SoundEvents.NOTE_BLOCK_CHIME.value(),
                        SoundSource.PLAYERS,
                        mod.soundVolume.get().floatValue(),
                        mod.soundPitch.get().floatValue()
                );
            }
        });
    }

    private static String resolveCurrentServerLabel(PlumbillerChat mod) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return null;
        if (mc.hasSingleplayerServer()) {
            if (mod != null && mod.hideSingleplayerWorld.get()) {
                return "Singleplayer";
            }
            return mc.getSingleplayerServer() != null
                    ? "Singleplayer (" + MultiVersionCompat.getSingleplayerWorldName(mc) + ")"
                    : "Singleplayer";
        }
        ServerData entry = mc.getCurrentServer();
        if (entry != null && entry.ip != null && !entry.ip.isBlank()) {
            return entry.isLan() || ChatSafety.isPrivateServer(entry.ip) ? "Private server" : entry.ip;
        }
        return null;
    }

    public record CapeTicket(String relay, String token) {}

    public static CapeTicket capeTicket(String publicKey) throws Exception {
        var current = identity;
        if (current == null || !publicKey.equals(current.publicKey)) throw new java.io.IOException("Chat identity changed");
        var response = sendSigned("POST", "/capes/ticket", "{}", current.usernameLower, myPrivateKey);
        String ticket = response.body().strip();
        if (response.statusCode() != 200 || !ticket.startsWith("cape1.") || ticket.length() > 160)
            throw new java.io.IOException("Chat ticket unavailable");
        String relay = response.headers().firstValue("X-Cape-Relay").orElse("");
        if (!relay.matches("https://plumbiller-capes[.][a-z0-9-]+[.]workers[.]dev"))
            throw new java.io.IOException("Invalid cape relay");
        return new CapeTicket(relay, ticket);
    }

    private static HttpResponse<String> sendSigned(
            String method,
            String pathWithQuery,
            String body,
            String userLower,
            PrivateKey privKey
    ) throws Exception {
        String base = getRelayBaseUrl();
        String ts = String.valueOf(System.currentTimeMillis());
        String nonce = UUID.randomUUID().toString();
        String sig = ChatCrypto.signHttpRequest(method, pathWithQuery, body, ts, nonce, privKey);

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(base + pathWithQuery))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("X-Plumbiller-User", userLower)
                .header("X-Plumbiller-Timestamp", ts)
                .header("X-Plumbiller-Nonce", nonce)
                .header("X-Plumbiller-Signature", sig);

        if ("GET".equalsIgnoreCase(method)) {
            builder.GET();
        } else {
            builder.method(method.toUpperCase(Locale.ROOT), HttpRequest.BodyPublishers.ofString(body == null ? "" : body));
        }

        return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static List<DirectoryUser> parseUserArray(JsonArray arr, Map<String, DirectoryUser> mapOut) {
        List<DirectoryUser> list = new ArrayList<>();
        if (arr == null) return list;
        for (JsonElement el : arr) {
            DirectoryUser u = GSON.fromJson(el, DirectoryUser.class);
            if (cleanUser(u)) {
                list.add(u);
                if (mapOut != null) {
                    mapOut.put(u.usernameLower, u);
                }
            }
        }
        if (mapOut != null) {
            // Nobody goes by the name of another user.
            for (DirectoryUser u : list) {
                if (u.displayName == null) continue;
                String shown = u.displayName.toLowerCase(Locale.ROOT);
                if (!shown.equals(u.usernameLower) && mapOut.containsKey(shown)) {
                    u.displayName = null;
                }
            }
        }
        return list;
    }

    /** Takes formatting out of what a user wrote about themselves. False when the entry has no usable name. */
    private static boolean cleanUser(DirectoryUser u) {
        if (u == null || !ChatSafety.isName(u.usernameLower)) return false;
        if (!u.usernameLower.equals(u.usernameLower.toLowerCase(Locale.ROOT))) return false;
        if (u.username == null || !u.username.toLowerCase(Locale.ROOT).equals(u.usernameLower)) {
            u.username = u.usernameLower;
        }
        u.displayName = ChatSafety.line(u.displayName);
        u.customStatus = ChatSafety.line(u.customStatus);
        u.bio = ChatSafety.text(u.bio);
        u.pronouns = ChatSafety.line(u.pronouns);
        u.currentServer = ChatSafety.line(u.currentServer);
        u.fingerprint = u.publicKey != null ? ChatCrypto.fingerprint(u.publicKey) : null;
        u.keyChangedWarning = false;
        return true;
    }

    private static List<GroupInfo> parseGroupArray(JsonArray arr) {
        List<GroupInfo> list = new ArrayList<>();
        if (arr == null) return list;
        for (JsonElement el : arr) {
            GroupInfo g = GSON.fromJson(el, GroupInfo.class);
            if (g != null && g.id != null) {
                g.name = ChatSafety.line(g.name);
                if (g.members == null) g.members = new ArrayList<>();
                g.members.removeIf(u -> !cleanUser(u));
                list.add(g);
            }
        }
        return list;
    }

    private static String getStr(JsonObject obj, String key) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : "";
    }

    private static String extractError(String body, String fallback) {
        try {
            JsonObject obj = JsonParser.parseString(body).getAsJsonObject();
            if (obj.has("error")) return obj.get("error").getAsString();
        } catch (Exception ignored) {
        }
        return fallback;
    }

    public static String canonicalDirectChatId(String aLower, String bLower) {
        return aLower.compareTo(bLower) < 0 ? aLower + ":" + bLower : bLower + ":" + aLower;
    }
}
