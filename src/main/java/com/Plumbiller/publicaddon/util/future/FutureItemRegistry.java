package com.Plumbiller.publicaddon.util.future;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.util.FileManager;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Diff-only registry and localization loader for future Minecraft versions.
 *
 * <p>On startup, checks Mojang's version manifest to determine {@code latest.release}.
 * If the running client is already on or newer than {@code latest.release}, it becomes a strict no-op.
 * Otherwise, it downloads only lightweight metadata and filters to items/blocks not present
 * in the running client's built-in registries.
 */
public final class FutureItemRegistry {
    private static final String VERSION_MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    private static final String MCMETA_ITEM_REG_FMT = "https://raw.githubusercontent.com/misode/mcmeta/%s-registries/item/data.min.json";
    private static final String MCMETA_LANG_FMT = "https://raw.githubusercontent.com/misode/mcmeta/%s-assets/assets/minecraft/lang/en_us.json";
    private static final String MC_ASSETS_LANG_FMT = "https://raw.githubusercontent.com/InventivetalentDev/minecraft-assets/%s/assets/minecraft/lang/en_us.json";

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private static final AtomicBoolean INIT_STARTED = new AtomicBoolean(false);
    private static volatile boolean checkComplete = false;
    private static volatile boolean upToDate = false;
    private static volatile boolean ready = false;
    private static volatile String clientVersion = "";
    private static volatile String targetVersion = "";
    private static volatile Path targetCacheDir;

    private static final List<String> TARGET_ITEM_ORDER = new ArrayList<>();
    private static final Set<String> DIFF_ITEM_IDS = ConcurrentHashMap.newKeySet();
    private static final Map<String, String> DIFF_LANG = new ConcurrentHashMap<>();
    private static final Map<String, String> REVERSE_NAME_TO_ID = new ConcurrentHashMap<>();

    private FutureItemRegistry() {
    }

    public static void ensureInitialized() {
        if (!INIT_STARTED.compareAndSet(false, true)) {
            return;
        }
        Thread t = new Thread(FutureItemRegistry::initializeSync, "Plumbiller-FutureItems-Init");
        t.setDaemon(true);
        t.start();
    }

    public static boolean isCheckComplete() {
        return checkComplete;
    }

    public static boolean isUpToDate() {
        return upToDate;
    }

    public static boolean isReady() {
        return ready && !upToDate;
    }

    public static String getClientVersion() {
        return clientVersion;
    }

    public static String getTargetVersion() {
        return targetVersion;
    }

    public static Path getTargetCacheDir() {
        return targetCacheDir;
    }

    public static Set<String> getDiffItemIds() {
        return Collections.unmodifiableSet(DIFF_ITEM_IDS);
    }

    public static boolean isDiffFutureItem(String id) {
        if (id == null || id.isEmpty() || upToDate) {
            return false;
        }
        return DIFF_ITEM_IDS.contains(cleanItemId(id));
    }

    public static String getIdByRawProtocolId(int rawId) {
        if (rawId < 0 || rawId >= TARGET_ITEM_ORDER.size()) {
            return null;
        }
        String id = TARGET_ITEM_ORDER.get(rawId);
        return DIFF_ITEM_IDS.contains(id) ? id : null;
    }

    public static String getLocalizedName(String itemId) {
        if (itemId == null || itemId.isEmpty()) {
            return null;
        }
        return DIFF_LANG.get(cleanItemId(itemId));
    }

    public static String resolveByLocalizedName(String displayName) {
        if (displayName == null || displayName.isEmpty() || upToDate) {
            return null;
        }
        return REVERSE_NAME_TO_ID.get(displayName.trim().toLowerCase(Locale.ROOT));
    }

    public static String cleanItemId(String id) {
        if (id == null) {
            return "";
        }
        String cleaned = id.trim().toLowerCase(Locale.ROOT);
        if (cleaned.startsWith("minecraft:")) {
            cleaned = cleaned.substring("minecraft:".length());
        }
        return cleaned;
    }

