package com.Plumbiller.publicaddon.util;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.ui.UpdateScreen;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Optional auto-updater for PlumbillerPublic backed by GitHub Releases.
 * Checks https://github.com/Plumbiller/PlumbillerPublic/releases/latest,
 * selects only the JAR matching the client's Minecraft version
 * (PlumbillerPublic-(minecraft version)-(addon version).jar),
 * downloads updates into the mods directory, and deactivates previous JARs by
 * renaming them with a ".old" suffix.
 */
public final class UpdateManager {
    public static final String MOD_ID = "plumbiller-public-addon";
    public static final String JAR_PREFIX = "PlumbillerPublic-";
    public static final String RELEASES_LATEST_URL = "https://github.com/Plumbiller/PlumbillerPublic/releases/latest";
    private static final String GITHUB_API_LATEST_URL = "https://api.github.com/repos/Plumbiller/PlumbillerPublic/releases/latest";
    private static final String GITHUB_EXPANDED_ASSETS_PREFIX = "https://github.com/Plumbiller/PlumbillerPublic/releases/expanded_assets/";
    private static final String DOWNLOAD_URL_PREFIX = "https://github.com/Plumbiller/PlumbillerPublic/releases/download/";
    private static final long MAX_DOWNLOAD_BYTES = 64L * 1024 * 1024;
    private static final String USER_AGENT = "PlumbillerPublic-Updater";

    private static final Pattern MC_PREFIXED_VERSION_PATTERN = Pattern.compile("^(\\d+\\.\\d+(?:\\.\\d+)?)-(.+)$");
    private static final Pattern ADDON_VERSION_PATTERN = Pattern.compile("^[vV]?\\d+(?:\\.\\d+)*(?:[A-Za-z][A-Za-z0-9._-]*|[-+][A-Za-z0-9._-]+)?$");
    private static final Pattern RELEASE_TAG_URL_PATTERN = Pattern.compile("/releases/tag/([^/?#]+)");
    private static final Pattern EXPANDED_ASSET_HREF_PATTERN = Pattern.compile(
            "href=\"(/Plumbiller/PlumbillerPublic/releases/download/[^\"]+/([^\"/]+\\.jar))\"",
            Pattern.CASE_INSENSITIVE
    );

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public static final class UpdateInfo {
        public final boolean hasUpdate;
        public final String currentVersion;
        public final String latestVersion;
        public final String mcVersion;
        public final String filename;
        public final String downloadUrl;
        public final String releaseUrl;
        /** SHA-256 of the file as GitHub lists it, or null when the check had to do without the API. */
        public final String sha256;

        public UpdateInfo(boolean hasUpdate, String currentVersion, String latestVersion, String mcVersion,
                          String filename, String downloadUrl, String releaseUrl, String sha256) {
            this.hasUpdate = hasUpdate;
            this.currentVersion = currentVersion;
            this.latestVersion = latestVersion;
            this.mcVersion = mcVersion;
            this.filename = filename;
            this.downloadUrl = downloadUrl;
            this.releaseUrl = releaseUrl;
            this.sha256 = sha256;
        }
    }

    private record ReleaseAsset(String name, String downloadUrl, String sha256) {
    }

    private record MatchedRelease(String addonVersion, String mcVersion, ReleaseAsset asset) {
    }

    private static volatile UpdateInfo updateInfo = null;
    private static volatile boolean checking = false;
    private static volatile boolean downloading = false;
    private static volatile boolean updateComplete = false;
    private static volatile boolean downloadFailed = false;
    private static volatile float downloadProgress = 0.0f;
    private static volatile String statusText = "";
    private static volatile boolean promptShownThisSession = false;
    private static volatile boolean dismissedThisSession = false;

    private static final Set<Path> deferredDeactivations = new LinkedHashSet<>();
    private static final AtomicBoolean shutdownHookRegistered = new AtomicBoolean(false);

    private UpdateManager() {
    }

