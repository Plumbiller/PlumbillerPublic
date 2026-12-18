package com.Plumbiller.publicaddon.ui.info;

import com.Plumbiller.publicaddon.Main;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Dynamically discovers all markdown files and folders under assets/publicaddon/info/
 * at runtime with zero hardcoded documentation paths or entries.
 *
 * Supported layouts (all work simultaneously and automatically):
 * - info/overview.md                          -> Top tab "Overview" (single doc)
 * - info/features.md                          -> Top tab "Features" (single doc)
 * - info/features/modules/SkinFlicker.md      -> Top tab "Features" -> Subtab "Modules" -> Entry "Skin Flicker"
 * - info/features/commands/Ignore.md          -> Top tab "Features" -> Subtab "Commands" -> Entry "Ignore"
 * - info/features/modules/combat/Spleef.md    -> Top tab "Features" -> Subtab "Modules" -> Group "Combat" -> Entry "Spleef"
 * - Numeric prefixes like 01_overview.md or 02_Modules/ control ordering and are stripped from titles.
 * - Optional YAML frontmatter (title:, subtitle:, order:, group:) overrides display metadata.
 */
public final class InfoDocRepository {
    public static final String MOD_ID = "plumbiller-public-addon";
    public static final String INFO_NAMESPACE = "publicaddon";
    public static final String INFO_ROOT_DIR = "info";
    private static final String OVERVIEW_SUBTAB_KEY = "_overview";

    private static final Pattern NUMERIC_PREFIX = Pattern.compile("^(\\d+)(?:[._\\-\\s]+|(?=\\p{L}))(.+)$");

    public record DocEntry(
            String id,
            String title,
            String subtitle,
            String groupLabel,
            int sortOrder,
            String rawMarkdown,
            String relativePath
    ) {
    }

    public record DocSubTab(
            String id,
            String title,
            int sortOrder,
            List<DocEntry> entries
    ) {
    }

    public record DocTab(
            String id,
            String title,
            int sortOrder,
            List<DocSubTab> subTabs
    ) {
        public boolean hasSubTabs() {
            return subTabs.size() > 1;
        }

        public boolean isSingleDocument() {
            return subTabs.size() == 1 && subTabs.get(0).entries().size() == 1;
        }
    }

    public record DocLibrary(List<DocTab> tabs, int totalEntries) {
        public boolean isEmpty() {
            return tabs.isEmpty();
        }
    }

    private record DiscoveredFile(String relativePath, String content) {
    }

    private record ParsedSegment(String key, String displayName, int explicitOrder) {
    }

    private record ParsedFrontmatter(String title, String subtitle, String group, Integer order, String body) {
    }

    private static final class MutableSubTab {
        final String id;
        String title;
        int explicitOrder = Integer.MAX_VALUE;
        final List<DocEntry> entries = new ArrayList<>();

        MutableSubTab(String id, String title, int explicitOrder) {
            this.id = id;
            this.title = title;
            this.explicitOrder = explicitOrder;
        }
    }

    private static final class MutableTab {
        final String id;
        String title;
        int explicitOrder = Integer.MAX_VALUE;
        final Map<String, MutableSubTab> subTabs = new LinkedHashMap<>();

        MutableTab(String id, String title, int explicitOrder) {
            this.id = id;
            this.title = title;
            this.explicitOrder = explicitOrder;
        }
    }

    private InfoDocRepository() {
    }

    public static DocLibrary load() {
        Map<String, DiscoveredFile> discovered = new LinkedHashMap<>();

        // 1. Primary: Fabric ModContainer root paths (supports uppercase letters & spaces in filenames/folders!)
        scanModContainer(discovered);

        // 2. Secondary/Override: Minecraft ResourceManager (picks up resource pack overrides & standard lowercase assets)
        scanResourceManager(discovered);

        // 3. Fallback: Classpath URL scan (in case running in an unconventional environment)
        if (discovered.isEmpty()) {
            scanClasspathFallback(discovered);
        }

        return buildLibrary(discovered);
    }

