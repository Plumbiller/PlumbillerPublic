package com.Plumbiller.publicaddon.mapart;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

public final class MapRelationUtils {
    public record RelatedMapsData(int prefixLen, int suffixLen, List<Integer> slots) {
    }

    private static final String SMALL_CAPITALS = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘꞯʀꜱᴛᴜᴠᴡxʏᴢ";
    private static final int MAX_MEMOIZED_NAMES = 1 << 15;
    private static final ConcurrentHashMap<String, String> namesWithoutArtist = new ConcurrentHashMap<>();

    private static final String attribPrefixRegex = "(?:made|drawn|art|created|recreated|mapped|map)";
    private static final String byAttribRegex = "(?:(?:" + attribPrefixRegex + ")\\s+by|(?<!\\smade\\s)(?<!\\sdrawn\\s)(?<!\\sart\\s)"
            + "(?<!\\screated\\s)(?<!\\srecreated\\s)(?<!\\smapped\\s)(?<!\\smap\\s)by)(?>:?)(?![\\p{L}\\p{N}_])";
    private static final String attribRegex = "(?:(?<=\\s)(?:" + byAttribRegex + "|-(?:\\s*" + byAttribRegex + ")?))";
    private static final String posStrRegex = "(?:\\d+(?:[^0-9]+\\d+)?|\\p{L}\\d+|(?<!\\p{L})(?:TL|TR|BL|BR|ML|MR|MM|TM|BM|NW|NE|SW|SE|"
            + "[┌┍┎┏╒╓╔╭⌈⌜⎡⸢┐┑┒┓╕╖╗╮⌉⌝⎤⸣└┕┖┗╘╙╚╰⌊⌞⎣⸤┘┙┚┛╛╜╝╯⌋⌟⎦⸥])(?!\\p{L}))";
    private static final String nameRegex = "(?:\\s*(?>(?=[^\\s,&/]*[\\p{L}_])[^\\s,&/]+)\\s*)";
    private static final String nameSep = "(?:,|,?\\s*&|,?\\s*and|/)";
    private static final String nameListRegex = nameRegex + "(?:" + nameSep + nameRegex + ")*";
    private static final Pattern artistAfterPosPattern = Pattern.compile(
            "^(.*?(?:" + posStrRegex + ").*?)" + attribRegex + nameListRegex + "(.*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern artistBeforePosPattern = Pattern.compile(
            "^(.*)" + attribRegex + nameListRegex + "(.*?(?:" + posStrRegex + ").*)$", Pattern.CASE_INSENSITIVE);

    private MapRelationUtils() {
    }

    public static String canonicalName(String name) {
        if (name.chars().allMatch(c -> c < 0x80))
            return name;
        String nfkc = Normalizer.normalize(name, Normalizer.Form.NFKC);
        StringBuilder ascii = null;
        for (int i = 0; i < nfkc.length();) {
            int cp = nfkc.codePointAt(i);
            int digit = cp > '9' ? Character.digit(cp, 10) : -1;
            int letter = cp < 0x80 ? -1 : SMALL_CAPITALS.indexOf(cp);
            int plain = digit != -1 ? '0' + digit : letter != -1 ? 'a' + letter : -1;
            if (plain != -1 && ascii == null)
                ascii = new StringBuilder(nfkc.length()).append(nfkc, 0, i);
            if (ascii != null)
                ascii.appendCodePoint(plain != -1 ? plain : cp);
            i += Character.charCount(cp);
        }
        return ascii == null ? nfkc : ascii.toString();
    }

    public static int commonPrefixLen(String a, String b) {
        int i = 0;
        while (i < a.length() && i < b.length() && a.charAt(i) == b.charAt(i))
            ++i;
        if (i > 0 && Character.isHighSurrogate(a.charAt(i - 1)))
            --i;
        return i;
    }

    public static int commonSuffixLen(String a, String b) {
        int i = 0;
        while (a.length() - i > 0 && b.length() - i > 0
                && a.charAt(a.length() - i - 1) == b.charAt(b.length() - i - 1))
            ++i;
        if (i > 0 && Character.isLowSurrogate(a.charAt(a.length() - i)))
            --i;
        return i;
    }