    public static String getMinecraftVersion() {
        try {
            Optional<ModContainer> mcContainer = FabricLoader.getInstance().getModContainer("minecraft");
            if (mcContainer.isPresent()) {
                String ver = mcContainer.get().getMetadata().getVersion().getFriendlyString();
                if (ver != null && !ver.isBlank()) {
                    return ver.trim();
                }
            }
        } catch (Exception ignored) {
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getLaunchedVersion() != null && !mc.getLaunchedVersion().isBlank()) {
                return mc.getLaunchedVersion().trim();
            }
        } catch (Exception ignored) {
        }
        return "unknown";
    }

    public static String getRawModVersion() {
        try {
            Optional<ModContainer> container = FabricLoader.getInstance().getModContainer(MOD_ID);
            if (container.isPresent()) {
                String ver = container.get().getMetadata().getVersion().getFriendlyString();
                if (ver != null && !ver.isBlank() && !ver.startsWith("${")) {
                    return ver.trim();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /**
     * Returns the Minecraft version baked into this mod's version metadata
     * (e.g. "1.21.11" from "1.21.11-1.2.1"), or the live Minecraft version if unprefixed.
     */
    public static String getBuiltMinecraftVersion() {
        String raw = getRawModVersion();
        String liveMc = getMinecraftVersion();
        if (raw == null) {
            return liveMc;
        }
        if (raw.startsWith(liveMc + "-")) {
            return liveMc;
        }
        Matcher m = MC_PREFIXED_VERSION_PATTERN.matcher(raw);
        if (m.matches()) {
            return m.group(1);
        }
        return liveMc;
    }

    /**
     * Returns only the addon version portion (e.g. "1.2.1" from "1.21.11-1.2.1").
     */
    public static String getAddonVersion() {
        String raw = getRawModVersion();
        if (raw == null) {
            return "unknown";
        }
        String liveMc = getMinecraftVersion();
        if (raw.startsWith(liveMc + "-")) {
            return stripLeadingV(raw.substring(liveMc.length() + 1));
        }
        Matcher m = MC_PREFIXED_VERSION_PATTERN.matcher(raw);
        if (m.matches()) {
            return stripLeadingV(m.group(2));
        }
        return stripLeadingV(raw);
    }

    public static File getModsDirectory() {
        try {
            return FabricLoader.getInstance().getGameDir().resolve("mods").toFile();
        } catch (Exception e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.gameDirectory != null) {
                return new File(mc.gameDirectory, "mods");
            }
            return new File("mods");
        }
    }

    public static CompletableFuture<UpdateInfo> checkForUpdatesAsync() {
        if (checking) {
            return CompletableFuture.completedFuture(updateInfo);
        }

        checking = true;
        return CompletableFuture.supplyAsync(() -> {
            try {
                cleanupAbandonedPendingFiles();

                String currentMcVer = getMinecraftVersion();
                String builtMcVer = getBuiltMinecraftVersion();
                String currentAddonVer = getAddonVersion();

                if ("unknown".equals(currentMcVer) || "unknown".equals(currentAddonVer)) {
                    Main.LOG.warn("[UpdateManager] Could not determine installed MC/addon version (mc={}, addon={}). Skipping update check.",
                            currentMcVer, currentAddonVer);
                    return null;
                }

                Main.LOG.info("[UpdateManager] Checking GitHub for PlumbillerPublic updates (MC {}, Addon v{})...",
                        currentMcVer, currentAddonVer);

                List<ReleaseAsset> assets = fetchLatestReleaseAssets();
                if (assets.isEmpty()) {
                    Main.LOG.info("[UpdateManager] No release JAR assets found on latest GitHub release.");
                    return null;
                }

                MatchedRelease best = selectBestAssetForMcVersion(assets, currentMcVer);
                if (best == null && builtMcVer != null && !builtMcVer.equals(currentMcVer)
                        && isSameMcCompatibilityLine(currentMcVer, builtMcVer)) {
                    best = selectBestAssetForMcVersion(assets, builtMcVer);
                }

                if (best == null) {
                    Main.LOG.info("[UpdateManager] No PlumbillerPublic release asset matches Minecraft version {}.", currentMcVer);
                    return null;
                }

                if (compareVersions(best.addonVersion(), currentAddonVer) > 0) {
                    UpdateInfo info = new UpdateInfo(
                            true,
                            currentAddonVer,
                            stripLeadingV(best.addonVersion()),
                            best.mcVersion(),
                            best.asset().name(),
                            best.asset().downloadUrl(),
                            RELEASES_LATEST_URL,
                            best.asset().sha256()
                    );
                    updateInfo = info;
                    Main.LOG.info("[UpdateManager] Update available for MC {}: v{} -> v{} ({})",
                            info.mcVersion, info.currentVersion, info.latestVersion, info.filename);
                    schedulePromptIfReady();
                    return info;
                }

                Main.LOG.info("[UpdateManager] PlumbillerPublic is up to date (installed v{}, latest for MC {} is v{}).",
                        currentAddonVer, best.mcVersion(), stripLeadingV(best.addonVersion()));
                return null;
            } catch (Exception e) {
                Main.LOG.warn("[UpdateManager] Update check failed: {}", e.getMessage());
                return null;
            } finally {
                checking = false;
            }
        });
    }

    private static List<ReleaseAsset> fetchLatestReleaseAssets() {
        List<ReleaseAsset> apiAssets = fetchAssetsFromGithubApi();
        if (apiAssets != null) {
            return apiAssets;
        }
        return fetchAssetsFromGithubWebFallback();
    }

    private static List<ReleaseAsset> fetchAssetsFromGithubApi() {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(GITHUB_API_LATEST_URL))
                    .timeout(Duration.ofSeconds(10))
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", USER_AGENT)
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                Main.LOG.warn("[UpdateManager] GitHub API returned HTTP {}, falling back to releases/latest page.",
                        response.statusCode());
                return null;
            }

            JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
            List<ReleaseAsset> result = new ArrayList<>();
            if (root != null && root.has("assets") && root.get("assets").isJsonArray()) {
                JsonArray assetsArray = root.getAsJsonArray("assets");
                for (JsonElement elem : assetsArray) {
                    if (!elem.isJsonObject()) continue;
                    JsonObject obj = elem.getAsJsonObject();
                    if (!obj.has("name") || !obj.has("browser_download_url")) continue;
                    String name = obj.get("name").getAsString();
                    String url = obj.get("browser_download_url").getAsString();
                    if (name != null && url != null && !name.isBlank() && !url.isBlank()) {
                        String digest = obj.has("digest") && obj.get("digest").isJsonPrimitive()
                                ? obj.get("digest").getAsString().trim().toLowerCase(Locale.ROOT) : "";
                        result.add(new ReleaseAsset(name.trim(), url.trim(),
                                digest.matches("sha256:[0-9a-f]{64}") ? digest.substring(7) : null));
                    }
                }
            }
            return result;
        } catch (Exception e) {
            Main.LOG.warn("[UpdateManager] GitHub API check failed ({}), trying web fallback.", e.getMessage());
            return null;
        }
    }

    private static List<ReleaseAsset> fetchAssetsFromGithubWebFallback() {
        List<ReleaseAsset> result = new ArrayList<>();
        try {
            HttpRequest latestReq = HttpRequest.newBuilder()
                    .uri(URI.create(RELEASES_LATEST_URL))
                    .timeout(Duration.ofSeconds(10))
                    .header("User-Agent", USER_AGENT)
                    .GET()
                    .build();

            HttpResponse<String> latestResp = HTTP_CLIENT.send(latestReq, HttpResponse.BodyHandlers.ofString());
            if (latestResp.statusCode() != 200) {
                Main.LOG.warn("[UpdateManager] GitHub web fallback returned HTTP {}.", latestResp.statusCode());
                return result;
            }

            extractAssetsFromHtml(latestResp.body(), result);

            if (result.isEmpty() && latestResp.uri() != null) {
                Matcher tagMatcher = RELEASE_TAG_URL_PATTERN.matcher(latestResp.uri().toString());
                if (tagMatcher.find()) {
                    String tag = tagMatcher.group(1);
                    HttpRequest expandedReq = HttpRequest.newBuilder()
                            .uri(URI.create(GITHUB_EXPANDED_ASSETS_PREFIX + tag))
                            .timeout(Duration.ofSeconds(10))
                            .header("User-Agent", USER_AGENT)
                            .GET()
                            .build();
                    HttpResponse<String> expandedResp = HTTP_CLIENT.send(expandedReq, HttpResponse.BodyHandlers.ofString());
                    if (expandedResp.statusCode() == 200) {
                        extractAssetsFromHtml(expandedResp.body(), result);
                    }
                }
            }
        } catch (Exception e) {
            Main.LOG.warn("[UpdateManager] GitHub web fallback failed: {}", e.getMessage());
        }
        return result;
    }

    private static void extractAssetsFromHtml(String html, List<ReleaseAsset> out) {
        if (html == null || html.isEmpty()) return;
        Matcher matcher = EXPANDED_ASSET_HREF_PATTERN.matcher(html);
        Set<String> seen = new LinkedHashSet<>();
        while (matcher.find()) {
            String path = matcher.group(1);
            String filename = matcher.group(2);
            if (seen.add(filename)) {
                out.add(new ReleaseAsset(filename, "https://github.com" + path, null));
            }
        }
    }

    private static MatchedRelease selectBestAssetForMcVersion(List<ReleaseAsset> assets, String expectedMcVer) {
        if (expectedMcVer == null || expectedMcVer.isBlank()) {
            return null;
        }
        String expectedPrefix = JAR_PREFIX + expectedMcVer + "-";
        MatchedRelease best = null;

        for (ReleaseAsset asset : assets) {
            String name = asset.name();
            if (name == null) continue;
            String lower = name.toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".jar")
                    || lower.endsWith("-sources.jar")
                    || lower.endsWith("-dev.jar")
                    || lower.endsWith("-javadoc.jar")) {
                continue;
            }
            if (name.length() <= expectedPrefix.length() + 4) {
                continue;
            }
            if (!name.regionMatches(true, 0, expectedPrefix, 0, expectedPrefix.length())) {
                continue;
            }

            String addonVer = name.substring(expectedPrefix.length(), name.length() - 4).trim();
            if (!ADDON_VERSION_PATTERN.matcher(addonVer).matches()) {
                continue;
            }

            if (best == null || compareVersions(addonVer, best.addonVersion()) > 0) {
                best = new MatchedRelease(addonVer, expectedMcVer, asset);
            }
        }
        return best;
    }

    private static boolean isSameMcCompatibilityLine(String mc1, String mc2) {
        if (mc1 == null || mc2 == null) return false;
        if (mc1.equals(mc2)) return true;
        String[] p1 = mc1.split("\\.");
        String[] p2 = mc2.split("\\.");
        // Allow 26.x drop-compatible patch match (e.g. 26.1.2 <-> 26.1.3) while keeping 1.21.x strict
        if (p1.length >= 2 && p2.length >= 2 && p1[0].length() == 2 && p1[0].equals(p2[0]) && p1[1].equals(p2[1])) {
            return true;
        }
        return false;
    }

    public static int compareVersions(String v1, String v2) {
        if (v1 == null && v2 == null) return 0;
        if (v1 == null) return -1;
        if (v2 == null) return 1;

        String clean1 = normalizePreReleaseSeparator(stripBuildMetadata(stripLeadingV(v1.trim())));
        String clean2 = normalizePreReleaseSeparator(stripBuildMetadata(stripLeadingV(v2.trim())));

        String[] split1 = clean1.split("-", 2);
        String[] split2 = clean2.split("-", 2);

        String[] core1 = split1[0].split("\\.");
        String[] core2 = split2[0].split("\\.");

        int maxCore = Math.max(core1.length, core2.length);
        for (int i = 0; i < maxCore; i++) {
            int n1 = i < core1.length ? parseIntSafe(core1[i]) : 0;
            int n2 = i < core2.length ? parseIntSafe(core2[i]) : 0;
            if (n1 != n2) {
                return Integer.compare(n1, n2);
            }
        }

        boolean hasPre1 = split1.length > 1 && !split1[1].isEmpty();
        boolean hasPre2 = split2.length > 1 && !split2[1].isEmpty();
        if (!hasPre1 && !hasPre2) return 0;
        if (!hasPre1) return 1;  // 1.2.1 > 1.2.1-beta.1
        if (!hasPre2) return -1; // 1.2.1-beta.1 < 1.2.1

        String[] pre1 = split1[1].split("\\.");
        String[] pre2 = split2[1].split("\\.");
        int maxPre = Math.max(pre1.length, pre2.length);
        for (int i = 0; i < maxPre; i++) {
            if (i >= pre1.length) return -1;
            if (i >= pre2.length) return 1;
            boolean num1 = pre1[i].matches("\\d+");
            boolean num2 = pre2[i].matches("\\d+");
            if (num1 && num2) {
                int cmp = Integer.compare(parseIntSafe(pre1[i]), parseIntSafe(pre2[i]));
                if (cmp != 0) return cmp;
            } else {
                int cmp = pre1[i].compareToIgnoreCase(pre2[i]);
                if (cmp != 0) return cmp;
            }
        }
        return 0;
    }

    private static String stripLeadingV(String version) {
        if (version == null) return "";
        if ((version.startsWith("v") || version.startsWith("V")) && version.length() > 1
                && Character.isDigit(version.charAt(1))) {
            return version.substring(1);
        }
        return version;
    }

    private static String normalizePreReleaseSeparator(String version) {
        return version.replaceFirst("^(\\d+(?:\\.\\d+)*)([A-Za-z].*)$", "$1-$2");
    }

    private static String stripBuildMetadata(String version) {
        int plusIdx = version.indexOf('+');
        return plusIdx >= 0 ? version.substring(0, plusIdx) : version;
    }

    private static int parseIntSafe(String token) {
        try {
            String digits = token.replaceAll("[^0-9]", "");
            return digits.isEmpty() ? 0 : Integer.parseInt(digits);
        } catch (Exception ignored) {
            return 0;
        }
    }

    public static void executeUpdate(Consumer<Boolean> onComplete) {
        UpdateInfo info = updateInfo;
        if (info == null || !info.hasUpdate || downloading || updateComplete) {
            return;
        }

        if (info.sha256 == null || !info.downloadUrl.startsWith(DOWNLOAD_URL_PREFIX)) {
            downloadFailed = true;
            statusText = "This update could not be checked. Please download it from the release page.";
            if (onComplete != null) {
                onComplete.accept(false);
            }
            return;
        }

        downloading = true;
        updateComplete = false;
        downloadFailed = false;
        downloadProgress = 0.0f;
        statusText = "Downloading PlumbillerPublic v" + info.latestVersion + "...";

        File modsDir = getModsDirectory();
        File pendingFile = new File(modsDir, info.filename + ".pending");
        File targetJar = new File(modsDir, info.filename);

        Main.LOG.info("[UpdateManager] Downloading {} from {}", info.filename, info.downloadUrl);

        downloadFileAsync(info.downloadUrl, pendingFile, progress -> {
            downloadProgress = progress;
            if (progress >= 0.0f) {
                statusText = String.format("Downloading PlumbillerPublic v%s... %.0f%%", info.latestVersion, progress * 100.0f);
            } else {
                statusText = "Downloading PlumbillerPublic v" + info.latestVersion + "...";
            }
        }).thenAccept(success -> {
            boolean genuine = success && info.sha256.equals(sha256Of(pendingFile));
            if (success && !genuine) {
                Main.LOG.error("[UpdateManager] {} is not the file GitHub lists; deleted.", info.filename);
            }
            if (genuine && isValidJarFile(pendingFile)) {
                try {
                    Files.move(pendingFile.toPath(), targetJar.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    deactivateOldAddonJars(modsDir, targetJar, info.mcVersion);

                    downloading = false;
                    downloadFailed = false;
                    updateComplete = true;
                    downloadProgress = 1.0f;
                    statusText = "New version successfully installed! Please restart Minecraft to apply.";
                    Main.LOG.info("[UpdateManager] Installed {} into {}", targetJar.getName(), modsDir.getAbsolutePath());
                    if (onComplete != null) {
                        onComplete.accept(true);
                    }
                    return;
                } catch (Exception e) {
                    Main.LOG.error("[UpdateManager] Failed to finalize downloaded JAR", e);
                }
            }

            try {
                Files.deleteIfExists(pendingFile.toPath());
            } catch (Exception ignored) {
            }

            downloading = false;
            updateComplete = false;
            downloadFailed = true;
            downloadProgress = 0.0f;
            statusText = success && !genuine
                    ? "The downloaded file is not the one GitHub lists, so it was not installed."
                    : "Download failed! Please check your connection and try again.";
            if (onComplete != null) {
                onComplete.accept(false);
            }
        });
    }

    private static CompletableFuture<Boolean> downloadFileAsync(String downloadUrl, File destFile,
                                                                Consumer<Float> progressCallback) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(downloadUrl))
                        .timeout(Duration.ofMinutes(5))
                        .header("User-Agent", USER_AGENT)
                        .GET()
                        .build();

                HttpResponse<InputStream> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofInputStream());
                if (response.statusCode() != 200) {
                    Main.LOG.error("[UpdateManager] Download failed with HTTP status {}", response.statusCode());
                    return false;
                }

                String host = response.uri().getHost();
                if (!"https".equals(response.uri().getScheme()) || host == null
                        || !(host.equals("github.com") || host.endsWith(".githubusercontent.com"))) {
                    Main.LOG.error("[UpdateManager] Download was sent to another site: {}", host);
                    response.body().close();
                    return false;
                }

                long contentLength = response.headers().firstValueAsLong("Content-Length").orElse(-1L);
                File parent = destFile.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }

                try (InputStream in = response.body();
                     FileOutputStream out = new FileOutputStream(destFile)) {
                    byte[] buffer = new byte[8192];
                    long totalRead = 0L;
                    int bytesRead;

                    while ((bytesRead = in.read(buffer)) != -1) {
                        out.write(buffer, 0, bytesRead);
                        totalRead += bytesRead;
                        if (totalRead > MAX_DOWNLOAD_BYTES) {
                            Main.LOG.error("[UpdateManager] Download is larger than {} bytes", MAX_DOWNLOAD_BYTES);
                            return false;
                        }
                        if (progressCallback != null) {
                            if (contentLength > 0) {
                                float progress = Math.min((float) totalRead / contentLength, 1.0f);
                                progressCallback.accept(progress);
                            } else {
                                progressCallback.accept(-1.0f);
                            }
                        }
                    }
                }

                if (progressCallback != null) {
                    progressCallback.accept(1.0f);
                }
                return destFile.exists() && destFile.length() > 0L;
            } catch (Exception e) {
                Main.LOG.error("[UpdateManager] Error downloading update from {}", downloadUrl, e);
                return false;
            }
        });
    }

    private static String sha256Of(File file) {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean isValidJarFile(File file) {
        if (file == null || !file.isFile() || file.length() < 4) {
            return false;
        }
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] header = new byte[4];
            int read = fis.read(header);
            return read == 4 && header[0] == 'P' && header[1] == 'K' && header[2] == 0x03 && header[3] == 0x04;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Renames old PlumbillerPublic JARs in the mods folder by appending ".old" after ".jar".
     * If Windows holds an open JVM file lock on the currently loaded JAR, registers a shutdown hook
     * that renames it right as Minecraft exits so Fabric never loads duplicate mod JARs on next launch.
     */
    private static void deactivateOldAddonJars(File modsDir, File newJar, String matchedMcVer) {
        if (modsDir == null || !modsDir.isDirectory()) return;

        Path modsPath = modsDir.toPath().toAbsolutePath().normalize();
        Path newJarPath = newJar.toPath().toAbsolutePath().normalize();
        Set<Path> oldJars = new LinkedHashSet<>();

        // 1. Exact JAR currently loaded by Fabric Loader for this addon
        try {
            Optional<ModContainer> container = FabricLoader.getInstance().getModContainer(MOD_ID);
            if (container.isPresent() && container.get().getOrigin().getKind() == ModOrigin.Kind.PATH) {
                for (Path originPath : container.get().getOrigin().getPaths()) {
                    Path normalized = originPath.toAbsolutePath().normalize();
                    String fileName = normalized.getFileName() != null ? normalized.getFileName().toString() : "";
                    if (Files.isRegularFile(normalized)
                            && normalized.startsWith(modsPath)
                            && fileName.toLowerCase(Locale.ROOT).endsWith(".jar")
                            && !normalized.equals(newJarPath)) {
                        oldJars.add(normalized);
                    }
                }
            }
        } catch (Exception e) {
            Main.LOG.warn("[UpdateManager] Could not inspect loaded mod origin path: {}", e.getMessage());
        }

        // 2. Any other PlumbillerPublic JAR in mods/ matching the same Minecraft version
        String liveMc = getMinecraftVersion();
        String builtMc = getBuiltMinecraftVersion();
        File[] files = modsDir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (!file.isFile()) continue;
                String name = file.getName();
                String lower = name.toLowerCase(Locale.ROOT);
                if (!lower.endsWith(".jar")) continue;
                Path path = file.toPath().toAbsolutePath().normalize();
                if (path.equals(newJarPath)) continue;

                boolean matchesMc = matchesJarPrefixForMc(name, matchedMcVer)
                        || matchesJarPrefixForMc(name, liveMc)
                        || matchesJarPrefixForMc(name, builtMc);
                if (matchesMc) {
                    oldJars.add(path);
                }
            }
        }

        for (Path oldJar : oldJars) {
            renameJarToOldOrDefer(oldJar);
        }
    }

    private static boolean matchesJarPrefixForMc(String filename, String mcVer) {
        if (filename == null || mcVer == null || mcVer.isBlank() || "unknown".equals(mcVer)) {
            return false;
        }
        String prefix = JAR_PREFIX + mcVer + "-";
        return filename.regionMatches(true, 0, prefix, 0, prefix.length());
    }

    private static void renameJarToOldOrDefer(Path oldJarPath) {
        Path deactivatedPath = oldJarPath.resolveSibling(oldJarPath.getFileName().toString() + ".old");
        try {
            Files.move(oldJarPath, deactivatedPath, StandardCopyOption.REPLACE_EXISTING);
            Main.LOG.info("[UpdateManager] Deactivated previous addon JAR: {} -> {}",
                    oldJarPath.getFileName(), deactivatedPath.getFileName());
            return;
        } catch (Exception e) {
            Main.LOG.info("[UpdateManager] Previous JAR {} is currently locked by the JVM; scheduling rename to {} on exit.",
                    oldJarPath.getFileName(), deactivatedPath.getFileName());
        }

        synchronized (deferredDeactivations) {
            deferredDeactivations.add(oldJarPath);
        }
        ensureShutdownHookRegistered();
    }

    private static void ensureShutdownHookRegistered() {
        if (!shutdownHookRegistered.compareAndSet(false, true)) {
            return;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            List<Path> remaining = new ArrayList<>();
            synchronized (deferredDeactivations) {
                for (Path oldJar : deferredDeactivations) {
                    if (!Files.exists(oldJar)) continue;
                    Path deactivated = oldJar.resolveSibling(oldJar.getFileName().toString() + ".old");
                    try {
                        Files.move(oldJar, deactivated, StandardCopyOption.REPLACE_EXISTING);
                    } catch (Exception e) {
                        remaining.add(oldJar);
                    }
                }
            }

            if (!remaining.isEmpty() && isWindows()) {
                spawnWindowsPostExitRenamer(remaining);
            }
        }, "PlumbillerPublic-UpdateDeactivator"));
    }

    private static void spawnWindowsPostExitRenamer(List<Path> jarsToDeactivate) {
        StringBuilder script = new StringBuilder();
        script.append("$ErrorActionPreference='SilentlyContinue';");
        script.append("$files=@(");
        for (int i = 0; i < jarsToDeactivate.size(); i++) {
            if (i > 0) script.append(',');
            String escaped = jarsToDeactivate.get(i).toAbsolutePath().toString().replace("'", "''");
            script.append('\'').append(escaped).append('\'');
        }
        script.append(");");
        script.append("for($i=0;$i -lt 80;$i++){");
        script.append("$pending=$false;");
        script.append("foreach($f in $files){");
        script.append("if(Test-Path -LiteralPath $f){");
        script.append("Move-Item -LiteralPath $f -Destination ($f+'.old') -Force;");
        script.append("if(Test-Path -LiteralPath $f){$pending=$true}");
        script.append("}");
        script.append("}");
        script.append("if(-not $pending){break}");
        script.append("Start-Sleep -Milliseconds 250");
        script.append("}");

        try {
            new ProcessBuilder(
                    "powershell.exe",
                    "-NoProfile",
                    "-NonInteractive",
                    "-WindowStyle", "Hidden",
                    "-Command", script.toString()
            ).start();
        } catch (Exception e) {
            // Fallback to cmd.exe if PowerShell is unavailable
            try {
                StringBuilder cmd = new StringBuilder("ping 127.0.0.1 -n 3 >nul");
                for (Path jar : jarsToDeactivate) {
                    String src = jar.toAbsolutePath().toString().replace("\"", "");
                    String dst = jar.getFileName().toString() + ".old";
                    cmd.append(" & move /Y \"").append(src).append("\" \"").append(jar.resolveSibling(dst).toAbsolutePath()).append("\"");
                }
                new ProcessBuilder("cmd.exe", "/c", cmd.toString()).start();
            } catch (Exception ignored) {
            }
        }
    }

    private static boolean isWindows() {
        String os = System.getProperty("os.name", "");
        return os.toLowerCase(Locale.ROOT).contains("win");
    }

    private static void cleanupAbandonedPendingFiles() {
        try {
            File modsDir = getModsDirectory();
            if (!modsDir.isDirectory()) return;
            File[] files = modsDir.listFiles();
            if (files == null) return;
            for (File file : files) {
                String name = file.getName();
                if (name.startsWith(JAR_PREFIX) && name.endsWith(".jar.pending")) {
                    Files.deleteIfExists(file.toPath());
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static void schedulePromptIfReady() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.execute(UpdateManager::tryOpenPromptIfReady);
        }
    }

    public static void tryOpenPromptIfReady() {
        UpdateInfo info = updateInfo;
        if (info == null || !info.hasUpdate || promptShownThisSession || dismissedThisSession) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || MultiVersionCompat.hasOverlay(mc)) {
            return;
        }
        Screen current = MultiVersionCompat.getScreen(mc);
        if (current == null || current instanceof UpdateScreen) {
            return;
        }
        promptShownThisSession = true;
        Main.LOG.info("[UpdateManager] Opening update prompt screen for v{}", info.latestVersion);
        MultiVersionCompat.setScreen(mc, new UpdateScreen(current));
    }

    public static void dismissForSession() {
        dismissedThisSession = true;
    }

    public static void closeGame() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.execute(mc::stop);
        }
    }

    public static UpdateInfo getUpdateInfo() {
        return updateInfo;
    }

    public static boolean isChecking() {
        return checking;
    }

    public static boolean isDownloading() {
        return downloading;
    }

    public static boolean isUpdateComplete() {
        return updateComplete;
    }

    public static boolean isDownloadFailed() {
        return downloadFailed;
    }

    public static float getDownloadProgress() {
        return downloadProgress;
    }

    public static String getStatusText() {
        return statusText;
    }

    public static boolean isUpdateAvailable() {
        return updateInfo != null && updateInfo.hasUpdate;
    }
}