    private static void scanModContainer(Map<String, DiscoveredFile> out) {
        try {
            Optional<ModContainer> containerOpt = FabricLoader.getInstance().getModContainer(MOD_ID);
            if (containerOpt.isEmpty()) {
                return;
            }
            ModContainer container = containerOpt.get();
            for (Path root : container.getRootPaths()) {
                Path infoRoot = root.resolve("assets").resolve(INFO_NAMESPACE).resolve(INFO_ROOT_DIR);
                if (Files.isDirectory(infoRoot)) {
                    walkDirectory(infoRoot, out);
                }
            }
        } catch (Exception e) {
            Main.LOG.warn("Failed to scan mod container for info docs: {}", e.getMessage());
        }
    }

    private static void walkDirectory(Path infoRoot, Map<String, DiscoveredFile> out) {
        try (Stream<Path> stream = Files.walk(infoRoot)) {
            stream.filter(Files::isRegularFile).forEach(path -> {
                String fileName = path.getFileName() != null ? path.getFileName().toString() : "";
                if (!fileName.toLowerCase(Locale.ROOT).endsWith(".md")) {
                    return;
                }
                Path rel = infoRoot.relativize(path);
                String relStr = normalizePath(rel.toString());
                if (relStr.isEmpty()) {
                    return;
                }
                try {
                    String content = Files.readString(path, StandardCharsets.UTF_8);
                    out.put(relStr.toLowerCase(Locale.ROOT), new DiscoveredFile(relStr, content));
                } catch (IOException e) {
                    Main.LOG.warn("Failed to read info markdown '{}': {}", relStr, e.getMessage());
                }
            });
        } catch (Exception e) {
            Main.LOG.warn("Failed walking info directory '{}': {}", infoRoot, e.getMessage());
        }
    }

