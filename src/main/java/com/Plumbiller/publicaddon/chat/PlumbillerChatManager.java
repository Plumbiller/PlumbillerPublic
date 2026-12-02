package com.Plumbiller.publicaddon.chat;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.modules.Ignore;
import com.Plumbiller.publicaddon.modules.PlumbillerChat;
import com.Plumbiller.publicaddon.ui.PlumbillerChatScreen;
import com.Plumbiller.publicaddon.ui.PlumbillerChatSetupScreen;
import com.google.gson.*;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.DoubleBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;

/**
 * Core coordinator for PlumbillerChat:
 * - Identity & RSA keypair lifecycle (including mouse-entropy Title/Subtitle keygen)
 * - Signed HTTP communication with the Cloudflare Worker relay
 * - Hybrid RSA+AES-GCM decryption, TOFU key verification, local history, and notifications
 */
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

    private static final class ShareChunkBuffer {
        final int total;
        final Map<Integer, String> parts = new ConcurrentHashMap<>();
        String captionText;

        ShareChunkBuffer(int total) {
            this.total = total;
        }
    }

    private static volatile boolean fastSync = false;
    private static volatile String activeChatId = null;
    private static volatile long lastSyncAtMs = 0L;
    private static volatile String lastRelayError = null;
    private static volatile boolean relayConnected = false;
    private static volatile long lastTypingSentMs = 0L;
    private static volatile String lastTypingSentChatId = null;

    // --- Mouse-entropy keygen state ---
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
        public String presenceState; // ONLINE | IDLE | DND | OFFLINE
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

        MeteorClient.EVENT_BUS.subscribe(EVENT_LISTENER);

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

            chats.clear();
            chats.putAll(ChatStorage.loadHistory());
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
            lastSyncAtMs = 0L; // trigger immediate poll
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
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return;
        PlumbillerChat resolved = mod != null ? mod : getModule();
        mc.send(() -> {
            if (isConfigured()) {
                mc.setScreen(new PlumbillerChatScreen(resolved));
            } else {
                mc.setScreen(new PlumbillerChatSetupScreen(resolved));
            }
        });
    }

    // =========================================================================
    // Mouse-Entropy RSA Keygen Flow
    // =========================================================================

    public static boolean isKeygenRunning() {
        return keygenPhase != KeygenPhase.IDLE;
    }

    public static void beginMouseEntropyKeygen(String username, PlumbillerChat mod) {
        init();
        if (keygenPhase != KeygenPhase.IDLE) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return;

        PlumbillerChat resolved = mod != null ? mod : getModule();
        keygenUsername = username.trim();
        keygenTargetSamples = resolved != null ? resolved.mouseEntropySamples.get() : 60;
        keygenKeyBits = resolved != null ? resolved.rsaKeySize.get().getBits() : 2048;
        entropyCollector = new ChatCrypto.EntropyCollector();
        prevCursorX = Double.NaN;
        prevCursorY = Double.NaN;
        prevYaw = mc.player != null ? mc.player.getYaw() : Float.NaN;
        prevPitch = mc.player != null ? mc.player.getPitch() : Float.NaN;
        keygenSpinnerTick = 0;
        lastTitlePushMs = 0L;
        keygenPhase = KeygenPhase.COLLECTING_ENTROPY;

        mc.send(() -> {
            mc.setScreen(null);
            pushKeygenTitle(mc, 0, "Collecting mouse randomness (0/" + keygenTargetSamples + ")");
        });
    }

    @EventHandler
    private void onClientTick(TickEvent.Post event) {
        if (keygenPhase == KeygenPhase.IDLE) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.getWindow() == null) return;

        if (keygenPhase == KeygenPhase.COLLECTING_ENTROPY) {
            long win = mc.getWindow().getHandle();
            DoubleBuffer xb = BufferUtils.createDoubleBuffer(1);
            DoubleBuffer yb = BufferUtils.createDoubleBuffer(1);
            GLFW.glfwGetCursorPos(win, xb, yb);
            double cx = xb.get(0);
            double cy = yb.get(0);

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
                float y = mc.player.getYaw();
                float p = mc.player.getPitch();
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
            MinecraftClient mc = MinecraftClient.getInstance();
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
                            mc.inGameHud.setTitleTicks(5, 60, 15);
                            mc.inGameHud.setTitle(Text.literal("RSA Keygen / Registration Failed").formatted(Formatting.RED));
                            mc.inGameHud.setSubtitle(Text.literal(regResult.message).formatted(Formatting.GRAY));
                            ChatUtils.error("PlumbillerChat setup failed: %s", regResult.message);
                            mc.setScreen(new PlumbillerChatSetupScreen(getModule()));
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
                        mc.inGameHud.setTitleTicks(5, 35, 10);
                        mc.inGameHud.setTitle(Text.literal("PlumbillerChat Ready!").formatted(Formatting.GREEN));
                        mc.inGameHud.setSubtitle(Text.literal(buildProgressBar(100) + " 100% - Keys saved!").formatted(Formatting.AQUA));
                        if (mc.getSoundManager() != null) {
                            mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1.1f));
                        }
                        ChatUtils.info("PlumbillerChat configured as (highlight)%s(default) (Fingerprint: (highlight)%s(default))",
                                newId.username, ChatCrypto.formatSafetyNumber(newId.fingerprint));
                        mc.setScreen(new PlumbillerChatScreen(getModule()));
                    });
                }
            } catch (Exception e) {
                Main.LOG.error("RSA key generation failed", e);
                keygenPhase = KeygenPhase.IDLE;
                if (mc != null) {
                    mc.execute(() -> {
                        mc.inGameHud.setTitleTicks(5, 60, 15);
                        mc.inGameHud.setTitle(Text.literal("RSA Key Generation Error").formatted(Formatting.RED));
                        mc.inGameHud.setSubtitle(Text.literal(String.valueOf(e.getMessage())).formatted(Formatting.GRAY));
                        ChatUtils.error("RSA keygen error: %s", e.getMessage());
                    });
                }
            }
        });
    }

    private static void pushKeygenTitle(MinecraftClient mc, int pct, String status) {
        if (mc == null || mc.inGameHud == null) return;
        mc.inGameHud.setTitleTicks(0, 25, 10);
        mc.inGameHud.setTitle(Text.literal("Generating RSA keys. Move your mouse to generate randomness")
                .formatted(Formatting.GOLD));
        mc.inGameHud.setSubtitle(Text.literal(buildProgressBar(pct) + " " + status)
                .formatted(Formatting.AQUA));
    }

    private static String buildProgressBar(int pct) {
        int clamped = Math.max(0, Math.min(100, pct));
        int filled = clamped / 10;
        return "[" + "█".repeat(filled) + "░".repeat(10 - filled) + "]";
    }

    // =========================================================================
    // Relay API Calls
    // =========================================================================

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
            return new ActionResult(false, "Relay URL is empty.");
        }
        try {
            PlumbillerChat mod = getModule();
            JsonObject body = new JsonObject();
            body.addProperty("username", username);
            body.addProperty("publicKey", publicKeyB64);
            body.addProperty("showOnline", mod == null || mod.showOnlineStatus.get());
            body.addProperty("showServer", mod == null || mod.showCurrentServer.get());
            body.addProperty("acceptFriendRequests", mod == null || mod.acceptFriendRequests.get());
            body.addProperty("allowNonFriendDms", mod != null && mod.allowNonFriendDms.get());
            String serverStr = resolveCurrentServerLabel(mod);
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
            // 1. Update presence, status & privacy flags
            JsonObject presence = new JsonObject();
            String statusApi = mod != null ? mod.presenceState.get().getApiValue() : "ONLINE";
            boolean showOnline = (mod == null || mod.showOnlineStatus.get()) && !"INVISIBLE".equals(statusApi);
            boolean showServer = mod == null || mod.showCurrentServer.get();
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
            sendSigned("POST", "/presence", GSON.toJson(presence), identity.usernameLower, myPrivateKey);

            // 2. Fetch combined sync state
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

            Map<String, DirectoryUser> byLower = new HashMap<>();
            List<DirectoryUser> newDir = parseUserArray(root.getAsJsonArray("directory"), byLower);
            List<DirectoryUser> newFriends = parseUserArray(root.getAsJsonArray("friends"), null);
            List<DirectoryUser> newIncoming = parseUserArray(root.getAsJsonArray("incomingRequests"), null);
            List<DirectoryUser> newOutgoing = parseUserArray(root.getAsJsonArray("outgoingRequests"), null);
            List<GroupInfo> newGroups = parseGroupArray(root.getAsJsonArray("groups"));

            // Respect Ignore list for incoming requests
            if (mod != null && mod.respectIgnoreList.get()) {
                newIncoming.removeIf(u -> Ignore.isIgnored(u.username));
            }

            // Detect brand-new incoming friend requests for alerts
            Set<String> prevIncoming = new HashSet<>();
            synchronized (incomingRequests) {
                for (DirectoryUser u : incomingRequests) prevIncoming.add(u.usernameLower);
            }
            for (DirectoryUser u : newIncoming) {
                if (!prevIncoming.contains(u.usernameLower)) {
                    alertFriendRequest(u.username);
                }
            }

            // Update TOFU key fingerprints
            boolean keyStoreDirty = false;
            for (DirectoryUser u : newDir) {
                if (u.usernameLower == null || u.publicKey == null) continue;
                ChatStorage.TrustedKeyEntry prev = trustedKeys.get(u.usernameLower);
                if (prev == null) {
                    ChatStorage.TrustedKeyEntry entry = new ChatStorage.TrustedKeyEntry();
                    entry.usernameLower = u.usernameLower;
                    entry.publicKey = u.publicKey;
                    entry.fingerprint = u.fingerprint;
                    entry.firstSeen = System.currentTimeMillis();
                    entry.keyChangedWarning = false;
                    trustedKeys.put(u.usernameLower, entry);
                    keyStoreDirty = true;
                } else if (!Objects.equals(prev.publicKey, u.publicKey)) {
                    if (!prev.keyChangedWarning) {
                        prev.keyChangedWarning = true;
                        keyStoreDirty = true;
                        String uname = u.username;
                        MinecraftClient mc = MinecraftClient.getInstance();
                        if (mc != null) {
                            mc.execute(() -> ChatUtils.warning(
                                    "[PlumbillerChat] Security Notice: %s's RSA public key changed! Verify fingerprint in profile.",
                                    uname));
                        }
                    }
                    u.keyChangedWarning = true;
                } else {
                    u.keyChangedWarning = prev.keyChangedWarning;
                }
            }
            if (keyStoreDirty) {
                ChatStorage.saveTrustedKeys(new HashMap<>(trustedKeys));
            }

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

            // Ensure chat entries exist for friends & groups
            synchronized (STATE_LOCK) {
                for (DirectoryUser f : newFriends) {
                    String cid = canonicalDirectChatId(identity.usernameLower, f.usernameLower);
                    ChatStorage.StoredChat chat = chats.computeIfAbsent(cid, id -> {
                        ChatStorage.StoredChat c = new ChatStorage.StoredChat();
                        c.chatId = id;
                        c.chatType = "DIRECT";
                        c.title = f.username;
                        c.otherUsernameLower = f.usernameLower;
                        return c;
                    });
                    chat.title = f.username;
                    chat.otherUsernameLower = f.usernameLower;
                }
                for (GroupInfo g : newGroups) {
                    ChatStorage.StoredChat chat = chats.computeIfAbsent(g.id, id -> {
                        ChatStorage.StoredChat c = new ChatStorage.StoredChat();
                        c.chatId = id;
                        c.chatType = "GROUP";
                        c.title = g.name;
                        c.createdBy = g.createdBy;
                        return c;
                    });
                    chat.title = g.name;
                    chat.createdBy = g.createdBy;
                }
            }

            // Decrypt incoming messages & acknowledge
            List<String> ackIds = new ArrayList<>();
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
                    long timestamp = obj.has("timestamp") ? obj.get("timestamp").getAsLong() : System.currentTimeMillis();

                    ackIds.add(msgId);

                    DirectoryUser senderUser = byLower.get(senderLower);
                    String senderDisplay = senderUser != null ? senderUser.username : senderLower;

                    if (mod != null && mod.respectIgnoreList.get() && Ignore.isIgnored(senderDisplay)) {
                        continue;
                    }

                    try {
                        PublicKey senderPub = senderUser != null && senderUser.publicKey != null
                                ? ChatCrypto.decodePublicKey(senderUser.publicKey)
                                : null;

                        String plainJson = ChatCrypto.decryptMessage(
                                chatType, chatId, senderLower, recipientLower, timestamp,
                                encKey, iv, ciphertext, signature,
                                myPrivateKey, senderPub
                        );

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
                                String partData = getStr(chk, "data");
                                String key = senderLower + "|" + chatId + "|" + transferId;
                                ShareChunkBuffer buf = incomingShareChunks.computeIfAbsent(key,
                                        k -> new ShareChunkBuffer(Math.max(1, total)));
                                buf.parts.put(idx, partData);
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
                                    if (buf.captionText != null && !buf.captionText.isBlank()) {
                                        msgText = buf.captionText;
                                    }
                                } else {
                                    waitingMoreChunks = true;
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
                        stored.content = msgText;
                        stored.mapShareJson = mapShareJson;
                        stored.timestamp = timestamp;
                        stored.replyToSender = replySender;
                        stored.replyToPreview = replyPreview;
                        stored.signatureVerified = senderPub != null;
                        stored.fromMe = senderLower.equals(identity.usernameLower);

                        boolean inserted = insertMessageIntoChat(stored, senderDisplay, senderLower);
                        if (inserted && !stored.fromMe) {
                            alertIncomingMessage(stored);
                        }
                    } catch (Exception e) {
                        Main.LOG.warn("Failed to decrypt PlumbillerChat message {}: {}", msgId, e.getMessage());
                    }
                }
            }

            if (!ackIds.isEmpty()) {
                JsonObject ack = new JsonObject();
                JsonArray arr = new JsonArray();
                for (String id : ackIds) arr.add(id);
                ack.add("ids", arr);
                sendSigned("POST", "/messages/ack", GSON.toJson(ack), identity.usernameLower, myPrivateKey);
            }

            if (mod == null || mod.saveLocalHistory.get()) {
                synchronized (STATE_LOCK) {
                    ChatStorage.saveHistory(new LinkedHashMap<>(chats));
                }
            }

            // Parse active typing indicators
            typingByChat.clear();
            if (root.has("typing") && root.get("typing").isJsonObject()) {
                JsonObject typingObj = root.getAsJsonObject("typing");
                for (Map.Entry<String, JsonElement> entry : typingObj.entrySet()) {
                    if (entry.getValue().isJsonArray()) {
                        List<String> names = new ArrayList<>();
                        for (JsonElement n : entry.getValue().getAsJsonArray()) {
                            if (n.isJsonPrimitive()) names.add(n.getAsString());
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
                if (Objects.equals(existing.id, msg.id)) {
                    return false;
                }
            }

            chat.messages.add(msg);
            chat.messages.sort(Comparator.comparingLong(m -> m.timestamp));
            chat.lastActivity = Math.max(chat.lastActivity, msg.timestamp);

            MinecraftClient mc = MinecraftClient.getInstance();
            boolean screenOpenAndViewingThis = mc != null
                    && mc.currentScreen instanceof PlumbillerChatScreen
                    && Objects.equals(activeChatId, msg.chatId);

            if (!msg.fromMe && !screenOpenAndViewingThis) {
                chat.unreadCount++;
            }
            return true;
        }
    }

    // =========================================================================
    // User Actions (Friends, Groups, Messages)
    // =========================================================================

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
                        ChatStorage.saveHistory(new LinkedHashMap<>(chats));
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

            long ts = System.currentTimeMillis();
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
                DirectoryUser target = findUserByLower(chat.otherUsernameLower);
                if (target == null) return new ActionResult(false, "Recipient not found in relay directory.");
                recipients.add(target);
            }

            // Local echo first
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
                    ChatStorage.saveHistory(new LinkedHashMap<>(chats));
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
                    PublicKey recPub = ChatCrypto.decodePublicKey(recipient.publicKey);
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
        return CompletableFuture.supplyAsync(() -> {
            if (!isConfigured() || chat == null || payload == null || payload.tiles.isEmpty()) {
                return new ActionResult(false, "Invalid mapart share payload");
            }

            long ts = System.currentTimeMillis();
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
                DirectoryUser target = findUserByLower(chat.otherUsernameLower);
                if (target == null) return new ActionResult(false, "Recipient not found in relay directory.");
                recipients.add(target);
            }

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
                        ChatStorage.saveHistory(new LinkedHashMap<>(chats));
                    }
                }
                notifyListeners();
                return new ActionResult(true, "Saved locally (no other members in group).");
            }

            try {
                List<String> innerPayloads = new ArrayList<>();
                if (shareJson.length() <= 2_400) {
                    JsonObject inner = new JsonObject();
                    inner.addProperty("text", displayContent);
                    if (localMsg.replyToSender != null) {
                        inner.addProperty("replyToSender", localMsg.replyToSender);
                        inner.addProperty("replyToPreview", localMsg.replyToPreview);
                    }
                    inner.add("mapShare", JsonParser.parseString(shareJson));
                    innerPayloads.add(GSON.toJson(inner));
                } else {
                    String gzB64 = MapShareCodec.gzipToB64(shareJson);
                    String transferId = UUID.randomUUID().toString();
                    int chunkSize = 2_400;
                    int total = Math.max(1, (gzB64.length() + chunkSize - 1) / chunkSize);
                    for (int ci = 0; ci < total; ++ci) {
                        int start = ci * chunkSize;
                        int end = Math.min(gzB64.length(), start + chunkSize);
                        JsonObject inner = new JsonObject();
                        inner.addProperty("text", ci == 0 ? displayContent : "");
                        if (ci == 0 && localMsg.replyToSender != null) {
                            inner.addProperty("replyToSender", localMsg.replyToSender);
                            inner.addProperty("replyToPreview", localMsg.replyToPreview);
                        }
                        JsonObject chk = new JsonObject();
                        chk.addProperty("transferId", transferId);
                        chk.addProperty("index", ci);
                        chk.addProperty("total", total);
                        chk.addProperty("data", gzB64.substring(start, end));
                        inner.add("mapShareChunk", chk);
                        innerPayloads.add(GSON.toJson(inner));
                    }
                }

                for (int pi = 0; pi < innerPayloads.size(); ++pi) {
                    if (pi > 0) {
                        Thread.sleep(25L);
                    }
                    long msgTs = ts + pi;
                    String payloadJson = innerPayloads.get(pi);
                    JsonObject reqBody = new JsonObject();
                    reqBody.addProperty("chatType", chat.chatType);
                    reqBody.addProperty("chatId", chat.chatId);
                    JsonArray envelopes = new JsonArray();

                    for (DirectoryUser recipient : recipients) {
                        PublicKey recPub = ChatCrypto.decodePublicKey(recipient.publicKey);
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
                    HttpResponse<String> resp = sendSigned("POST", "/messages/send", GSON.toJson(reqBody),
                            identity.usernameLower, myPrivateKey);
                    if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                        return new ActionResult(false, extractError(resp.body(), "HTTP " + resp.statusCode()));
                    }
                }

                insertMessageIntoChat(localMsg, identity.username, identity.usernameLower);
                if (mod == null || mod.saveLocalHistory.get()) {
                    synchronized (STATE_LOCK) {
                        ChatStorage.saveHistory(new LinkedHashMap<>(chats));
                    }
                }
                notifyListeners();
                return new ActionResult(true, "Shared MapArt via E2E Chat!");
            } catch (Exception e) {
                return new ActionResult(false, e.getMessage());
            }
        });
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
                    ChatStorage.saveHistory(new LinkedHashMap<>(chats));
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
                    ChatStorage.saveHistory(new LinkedHashMap<>(chats));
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
                    ChatStorage.saveHistory(new LinkedHashMap<>(chats));
                }
            }
        }
        notifyListeners();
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

    // =========================================================================
    // Queries & Accessors
    // =========================================================================

    public static List<ChatStorage.StoredChat> getAllChats() {
        synchronized (STATE_LOCK) {
            List<ChatStorage.StoredChat> list = new ArrayList<>(chats.size());
            for (ChatStorage.StoredChat c : chats.values()) {
                list.add(copyChatSnapshot(c));
            }
            list.sort((a, b) -> Long.compare(b.lastActivity, a.lastActivity));
            return list;
        }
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
            case "IDLE" -> 0xFFF0B232; // Orange/Amber
            case "DND" -> 0xFFF23F43;  // Red
            default -> pal.offlineDot; // OFFLINE / INVISIBLE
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

    // =========================================================================
    // Proper Local-Timezone Timestamp Formatting (fixes BabelChat bug)
    // =========================================================================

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

    // =========================================================================
    // Helpers
    // =========================================================================

    private static void alertIncomingMessage(ChatStorage.StoredMessage msg) {
        MinecraftClient mc = MinecraftClient.getInstance();
        PlumbillerChat mod = getModule();
        if (mc == null || mod == null) return;
        if (mod.presenceState.get() == PlumbillerChat.PresenceState.DND) return;

        mc.execute(() -> {
            if (mc.player == null) return;
            if (mod.toastNotifications.get()) {
                if (mod.privacyHidePreview.get()) {
                    ChatUtils.info("[PlumbillerChat] New encrypted message from (highlight)%s(default).", msg.sender);
                } else {
                    String rawPreview = msg.mapShareJson != null
                            ? ("[MapArt] " + (msg.content != null ? msg.content : "Shared MapArt"))
                            : msg.content;
                    String snippet = rawPreview.length() > 70 ? rawPreview.substring(0, 67) + "..." : rawPreview;
                    ChatUtils.info("[PlumbillerChat] (highlight)%s(default): %s", msg.sender, snippet);
                }
            }
            if (mod.soundNotifications.get() && mc.world != null) {
                mc.world.playSound(
                        mc.player,
                        mc.player.getBlockPos(),
                        SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP,
                        SoundCategory.PLAYERS,
                        mod.soundVolume.get().floatValue(),
                        mod.soundPitch.get().floatValue()
                );
            }
        });
    }

    private static void alertFriendRequest(String fromUser) {
        MinecraftClient mc = MinecraftClient.getInstance();
        PlumbillerChat mod = getModule();
        if (mc == null || mod == null) return;
        if (mod.presenceState.get() == PlumbillerChat.PresenceState.DND) return;

        mc.execute(() -> {
            if (mc.player == null) return;
            if (mod.friendRequestAlerts.get()) {
                ChatUtils.info("[PlumbillerChat] New friend request from (highlight)%s(default)! Open PlumbillerChat to accept.", fromUser);
            }
            if (mod.soundNotifications.get() && mc.world != null) {
                mc.world.playSound(
                        mc.player,
                        mc.player.getBlockPos(),
                        SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(),
                        SoundCategory.PLAYERS,
                        mod.soundVolume.get().floatValue(),
                        mod.soundPitch.get().floatValue()
                );
            }
        });
    }

    private static String resolveCurrentServerLabel(PlumbillerChat mod) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return null;
        if (mc.isIntegratedServerRunning()) {
            if (mod != null && mod.hideSingleplayerWorld.get()) {
                return "Singleplayer";
            }
            return mc.getServer() != null ? "Singleplayer (" + mc.getServer().getSaveProperties().getLevelName() + ")" : "Singleplayer";
        }
        ServerInfo entry = mc.getCurrentServerEntry();
        if (entry != null && entry.address != null && !entry.address.isBlank()) {
            return entry.address;
        }
        return null;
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
            if (u != null && u.usernameLower != null) {
                list.add(u);
                if (mapOut != null) {
                    mapOut.put(u.usernameLower, u);
                }
            }
        }
        return list;
    }

    private static List<GroupInfo> parseGroupArray(JsonArray arr) {
        List<GroupInfo> list = new ArrayList<>();
        if (arr == null) return list;
        for (JsonElement el : arr) {
            GroupInfo g = GSON.fromJson(el, GroupInfo.class);
            if (g != null && g.id != null) {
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