    public static boolean isNativeItem(String itemId) {
        if (itemId == null || itemId.isEmpty()) {
            return false;
        }
        try {
            Identifier rl = Identifier.withDefaultNamespace(cleanItemId(itemId));
            return BuiltInRegistries.ITEM.containsKey(rl);
        } catch (Exception e) {
            return false;
        }
    }

    private static void initializeSync() {
        try {
            clientVersion = SharedConstants.getCurrentVersion().id();
            String latest = fetchLatestReleaseVersion();
            if (latest == null || latest.isBlank()) {
                Main.LOG.warn("[FutureItems] Could not fetch Mojang latest.release; staying idle.");
                return;
            }
            targetVersion = latest;
            if (compareVersions(clientVersion, targetVersion) >= 0) {
                upToDate = true;
                Main.LOG.info("[FutureItems] Client {} is already on latest Minecraft release ({}); doing nothing.",
                        clientVersion, targetVersion);
                return;
            }

            upToDate = false;
            targetCacheDir = FileManager.getSubDir("FutureItems").resolve(sanitizePathSegment(targetVersion));
            Files.createDirectories(targetCacheDir);

            List<String> targetItems = loadOrFetchItemRegistry(targetVersion, targetCacheDir);
            if (targetItems.isEmpty()) {
                Main.LOG.warn("[FutureItems] Failed to obtain item registry for {}", targetVersion);
                return;
            }

            TARGET_ITEM_ORDER.clear();
            TARGET_ITEM_ORDER.addAll(targetItems);
            DIFF_ITEM_IDS.clear();
            for (String item : targetItems) {
                if (!isNativeItem(item)) {
                    DIFF_ITEM_IDS.add(item);
                }
            }

            if (DIFF_ITEM_IDS.isEmpty()) {
                Main.LOG.info("[FutureItems] Zero missing items between client {} and {}; nothing to download.",
                        clientVersion, targetVersion);
                upToDate = true;
                return;
            }

            loadOrFetchDiffLang(targetVersion, targetCacheDir);
            ready = true;
            Main.LOG.info("[FutureItems] Ready: client {} -> latest {} ({} new diff items cached/indexed).",
                    clientVersion, targetVersion, DIFF_ITEM_IDS.size());

            FutureItems.startDiffPreload();
        } catch (Exception e) {
            Main.LOG.error("[FutureItems] Initialization failed", e);
        } finally {
            checkComplete = true;
        }
    }

