package com.Plumbiller.publicaddon.mapart;

import net.minecraft.block.MapColor;
import net.minecraft.block.MapColor.Brightness;
import net.minecraft.item.map.MapState;

import java.util.Arrays;
import java.util.HashSet;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.stream.IntStream;

public final class MapColorUtils {
    public enum Palette {
        EMPTY, CARPET, PISTON_CLEAR, FULLBLOCK
    }

    public record MapColorData(
            Palette palette,
            int height,
            int uniqueColors,
            int uniqueColorIds,
            int waterLevels,
            int numWet,
            int numCarpet,
            int numStaircase,
            int numTransparent,
            int numSuppressed,
            boolean noobline) {
    }

    private static final WeakHashMap<MapState, Boolean> semiTransparentMaps = new WeakHashMap<>();
    private static final HashSet<Byte> transparentColors = new HashSet<>();
    private static final HashSet<Byte> waterColors = new HashSet<>();
    private static final HashSet<Byte> carpetColors = new HashSet<>();
    private static final HashSet<Byte> pistonColors = new HashSet<>();
    private static final HashSet<Byte> pistonNooblineColors = new HashSet<>();
    private static final HashSet<Byte> northLower = new HashSet<>();
    private static final HashSet<Byte> northHigher = new HashSet<>();

    public static final UUID FULLY_TRANSPARENT_COLORS_ID;

    static {
        for (int i = 0; i < 64; ++i) {
            MapColor color = MapColor.get(i);
            if (color == null)
                continue;
            if (color.id == MapColor.CLEAR.id) {
                transparentColors.add(color.getRenderColorByte(Brightness.LOW));
                transparentColors.add(color.getRenderColorByte(Brightness.NORMAL));
                transparentColors.add(color.getRenderColorByte(Brightness.HIGH));
                pistonColors.add(color.getRenderColorByte(Brightness.LOW));
            }
            if (color.id == MapColor.WATER_BLUE.id) {
                waterColors.add(color.getRenderColorByte(Brightness.LOW));
                waterColors.add(color.getRenderColorByte(Brightness.NORMAL));
                waterColors.add(color.getRenderColorByte(Brightness.HIGH));
                pistonColors.add(color.getRenderColorByte(Brightness.HIGH));
                continue;
            }
            if (isCarpetColor(color)) {
                carpetColors.add(color.getRenderColorByte(Brightness.LOW));
                carpetColors.add(color.getRenderColorByte(Brightness.NORMAL));
                carpetColors.add(color.getRenderColorByte(Brightness.HIGH));
            }
            if (isPistonClearableColor(color)) {
                pistonColors.add(color.getRenderColorByte(Brightness.NORMAL));
                pistonNooblineColors.add(color.getRenderColorByte(Brightness.HIGH));
            }
            northLower.add(color.getRenderColorByte(Brightness.HIGH));
            northHigher.add(color.getRenderColorByte(Brightness.LOW));
        }

        MapState emptyState = MapState.of((byte) 0, true, null);
        emptyState.colors = new byte[128 * 128];
        FULLY_TRANSPARENT_COLORS_ID = MapGroupUtils.getIdForMapState(emptyState);
    }

    private MapColorUtils() {
    }

    public static boolean isSemiTransparent(byte[] colors) {
        if (colors == null || colors.length != 128 * 128)
            return false;
        boolean trans = false;
        boolean notTrans = false;
        for (byte b : colors) {
            boolean t = (0 <= b && b <= 3);
            trans |= t;
            notTrans |= !t;
        }
        return trans && notTrans;
    }

    public static boolean isSemiTransparent(MapState state) {
        if (state == null || state.colors == null)
            return false;
        return semiTransparentMaps.computeIfAbsent(state, s -> isSemiTransparent(s.colors));
    }

    public static void imageChanged(MapState state) {
        if (state != null)
            semiTransparentMaps.remove(state);
    }

    public static boolean isFullyTransparent(byte[] colors) {
        if (colors == null || colors.length != 128 * 128)
            return false;
        byte c = 0;
        for (byte b : colors)
            c |= b;
        return 0 <= c && c <= 3;
    }

    public static boolean isMonoColor(byte[] colors) {
        if (colors == null || colors.length != 128 * 128)
            return false;
        boolean notTransparent = colors[0] < 0 || colors[0] > 3;
        for (int i = 1; i < colors.length; ++i) {
            if (colors[i] != colors[i - 1] && (notTransparent || colors[i] < 0 || colors[i] > 3))
                return false;
        }
        return true;
    }

    public static boolean sameMapExceptForMissingPixels(byte[] a, byte[] b) {
        if (a == null || b == null || a.length != b.length)
            return false;
        for (int i = 0; i < a.length; ++i) {
            if (a[i] != b[i] && (b[i] < 0 || b[i] > 3))
                return false;
        }
        return true;
    }

