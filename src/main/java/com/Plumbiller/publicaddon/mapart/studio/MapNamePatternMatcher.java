package com.Plumbiller.publicaddon.mapart.studio;

import com.Plumbiller.publicaddon.mapart.studio.MapGridAutoArranger.ArrangeResult;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioMapEntry;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MapNamePatternMatcher {
    public record DimEstimate(int width, int height, String reason) {
    }

    public record DetectedPattern(String pattern, String description) {
    }

    // Matches: <prefix><num1><non-alnum sep><num2><suffix> (greedy prefix so we grab the last 2 numbers)
    private static final Pattern FULL_TWO_NUM = Pattern.compile("^(.*?)(\\d+)([^\\p{Alnum}]+)(\\d+)([^\\d]*)$");
    // Matches: <prefix><letter><optional sep><num><suffix> (e.g. art_A1, art_B-2)
    private static final Pattern FULL_LETTER_NUM = Pattern.compile("^(.*?[^\\p{Alnum}]|)([A-Za-z])([^\\p{Alnum}]*)(\\d+)([^\\d]*)$");
    // Matches: <prefix><num><optional sep><letter><suffix> (e.g. art_1A, art_2-B)
    private static final Pattern FULL_NUM_LETTER = Pattern.compile("^(.*?)(\\d+)([^\\p{Alnum}]*)([A-Za-z])([^\\p{Alnum}].*|)$");
    // Matches: <prefix><single num><suffix>
    private static final Pattern FULL_SINGLE_NUM = Pattern.compile("^(.*?)(\\d+)([^\\d]*)$");
    private static final Pattern TOKEN_FINDER = Pattern.compile("\\{([^}]+)\\}|\\*");

    private MapNamePatternMatcher() {
    }

    private static final class Template2DStats {
        final String displayPrefix;
        final String sep;
        final String displaySuffix;
        final Set<UUID> coveredEntries = new HashSet<>();
        int totalMatches = 0;
        int minA = Integer.MAX_VALUE, maxA = Integer.MIN_VALUE;
        int minB = Integer.MAX_VALUE, maxB = Integer.MIN_VALUE;

        Template2DStats(String displayPrefix, String sep, String displaySuffix) {
            this.displayPrefix = displayPrefix;
            this.sep = sep;
            this.displaySuffix = displaySuffix;
        }

        void add(UUID entryId, int a, int b) {
            coveredEntries.add(entryId);
            totalMatches++;
            minA = Math.min(minA, a);
            maxA = Math.max(maxA, a);
            minB = Math.min(minB, b);
            maxB = Math.max(maxB, b);
        }

        int spanA() { return maxA >= minA ? (maxA - minA + 1) : 0; }
        int spanB() { return maxB >= minB ? (maxB - minB + 1) : 0; }
    }

    private static final class Template1DStats {
        final String displayPrefix;
        final String displaySuffix;
        final Set<UUID> coveredEntries = new HashSet<>();
        int totalMatches = 0;
        int minN = Integer.MAX_VALUE, maxN = Integer.MIN_VALUE;

        Template1DStats(String displayPrefix, String displaySuffix) {
            this.displayPrefix = displayPrefix;
            this.displaySuffix = displaySuffix;
        }

        void add(UUID entryId, int n) {
            coveredEntries.add(entryId);
            totalMatches++;
            minN = Math.min(minN, n);
            maxN = Math.max(maxN, n);
        }
    }

    private static Template2DStats findBest2DTemplate(List<StudioMapEntry> unique) {
        Map<String, Template2DStats> stats = new LinkedHashMap<>();
        for (StudioMapEntry e : unique) {
            Set<String> namesToScan = collectEntryNames(e);
            for (String name : namesToScan) {
                Matcher m = FULL_TWO_NUM.matcher(name);
                if (m.matches()) {
                    Integer a = parseCoordToken(m.group(2));
                    Integer b = parseCoordToken(m.group(4));
                    if (a != null && b != null) {
                        String p = m.group(1);
                        String sep = m.group(3);
                        String s = m.group(5);
                        String key = p.toLowerCase(Locale.ROOT) + "\u0000" + sep + "\u0000" + s.toLowerCase(Locale.ROOT);
                        stats.computeIfAbsent(key, k -> new Template2DStats(p, sep, s)).add(e.colorsId, a, b);
                        continue;
                    }
                }
                Matcher ml = FULL_LETTER_NUM.matcher(name);
                if (ml.matches()) {
                    Integer a = parseCoordToken(ml.group(2));
                    Integer b = parseCoordToken(ml.group(4));
                    if (a != null && b != null) {
                        String p = ml.group(1);
                        String sep = ml.group(3);
                        String s = ml.group(5);
                        String key = "LN\u0000" + p.toLowerCase(Locale.ROOT) + "\u0000" + sep + "\u0000" + s.toLowerCase(Locale.ROOT);
                        stats.computeIfAbsent(key, k -> new Template2DStats(p, sep, s)).add(e.colorsId, a, b);
                        continue;
                    }
                }
                Matcher mn = FULL_NUM_LETTER.matcher(name);
                if (mn.matches()) {
                    Integer a = parseCoordToken(mn.group(2));
                    Integer b = parseCoordToken(mn.group(4));
                    if (a != null && b != null) {
                        String p = mn.group(1);
                        String sep = mn.group(3);
                        String s = mn.group(5);
                        String key = "NL\u0000" + p.toLowerCase(Locale.ROOT) + "\u0000" + sep + "\u0000" + s.toLowerCase(Locale.ROOT);
                        stats.computeIfAbsent(key, k -> new Template2DStats(p, sep, s)).add(e.colorsId, a, b);
                    }
                }
            }
        }

        Template2DStats best = null;
        for (Template2DStats cand : stats.values()) {
            if (cand.coveredEntries.size() < 2)
                continue;
            if (cand.spanA() < 1 || cand.spanB() < 1 || cand.spanA() > 512 || cand.spanB() > 512)
                continue;
            if (best == null
                    || cand.coveredEntries.size() > best.coveredEntries.size()
                    || (cand.coveredEntries.size() == best.coveredEntries.size()
                            && cand.totalMatches > best.totalMatches)) {
                best = cand;
            }
        }
        return best;
    }

    private static Template1DStats findBest1DTemplate(List<StudioMapEntry> unique) {
        Map<String, Template1DStats> stats = new LinkedHashMap<>();
        for (StudioMapEntry e : unique) {
            Set<String> namesToScan = collectEntryNames(e);
            for (String name : namesToScan) {
                Matcher m = FULL_SINGLE_NUM.matcher(name);
                if (m.matches()) {
                    Integer val = parseCoordToken(m.group(2));
                    if (val != null) {
                        String p = m.group(1);
                        String s = m.group(3);
                        String key = p.toLowerCase(Locale.ROOT) + "\u0000" + s.toLowerCase(Locale.ROOT);
                        stats.computeIfAbsent(key, k -> new Template1DStats(p, s)).add(e.colorsId, val);
                    }
                }
            }
        }

        Template1DStats best = null;
        for (Template1DStats cand : stats.values()) {
            if (cand.coveredEntries.isEmpty())
                continue;
            if (best == null
                    || cand.coveredEntries.size() > best.coveredEntries.size()
                    || (cand.coveredEntries.size() == best.coveredEntries.size()
                            && cand.totalMatches > best.totalMatches)) {
                best = cand;
            }
        }
        return best;
    }

    public static DimEstimate estimateDimensions(List<StudioMapEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return new DimEstimate(1, 1, "No maps selected");
        }
        List<StudioMapEntry> unique = deduplicate(entries);
        int n = unique.size();
        if (n == 1) {
            return new DimEstimate(1, 1, "Single mapart (1x1)");
        }

        Template2DStats best2D = findBest2DTemplate(unique);
        if (best2D != null && best2D.coveredEntries.size() >= Math.max(2, (int) Math.ceil(n * 0.5))) {
            return new DimEstimate(best2D.spanA(), best2D.spanB(),
                    String.format("Detected %dx%d from map names (%d/%d entries)",
                            best2D.spanA(), best2D.spanB(), best2D.coveredEntries.size(), n));
        }

        int bestW = n;
        int bestH = 1;
        double bestRatio = Double.MAX_VALUE;
        int root = (int) Math.sqrt(n);
        for (int h = root; h >= 1; --h) {
            if (n % h == 0) {
                int w = n / h;
                double ratio = (double) w / h;
                if (ratio < bestRatio) {
                    bestRatio = ratio;
                    bestW = w;
                    bestH = h;
                }
                break;
            }
        }
        if (bestRatio <= 4.0) {
            return new DimEstimate(bestW, bestH,
                    String.format("Calculated %dx%d (exact factor of %d maps)", bestW, bestH, n));
        }

        int approxW = (int) Math.ceil(Math.sqrt(n));
        int approxH = (int) Math.ceil((double) n / approxW);
        return new DimEstimate(approxW, approxH,
                String.format("Estimated %dx%d for %d maps (adjust if needed)", approxW, approxH, n));
    }

    public static DetectedPattern detectPattern(List<StudioMapEntry> entries, int width, int height) {
        if (entries == null || entries.isEmpty()) {
            return new DetectedPattern("{N}", "No maps");
        }
        List<StudioMapEntry> unique = deduplicate(entries);
        int n = unique.size();

        Template2DStats best2D = findBest2DTemplate(unique);
        if (best2D != null && best2D.coveredEntries.size() >= Math.max(2, (int) Math.ceil(n * 0.5))) {
            String prefix = escapePatternLiteral(best2D.displayPrefix);
            String sep = escapePatternLiteral(best2D.sep);
            String suffix = escapePatternLiteral(best2D.displaySuffix);
            boolean swapXY = (best2D.spanA() == height && best2D.spanB() == width && width != height);
            String pat = swapXY
                    ? (prefix + "{Y}" + sep + "{X}" + suffix)
                    : (prefix + "{X}" + sep + "{Y}" + suffix);
            return new DetectedPattern(pat,
                    String.format("Detected 2D pattern (%d/%d entries)", best2D.coveredEntries.size(), n));
        }

        Template1DStats best1D = findBest1DTemplate(unique);
        if (best1D != null && best1D.coveredEntries.size() >= Math.max(1, (int) Math.ceil(n * 0.5))) {
            String prefix = escapePatternLiteral(best1D.displayPrefix);
            String suffix = escapePatternLiteral(best1D.displaySuffix);
            String pat = prefix + "{N}" + suffix;
            return new DetectedPattern(pat,
                    String.format("Detected 1D numbering (%d/%d entries)", best1D.coveredEntries.size(), n));
        }

        return new DetectedPattern("*{N}*", "Fallback wildcard numbering (edit pattern if needed)");
    }

    public static String swapAxesInPattern(String pattern) {
        if (pattern == null || pattern.isEmpty())
            return pattern;
        String out = pattern;
        if (out.contains("{X") || out.contains("{Y") || out.contains("{x") || out.contains("{y")) {
            out = out.replace("{X}", "\u0001").replace("{x}", "\u0001")
                    .replace("{X0}", "\u0002").replace("{x0}", "\u0002")
                    .replace("{X1}", "\u0003").replace("{x1}", "\u0003")
                    .replace("{Y}", "{X}").replace("{y}", "{X}")
                    .replace("{Y0}", "{X0}").replace("{y0}", "{X0}")
                    .replace("{Y1}", "{X1}").replace("{y1}", "{X1}")
                    .replace("\u0001", "{Y}").replace("\u0002", "{Y0}").replace("\u0003", "{Y1}");
            return out;
        }
        if (out.contains("{N_COL}") || out.contains("{n_col}")) {
            return out.replace("{N_COL}", "{N}").replace("{n_col}", "{N}");
        }
        if (out.contains("{N0_COL}") || out.contains("{n0_col}")) {
            return out.replace("{N0_COL}", "{N0}").replace("{n0_col}", "{N0}");
        }
        if (out.contains("{N1_COL}") || out.contains("{n1_col}")) {
            return out.replace("{N1_COL}", "{N1}").replace("{n1_col}", "{N1}");
        }
        if (out.contains("{N}") || out.contains("{n}")) {
            return out.replace("{N}", "{N_COL}").replace("{n}", "{N_COL}");
        }
        if (out.contains("{N0}") || out.contains("{n0}")) {
            return out.replace("{N0}", "{N0_COL}").replace("{n0}", "{N0_COL}");
        }
        if (out.contains("{N1}") || out.contains("{n1}")) {
            return out.replace("{N1}", "{N1_COL}").replace("{n1}", "{N1_COL}");
        }
        return out;
    }

    /**
     * applyPattern, plus the shared pictures the selection lacks. A picture several artworks use (a plain black tile)
     * is listed under one name only, so a selection of "all the earth_ maps" easily misses it. Any known picture with
     * several names whose name fits the pattern fills the cells it is named for. It never moves or drops a selected map.
     */
    public static ArrangeResult applyPattern(List<StudioMapEntry> entries, int width, int height, String rawPattern,
            Collection<StudioMapEntry> known) {
        ArrangeResult selectedOnly = applyPattern(entries, width, height, rawPattern);
        if (known == null || selectedOnly.placedCount() == 0 || rawPattern.contains("*"))
            return selectedOnly;
        Set<UUID> selected = new HashSet<>();
        for (StudioMapEntry e : entries) {
            if (e != null)
                selected.add(e.colorsId);
        }
        List<StudioMapEntry> all = new ArrayList<>(entries);
        for (StudioMapEntry e : known) {
            if (e.knownNames.size() > 1 && !selected.contains(e.colorsId))
                all.add(e);
        }
        if (all.size() == entries.size())
            return selectedOnly;
        Set<UUID> used = new HashSet<>();
        for (GridCell[] row : applyPattern(all, width, height, rawPattern).grid()) {
            for (GridCell cell : row) {
                if (cell != null)
                    used.add(cell.colorsId());
            }
        }
        all.removeIf(e -> e != null && !selected.contains(e.colorsId) && !used.contains(e.colorsId));
        ArrangeResult filled = applyPattern(all, width, height, rawPattern);
        for (int r = 0; r < selectedOnly.grid().length; ++r) {
            for (int c = 0; c < selectedOnly.grid()[r].length; ++c) {
                GridCell before = selectedOnly.grid()[r][c];
                GridCell after = filled.grid()[r][c];
                if (before != null && (after == null || !before.colorsId().equals(after.colorsId())))
                    return selectedOnly;
            }
        }
        return filled;
    }

    public static ArrangeResult applyPattern(List<StudioMapEntry> entries, int width, int height, String rawPattern) {
        int w = Math.max(1, Math.min(512, width));
        int h = Math.max(1, Math.min(512, height));
        GridCell[][] grid = new GridCell[h][w];
        if (entries == null || entries.isEmpty()) {
            return new ArrangeResult(w, h, grid, 0, 0, 0, "No maps selected");
        }
        List<StudioMapEntry> unique = deduplicate(entries);
        int totalEntries = unique.size();
        if (rawPattern == null || rawPattern.isBlank()) {
            return new ArrangeResult(w, h, grid, 0, totalEntries, 0, "Enter a pattern like name_{X}_{Y} or name_{N}");
        }

        boolean hasWildcard = rawPattern.contains("*");
        List<String> groupTokens = new ArrayList<>();
        StringBuilder regex = new StringBuilder("^");
        Matcher m = TOKEN_FINDER.matcher(rawPattern);
        int lastEnd = 0;
        boolean firstWildcardCaptured = false;
        int leadingWildcardGroup = -1;
        int nextGroupIndex = 1;

        while (m.find()) {
            if (m.start() > lastEnd) {
                regex.append(Pattern.quote(rawPattern.substring(lastEnd, m.start())));
            }
            String full = m.group(0);
            if ("*".equals(full)) {
                if (!firstWildcardCaptured && groupTokens.isEmpty()) {
                    firstWildcardCaptured = true;
                    leadingWildcardGroup = nextGroupIndex++;
                    regex.append("(.*?)");
                } else {
                    regex.append(".*?");
                }
            } else {
                String tok = m.group(1).trim().toUpperCase(Locale.ROOT);
                switch (tok) {
                    case "X", "X0", "X1", "Y", "Y0", "Y1" -> {
                        groupTokens.add(tok);
                        nextGroupIndex++;
                        regex.append("(-?\\d+|[A-Za-z])");
                    }
                    case "N", "N0", "N1", "N_COL", "N0_COL", "N1_COL" -> {
                        groupTokens.add(tok);
                        nextGroupIndex++;
                        regex.append("(-?\\d+)");
                    }
                    default -> regex.append(Pattern.quote(full));
                }
            }
            lastEnd = m.end();
        }
        if (lastEnd < rawPattern.length()) {
            regex.append(Pattern.quote(rawPattern.substring(lastEnd)));
        }
        regex.append("$");

        if (groupTokens.isEmpty()) {
            return new ArrangeResult(w, h, grid, 0, totalEntries, 0,
                    "Add {X}/{Y} or {N} tokens to the pattern");
        }

        Pattern compiled;
        try {
            compiled = Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE);
        } catch (Exception e) {
            return new ArrangeResult(w, h, grid, 0, totalEntries, 0, "Invalid pattern syntax");
        }

        record ParsedMatch(StudioMapEntry entry, String name, String leadPrefix,
                Integer rawX, String tokX, Integer rawY, String tokY,
                Integer rawN, String tokN) {
        }

        List<ParsedMatch> uniqueMatches = new ArrayList<>();
        List<ParsedMatch> sharedMatches = new ArrayList<>();
        Map<String, Integer> leadPrefixVotes = new HashMap<>();

        for (StudioMapEntry entry : unique) {
            List<ParsedMatch> entryMatches = new ArrayList<>();
            for (String candidate : collectEntryNames(entry)) {
                Matcher cm = compiled.matcher(candidate);
                if (!cm.matches())
                    continue;
                String lead = leadingWildcardGroup > 0 ? cm.group(leadingWildcardGroup).toLowerCase(Locale.ROOT) : "";
                Integer rx = null, ry = null, rn = null;
                String tx = null, ty = null, tn = null;
                boolean ok = true;
                int gOffset = (leadingWildcardGroup > 0) ? 2 : 1;
                for (int g = 0; g < groupTokens.size(); ++g) {
                    String tok = groupTokens.get(g);
                    String valStr = cm.group(g + gOffset);
                    Integer val = parseCoordToken(valStr);
                    if (val == null) {
                        ok = false;
                        break;
                    }
                    if (tok.startsWith("X")) {
                        rx = val;
                        tx = tok;
                    } else if (tok.startsWith("Y")) {
                        ry = val;
                        ty = tok;
                    } else if (tok.startsWith("N")) {
                        rn = val;
                        tn = tok;
                    }
                }
                if (ok) {
                    entryMatches.add(new ParsedMatch(entry, cm.group(0), lead, rx, tx, ry, ty, rn, tn));
                }
            }
            if (entryMatches.size() == 1) {
                ParsedMatch pm = entryMatches.getFirst();
                uniqueMatches.add(pm);
                if (leadingWildcardGroup > 0) {
                    leadPrefixVotes.merge(pm.leadPrefix(), 1, Integer::sum);
                }
            } else if (entryMatches.size() > 1) {
                sharedMatches.addAll(entryMatches);
            }
        }

        // If a leading wildcard was used, prefer the dominant prefix learned from unique artwork tiles
        // so shared tiles (e.g. solid black corners used in multiple maparts) don't bring in other maparts' aliases.
        String dominantLeadPrefix = null;
        if (hasWildcard && leadingWildcardGroup > 0 && !leadPrefixVotes.isEmpty()) {
            int bestVotes = 0;
            for (var e : leadPrefixVotes.entrySet()) {
                if (e.getValue() > bestVotes) {
                    bestVotes = e.getValue();
                    dominantLeadPrefix = e.getKey();
                }
            }
        }

        List<ParsedMatch> filteredShared = new ArrayList<>();
        if (dominantLeadPrefix != null) {
            for (ParsedMatch pm : sharedMatches) {
                if (dominantLeadPrefix.equals(pm.leadPrefix())) {
                    filteredShared.add(pm);
                }
            }
            if (filteredShared.isEmpty()) {
                filteredShared.addAll(sharedMatches);
            }
        } else {
            filteredShared.addAll(sharedMatches);
        }

        // Compute min coordinate bases from unique + filtered shared matches
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minN = Integer.MAX_VALUE;
        for (ParsedMatch pm : uniqueMatches) {
            if (pm.rawX() != null) minX = Math.min(minX, pm.rawX());
            if (pm.rawY() != null) minY = Math.min(minY, pm.rawY());
            if (pm.rawN() != null) minN = Math.min(minN, pm.rawN());
        }
        for (ParsedMatch pm : filteredShared) {
            if (pm.rawX() != null) minX = Math.min(minX, pm.rawX());
            if (pm.rawY() != null) minY = Math.min(minY, pm.rawY());
            if (pm.rawN() != null) minN = Math.min(minN, pm.rawN());
        }

        int baseX = (minX == Integer.MAX_VALUE) ? 0 : minX;
        int baseY = (minY == Integer.MAX_VALUE) ? 0 : minY;
        int baseN = (minN == Integer.MAX_VALUE) ? 0 : (minN == 0 ? 0 : (minN == 1 ? 1 : minN));

        int placed = 0;
        // Pass 1: place unique artwork tiles first
        for (ParsedMatch pm : uniqueMatches) {
            int[] rc = resolveRowCol(pm.rawX(), pm.tokX(), pm.rawY(), pm.tokY(), pm.rawN(), pm.tokN(),
                    w, h, baseX, baseY, baseN);
            if (rc != null && grid[rc[0]][rc[1]] == null) {
                grid[rc[0]][rc[1]] = new GridCell(pm.entry().colorsId, 0, pm.name(), pm.entry().getPrimaryMapId());
                placed++;
            }
        }
        // Pass 2: fill remaining empty slots with shared/multi-name tiles
        for (ParsedMatch pm : filteredShared) {
            int[] rc = resolveRowCol(pm.rawX(), pm.tokX(), pm.rawY(), pm.tokY(), pm.rawN(), pm.tokN(),
                    w, h, baseX, baseY, baseN);
            if (rc != null && grid[rc[0]][rc[1]] == null) {
                grid[rc[0]][rc[1]] = new GridCell(pm.entry().colorsId, 0, pm.name(), pm.entry().getPrimaryMapId());
                placed++;
            }
        }

        int targetCells = Math.max(totalEntries, Math.min(w * h, uniqueMatches.size() + filteredShared.size()));
        int unplaced = Math.max(0, targetCells - placed);
        int pct = targetCells > 0 ? Math.min(100, (int) Math.round(placed * 100.0 / targetCells)) : 0;
        String summary = String.format("%dx%d by name pattern (%d/%d placed)", w, h, placed, targetCells);
        if (placed > 0 && groupTokens.size() == 2 && !hasWildcard) {
            summary += describeEmptyCells(grid, rawPattern, baseX, baseY);
        }
        return new ArrangeResult(w, h, grid, placed, unplaced, pct, summary);
    }

    /** Names the cells no known map fits, e.g. ", 10 empty: art_29_17, art_29_18, ..."; "" when the grid is full. */
    private static String describeEmptyCells(GridCell[][] grid, String pattern, int baseX, int baseY) {
        int empty = 0;
        StringBuilder names = new StringBuilder();
        for (int c = 0; c < grid[0].length; ++c) {
            for (int r = 0; r < grid.length; ++r) {
                if (grid[r][c] != null)
                    continue;
                if (++empty <= 3) {
                    names.append(empty == 1 ? "" : ", ").append(pattern
                            .replaceAll("(?i)\\{X0?}", String.valueOf(c + (pattern.matches("(?i).*\\{X0}.*") ? 0 : baseX)))
                            .replaceAll("(?i)\\{Y0?}", String.valueOf(r + (pattern.matches("(?i).*\\{Y0}.*") ? 0 : baseY)))
                            .replaceAll("(?i)\\{X1}", String.valueOf(c + 1))
                            .replaceAll("(?i)\\{Y1}", String.valueOf(r + 1)));
                }
            }
        }
        return empty == 0 ? "" : ", " + empty + " empty: " + names + (empty > 3 ? ", ..." : "");
    }

    private static int[] resolveRowCol(Integer rawX, String tokX, Integer rawY, String tokY,
            Integer rawN, String tokN, int w, int h, int baseX, int baseY, int baseN) {
        int col;
        int row;
        if (rawN != null && tokN != null) {
            int b = tokN.contains("0") ? 0 : (tokN.contains("1") ? 1 : baseN);
            int idx = rawN - b;
            if (idx < 0)
                return null;
            if (tokN.endsWith("_COL")) {
                col = idx / h;
                row = idx % h;
            } else {
                col = idx % w;
                row = idx / w;
            }
        } else {
            if (rawX != null && tokX != null) {
                int bx = "X0".equals(tokX) ? 0 : ("X1".equals(tokX) ? 1 : baseX);
                col = rawX - bx;
            } else {
                col = 0;
            }
            if (rawY != null && tokY != null) {
                int by = "Y0".equals(tokY) ? 0 : ("Y1".equals(tokY) ? 1 : baseY);
                row = rawY - by;
            } else {
                row = 0;
            }
        }
        if (col >= 0 && col < w && row >= 0 && row < h) {
            return new int[] { row, col };
        }
        return null;
    }

    private static Set<String> collectEntryNames(StudioMapEntry entry) {
        Set<String> out = new HashSet<>();
        for (String n : entry.knownNames) {
            if (n != null && !n.isBlank()) {
                out.add(n.trim());
            }
        }
        if (out.isEmpty()) {
            String primary = entry.getPrimaryName();
            if (primary != null && !primary.isBlank()) {
                out.add(primary.trim());
            }
        }
        return out;
    }

    private static Integer parseCoordToken(String raw) {
        if (raw == null || raw.isEmpty())
            return null;
        if (raw.length() == 1 && Character.isLetter(raw.charAt(0))) {
            return Character.toUpperCase(raw.charAt(0)) - 'A';
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static List<StudioMapEntry> deduplicate(List<StudioMapEntry> entries) {
        Map<UUID, StudioMapEntry> map = new LinkedHashMap<>();
        for (StudioMapEntry e : entries) {
            if (e != null && e.colorsId != null) {
                map.putIfAbsent(e.colorsId, e);
            }
        }
        return new ArrayList<>(map.values());
    }

    private static String escapePatternLiteral(String s) {
        if (s == null || s.isEmpty())
            return "";
        return s.replace("*", "");
    }
}