    private static String fetchLatestReleaseVersion() {
        String json = httpGetText(VERSION_MANIFEST_URL);
        if (json == null) {
            return null;
        }
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (root.has("latest") && root.get("latest").isJsonObject()) {
                JsonObject latest = root.getAsJsonObject("latest");
                if (latest.has("release")) {
                    return latest.get("release").getAsString().trim();
                }
            }
        } catch (Exception e) {
            Main.LOG.warn("[FutureItems] Failed parsing Mojang version manifest", e);
        }
        return null;
    }

    private static List<String> loadOrFetchItemRegistry(String version, Path cacheDir) {
        Path regCache = cacheDir.resolve("registries_item.json");
        String raw = readIfPresent(regCache);
        if (raw == null) {
            raw = httpGetText(String.format(Locale.ROOT, MCMETA_ITEM_REG_FMT, version));
            if (raw != null && !raw.isBlank()) {
                writeStringQuiet(regCache, raw);
            }
        }
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            JsonArray arr = JsonParser.parseString(raw).getAsJsonArray();
            List<String> out = new ArrayList<>(arr.size());
            for (JsonElement el : arr) {
                if (el.isJsonPrimitive()) {
                    out.add(cleanItemId(el.getAsString()));
                }
            }
            return out;
        } catch (Exception e) {
            Main.LOG.warn("[FutureItems] Failed parsing registries_item.json for {}", version, e);
            return List.of();
        }
    }

    private static void loadOrFetchDiffLang(String version, Path cacheDir) {
        Path langCache = cacheDir.resolve("diff_lang_" + sanitizePathSegment(clientVersion) + ".json");
        String cached = readIfPresent(langCache);
        if (cached != null) {
            try {
                JsonObject obj = JsonParser.parseString(cached).getAsJsonObject();
                populateLangMaps(obj);
                if (!DIFF_LANG.isEmpty()) {
                    return;
                }
            } catch (Exception ignored) {
            }
        }

        String rawLang = httpGetText(String.format(Locale.ROOT, MCMETA_LANG_FMT, version));
        if (rawLang == null) {
            rawLang = httpGetText(String.format(Locale.ROOT, MC_ASSETS_LANG_FMT, version));
        }
        if (rawLang == null || rawLang.isBlank()) {
            return;
        }

        try {
            JsonObject full = JsonParser.parseString(rawLang).getAsJsonObject();
            JsonObject filtered = new JsonObject();
            for (String diffId : DIFF_ITEM_IDS) {
                String itemKey = "item.minecraft." + diffId;
                String blockKey = "block.minecraft." + diffId;
                String val = null;
                if (full.has(itemKey) && full.get(itemKey).isJsonPrimitive()) {
                    val = full.get(itemKey).getAsString();
                } else if (full.has(blockKey) && full.get(blockKey).isJsonPrimitive()) {
                    val = full.get(blockKey).getAsString();
                }
                if (val != null && !val.isBlank()) {
                    filtered.addProperty(diffId, val);
                }
            }
            populateLangMaps(filtered);
            writeStringQuiet(langCache, filtered.toString());
        } catch (Exception e) {
            Main.LOG.warn("[FutureItems] Failed parsing diff lang for {}", version, e);
        }
    }

    private static void populateLangMaps(JsonObject filtered) {
        DIFF_LANG.clear();
        REVERSE_NAME_TO_ID.clear();
        for (Map.Entry<String, JsonElement> entry : filtered.entrySet()) {
            if (!entry.getValue().isJsonPrimitive()) {
                continue;
            }
            String id = cleanItemId(entry.getKey());
            String name = entry.getValue().getAsString();
            if (DIFF_ITEM_IDS.contains(id) && !name.isBlank()) {
                DIFF_LANG.put(id, name);
                REVERSE_NAME_TO_ID.putIfAbsent(name.trim().toLowerCase(Locale.ROOT), id);
            }
        }
    }

    static String httpGetText(String url) {
        byte[] bytes = httpGetBytes(url);
        return bytes != null ? new String(bytes, StandardCharsets.UTF_8) : null;
    }

    static byte[] httpGetBytes(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", "PlumbillerPublic-FutureItems")
                    .GET()
                    .build();
            HttpResponse<byte[]> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofByteArray());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                return resp.body();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    static int compareVersions(String a, String b) {
        int[] va = parseVersionTuple(a);
        int[] vb = parseVersionTuple(b);
        int maxLen = Math.max(va.length, vb.length);
        for (int i = 0; i < maxLen; i++) {
            int pa = i < va.length ? va[i] : 0;
            int pb = i < vb.length ? vb[i] : 0;
            if (pa != pb) {
                return Integer.compare(pa, pb);
            }
        }
        // If numeric parts match, pre-release/snapshot string sorts lower than release
        boolean aPre = a != null && (a.contains("-") || a.contains("w") || a.contains("pre") || a.contains("rc"));
        boolean bPre = b != null && (b.contains("-") || b.contains("w") || b.contains("pre") || b.contains("rc"));
        if (aPre != bPre) {
            return aPre ? -1 : 1;
        }
        return 0;
    }

    private static int[] parseVersionTuple(String v) {
        if (v == null || v.isBlank()) {
            return new int[] { 0 };
        }
        String core = v.trim();
        int dash = core.indexOf('-');
        if (dash >= 0) {
            core = core.substring(0, dash);
        }
        String[] parts = core.split("\\.");
        int[] nums = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String digits = parts[i].replaceAll("[^0-9]", "");
            nums[i] = digits.isEmpty() ? 0 : Integer.parseInt(digits);
        }
        return nums;
    }

    private static String readIfPresent(Path path) {
        try {
            if (Files.isRegularFile(path)) {
                return Files.readString(path, StandardCharsets.UTF_8);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static void writeStringQuiet(Path path, String content) {
        try {
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            Files.writeString(path, content, StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }

    private static String sanitizePathSegment(String s) {
        return s == null ? "unknown" : s.replaceAll("[\\\\/:*?\"<>|]", "_");
    }
}