    public static String asWritten(String raw, String cut) {
        String canonical = canonicalName(raw);
        if (canonical.equals(raw))
            return cut;
        int head = commonPrefixLen(cut, canonical);
        int tail = Math.min(commonSuffixLen(cut, canonical), cut.length() - head);
        String cutHead = cut.substring(0, head);
        String cutTail = cut.substring(cut.length() - tail);
        int[] bounds = IntStream.rangeClosed(0, raw.codePointCount(0, raw.length()))
                .map(i -> raw.offsetByCodePoints(0, i)).toArray();
        String rawHead = Arrays.stream(bounds).mapToObj(end -> raw.substring(0, end))
                .filter(piece -> canonicalName(piece).equals(cutHead)).findFirst().orElse(cutHead);
        String rawTail = IntStream.iterate(bounds.length - 1, i -> i >= 0, i -> i - 1)
                .mapToObj(i -> raw.substring(bounds[i]))
                .filter(piece -> canonicalName(piece).equals(cutTail)).findFirst().orElse(cutTail);
        return rawHead + cut.substring(head, cut.length() - tail) + rawTail;
    }

    private static <V> V memoized(ConcurrentHashMap<String, V> memo, String name, Function<String, V> parse) {
        V cached = memo.get(name);
        if (cached != null)
            return cached;
        if (memo.size() >= MAX_MEMOIZED_NAMES)
            memo.clear();
        V parsed = parse.apply(name);
        memo.put(name, parsed);
        return parsed;
    }

    public static int get2dPosCut(String pos) {
        int cut = 0;
        while (cut < pos.length() && pos.charAt(cut) >= 'A' && pos.charAt(cut) <= 'Z')
            ++cut;
        if (cut == 0 || cut == pos.length())
            return -1;
        return pos.chars().skip(cut).allMatch(c -> c >= '0' && c <= '9') ? cut : -1;
    }

    private static String normalizeCornerGlyphs(String pos) {
        StringBuilder normalized = null;
        for (int i = 0; i < pos.length(); ++i) {
            String corner = switch (pos.charAt(i)) {
                case '┌', '┍', '┎', '┏', '╒', '╓', '╔', '╭', '⌈', '⌜', '⎡', '⸢' -> "TL";
                case '┐', '┑', '┒', '┓', '╕', '╖', '╗', '╮', '⌉', '⌝', '⎤', '⸣' -> "TR";
                case '└', '┕', '┖', '┗', '╘', '╙', '╚', '╰', '⌊', '⌞', '⎣', '⸤' -> "BL";
                case '┘', '┙', '┚', '┛', '╛', '╜', '╝', '╯', '⌋', '⌟', '⎦', '⸥' -> "BR";
                default -> null;
            };
            if (corner == null) {
                if (normalized != null)
                    normalized.append(pos.charAt(i));
            } else {
                if (normalized == null)
                    normalized = new StringBuilder(pos.length() + 1).append(pos, 0, i);
                normalized.append(corner);
            }
        }
        return normalized == null ? pos : normalized.toString();
    }

    public static String simplifyPosStr(String pos) {
        pos = Normalizer.normalize(pos, Normalizer.Form.NFKD).toUpperCase();
        pos = normalizeCornerGlyphs(pos);
        pos = pos.replaceAll("[^-\\p{IsAlphabetic}\\p{IsDigit}]+", " ").trim().replaceAll("\\s+", " ");
        pos = switch (pos) {
            case "NW" -> "TL";
            case "NE" -> "TR";
            case "SW" -> "BL";
            case "SE" -> "BR";
            default -> pos;
        };
        pos = pos.replaceAll("(?<=[\\d\\p{L}])-(?=\\d)", " ");
        pos = pos.replace("TOP", "T").replace("BOTTOM", "B").replace("LEFT", "L").replace("RIGHT", "R").replace("MIDDLE",
                "M");
        pos = pos.replace("UP", "T").replace("DOWN", "B");
        pos = pos.replace("FIRST", "0").replace("SECOND", "1").replace("ONE", "0").replace("TWO", "1");
        while (pos.matches(".*[^0-9 ][^0-9 ].*"))
            pos = pos.replaceAll("([^0-9 ])([^0-9 ])", "$1 $2");
        return pos;
    }

    public static boolean isValidPosStr(String posStr) {
        return !posStr.isBlank() && posStr.split(" ").length <= 2;
    }

