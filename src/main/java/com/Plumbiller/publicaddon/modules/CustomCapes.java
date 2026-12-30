package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.core.event.EventHandler;
import com.Plumbiller.publicaddon.core.event.GameLeftEvent;
import com.Plumbiller.publicaddon.core.event.TickEvent;
import com.Plumbiller.publicaddon.core.settings.Setting;
import com.Plumbiller.publicaddon.core.settings.BoolSetting;
import com.Plumbiller.publicaddon.core.settings.DoubleSetting;
import com.Plumbiller.publicaddon.chat.PlumbillerChatManager;
import com.Plumbiller.publicaddon.core.systems.Module;
import com.Plumbiller.publicaddon.ui.CapeEditor;
import com.Plumbiller.publicaddon.ui.CapeMotion;
import com.Plumbiller.publicaddon.util.FileManager;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.item.Items;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class CustomCapes extends Module {
    public static final int[] COLORS = {
        0, 0xff151521, 0xff484864, 0xff888ca3, 0xffc6c9d9, 0xffffffff,
        0xff811c36, 0xffe33642, 0xffff7777, 0xffff9135, 0xffffcd42, 0xfffff295,
        0xff125440, 0xff1a995b, 0xff53da75, 0xffbafa65, 0xff0c919a, 0xff46ede1,
        0xff182859, 0xff2355ae, 0xff3987ff, 0xff79ceff, 0xff552688, 0xff9652eb,
        0xffcab0ff, 0xffd13596, 0xffff7bc3, 0xffffcbcb, 0xff62372e, 0xffb7734c
    };
    public static final int SIZE = 560;
    private static final int[] EDGE = {6,7,8,8,8,9,9,9,9,10,10,10,10,10,10,10,10,10,10,10};

    public static boolean editable(int start, int x, int y) {
        if (x < 0 || x >= 10 || y < 0 || y >= (start == 0 ? 16 : 20)) return false;
        if (start == 0) return true;
        int u = start == 160 ? 9 - x : x;
        int inset = y < 14 ? 0 : y < 17 ? 1 : y < 19 ? 2 : 3;
        return u >= inset && u < EDGE[y];
    }

    public static void mirrorWing(byte[] data, int target) {
        if (target != 160 && target != 360) throw new IllegalArgumentException("Expected a wing");
        int source = target == 160 ? 360 : 160;
        for (int row = 0; row < 200; row += 10) {
            for (int x = 0; x < 10; x++) data[target + row + x] = data[source + row + 9 - x];
        }
    }

    private final Path local = FileManager.getAddonFolder().resolve("cape.pixels");
    private Path file = local;
    private String identity = "";

    public static UUID presenceId(UUID player, int entityId) {
        var bytes = ByteBuffer.allocate(20).putLong(player.getMostSignificantBits())
                .putLong(player.getLeastSignificantBits()).putInt(entityId);
        return UUID.nameUUIDFromBytes(bytes.array());
    }

    private static String hash(String value) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private void account() {
        var user = PlumbillerChatManager.getIdentity();
        String key = user == null ? "" : user.publicKey;
        if (identity.equals(key)) return;
        onDeactivate();
        identity = key;
        file = key.isEmpty() ? local : local.resolveSibling("cape-" + hash(key) + ".pixels");
        if (!key.isEmpty() && Files.exists(local) && !Files.exists(file)) {
            Path marker = local.resolveSibling("cape-migration-owner");
            try {
                if (!Files.exists(marker)) Files.writeString(marker, hash(key), java.nio.file.StandardOpenOption.CREATE_NEW);
                if (Files.readString(marker).equals(hash(key))) Files.copy(local, file);
            } catch (IOException e) { Main.LOG.warn("Could not migrate local cape", e); }
        }
        art = new CapeArt();
        revision = java.util.concurrent.ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
        load();
    }
    private record Peer(int revision, CapeArt art) {}
    private final Map<UUID, Peer> peers = new HashMap<>();
    private final Map<UUID, Surface> surfaces = new HashMap<>();
    private final Map<Identifier, CapeMotion> motions = new HashMap<>();

    public CapeMotion motion(Identifier texture) {
        return physics.get() ? motions.get(texture) : null;
    }
    private CapeArt art = new CapeArt();
    private int revision = java.util.concurrent.ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE), acknowledged;

    public CustomCapes() {
        super(Main.CATEGORY, "custom-capes", "Custom capes and elytras for free without a paywall. By _SYSTUMMM");
        load();
        java.util.concurrent.CompletableFuture.runAsync(() -> updateCache(false, false));
    }

    private void load() {
        if (Files.exists(file)) {
            try (var input = Files.newInputStream(file)) {
                ByteBuffer data = ByteBuffer.wrap(input.readNBytes(CapeArt.MAX + 1));
                CapeArt loaded = CapeArt.read(data);
                if (data.hasRemaining()) throw new IOException("Trailing data");
                art = loaded;
            } catch (IOException e) {
                Main.LOG.warn("Unable to load cape", e);
            }
        }
    }

    public void edit() {
        account();
        MultiVersionCompat.setScreen(new CapeEditor(MultiVersionCompat.getScreen(), this, art.copy()));
    }

    public void save(CapeArt design) throws IOException {
        byte[] data = design.encode();
        if (Files.exists(file) && Arrays.equals(data, art.encode())) return;
        Path temp = Files.createTempFile(file.getParent(), "cape-", ".tmp");
        try {
            Files.write(temp, data);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
        art = design.copy();
        revision = java.util.concurrent.ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
        if (mc.player != null) remove(mc.player.getUUID());
        nextSync = 0;
    }

    public static boolean valid(byte[] data) {
        if (data.length != SIZE) return false;
        for (byte color : data) if (color < 0 || color >= COLORS.length) return false;
        return true;
    }

    private static final class Surface {
        DynamicTexture texture;
        ClientAsset.Texture asset;
        byte[] last;
        int[] palette;
        boolean wings, visible;
    }

    private static boolean paint(NativeImage image, byte[] frame, int part, CapeArt.Track track) {
        int d = part == 0 ? 1 : 2, u = part == 360 ? 24 : 0;
        boolean drawn = false;
        for (int face = 0; face < 6; face++) {
            int w = CapeArt.width(part, face), base = CapeArt.offset(part, face);
            int side = part == 160 && (face == 2 || face == 3) ? 5 - face : face;
            int left = u + switch (side) {
                case 0 -> 2 * d + 10;
                case 1, 4 -> d;
                case 2 -> 0;
                default -> d + 10;
            };
            for (int y = 0; y < CapeArt.height(part, face); y++) for (int x = 0; x < w; x++) {
                int color = track.color(frame[base + y * w + x]);
                boolean reverse = face >= 4 ? part == 160 : part != 160;
                image.setPixel(left + (reverse ? w - 1 - x : x), (face < 4 ? d : 0) + y, color);
                drawn |= color != 0;
            }
        }
        return drawn;
    }

    public void apply(UUID id, AvatarRenderState state) {
        if (mc.player == null) return;
        if (vanilla.get() && id.equals(mc.player.getUUID())) return;
        Peer peer = peers.get(id);
        CapeArt design = id.equals(mc.player.getUUID()) ? art : peer == null ? null : peer.art;
        if (design == null) return;
        int part = state.chestEquipment.is(Items.ELYTRA) ? 160 : 0;
        dress(id, design.track(part), peer != null && !animated.get() ? 0 : design.index(part, System.nanoTime()), state, false);
    }

    public void preview(UUID id, CapeArt.Track track, int frame, AvatarRenderState state) {
        state.showCape = false;
        state.skin = new PlayerSkin(state.skin.body(), null, null, state.skin.model(), state.skin.secure());
        dress(id, track, frame, state, true);
    }

    private void dress(UUID id, CapeArt.Track track, int index, AvatarRenderState state, boolean preview) {
        boolean wings = state.chestEquipment.is(Items.ELYTRA);
        byte[] data = track.frames.get(index);
        Surface surface = surfaces.get(id);
        if (surface == null || surface.wings != wings) {
            remove(id);
            surface = new Surface();
            surface.wings = wings;
            Identifier key = Identifier.fromNamespaceAndPath("publicaddon", (wings ? "wings/" : "capes/") + id);
            surface.asset = new ClientAsset.ResourceTexture(key, key);
            surface.texture = new DynamicTexture(key::toString, new NativeImage(64, 32, true));
            mc.getTextureManager().register(key, surface.texture);
            surfaces.put(id, surface);
            if (!wings) motions.put(key, new CapeMotion(preview));
        }
        if (surface.palette != track.palette || !Arrays.equals(surface.last, data)) {
            surface.palette = track.palette;
            var image = surface.texture.getPixels();
            surface.visible = wings ? paint(image, data, 160, track) | paint(image, data, 360, track) : paint(image, data, 0, track);
            surface.texture.upload();
            surface.last = data.clone();
        }
        if (!surface.visible && track.frames.size() == 1) return;
        PlayerSkin base = state.skin;
        state.skin = new PlayerSkin(base.body(), wings ? base.cape() : surface.asset,
                wings ? surface.asset : base.elytra(), base.model(), base.secure());
        if (!wings) state.showCape = true;
    }

    public void remove(UUID id) {
        Surface old = surfaces.remove(id);
        if (old != null) {
            motions.remove(old.asset.texturePath());
            mc.getTextureManager().release(old.asset.texturePath());
        }
    }

    @Override
    public void onDeactivate() {
        for (UUID id : java.util.List.copyOf(surfaces.keySet())) remove(id);
        nextSync = 0;
        peers.clear();
        acknowledged = 0;
        generation++;
        if (session != null) session.close();
        session = null;
        syncing = false;
        previous = java.util.Map.of();
        retry = 5;
        status = "Local only";
    }

    @EventHandler
    private void leave(GameLeftEvent event) {
        onDeactivate();
    }

    private final Setting<Boolean> share = settings.getDefaultGroup().add(new BoolSetting.Builder()
            .name("share-my-cape").description("Publish equipped artwork through Chat while online.")
            .defaultValue(true).onChanged(v -> onDeactivate()).build());
    private final Setting<Boolean> show = settings.getDefaultGroup().add(new BoolSetting.Builder()
            .name("show-shared-capes").description("Look up nearby player IDs through Chat.")
            .defaultValue(true).onChanged(v -> onDeactivate()).build());
    private final Setting<Boolean> animated = settings.getDefaultGroup().add(new BoolSetting.Builder()
            .name("animate-shared-capes").description("Play other players' cape animations.").defaultValue(false).build());
    private final Setting<Boolean> vanilla = settings.getDefaultGroup().add(new BoolSetting.Builder()
            .name("use-vanilla-cape").description("Use your Minecraft cape and elytra locally while still sharing your design.")
            .defaultValue(false).build());

    private final Setting<Boolean> physics = settings.getDefaultGroup().add(new BoolSetting.Builder()
            .name("cape-physics").description("Simulate cloth draping, wind and leg contact for custom capes.")
            .defaultValue(false).build());

    public final Setting<Double> capeWeight = settings.getDefaultGroup().add(new DoubleSetting.Builder()
            .name("cape-weight").description("Heavier fabric settles faster and catches less air.")
            .min(.5).max(2).sliderRange(.5, 2).defaultValue(1.0).visible(physics::get).build());
    public final Setting<Boolean> wind = settings.getDefaultGroup().add(new BoolSetting.Builder()
            .name("wind").description("Add gusts and ripples even when standing still.")
            .defaultValue(true).visible(physics::get).build());


    private long nextSync;
    private int generation, retry = 5;
    private boolean syncing;
    private String status = "Local only";
    private Session session;
    private java.util.Map<UUID, UUID> previous = java.util.Map.of();
    private boolean previousShow;

    private static Path cacheDirectory() { return FileManager.getAddonFolder().resolve("cape-downloads"); }
    private static long nextCleanup;

    private static synchronized void updateCache(boolean force, boolean clear) {
        long now = System.currentTimeMillis();
        if (!force && now < nextCleanup) return;
        nextCleanup = now + 3600000;
        long total = 0;
        int count = 0;
        try {
            if (Files.isDirectory(cacheDirectory())) try (var files = Files.list(cacheDirectory())) {
                for (var f : files.map(Path::toFile).filter(f -> f.getName().matches("[a-f0-9]{64}"))
                        .sorted(java.util.Comparator.comparingLong(java.io.File::lastModified).reversed()).toList()) {
                    long size = f.length();
                    if (clear || now - f.lastModified() >= 604800000L || count >= 2048 || total + size > 50L * 1024 * 1024) {
                        Files.deleteIfExists(f.toPath());
                    } else {
                        count++;
                        total += size;
                    }
                }
            }
            cacheCount = Integer.toString(count);
            cacheUsage = String.format(java.util.Locale.ROOT, "%.2f / 50 MiB", total / 1048576.0);
        } catch (IOException | java.io.UncheckedIOException e) {
            cacheCount = cacheUsage = clear ? "Clear failed" : "Unavailable";
            Main.LOG.debug("Cape cache cleanup failed", e);
        }
    }

    private static Peer cached(Path path) {
        if (!Files.isRegularFile(path)) return null;
        try (var in = Files.newInputStream(path)) {
            ByteBuffer data = ByteBuffer.wrap(in.readNBytes(CapeArt.MAX + 5));
            int revision = data.getInt();
            CapeArt art = CapeArt.read(data);
            if (revision == 0 || data.hasRemaining()) throw new IOException("Invalid cache");
            return new Peer(revision, art);
        } catch (IOException | RuntimeException e) {
            try { Files.deleteIfExists(path); } catch (IOException ignored) {}
            return null;
        }
    }

    private static final class Session {
        final UUID self;
        static final String WORLD = hash("plumbiller-presence-v2");
        final String key;
        volatile boolean closed;
        volatile String relay;
        long lastSync;

        Session(UUID self, String key) {
            this.self = self;
            this.key = key;
        }

        synchronized java.util.List<Peer> sync(byte[] body, int count) {
            if (closed) return java.util.List.of();
            updateCache(false, false);
            var packet = ByteBuffer.wrap(body);
            Path[] paths = new Path[count];
            Peer[] disk = new Peer[count];
            for (int i = 0; i < count; i++) {
                int offset = body.length - (count - i) * 20;
                UUID id = new UUID(packet.getLong(offset), packet.getLong(offset + 8));
                paths[i] = cacheDirectory().resolve(hash(WORLD + id));
                if (packet.getInt(offset + 16) == 0) {
                    disk[i] = cached(paths[i]);
                    if (disk[i] != null) packet.putInt(offset + 16, disk[i].revision);
                }
            }
            var peers = exchange(body, count);
            boolean wrote = false;
            for (int i = 0; i < count && !closed; i++) {
                Peer peer = peers.get(i);
                try {
                    if (peer.revision == 0) wrote |= Files.deleteIfExists(paths[i]);
                    else if (peer.art != null) {
                        Files.createDirectories(cacheDirectory());
                        byte[] data = peer.art.encode();
                        Files.write(paths[i], ByteBuffer.allocate(4 + data.length).putInt(peer.revision).put(data).array());
                        wrote = true;
                    } else if (disk[i] != null && disk[i].revision == peer.revision) {
                        peers.set(i, disk[i]);
                        Files.setLastModifiedTime(paths[i], java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()));
                    }
                } catch (IOException e) { Main.LOG.debug("Cape cache update failed", e); }
            }
            if (wrote) updateCache(true, false);
            return peers;
        }

        private final class Socket implements java.net.http.WebSocket.Listener {
            volatile java.net.http.WebSocket connection;
            volatile java.util.concurrent.CompletableFuture<byte[]> pending;
            volatile boolean dead;
            volatile long pong = System.nanoTime();
            volatile long ping = pong, latency = -1;
            final java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();

            void stop() {
                dead = true;
                if (connection != null) connection.abort();
                var future = pending;
                if (future != null) future.completeExceptionally(new IOException("Disconnected"));
            }

            @Override public void onError(java.net.http.WebSocket ws, Throwable error) { stop(); }

            @Override public java.util.concurrent.CompletionStage<?> onClose(java.net.http.WebSocket ws, int code, String reason) {
                stop();
                return null;
            }

            @Override public java.util.concurrent.CompletionStage<?> onPong(java.net.http.WebSocket ws, ByteBuffer data) {
                pong = System.nanoTime();
                latency = Math.max(0, (pong - ping) / 1_000_000L);
                ws.request(1);
                return null;
            }

            @Override public java.util.concurrent.CompletionStage<?> onText(java.net.http.WebSocket ws, CharSequence text, boolean last) {
                if (last && "changed".contentEquals(text)) dirty.set(true);
                else stop();
                ws.request(1);
                return null;
            }

            @Override public java.util.concurrent.CompletionStage<?> onBinary(java.net.http.WebSocket ws, ByteBuffer data, boolean last) {
                var future = pending;
                if (future == null || bytes.size() + data.remaining() > 64 * (CapeArt.MAX + 8)) {
                    stop();
                    return null;
                }
                byte[] part = new byte[data.remaining()];
                data.get(part);
                bytes.writeBytes(part);
                if (last) {
                    byte[] result = bytes.toByteArray();
                    bytes.reset();
                    future.complete(result);
                }
                ws.request(1);
                return null;
            }
        }

        private static final java.net.http.HttpClient HTTP = java.net.http.HttpClient.newBuilder()
                .connectTimeout(java.time.Duration.ofSeconds(8)).build();
        volatile Socket socket;
        final java.util.concurrent.atomic.AtomicBoolean dirty = new java.util.concurrent.atomic.AtomicBoolean();

        boolean connected(long now) {
            Socket s = socket;
            if (s == null || s.dead || s.connection == null) return false;
            if (now - s.pong > 150_000_000_000L) { s.stop(); return false; }
            if (now - s.ping > 60_000_000_000L) {
                s.ping = now;
                s.connection.sendPing(ByteBuffer.allocate(0)).exceptionally(error -> { s.stop(); return null; });
            }
            return true;
        }

        java.util.List<Peer> exchange(byte[] body, int count) {
            Socket s = socket;
            try {
                if (s == null || s.dead) {
                    PlumbillerChatManager.CapeTicket ticket;
                    try { ticket = PlumbillerChatManager.capeTicket(key); }
                    catch (Exception e) { throw new IllegalStateException("Chat unavailable", e); }
                    relay = ticket.relay();
                    socket = s = new Socket();
                    s.connection = HTTP.newWebSocketBuilder().connectTimeout(java.time.Duration.ofSeconds(8))
                            .header("Authorization", "Bearer " + ticket.token()).header("X-World", WORLD)
                            .buildAsync(java.net.URI.create("wss" + ticket.relay().substring(5) + "/live"), s)
                            .orTimeout(12, java.util.concurrent.TimeUnit.SECONDS).join();
                }
                if (closed || s.dead) throw new IOException("Closed");
                ByteBuffer packet = ByteBuffer.wrap(body);
                int length = packet.getInt(36);
                if (length > 0) {
                    byte[] packed = com.Plumbiller.publicaddon.ui.CapeLibrary.pack(java.util.Arrays.copyOfRange(body, 40, 40 + length));
                    packet = ByteBuffer.allocate(40 + packed.length + count * 20).put(body, 0, 36)
                            .putInt(packed.length).put(packed).put(body, 40 + length, count * 20).flip();
                }
                s.pending = new java.util.concurrent.CompletableFuture<>();
                long sent = System.nanoTime();
                s.connection.sendBinary(packet, true).orTimeout(8, java.util.concurrent.TimeUnit.SECONDS).join();
                ByteBuffer reply = ByteBuffer.wrap(s.pending.orTimeout(10, java.util.concurrent.TimeUnit.SECONDS).join());
                s.latency = (System.nanoTime() - sent) / 1_000_000L;
                s.pending = null;
                if (reply.remaining() == 2) throw new IllegalStateException(Integer.toString(reply.getShort()));
                var result = new java.util.ArrayList<Peer>();
                for (int i = 0; i < count; i++) {
                    int version = reply.getInt(), size = reply.getInt();
                    if (size < 0 || size > CapeArt.MAX || size > reply.remaining()) throw new IOException("Invalid cape length");
                    byte[] bytes = new byte[size];
                    reply.get(bytes);
                    var design = size == 0 ? null : com.Plumbiller.publicaddon.ui.CapeLibrary.unpack(bytes);
                    result.add(new Peer(size > 0 && design == null ? 0 : version, design));
                }
                if (reply.hasRemaining()) throw new IOException("Invalid reply");
                return result;
            } catch (Exception e) {
                if (s != null) s.stop();
                if (e instanceof IllegalStateException state) throw state;
                throw new IllegalStateException("Disconnected", e);
            }
        }

        void close() {
            closed = true;
            Socket s = socket;
            if (s != null) s.stop();
        }
    }

    public static final java.util.List<String> RELAY_FIELDS = java.util.List.of(
            "Relay Status", "Relay URL", "Chat Username", "Authentication", "Ping",
            "Cape Sharing", "Nearby Shared Capes", "Cached Capes", "Cache Usage", "Last Sync");
    private static volatile String cacheCount = "Checking...", cacheUsage = "Checking...";
    private static volatile boolean clearing;
    private long nextInfo;
    private java.util.List<String> info;

    public java.util.List<String> relayInfo() {
        long now = System.nanoTime();
        if (info != null && now < nextInfo) return info;
        nextInfo = now + 500_000_000L;
        var id = PlumbillerChatManager.getIdentity();
        var socket = session == null ? null : session.socket;
        boolean online = socket != null && !socket.dead && socket.connection != null;
        String state = status();
        if (!online && state.equals("Connected")) state = "Disconnected";
        long seconds = session == null || session.lastSync == 0 ? -1 : (now - session.lastSync) / 1_000_000_000L;
        String last = seconds < 0 ? "Never" : seconds < 60 ? seconds + "s ago" : seconds / 60 + "m ago";
        info = java.util.List.of(state, session == null || session.relay == null ? "Awaiting Chat ticket" : session.relay,
                id == null || id.username == null ? "Signed out" : id.username,
                online ? "Authenticated" : id == null ? "Login required" : "Not connected",
                online && socket.latency >= 0 ? socket.latency + " ms" : "Unavailable",
                !share.get() ? "Disabled" : online && acknowledged != 0 ? "Sharing" : "Enabled (idle)",
                Integer.toString(peers.size()), clearing ? "Clearing..." : cacheCount, cacheUsage, last);
        return info;
    }

    public void reconnect() {
        if (!isActive()) return;
        onDeactivate();
        nextInfo = 0;
    }

    public void clearCache() {
        if (clearing) return;
        clearing = true;
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try { updateCache(true, true); }
            finally { clearing = false; }
        });
    }

    public String status() { return isActive() ? status : "Module off"; }

    @EventHandler
    private void tick(TickEvent.Post event) {
        account();
        var server = mc.getCurrentServer();
        if (mc.level == null || mc.player == null || server == null || (!share.get() && !show.get())) {
            if (session != null) onDeactivate();
            return;
        }
        if (identity.isEmpty()) { status = "Chat login required"; return; }
        UUID self = presenceId(mc.player.getUUID(), mc.player.getId());

        if (session != null && !session.self.equals(self)) onDeactivate();
        if (syncing || System.nanoTime() < nextSync) return;
        if (session == null) session = new Session(self, identity);
        Session current = session;
        boolean viewing = show.get();
        long now = System.nanoTime();
        nextSync = now + 5_000_000_000L;
        var visible = new java.util.TreeMap<UUID, UUID>();
        if (viewing) mc.level.players().stream().filter(p -> p != mc.player)
                .sorted(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(mc.player)))
                .limit(64).forEach(p -> visible.put(p.getUUID(), presenceId(p.getUUID(), p.getId())));
        var nearby = java.util.List.copyOf(visible.keySet());
        int version = share.get() && Files.exists(file) ? revision : 0;
        for (UUID id : java.util.List.copyOf(peers.keySet())) {
            if (!visible.containsKey(id) || !visible.get(id).equals(previous.get(id))) {
                peers.remove(id);
                remove(id);
            }
        }
        if (version == 0 && nearby.isEmpty()) {
            if (session.socket != null) onDeactivate();
            status = show.get() ? "Waiting for players" : "Apply a cape";
            return;
        }
        if (!current.connected(now)) acknowledged = 0;
        else if (!current.dirty.getAndSet(false) && previousShow == viewing && previous.equals(visible) && acknowledged == version) return;
        previous = visible;
        previousShow = viewing;
        byte[] payload = version == 0 || acknowledged == version ? new byte[0] : art.encode();
        var request = ByteBuffer.allocate(40 + payload.length + 20 * nearby.size());
        request.putLong(self.getMostSignificantBits()).putLong(self.getLeastSignificantBits());
        // Use the reserved 16 bytes for protocol version and reciprocal visibility.
        request.putInt(0x50505632).putInt(viewing ? 1 : 0).putLong(0);
        request.putInt(version).putInt(payload.length).put(payload);
        for (UUID id : nearby) {
            Peer peer = peers.get(id);
            UUID target = visible.get(id);
            request.putLong(target.getMostSignificantBits()).putLong(target.getLeastSignificantBits());
            request.putInt(peer == null ? 0 : peer.revision);
        }

        int session = generation;
        status = "Syncing";
        syncing = true;
        java.util.concurrent.CompletableFuture.supplyAsync(() -> current.sync(request.array(), nearby.size()))
                .whenComplete((result, failure) -> mc.execute(() -> {
                    if (session != generation || !isActive()) return;
                    syncing = false;
                    if (failure == null) {
                        status = "Connected";
                        current.lastSync = System.nanoTime();
                        acknowledged = version;
                        retry = 5;
                    } else {
                        status = "Relay unavailable";
                        acknowledged = 0;
                        String reason = failure.getCause() == null ? "" : failure.getCause().getMessage();
                        if ("409".equals(reason)) status = "Player ID in use";
                        if ("Chat unavailable".equals(reason)) status = "Chat ticket unavailable";
                        if ("429".equals(reason) || "Chat unavailable".equals(reason)) retry = 60;
                        nextSync = System.nanoTime() + retry * 1_000_000_000L + java.util.concurrent.ThreadLocalRandom.current().nextLong(5_000_000_000L);
                        retry = Math.min(60, retry * 2);
                    }
                    for (UUID id : java.util.List.copyOf(peers.keySet())) {
                        if (failure != null || !nearby.contains(id)) {
                            peers.remove(id);
                            remove(id);
                        }
                    }
                    if (failure != null) return;
                    for (int i = 0; i < nearby.size(); i++) {
                        UUID id = nearby.get(i);
                        Peer peer = result.get(i);
                        if (peer.revision == 0) {
                            peers.remove(id);
                            remove(id);
                        } else if (peer.art != null) peers.put(id, peer);
                    }
                }));
    }
}