    private static boolean isCarpetColor(MapColor color) {
        return (color.id >= 15 && color.id <= 29) || color.id == 8 || color.id == 0;
    }

    private static boolean isPistonClearableColor(MapColor color) {
        return switch (color.id) {
            case 2, 3, 6, 7, 8, 10, 11, 12, 13, 14, 30, 34, 35, 36, 37, 48, 49, 50, 53, 56, 61 -> true;
            default -> isCarpetColor(color);
        };
    }

    public static MapColorData getColorData(byte[] colors) {
        int maxDiffH = 0;
        int numSuppressed = 0;
        Palette palette = Palette.EMPTY;
        boolean staircaseBelowTopRow = false;
        HashSet<Byte> uniqueColors = new HashSet<>();
        HashSet<Byte> uniqueColorIds = new HashSet<>();

        for (int x = 0; x < 128; ++x) {
            int h = 0;
            int minH = 0;
            int maxH = 0;
            boolean sameHeightAsTransparent = false;
            for (int y = 0; y < 128; ++y) {
                byte color = colors[x + y * 128];
                boolean isTransparent = transparentColors.contains(color);
                uniqueColors.add(isTransparent ? (byte) 0 : color);
                uniqueColorIds.add((byte) ((color & 0xFF) / 4));
                switch (palette) {
                    case EMPTY:
                        if (isTransparent)
                            break;
                        palette = Palette.CARPET;
                    case CARPET:
                        if (carpetColors.contains(color))
                            break;
                        palette = Palette.PISTON_CLEAR;
                    case PISTON_CLEAR:
                        if (pistonColors.contains(color)
                                || (pistonNooblineColors.contains(color)
                                        && (y == 0 || transparentColors.contains(colors[x + (y - 1) * 128]))))
                            break;
                        palette = Palette.FULLBLOCK;
                    case FULLBLOCK:
                }
                if (isTransparent) {
                    h = 0;
                    sameHeightAsTransparent = true;
                    continue;
                } else if (northLower.contains(color)) {
                    if (y == 0 || !transparentColors.contains(colors[x + (y - 1) * 128])) {
                        if (++h > maxH)
                            maxH = h;
                    }
                    sameHeightAsTransparent = false;
                } else if (northHigher.contains(color)) {
                    if (h == 0 && sameHeightAsTransparent)
                        ++numSuppressed;
                    else if (--h < minH)
                        minH = h;
                    sameHeightAsTransparent = false;
                } else {
                    continue;
                }
                staircaseBelowTopRow |= (y != 0);
            }
            maxDiffH = Math.max(maxDiffH, maxH - minH);
        }

        boolean noobline = false;
        if (maxDiffH == 1 && !staircaseBelowTopRow) {
            --maxDiffH;
            noobline = true;
        } else if (IntStream.range(0, 128).allMatch(i -> northLower.contains(colors[i]))
                && !IntStream.range(128, 256).allMatch(i -> northLower.contains(colors[i]))) {
            noobline = true;
        }

        int numWet = (int) IntStream.range(0, colors.length).filter(i -> waterColors.contains(colors[i])).count();
        int waterLevels = numWet == 0 ? 0
                : (int) IntStream.range(0, colors.length).filter(i -> waterColors.contains(colors[i]))
                        .map(i -> colors[i]).distinct().count();
        int numTransparent = (int) IntStream.range(0, colors.length)
                .filter(i -> transparentColors.contains(colors[i])).count();
        int numCarpet = (int) IntStream.range(0, colors.length).filter(i -> carpetColors.contains(colors[i])).count()
                - numTransparent;
        int percentCarpet = numTransparent == colors.length ? 0
                : Math.ceilDiv(numCarpet * 100, colors.length - numTransparent);
        if (percentCarpet == 100)
            palette = Palette.CARPET;

        int[] staircasedPixels = IntStream.range(0, colors.length)
                .filter(i -> (northLower.contains(colors[i]) || northHigher.contains(colors[i]))
                        && !transparentColors.contains(colors[i]))
                .toArray();
        int numShaded = staircasedPixels.length;
        if (numShaded > 0 && numShaded < 10) {
            double numShadedAtTop = Arrays.stream(staircasedPixels).filter(i -> i < 128).count();
            if (numShadedAtTop / numShaded > 0.8)
                noobline = true;
        }

        return new MapColorData(palette, maxDiffH, uniqueColors.size(), uniqueColorIds.size(), waterLevels, numWet,
                numCarpet, numShaded, numTransparent, numSuppressed, noobline);
    }
}