    public static int adjacentEdgeScore(byte[] tl, byte[] br, boolean lrTb) {
        if (tl == null || br == null || tl.length != br.length || tl.length != 16384)
            return -1;
        int score = 0;
        boolean lastAcross = true;
        boolean lastUp = true;
        boolean lastDown = true;
        int incr = lrTb ? 128 : 1;
        int tlStart = lrTb ? 127 : tl.length - 128;
        int tlEnd = tl.length - tlStart;
        byte lastBrColor = -1;
        for (int i = 0; i < tlEnd; i += incr) {
            boolean sameAcross = tl[i + tlStart] == br[i];
            boolean sameUp = i > 0 && tl[i + tlStart] == br[i - incr];
            boolean sameDown = i + incr < tl.length && tl[i + tlStart] == br[i + incr];
            if (sameAcross || sameUp || sameDown) {
                score += 1;
                if (br[i] != lastBrColor
                        && ((sameAcross && lastAcross) || (sameUp && lastUp) || (sameDown && lastDown)))
                    score += 2;
            }
            lastBrColor = br[i];
            lastAcross = sameAcross;
            lastUp = sameUp;
            lastDown = sameDown;
        }
        return score;
    }

    public static String removeByArtistAsWritten(String name) {
        String noArtist = artistAfterPosPattern.matcher(name).replaceFirst("$1$2");
        return artistBeforePosPattern.matcher(noArtist).replaceFirst("$1$2").stripTrailing();
    }

    public static String removeByArtist(String name) {
        return memoized(namesWithoutArtist, name, n -> removeByArtistAsWritten(canonicalName(n)));
    }

    public static boolean isMapArtWithCount(ItemStack stack, int count) {
        return stack.getCount() == count && stack.is(Items.FILLED_MAP);
    }

    private static boolean differentLockedState(Boolean locked, ItemStack item, Level world) {
        if (locked == null || world == null)
            return false;
        MapId mapId = item.get(DataComponents.MAP_ID);
        if (mapId == null)
            return false;
        MapItemSavedData state = world.getMapData(mapId);
        return state != null && state.locked != locked;
    }

    private static List<Integer> getRelatedMapSlotsForBounds(List<ItemStack> slots, String sourceName,
            int prefixLen, int suffixLen, int originalPrefixLen, int originalSuffixLen,
            int count, Boolean locked, Level world,
            List<Integer> relatedMapSlots, boolean rejectInvalidPos) {
        String sourcePosStr = simplifyPosStr(sourceName.substring(prefixLen, sourceName.length() - suffixLen));
        boolean sourcePosIs2d = sourcePosStr.indexOf(' ') != -1;
        boolean validateOriginalBounds = originalPrefixLen != -1;
        boolean originalSourcePosIs2d = validateOriginalBounds && simplifyPosStr(
                sourceName.substring(originalPrefixLen, sourceName.length() - originalSuffixLen)).indexOf(' ') != -1;

        for (int i = 0; i < slots.size(); ++i) {
            ItemStack item = slots.get(i);
            Component nameText = item.get(DataComponents.CUSTOM_NAME);
            if (!isMapArtWithCount(item, count) || nameText == null)
                continue;
            if (differentLockedState(locked, item, world))
                continue;

            String name = nameText.getString();
            if (name == null)
                continue;
            String name2 = removeByArtist(name);
            if (name2.equals(sourceName))
                continue;
            if (validateOriginalBounds && name2.length() >= originalPrefixLen + originalSuffixLen + 1
                    && sourceName.regionMatches(0, name2, 0, originalPrefixLen)
                    && sourceName.regionMatches(sourceName.length() - originalSuffixLen, name2,
                            name2.length() - originalSuffixLen, originalSuffixLen)) {
                String originalPosStr = simplifyPosStr(
                        name2.substring(originalPrefixLen, name2.length() - originalSuffixLen));
                if (isValidPosStr(originalPosStr) && (originalPosStr.indexOf(' ') != -1) != originalSourcePosIs2d)
                    return null;
            }
            if (name2.length() < prefixLen + suffixLen + 1)
                continue;
            if (!sourceName.regionMatches(0, name2, 0, prefixLen) || !sourceName.regionMatches(
                    sourceName.length() - suffixLen, name2, name2.length() - suffixLen, suffixLen))
                continue;
            String posStr = simplifyPosStr(name2.substring(prefixLen, name2.length() - suffixLen));
            if (!isValidPosStr(posStr)) {
                if (rejectInvalidPos)
                    return null;
                continue;
            }
            if ((posStr.indexOf(' ') != -1) != sourcePosIs2d) {
                return null;
            }
            relatedMapSlots.add(i);
        }
        return relatedMapSlots;
    }