    private static void scanResourceManager(Map<String, DiscoveredFile> out) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) {
                return;
            }
            ResourceManager rm = mc.getResourceManager();
            if (rm == null) {
                return;
            }
            Map<Identifier, Resource> resources = rm.listResources(INFO_ROOT_DIR,
                    id -> INFO_NAMESPACE.equals(id.getNamespace())
                            && id.getPath().toLowerCase(Locale.ROOT).endsWith(".md"));

            for (Map.Entry<Identifier, Resource> entry : resources.entrySet()) {
                String path = normalizePath(entry.getKey().getPath());
                String prefix = INFO_ROOT_DIR + "/";
                if (path.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    path = path.substring(prefix.length());
                }
                if (path.isEmpty()) {
                    continue;
                }
                String key = path.toLowerCase(Locale.ROOT);
                // Preserve better-cased relative path if already discovered via ModContainer, but allow pack content override
                String preservedPath = out.containsKey(key) ? out.get(key).relativePath() : path;
                try (InputStream is = entry.getValue().open()) {
                    String content = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                    out.put(key, new DiscoveredFile(preservedPath, content));
                } catch (IOException e) {
                    Main.LOG.warn("Failed to read resource markdown '{}': {}", path, e.getMessage());
                }
            }
        } catch (Exception e) {
            Main.LOG.warn("Failed to scan ResourceManager for info docs: {}", e.getMessage());
        }
    }

    private static void scanClasspathFallback(Map<String, DiscoveredFile> out) {
        try {
            URL url = InfoDocRepository.class.getResource("/assets/" + INFO_NAMESPACE + "/" + INFO_ROOT_DIR);
            if (url == null) {
                return;
            }
            URI uri = url.toURI();
            if ("jar".equalsIgnoreCase(uri.getScheme())) {
                try (FileSystem fs = FileSystems.newFileSystem(uri, Collections.emptyMap())) {
                    Path infoRoot = fs.getPath("/assets/" + INFO_NAMESPACE + "/" + INFO_ROOT_DIR);
                    if (Files.isDirectory(infoRoot)) {
                        walkDirectory(infoRoot, out);
                    }
                }
            } else {
                Path infoRoot = Path.of(uri);
                if (Files.isDirectory(infoRoot)) {
                    walkDirectory(infoRoot, out);
                }
            }
        } catch (Exception e) {
            Main.LOG.warn("Fallback classpath scan for info docs failed: {}", e.getMessage());
        }
    }

    private static DocLibrary buildLibrary(Map<String, DiscoveredFile> discovered) {
        Map<String, MutableTab> tabs = new LinkedHashMap<>();
        int totalEntries = 0;

        for (DiscoveredFile file : discovered.values()) {
            String relPath = file.relativePath();
            String[] segments = relPath.split("/");
            if (segments.length == 0) {
                continue;
            }

            ParsedFrontmatter fm = parseFrontmatter(file.content());

            String tabSegRaw;
            String subSegRaw;
            String fileSegRaw = stripMarkdownExtension(segments[segments.length - 1]);
            String groupLabel = "";

            if (segments.length == 1) {
                // info/<tab>.md
                tabSegRaw = fileSegRaw;
                subSegRaw = null;
            } else if (segments.length == 2) {
                // info/<tab>/<entry>.md
                tabSegRaw = segments[0];
                subSegRaw = null;
            } else {
                // info/<tab>/<subtab>/[group...]/<entry>.md
                tabSegRaw = segments[0];
                subSegRaw = segments[1];
                if (segments.length > 3) {
                    StringBuilder gb = new StringBuilder();
                    for (int i = 2; i < segments.length - 1; i++) {
                        if (gb.length() > 0) {
                            gb.append(" / ");
                        }
                        gb.append(parseSegmentName(segments[i]).displayName());
                    }
                    groupLabel = gb.toString();
                }
            }

            ParsedSegment tabSeg = parseSegmentName(tabSegRaw);
            MutableTab tab = tabs.computeIfAbsent(tabSeg.key(),
                    k -> new MutableTab(k, tabSeg.displayName(), tabSeg.explicitOrder()));
            if (tabSeg.explicitOrder() < tab.explicitOrder) {
                tab.explicitOrder = tabSeg.explicitOrder();
            }

            String subKey;
            String subTitle;
            int subOrder;
            if (subSegRaw == null) {
                subKey = OVERVIEW_SUBTAB_KEY;
                subTitle = "Overview";
                subOrder = Integer.MAX_VALUE;
            } else {
                ParsedSegment subSeg = parseSegmentName(subSegRaw);
                subKey = subSeg.key();
                subTitle = subSeg.displayName();
                subOrder = subSeg.explicitOrder();
            }

            MutableSubTab subTab = tab.subTabs.computeIfAbsent(subKey,
                    k -> new MutableSubTab(k, subTitle, subOrder));
            if (subOrder < subTab.explicitOrder) {
                subTab.explicitOrder = subOrder;
            }

            ParsedSegment fileSeg = parseSegmentName(fileSegRaw);
            String entryTitle = (fm.title() != null && !fm.title().isBlank()) ? fm.title() : fileSeg.displayName();
            String entrySubtitle = fm.subtitle() != null ? fm.subtitle() : "";
            String entryGroup = (fm.group() != null && !fm.group().isBlank()) ? fm.group() : groupLabel;
            int entryOrder = fm.order() != null ? fm.order() : fileSeg.explicitOrder();

            String entryId = relPath.toLowerCase(Locale.ROOT);
            subTab.entries.add(new DocEntry(
                    entryId,
                    entryTitle,
                    entrySubtitle,
                    entryGroup,
                    entryOrder,
                    fm.body(),
                    relPath
            ));
            totalEntries++;
        }

        List<DocTab> sortedTabs = new ArrayList<>();
        for (MutableTab mt : tabs.values()) {
            List<DocSubTab> sortedSubTabs = new ArrayList<>();
            for (MutableSubTab ms : mt.subTabs.values()) {
                if (ms.id.equals("modules") || ms.id.equals("module")) {
                    ms.entries.sort(Comparator.comparingInt((DocEntry e) ->
                            com.Plumbiller.publicaddon.core.util.ModuleOrder.rank(e.title()))
                            .thenComparing(entryComparator()));
                } else {
                    ms.entries.sort(entryComparator());
                }
                sortedSubTabs.add(new DocSubTab(
                        ms.id,
                        ms.title,
                        ms.explicitOrder,
                        List.copyOf(ms.entries)
                ));
            }
            sortedSubTabs.sort(subTabComparator());
            sortedTabs.add(new DocTab(
                    mt.id,
                    mt.title,
                    mt.explicitOrder,
                    List.copyOf(sortedSubTabs)
            ));
        }

        sortedTabs.sort(tabComparator());
        return new DocLibrary(List.copyOf(sortedTabs), totalEntries);
    }

    private static Comparator<DocTab> tabComparator() {
        return Comparator
                .comparingInt((DocTab t) -> t.sortOrder() == Integer.MAX_VALUE ? 1 : 0)
                .thenComparingInt(DocTab::sortOrder)
                .thenComparingInt(t -> defaultTabPriority(t.id()))
                .thenComparing(t -> t.title().toLowerCase(Locale.ROOT));
    }

    private static int defaultTabPriority(String key) {
        return switch (key) {
            case "overview", "home", "intro", "introduction", "welcome" -> -100;
            case "features", "feature" -> -50;
            case "guides", "guide", "tutorials" -> -25;
            case "dependencies", "install", "installation", "credits" -> 100;
            default -> 0;
        };
    }

    private static Comparator<DocSubTab> subTabComparator() {
        return Comparator
                .comparingInt((DocSubTab s) -> s.sortOrder() == Integer.MAX_VALUE ? 1 : 0)
                .thenComparingInt(DocSubTab::sortOrder)
                .thenComparingInt(s -> defaultSubTabPriority(s.id()))
                .thenComparing(s -> s.title().toLowerCase(Locale.ROOT));
    }

    private static int defaultSubTabPriority(String key) {
        return switch (key) {
            case OVERVIEW_SUBTAB_KEY, "overview", "general", "intro" -> -100;
            case "modules", "module" -> -50;
            case "commands", "command" -> -40;
            case "hud", "huds" -> -30;
            default -> 0;
        };
    }

    private static Comparator<DocEntry> entryComparator() {
        return Comparator
                .comparing((DocEntry e) -> e.groupLabel().isEmpty() ? 0 : 1)
                .thenComparing(e -> e.groupLabel().toLowerCase(Locale.ROOT))
                .thenComparingInt(e -> e.sortOrder() == Integer.MAX_VALUE ? 1 : 0)
                .thenComparingInt(DocEntry::sortOrder)
                .thenComparingInt(e -> defaultEntryPriority(e.title()))
                .thenComparing(e -> e.title().toLowerCase(Locale.ROOT));
    }

    private static int defaultEntryPriority(String title) {
        String lower = title.toLowerCase(Locale.ROOT).trim();
        if (lower.equals("overview") || lower.equals("index") || lower.equals("readme") || lower.equals("general")) {
            return -100;
        }
        return 0;
    }

    private static ParsedFrontmatter parseFrontmatter(String content) {
        if (content == null) {
            return new ParsedFrontmatter(null, null, null, null, "");
        }
        String text = content;
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        text = text.replace("\r\n", "\n").replace("\r", "\n");

        if (!text.startsWith("---\n") && !text.equals("---")) {
            return new ParsedFrontmatter(null, null, null, null, text);
        }

        int endIdx = text.indexOf("\n---", 3);
        if (endIdx < 0) {
            return new ParsedFrontmatter(null, null, null, null, text);
        }
        int afterEnd = endIdx + 4;
        if (afterEnd < text.length() && text.charAt(afterEnd) == '\n') {
            afterEnd++;
        } else if (afterEnd < text.length()) {
            // Closing fence wasn't on its own line
            return new ParsedFrontmatter(null, null, null, null, text);
        }

        String header = text.substring(4, endIdx);
        String body = text.substring(afterEnd);

        String title = null;
        String subtitle = null;
        String group = null;
        Integer order = null;

        for (String line : header.split("\n")) {
            int colon = line.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String k = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String v = stripQuotes(line.substring(colon + 1).trim());
            switch (k) {
                case "title" -> title = v;
                case "subtitle", "description" -> subtitle = v;
                case "group", "category" -> group = v;
                case "order", "priority" -> {
                    try {
                        order = Integer.parseInt(v);
                    } catch (NumberFormatException ignored) {
                    }
                }
                default -> {
                }
            }
        }

        return new ParsedFrontmatter(title, subtitle, group, order, body);
    }

    private static String stripQuotes(String s) {
        if (s.length() >= 2 && ((s.startsWith("\"") && s.endsWith("\"")) || (s.startsWith("'") && s.endsWith("'")))) {
            return s.substring(1, s.length() - 1);
        }
        return s;
    }

    private static String normalizePath(String raw) {
        String p = raw.replace('\\', '/').trim();
        while (p.startsWith("/")) {
            p = p.substring(1);
        }
        return p;
    }

    private static String stripMarkdownExtension(String name) {
        if (name.toLowerCase(Locale.ROOT).endsWith(".md")) {
            return name.substring(0, name.length() - 3);
        }
        return name;
    }

    public static ParsedSegment parseSegmentName(String raw) {
        String clean = raw == null ? "" : raw.trim();
        int order = Integer.MAX_VALUE;
        Matcher m = NUMERIC_PREFIX.matcher(clean);
        if (m.matches()) {
            try {
                order = Integer.parseInt(m.group(1));
                clean = m.group(2).trim();
            } catch (NumberFormatException ignored) {
            }
        }
        String display = formatDisplayName(clean);
        String key = clean.toLowerCase(Locale.ROOT).replaceAll("[\\s_\\-]+", "");
        if (key.isEmpty()) {
            key = raw == null ? "doc" : raw.toLowerCase(Locale.ROOT);
        }
        return new ParsedSegment(key, display.isEmpty() ? clean : display, order);
    }

    public static String formatDisplayName(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        // Replace underscores and hyphens with spaces
        String spaced = raw.replace('_', ' ').replace('-', ' ');
        // Insert spaces at CamelCase boundaries (e.g. SkinFlicker -> Skin Flicker, HUDElement -> HUD Element)
        StringBuilder camel = new StringBuilder(spaced.length() + 4);
        for (int i = 0; i < spaced.length(); i++) {
            char c = spaced.charAt(i);
            if (i > 0 && Character.isUpperCase(c)) {
                char prev = spaced.charAt(i - 1);
                boolean prevLowerOrDigit = Character.isLowerCase(prev) || Character.isDigit(prev);
                boolean nextLower = (i + 1 < spaced.length()) && Character.isLowerCase(spaced.charAt(i + 1));
                if (prev != ' ' && (prevLowerOrDigit || (Character.isUpperCase(prev) && nextLower))) {
                    camel.append(' ');
                }
            }
            camel.append(c);
        }

        String[] words = camel.toString().trim().split("\\s+");
        StringBuilder out = new StringBuilder();
        for (String w : words) {
            if (w.isEmpty()) {
                continue;
            }
            if (out.length() > 0) {
                out.append(' ');
            }
            // Preserve intentional all-caps acronyms (HUD, API, RSA, etc.)
            if (w.length() >= 2 && w.equals(w.toUpperCase(Locale.ROOT)) && !w.equals(w.toLowerCase(Locale.ROOT))) {
                out.append(w);
            } else {
                out.append(Character.toUpperCase(w.charAt(0)));
                if (w.length() > 1) {
                    out.append(w.substring(1));
                }
            }
        }
        return out.toString();
    }
}
