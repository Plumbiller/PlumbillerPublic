package com.Plumbiller.publicaddon.mapart.studio;

import com.Plumbiller.publicaddon.mapart.studio.MapGridAutoArranger.ArrangeResult;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioMapEntry;
import java.util.ArrayList;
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

    private static final Pattern TWO_NUM_SEP = Pattern.compile("^(\\d+)([^\\p{Alnum}]+)(\\d+)$");
    private static final Pattern LETTER_NUM = Pattern.compile("^([A-Za-z])([^\\p{Alnum}]*)(\\d+)$");
    private static final Pattern NUM_LETTER = Pattern.compile("^(\\d+)([^\\p{Alnum}]*)([A-Za-z])$");
    private static final Pattern SINGLE_NUM = Pattern.compile("^(\\d+)$");
    private static final Pattern TOKEN_FINDER = Pattern.compile("\\{([^}]+)\\}|\\*");

    private MapNamePatternMatcher() {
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

        List<String> names = collectNames(unique);
        String[] affixes = commonAffixes(names);
        String prefix = affixes[0];
        String suffix = affixes[1];

        TwoDimScan scan = scanTwoDim(names, prefix, suffix);
        if (scan != null && scan.matched >= Math.max(2, (int) Math.ceil(n * 0.65))
                && scan.spanA >= 1 && scan.spanB >= 1 && scan.spanA <= 512 && scan.spanB <= 512) {
            return new DimEstimate(scan.spanA, scan.spanB,
                    String.format("Detected %dx%d from map names (%d/%d matched)", scan.spanA, scan.spanB, scan.matched, n));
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
        List<String> names = collectNames(unique);
        String[] affixes = commonAffixes(names);
        String prefix = escapePatternLiteral(affixes[0]);
        String suffix = escapePatternLiteral(affixes[1]);

        TwoDimScan scan = scanTwoDim(names, affixes[0], affixes[1]);
        if (scan != null && scan.matched >= Math.max(2, (int) Math.ceil(n * 0.6))) {
            String sep = escapePatternLiteral(scan.sep);
            boolean swapXY = (scan.spanA == height && scan.spanB == width && width != height);
            String pat = swapXY
                    ? (prefix + "{Y}" + sep + "{X}" + suffix)
                    : (prefix + "{X}" + sep + "{Y}" + suffix);
            return new DetectedPattern(pat, String.format("Detected 2D name coordinates (%d/%d)", scan.matched, n));
        }

        int singleMatches = 0;
        for (String name : names) {
            String mid = middlePart(name, affixes[0], affixes[1]);
            if (SINGLE_NUM.matcher(mid).matches()) {
                singleMatches++;
            }
        }
        if (singleMatches >= Math.max(1, (int) Math.ceil(n * 0.6))) {
            String pat = prefix + "{N}" + suffix;
            return new DetectedPattern(pat, String.format("Detected 1D numbering (%d/%d)", singleMatches, n));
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

    public static ArrangeResult applyPattern(List<StudioMapEntry> entries, int width, int height, String rawPattern) {
        int w = Math.max(1, Math.min(512, width));
        int h = Math.max(1, Math.min(512, height));
        GridCell[][] grid = new GridCell[h][w];
        if (entries == null || entries.isEmpty()) {
            return new ArrangeResult(w, h, grid, 0, 0, 0, "No maps selected");
        }
        List<StudioMapEntry> unique = deduplicate(entries);
        int total = unique.size();
        if (rawPattern == null || rawPattern.isBlank()) {
            return new ArrangeResult(w, h, grid, 0, total, 0, "Enter a pattern like name_{X}_{Y} or name_{N}");
        }

        List<String> groupTokens = new ArrayList<>();
        StringBuilder regex = new StringBuilder("^");
        Matcher m = TOKEN_FINDER.matcher(rawPattern);
        int lastEnd = 0;
        while (m.find()) {
            if (m.start() > lastEnd) {
                regex.append(Pattern.quote(rawPattern.substring(lastEnd, m.start())));
            }
            String full = m.group(0);
            if ("*".equals(full)) {
                regex.append(".*?");
            } else {
                String tok = m.group(1).trim().toUpperCase(Locale.ROOT);
                switch (tok) {
                    case "X", "X0", "X1", "Y", "Y0", "Y1" -> {
                        groupTokens.add(tok);
                        regex.append("(-?\\d+|[A-Za-z])");
                    }
                    case "N", "N0", "N1", "N_COL", "N0_COL", "N1_COL" -> {
                        groupTokens.add(tok);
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
            return new ArrangeResult(w, h, grid, 0, total, 0,
                    "Add {X}/{Y} or {N} tokens to the pattern");
        }

        Pattern compiled;
        try {
            compiled = Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE);
        } catch (Exception e) {
            return new ArrangeResult(w, h, grid, 0, total, 0, "Invalid pattern syntax");
        }

        record ParsedEntry(StudioMapEntry entry, String name, Integer rawX, String tokX, Integer rawY, String tokY,
                Integer rawN, String tokN) {
        }

        List<ParsedEntry> parsed = new ArrayList<>(total);
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minN = Integer.MAX_VALUE;

        int slots = 0;
        for (StudioMapEntry entry : unique) {
            // An entry stands for every map with these pixels, so it fills one cell per matching name.
            List<Matcher> matches = new ArrayList<>();
            for (String candidate : entry.knownNames) {
                if (candidate == null || candidate.isBlank())
                    continue;
                Matcher cm = compiled.matcher(candidate.trim());
                if (cm.matches()) {
                    matches.add(cm);
                }
            }
            if (matches.isEmpty()) {
                Matcher cm = compiled.matcher(entry.getPrimaryName().trim());
                if (cm.matches()) {
                    matches.add(cm);
                }
            }
            slots += Math.max(1, matches.size());
            for (Matcher matched : matches) {
                Integer rx = null, ry = null, rn = null;
                String tx = null, ty = null, tn = null;
                boolean ok = true;
                for (int g = 0; g < groupTokens.size(); ++g) {
                    String tok = groupTokens.get(g);
                    String valStr = matched.group(g + 1);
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
                if (!ok)
                    continue;
                if (rx != null)
                    minX = Math.min(minX, rx);
                if (ry != null)
                    minY = Math.min(minY, ry);
                if (rn != null)
                    minN = Math.min(minN, rn);
                parsed.add(new ParsedEntry(entry, matched.group(0), rx, tx, ry, ty, rn, tn));
            }
        }
        total = Math.max(total, slots);

        int placed = 0;
        int baseX = (minX == Integer.MAX_VALUE) ? 0 : minX;
        int baseY = (minY == Integer.MAX_VALUE) ? 0 : minY;
        int baseN = (minN == Integer.MAX_VALUE) ? 0 : (minN == 0 ? 0 : (minN == 1 ? 1 : minN));

        for (ParsedEntry pe : parsed) {
            int col = -1;
            int row = -1;
            if (pe.rawN() != null && pe.tokN() != null) {
                int b = pe.tokN().contains("0") ? 0 : (pe.tokN().contains("1") ? 1 : baseN);
                int idx = pe.rawN() - b;
                if (idx < 0)
                    continue;
                if (pe.tokN().endsWith("_COL")) {
                    col = idx / h;
                    row = idx % h;
                } else {
                    col = idx % w;
                    row = idx / w;
                }
            } else {
                if (pe.rawX() != null && pe.tokX() != null) {
                    int bx = "X0".equals(pe.tokX()) ? 0 : ("X1".equals(pe.tokX()) ? 1 : baseX);
                    col = pe.rawX() - bx;
                } else {
                    col = 0;
                }
                if (pe.rawY() != null && pe.tokY() != null) {
                    int by = "Y0".equals(pe.tokY()) ? 0 : ("Y1".equals(pe.tokY()) ? 1 : baseY);
                    row = pe.rawY() - by;
                } else {
                    row = 0;
                }
            }
            if (col >= 0 && col < w && row >= 0 && row < h && grid[row][col] == null) {
                grid[row][col] = new GridCell(pe.entry().colorsId, 0, pe.name(),
                        pe.entry().getPrimaryMapId());
                placed++;
            }
        }

        int unplaced = Math.max(0, total - placed);
        int pct = total > 0 ? Math.min(100, (int) Math.round(placed * 100.0 / total)) : 0;
        String summary = String.format("%dx%d by name pattern (%d/%d placed)", w, h, placed, total);
        return new ArrangeResult(w, h, grid, placed, unplaced, pct, summary);
    }

    private record TwoDimScan(int spanA, int spanB, String sep, int matched) {
    }

    private static TwoDimScan scanTwoDim(List<String> names, String prefix, String suffix) {
        Map<String, List<int[]>> bySep = new HashMap<>();
        for (String name : names) {
            String mid = middlePart(name, prefix, suffix);
            if (mid.isEmpty())
                continue;
            Matcher m = TWO_NUM_SEP.matcher(mid);
            if (m.matches()) {
                Integer a = parseCoordToken(m.group(1));
                Integer b = parseCoordToken(m.group(3));
                if (a != null && b != null) {
                    bySep.computeIfAbsent(m.group(2), k -> new ArrayList<>()).add(new int[] { a, b });
                    continue;
                }
            }
            Matcher ml = LETTER_NUM.matcher(mid);
            if (ml.matches()) {
                Integer a = parseCoordToken(ml.group(1));
                Integer b = parseCoordToken(ml.group(3));
                if (a != null && b != null) {
                    bySep.computeIfAbsent(ml.group(2), k -> new ArrayList<>()).add(new int[] { a, b });
                    continue;
                }
            }
            Matcher mn = NUM_LETTER.matcher(mid);
            if (mn.matches()) {
                Integer a = parseCoordToken(mn.group(1));
                Integer b = parseCoordToken(mn.group(3));
                if (a != null && b != null) {
                    bySep.computeIfAbsent(mn.group(2), k -> new ArrayList<>()).add(new int[] { a, b });
                    continue;
                }
            }
            if (mid.length() == 2 && Character.isDigit(mid.charAt(0)) && Character.isDigit(mid.charAt(1))) {
                bySep.computeIfAbsent("", k -> new ArrayList<>())
                        .add(new int[] { mid.charAt(0) - '0', mid.charAt(1) - '0' });
            }
        }

        TwoDimScan best = null;
        for (var entry : bySep.entrySet()) {
            List<int[]> pts = entry.getValue();
            if (pts.size() < 2)
                continue;
            int minA = Integer.MAX_VALUE, maxA = Integer.MIN_VALUE;
            int minB = Integer.MAX_VALUE, maxB = Integer.MIN_VALUE;
            for (int[] p : pts) {
                minA = Math.min(minA, p[0]);
                maxA = Math.max(maxA, p[0]);
                minB = Math.min(minB, p[1]);
                maxB = Math.max(maxB, p[1]);
            }
            int spanA = maxA - minA + 1;
            int spanB = maxB - minB + 1;
            if ("".equals(entry.getKey()) && (spanA <= 1 || spanB <= 1)) {
                continue;
            }
            if (best == null || pts.size() > best.matched()) {
                best = new TwoDimScan(spanA, spanB, entry.getKey(), pts.size());
            }
        }
        return best;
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

    private static final Pattern COORD_TOKEN = Pattern.compile("(?<![A-Za-z])[A-Za-z]?\\d+[A-Za-z]?(?![A-Za-z])");

    /** A name with its coordinate tokens (12, A3, 4b) replaced, so all tiles of one art share it. */
    private static String nameStem(String name) {
        return COORD_TOKEN.matcher(name).replaceAll("#");
    }

    private static List<String> collectNames(List<StudioMapEntry> entries) {
        // Maps with identical pixels share one entry that carries every name it was seen under. For the plain
        // background tiles of a large mapart those are several positions of the same art, but a common tile
        // (e.g. all black) can also carry names from other arts. Use every name that shares the dominant name
        // stem of the selection, so repeated tiles count for each position and foreign names are ignored.
        Map<String, Integer> stemVotes = new HashMap<>();
        for (StudioMapEntry e : entries) {
            Set<String> stems = new HashSet<>();
            for (String n : e.knownNames) {
                if (n != null && !n.isBlank())
                    stems.add(nameStem(n.trim()));
            }
            for (String st : stems)
                stemVotes.merge(st, 1, Integer::sum);
        }
        String dominant = null;
        int best = 0;
        for (Map.Entry<String, Integer> v : stemVotes.entrySet()) {
            if (v.getValue() > best) {
                best = v.getValue();
                dominant = v.getKey();
            }
        }
        boolean useStem = dominant != null && best >= Math.max(2, (int) Math.ceil(entries.size() * 0.6));

        List<String> out = new ArrayList<>(entries.size());
        for (StudioMapEntry e : entries) {
            boolean any = false;
            if (useStem) {
                for (String n : e.knownNames) {
                    if (n != null && !n.isBlank() && dominant.equals(nameStem(n.trim()))) {
                        out.add(n.trim());
                        any = true;
                    }
                }
            }
            if (!any) {
                out.add(e.getPrimaryName().trim());
            }
        }
        return out;
    }

    private static String[] commonAffixes(List<String> names) {
        if (names.isEmpty())
            return new String[] { "", "" };
        String first = names.getFirst();
        int pref = first.length();
        for (int i = 1; i < names.size(); ++i) {
            String s = names.get(i);
            int lim = Math.min(pref, s.length());
            int k = 0;
            while (k < lim && first.charAt(k) == s.charAt(k)) {
                ++k;
            }
            pref = k;
        }
        // Never slice through the middle of a number
        while (pref > 0 && Character.isDigit(first.charAt(pref - 1))) {
            --pref;
        }
        // If all remaining suffixes start with a single letter+digit coord, don't eat the letter
        int suf = first.length() - pref;
        for (int i = 1; i < names.size(); ++i) {
            String s = names.get(i);
            int maxS = Math.min(suf, s.length() - pref);
            int k = 0;
            while (k < maxS && first.charAt(first.length() - 1 - k) == s.charAt(s.length() - 1 - k)) {
                ++k;
            }
            suf = k;
        }
        while (suf > 0 && Character.isDigit(first.charAt(first.length() - suf))) {
            --suf;
        }
        String p = first.substring(0, pref);
        String sf = suf > 0 ? first.substring(first.length() - suf) : "";
        return new String[] { p, sf };
    }

    private static String middlePart(String name, String prefix, String suffix) {
        int start = Math.min(prefix.length(), name.length());
        int end = Math.max(start, name.length() - suffix.length());
        return name.substring(start, end);
    }

    private static String escapePatternLiteral(String s) {
        if (s == null || s.isEmpty())
            return "";
        return s.replace("*", "");
    }
}