    public static RelatedMapsData getRelatedMapsByName(List<ItemStack> slots, String sourceName,
            int count, Boolean locked, Level world) {
        List<Integer> relatedMapSlots = new ArrayList<>();
        if (sourceName == null)
            return new RelatedMapsData(-1, -1, relatedMapSlots);
        String sourceName2 = removeByArtist(sourceName);

        int prefixLen = -1;
        int suffixLen = -1;
        int minValidPrefixLen = -1;
        int minValidSuffixLen = -1;
        int minSuffixLenAtMinPrefix = -1;

        for (int i = 0; i < slots.size(); ++i) {
            ItemStack item = slots.get(i);
            Component nameText = item.get(DataComponents.CUSTOM_NAME);
            if (nameText == null || !isMapArtWithCount(item, count))
                continue;
            if (differentLockedState(locked, item, world))
                continue;

            String name = nameText.getString();
            if (name == null)
                continue;
            if (name.equals(sourceName)) {
                relatedMapSlots.add(i);
                continue;
            }
            String name2 = removeByArtist(name);
            int a = commonPrefixLen(sourceName2, name2);
            int b = commonSuffixLen(sourceName2, name2);
            int o = a - (Math.min(name2.length(), sourceName2.length()) - b);
            if (o > 0) {
                a -= o;
                b -= o;
            }
            int rawPrefixLen = a;
            int rawSuffixLen = b;
            if (prefixLen == a && suffixLen == b)
                continue;
            String posStr = simplifyPosStr(name2.substring(a, name2.length() - b));
            String sourcePosStr = simplifyPosStr(sourceName2.substring(a, sourceName2.length() - b));
            boolean validMatchingPosStrs = isValidPosStr(posStr) && isValidPosStr(sourcePosStr)
                    && (posStr.indexOf(' ') != -1) == (sourcePosStr.indexOf(' ') != -1);
            boolean keepFullNumberPrefix = validMatchingPosStrs && posStr.charAt(0) >= '0' && posStr.charAt(0) <= '9';
            boolean keepFullNumberSuffix = validMatchingPosStrs && posStr.charAt(posStr.length() - 1) >= '0'
                    && posStr.charAt(posStr.length() - 1) <= '9';
            if (validMatchingPosStrs) {
                if (keepFullNumberPrefix) {
                    while (a > 0 && name2.charAt(a - 1) >= '0' && name2.charAt(a - 1) <= '9')
                        --a;
                }
                if (keepFullNumberSuffix) {
                    while (b > 0 && name2.charAt(name2.length() - b) >= '0'
                            && name2.charAt(name2.length() - b) <= '9')
                        --b;
                }
                if (minValidPrefixLen == -1 || a < minValidPrefixLen) {
                    minValidPrefixLen = a;
                    minSuffixLenAtMinPrefix = b;
                } else if (a == minValidPrefixLen) {
                    minSuffixLenAtMinPrefix = Math.min(minSuffixLenAtMinPrefix, b);
                }
                if (minValidSuffixLen == -1 || b < minValidSuffixLen)
                    minValidSuffixLen = b;
            }
            if (prefixLen == -1 && suffixLen == -1) {
                if (validMatchingPosStrs) {
                    prefixLen = rawPrefixLen;
                    suffixLen = rawSuffixLen;
                }
                continue;
            }
            if (validMatchingPosStrs) {
                if (keepFullNumberPrefix && a < prefixLen)
                    prefixLen = a;
                if (keepFullNumberSuffix && b < suffixLen)
                    suffixLen = b;
                boolean oldContainsNew = prefixLen >= a && suffixLen >= b && (prefixLen > a || suffixLen > b);
                if (oldContainsNew) {
                    prefixLen = a;
                    suffixLen = b;
                }
            }
            if (a + b > prefixLen + suffixLen && !isValidPosStr(
                    simplifyPosStr(name2.substring(Math.min(a, prefixLen), name2.length() - Math.min(b, suffixLen))))) {
                prefixLen = a;
                suffixLen = b;
            }
        }

        if (prefixLen == -1) {
            return new RelatedMapsData(prefixLen, suffixLen, relatedMapSlots);
        }

        int expandedPrefixLen = Math.min(prefixLen, minValidPrefixLen);
        int expandedSuffixLen = Math.min(suffixLen, minValidSuffixLen);
        int sameNameSlotCount = relatedMapSlots.size();
        if (minSuffixLenAtMinPrefix >= minValidSuffixLen
                && (expandedPrefixLen != prefixLen || expandedSuffixLen != suffixLen)
                && isValidPosStr(simplifyPosStr(
                        sourceName2.substring(expandedPrefixLen, sourceName2.length() - expandedSuffixLen)))) {
            if (getRelatedMapSlotsForBounds(slots, sourceName2, expandedPrefixLen, expandedSuffixLen, prefixLen,
                    suffixLen, count, locked, world, relatedMapSlots, true) != null) {
                return new RelatedMapsData(expandedPrefixLen, expandedSuffixLen, relatedMapSlots);
            }
            while (relatedMapSlots.size() > sameNameSlotCount) {
                relatedMapSlots.remove(relatedMapSlots.size() - 1);
            }
        }
        List<Integer> currentRelatedMapSlots = getRelatedMapSlotsForBounds(
                slots, sourceName2, prefixLen, suffixLen, -1, -1, count, locked, world, relatedMapSlots, false);
        if (currentRelatedMapSlots == null)
            return new RelatedMapsData(-1, -1, new ArrayList<>());
        return new RelatedMapsData(prefixLen, suffixLen, currentRelatedMapSlots);
    }

    public static RelatedMapsData getRelatedMapsByName0(List<ItemStack> slots, Level world) {
        if (slots == null || slots.isEmpty())
            return new RelatedMapsData(-1, -1, new ArrayList<>());
        Component nameText = slots.getFirst().get(DataComponents.CUSTOM_NAME);
        String name = nameText == null ? null : nameText.getString();
        if (name == null)
            return new RelatedMapsData(-1, -1, new ArrayList<>());
        MapItemSavedData state = MapItem.getSavedData(slots.getFirst(), world);
        Boolean locked = state == null ? null : state.locked;
        return getRelatedMapsByName(slots, name, slots.getFirst().getCount(), locked, world);
    }

    private static boolean isReflectedChar(char l, char r) {
        return switch (l) {
            case '[' -> r == ']';
            case '(' -> r == ')';
            case '{' -> r == '}';
            case '<' -> r == '>';
            case '-' -> r == '-';
            default -> Character.isWhitespace(l) && Character.isWhitespace(r);
        };
    }

    public static String getCleanedName(String rawName, RelatedMapsData data, boolean keepArtist, boolean keepStyle) {
        if (data.prefixLen() == -1) {
            return (keepArtist ? rawName : removeByArtistAsWritten(rawName)).trim();
        }
        String canonical = canonicalName(rawName);
        String nameWithoutArtist = removeByArtist(canonical);
        String prefixStr = nameWithoutArtist.substring(0, data.prefixLen());
        String suffixStr = nameWithoutArtist.substring(nameWithoutArtist.length() - data.suffixLen());
        if (keepArtist) {
            if (canonical.startsWith(nameWithoutArtist)) {
                suffixStr += canonical.substring(nameWithoutArtist.length());
            } else if (canonical.endsWith(nameWithoutArtist)) {
                prefixStr = prefixStr + canonical.substring(0, canonical.length() - nameWithoutArtist.length());
            }
        }
        String szCntStr = String.valueOf(data.slots().size());
        int idx = suffixStr.indexOf(szCntStr);
        if (idx != -1 && Normalizer.normalize(suffixStr.substring(0, idx), Normalizer.Form.NFKD).toLowerCase()
                .matches("\\s*(of|/)\\s*")) {
            suffixStr = suffixStr.substring(idx + szCntStr.length());
        }
        String prefixStrTrimmed = prefixStr.stripTrailing();
        String suffixStrTrimmed = suffixStr.stripLeading();
        boolean hadSpace = prefixStrTrimmed.length() < prefixStr.length()
                || suffixStrTrimmed.length() < suffixStr.length();
        prefixStr = prefixStrTrimmed + (hadSpace ? " " : "");
        suffixStr = suffixStrTrimmed;

        int a = prefixStr.length() - 1;
        int b = 0;
        while (true) {
            while (a >= 0 && Character.isWhitespace(prefixStr.charAt(a)))
                --a;
            while (b < suffixStr.length() && Character.isWhitespace(suffixStr.charAt(b)))
                ++b;
            if (a == -1 || b == suffixStr.length() || !isReflectedChar(prefixStr.charAt(a), suffixStr.charAt(b)))
                break;
            --a;
            ++b;
        }
        prefixStr = prefixStr.substring(0, a + 1) + (hadSpace ? " " : "");
        suffixStr = suffixStr.substring(b);
        String cleaned = (prefixStr + suffixStr).trim();
        return keepStyle ? asWritten(rawName, cleaned) : cleaned;
    }
}
