package com.Plumbiller.publicaddon.mapart.studio;

import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioMapEntry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.level.material.MapColor;

/**
 * Arranges selected StudioMapEntry items purely by pixel-edge continuity without relying on map names
 * or user-specified grid dimensions, using dither-smoothed perceptual color/gradient dissimilarity,
 * mutual best-buddy compatibility normalization, collision-free rigid island stitching, and cyclic/2-opt polish.
 */
public final class MapGridAutoArranger {
    public record ArrangeResult(int width, int height, GridCell[][] grid, int placedCount, int unplacedCount,
            int confidencePct, String summary) {
    }

    private record DimScore(int w, int h, int[] placement, double totalQuality, double avgDissim,
            double buddyRatio, int islandCountFit) {
    }

    private record Coord(int x, int y) {
    }

    private record SeamEdge(int u, int v, boolean horizontal, double compat, double dissim) {
    }

    private static final int BINS_DETAILED = 64; // stride 2px across 128px edge
    private static final int BINS_COARSE = 32;   // stride 4px for huge n > 420
    private static final int MAX_SOLVER_DIM = 512;

    private static final int[] COLOR_ARGB = new int[256];
    private static final int[] COLOR_R = new int[256];
    private static final int[] COLOR_G = new int[256];
    private static final int[] COLOR_B = new int[256];

    static {
        for (int i = 4; i < 256; ++i) {
            int argb = MapStudioRenderUtils.abgrToArgb(MapColor.getColorFromPackedId(i));
            COLOR_ARGB[i] = argb;
            COLOR_R[i] = (argb >> 16) & 0xFF;
            COLOR_G[i] = (argb >> 8) & 0xFF;
            COLOR_B[i] = argb & 0xFF;
        }
    }

    /**
     * Dither-smoothed boundary descriptors along all 4 edges of a 128x128 tile.
     * Separates the outermost 2px strip ("outer") from the adjacent 2px interior strip ("inner")
     * so directional gradient prediction works cleanly even on ordered/Floyd-Steinberg dithered art.
     */
    private static final class TileEdges {
        final int bins;
        final boolean hasColors;

        // 0=top, 1=bottom, 2=left, 3=right; stored flat as [bin * 3 + c]
        final int[] topOuter, topInner;
        final int[] bottomOuter, bottomInner;
        final int[] leftOuter, leftInner;
        final int[] rightOuter, rightInner;

        final boolean[] topTrans, bottomTrans, leftTrans, rightTrans;

        TileEdges(byte[] colors, int bins) {
            this.bins = bins;
            this.topOuter = new int[bins * 3];
            this.topInner = new int[bins * 3];
            this.bottomOuter = new int[bins * 3];
            this.bottomInner = new int[bins * 3];
            this.leftOuter = new int[bins * 3];
            this.leftInner = new int[bins * 3];
            this.rightOuter = new int[bins * 3];
            this.rightInner = new int[bins * 3];
            this.topTrans = new boolean[bins];
            this.bottomTrans = new boolean[bins];
            this.leftTrans = new boolean[bins];
            this.rightTrans = new boolean[bins];

            if (colors == null || colors.length != 128 * 128) {
                hasColors = false;
                return;
            }
            hasColors = true;
            int step = 128 / bins; // 2 or 4
            for (int b = 0; b < bins; ++b) {
                int center = b * step;
                sampleHorizontal(colors, center, 0, 1, 2, 3, b, topOuter, topInner, topTrans);
                sampleHorizontal(colors, center, 127, 126, 125, 124, b, bottomOuter, bottomInner, bottomTrans);
                sampleVertical(colors, center, 0, 1, 2, 3, b, leftOuter, leftInner, leftTrans);
                sampleVertical(colors, center, 127, 126, 125, 124, b, rightOuter, rightInner, rightTrans);
            }
        }

        private static void sampleHorizontal(byte[] colors, int cx, int r0, int r1, int r2, int r3, int bin,
                int[] outerOut, int[] innerOut, boolean[] transOut) {
            int oR = 0, oG = 0, oB = 0, oW = 0, oTrans = 0, oTotal = 0;
            int iR = 0, iG = 0, iB = 0, iW = 0;
            for (int dx = -1; dx <= 2; ++dx) {
                int x = Math.clamp(cx + dx, 0, 127);
                int wAlong = (dx == 0 || dx == 1) ? 2 : 1;

                int c0 = colors[r0 * 128 + x] & 0xFF;
                int c1 = colors[r1 * 128 + x] & 0xFF;
                oTotal++;
                if (c0 < 4) {
                    oTrans++;
                } else {
                    int w = wAlong * 3;
                    oR += COLOR_R[c0] * w;
                    oG += COLOR_G[c0] * w;
                    oB += COLOR_B[c0] * w;
                    oW += w;
                }
                if (c1 >= 4) {
                    int w = wAlong;
                    oR += COLOR_R[c1] * w;
                    oG += COLOR_G[c1] * w;
                    oB += COLOR_B[c1] * w;
                    oW += w;
                }

                int c2 = colors[r2 * 128 + x] & 0xFF;
                int c3 = colors[r3 * 128 + x] & 0xFF;
                if (c2 >= 4) {
                    iR += COLOR_R[c2] * wAlong;
                    iG += COLOR_G[c2] * wAlong;
                    iB += COLOR_B[c2] * wAlong;
                    iW += wAlong;
                }
                if (c3 >= 4) {
                    iR += COLOR_R[c3] * wAlong;
                    iG += COLOR_G[c3] * wAlong;
                    iB += COLOR_B[c3] * wAlong;
                    iW += wAlong;
                }
            }
            transOut[bin] = (oTrans * 2 > oTotal && oW == 0);
            int base = bin * 3;
            if (oW > 0) {
                outerOut[base] = oR / oW;
                outerOut[base + 1] = oG / oW;
                outerOut[base + 2] = oB / oW;
            }
            if (iW > 0) {
                innerOut[base] = iR / iW;
                innerOut[base + 1] = iG / iW;
                innerOut[base + 2] = iB / iW;
            } else if (oW > 0) {
                innerOut[base] = outerOut[base];
                innerOut[base + 1] = outerOut[base + 1];
                innerOut[base + 2] = outerOut[base + 2];
            }
        }

        private static void sampleVertical(byte[] colors, int cy, int c0x, int c1x, int c2x, int c3x, int bin,
                int[] outerOut, int[] innerOut, boolean[] transOut) {
            int oR = 0, oG = 0, oB = 0, oW = 0, oTrans = 0, oTotal = 0;
            int iR = 0, iG = 0, iB = 0, iW = 0;
            for (int dy = -1; dy <= 2; ++dy) {
                int y = Math.clamp(cy + dy, 0, 127);
                int wAlong = (dy == 0 || dy == 1) ? 2 : 1;

                int c0 = colors[y * 128 + c0x] & 0xFF;
                int c1 = colors[y * 128 + c1x] & 0xFF;
                oTotal++;
                if (c0 < 4) {
                    oTrans++;
                } else {
                    int w = wAlong * 3;
                    oR += COLOR_R[c0] * w;
                    oG += COLOR_G[c0] * w;
                    oB += COLOR_B[c0] * w;
                    oW += w;
                }
                if (c1 >= 4) {
                    int w = wAlong;
                    oR += COLOR_R[c1] * w;
                    oG += COLOR_G[c1] * w;
                    oB += COLOR_B[c1] * w;
                    oW += w;
                }

                int c2 = colors[y * 128 + c2x] & 0xFF;
                int c3 = colors[y * 128 + c3x] & 0xFF;
                if (c2 >= 4) {
                    iR += COLOR_R[c2] * wAlong;
                    iG += COLOR_G[c2] * wAlong;
                    iB += COLOR_B[c2] * wAlong;
                    iW += wAlong;
                }
                if (c3 >= 4) {
                    iR += COLOR_R[c3] * wAlong;
                    iG += COLOR_G[c3] * wAlong;
                    iB += COLOR_B[c3] * wAlong;
                    iW += wAlong;
                }
            }
            transOut[bin] = (oTrans * 2 > oTotal && oW == 0);
            int base = bin * 3;
            if (oW > 0) {
                outerOut[base] = oR / oW;
                outerOut[base + 1] = oG / oW;
                outerOut[base + 2] = oB / oW;
            }
            if (iW > 0) {
                innerOut[base] = iR / iW;
                innerOut[base + 1] = iG / iW;
                innerOut[base + 2] = iB / iW;
            } else if (oW > 0) {
                innerOut[base] = outerOut[base];
                innerOut[base + 1] = outerOut[base + 1];
                innerOut[base + 2] = outerOut[base + 2];
            }
        }
    }

    private MapGridAutoArranger() {
    }

    public static ArrangeResult solveByPixelContinuity(List<StudioMapEntry> entries) {
        return solveByPixelContinuity(entries, null, null);
    }

    public static ArrangeResult solveByPixelContinuity(List<StudioMapEntry> entries, Integer knownW, Integer knownH) {
        if (entries == null || entries.isEmpty()) {
            return new ArrangeResult(1, 1, new GridCell[1][1], 0, 0, 0, "No maps selected");
        }
        List<StudioMapEntry> unique = deduplicateOrdered(entries);
        int n = unique.size();
        boolean hasKnownDims = knownW != null && knownH != null && knownW >= 1 && knownH >= 1;
        if (n == 1 && !hasKnownDims) {
            GridCell[][] single = new GridCell[][] { { toCell(unique.getFirst()) } };
            return new ArrangeResult(1, 1, single, 1, 0, 100, "1x1 single mapart");
        }

        int bins = n <= 420 ? BINS_DETAILED : BINS_COARSE;
        TileEdges[] edges = new TileEdges[n];
        for (int i = 0; i < n; ++i) {
            StudioMapEntry e = unique.get(i);
            edges[i] = new TileEdges(e.state != null ? e.state.colors : null, bins);
        }

        // 1) Compute perceptual direct + gradient edge dissimilarity between every directed pair
        double[][] hDissim = new double[n][n];
        double[][] vDissim = new double[n][n];
        for (int i = 0; i < n; ++i) {
            for (int j = 0; j < n; ++j) {
                if (i == j) {
                    hDissim[i][j] = 1e9;
                    vDissim[i][j] = 1e9;
                } else {
                    boolean bothValid = edges[i].hasColors && edges[j].hasColors;
                    hDissim[i][j] = computeEdgeDissim(edges[i].rightOuter, edges[i].rightInner, edges[i].rightTrans,
                            edges[j].leftOuter, edges[j].leftInner, edges[j].leftTrans, bins, bothValid);
                    vDissim[i][j] = computeEdgeDissim(edges[i].bottomOuter, edges[i].bottomInner, edges[i].bottomTrans,
                            edges[j].topOuter, edges[j].topInner, edges[j].topTrans, bins, bothValid);
                }
            }
        }

        // 2) Normalize into mutual best-buddy compatibility: compat > 0 iff mutual best buddies AND distinct
        double[][] hCompat = new double[n][n];
        double[][] vCompat = new double[n][n];
        computeMutualCompatibilities(n, hDissim, hCompat);
        computeMutualCompatibilities(n, vDissim, vCompat);

        List<SeamEdge> sortedBuddyEdges = new ArrayList<>();
        for (int i = 0; i < n; ++i) {
            for (int j = 0; j < n; ++j) {
                if (i == j)
                    continue;
                if (hCompat[i][j] > 0.005) {
                    sortedBuddyEdges.add(new SeamEdge(i, j, true, hCompat[i][j], hDissim[i][j]));
                }
                if (vCompat[i][j] > 0.005) {
                    sortedBuddyEdges.add(new SeamEdge(i, j, false, vCompat[i][j], vDissim[i][j]));
                }
            }
        }
        sortedBuddyEdges.sort((a, b) -> Double.compare(b.compat(), a.compat()));

        double medianBestDissim = estimateMedianBestDissim(n, hDissim, vDissim);
        List<Integer> seedOrder = rankContrastSeeds(n, hCompat, vCompat);

        // 3) Evaluate candidate (W, H) grids (or spend full solver budget on player-specified WxH)
        List<int[]> candidates = hasKnownDims
                ? List.of(new int[] { Math.clamp(knownW, 1, MAX_SOLVER_DIM), Math.clamp(knownH, 1, MAX_SOLVER_DIM) })
                : buildCandidateDimensions(n);
        DimScore bestDim = null;
        DimScore secondDim = null;
        double bestRankMetric = Double.NEGATIVE_INFINITY;
        double secondRankMetric = Double.NEGATIVE_INFINITY;

        for (int[] wh : candidates) {
            int w = wh[0];
            int h = wh[1];
            DimScore solved = solveForDimensions(n, w, h, hDissim, vDissim, hCompat, vCompat,
                    sortedBuddyEdges, seedOrder, medianBestDissim, hasKnownDims);
            int holes = Math.max(0, w * h - n);
            double aspectRatio = (double) Math.max(w, h) / Math.max(1, Math.min(w, h));
            double aspectPenalty = aspectRatio > 3.5 ? (aspectRatio - 3.5) * 45.0 : 0.0;
            double stripPenalty = (n > 6 && (w == 1 || h == 1)) ? 300.0 : 0.0;

            double avgQuality = solved.totalQuality() / Math.max(1, countActiveSeams(w, h, solved.placement()));
            double rankMetric = avgQuality + solved.buddyRatio() * 340.0 - holes * 16.0
                    - aspectPenalty - stripPenalty - solved.islandCountFit() * 25.0;

            if (rankMetric > bestRankMetric) {
                secondRankMetric = bestRankMetric;
                secondDim = bestDim;
                bestRankMetric = rankMetric;
                bestDim = solved;
            } else if (rankMetric > secondRankMetric) {
                secondRankMetric = rankMetric;
                secondDim = solved;
            }
        }

        if (bestDim == null) {
            int w = hasKnownDims ? Math.clamp(knownW, 1, MAX_SOLVER_DIM)
                    : Math.max(1, (int) Math.ceil(Math.sqrt(n)));
            int h = hasKnownDims ? Math.clamp(knownH, 1, MAX_SOLVER_DIM)
                    : Math.max(1, (int) Math.ceil((double) n / w));
            GridCell[][] fallback = new GridCell[h][w];
            int placed = 0;
            for (int i = 0; i < Math.min(n, w * h); ++i) {
                fallback[i / w][i % w] = toCell(unique.get(i));
                placed++;
            }
            return new ArrangeResult(w, h, fallback, placed, Math.max(0, n - placed), 20,
                    w + "x" + h + " fallback");
        }

        GridCell[][] grid = new GridCell[bestDim.h()][bestDim.w()];
        int placedCount = 0;
        for (int r = 0; r < bestDim.h(); ++r) {
            for (int c = 0; c < bestDim.w(); ++c) {
                int idx = bestDim.placement()[r * bestDim.w() + c];
                if (idx >= 0 && idx < n) {
                    grid[r][c] = toCell(unique.get(idx));
                    placedCount++;
                }
            }
        }
        int unplacedCount = Math.max(0, n - placedCount);
        int confidencePct = computeConfidencePct(bestDim, secondDim, bestRankMetric, secondRankMetric);
        String summary = String.format("%dx%d (%d%% confidence, %d/%d slots)",
                bestDim.w(), bestDim.h(), confidencePct, placedCount, bestDim.w() * bestDim.h());
        return new ArrangeResult(bestDim.w(), bestDim.h(), grid, placedCount, unplacedCount, confidencePct, summary);
    }

    private static void computeMutualCompatibilities(int n, double[][] dissim, double[][] compatOut) {
        double[] rowMin1 = new double[n];
        double[] rowMin2 = new double[n];
        int[] rowArgMin = new int[n];
        double[] colMin1 = new double[n];
        double[] colMin2 = new double[n];
        int[] colArgMin = new int[n];

        Arrays.fill(rowMin1, 1e9);
        Arrays.fill(rowMin2, 1e9);
        Arrays.fill(rowArgMin, -1);
        Arrays.fill(colMin1, 1e9);
        Arrays.fill(colMin2, 1e9);
        Arrays.fill(colArgMin, -1);

        for (int i = 0; i < n; ++i) {
            for (int j = 0; j < n; ++j) {
                if (i == j)
                    continue;
                double d = dissim[i][j];
                if (d < rowMin1[i]) {
                    rowMin2[i] = rowMin1[i];
                    rowMin1[i] = d;
                    rowArgMin[i] = j;
                } else if (d < rowMin2[i]) {
                    rowMin2[i] = d;
                }

                if (d < colMin1[j]) {
                    colMin2[j] = colMin1[j];
                    colMin1[j] = d;
                    colArgMin[j] = i;
                } else if (d < colMin2[j]) {
                    colMin2[j] = d;
                }
            }
        }

        for (int i = 0; i < n; ++i) {
            for (int j = 0; j < n; ++j) {
                if (i == j) {
                    compatOut[i][j] = -10.0;
                    continue;
                }
                double d = dissim[i][j];
                double altOut = (rowArgMin[i] == j) ? rowMin2[i] : rowMin1[i];
                double altIn = (colArgMin[j] == i) ? colMin2[j] : colMin1[j];
                double minAlt = Math.min(altOut, altIn);
                compatOut[i][j] = (minAlt - d) / (minAlt + 35.0);
            }
        }
    }

    private static double estimateMedianBestDissim(int n, double[][] hDissim, double[][] vDissim) {
        double[] mins = new double[n];
        for (int i = 0; i < n; ++i) {
            double best = 1e9;
            for (int j = 0; j < n; ++j) {
                if (i == j)
                    continue;
                if (hDissim[i][j] < best)
                    best = hDissim[i][j];
                if (vDissim[i][j] < best)
                    best = vDissim[i][j];
            }
            mins[i] = best;
        }
        Arrays.sort(mins);
        return Math.max(8.0, mins[n / 2]);
    }

    private static List<Integer> rankContrastSeeds(int n, double[][] hCompat, double[][] vCompat) {
        Integer[] idx = new Integer[n];
        double[] strength = new double[n];
        for (int i = 0; i < n; ++i) {
            idx[i] = i;
            double maxR = 0, maxL = 0, maxB = 0, maxT = 0;
            for (int j = 0; j < n; ++j) {
                if (i == j)
                    continue;
                if (hCompat[i][j] > maxR)
                    maxR = hCompat[i][j];
                if (hCompat[j][i] > maxL)
                    maxL = hCompat[j][i];
                if (vCompat[i][j] > maxB)
                    maxB = vCompat[i][j];
                if (vCompat[j][i] > maxT)
                    maxT = vCompat[j][i];
            }
            // Tiles with strong mutual buddies on multiple sides are anchors inside detailed image regions
            strength[i] = maxR + maxL + maxB + maxT;
        }
        Arrays.sort(idx, (a, b) -> Double.compare(strength[b], strength[a]));
        return Arrays.asList(idx);
    }

    private static List<int[]> buildCandidateDimensions(int n) {
        Set<Long> seen = new HashSet<>();
        List<int[]> dims = new ArrayList<>();

        for (int w = 1; w <= Math.min(n, MAX_SOLVER_DIM); ++w) {
            if (n % w == 0) {
                int h = n / w;
                if (h > MAX_SOLVER_DIM)
                    continue;
                if (n > 8 && (w == 1 || h == 1))
                    continue;
                if (seen.add(((long) w << 16) | h)) {
                    dims.add(new int[] { w, h });
                }
            }
        }

        int maxHoles = n <= 8 ? 2 : Math.min(28, Math.max(4, n / 8));
        for (int total = n + 1; total <= n + maxHoles; ++total) {
            for (int w = 2; w < Math.min(total, MAX_SOLVER_DIM + 1); ++w) {
                if (total % w == 0) {
                    int h = total / w;
                    if (h >= 2 && h <= MAX_SOLVER_DIM && seen.add(((long) w << 16) | h)) {
                        dims.add(new int[] { w, h });
                    }
                }
            }
        }

        if (dims.size() > 22) {
            dims.sort((a, b) -> {
                double aspA = (double) Math.max(a[0], a[1]) / Math.min(a[0], a[1]);
                double aspB = (double) Math.max(b[0], b[1]) / Math.min(b[0], b[1]);
                int holesA = a[0] * a[1] - n;
                int holesB = b[0] * b[1] - n;
                return Double.compare(aspA * 2.2 + holesA * 0.35, aspB * 2.2 + holesB * 0.35);
            });
            dims = new ArrayList<>(dims.subList(0, 22));
        }

        if (dims.isEmpty()) {
            int w = Math.min(MAX_SOLVER_DIM, Math.max(1, (int) Math.ceil(Math.sqrt(n))));
            int h = Math.min(MAX_SOLVER_DIM, Math.max(1, (int) Math.ceil((double) n / w)));
            dims.add(new int[] { w, h });
        }
        return dims;
    }

    private static final class Component {
        final Map<Integer, Coord> tiles = new HashMap<>(); // tileIdx -> local coord
        final Map<Coord, Integer> coords = new HashMap<>(); // local coord -> tileIdx
        int minX, maxX, minY, maxY;

        Component(int singleTile) {
            Coord origin = new Coord(0, 0);
            tiles.put(singleTile, origin);
            coords.put(origin, singleTile);
        }

        int width() {
            return maxX - minX + 1;
        }

        int height() {
            return maxY - minY + 1;
        }
    }

    private static DimScore solveForDimensions(int n, int w, int h, double[][] hDissim, double[][] vDissim,
            double[][] hCompat, double[][] vCompat, List<SeamEdge> sortedBuddyEdges, List<Integer> seedOrder,
            double medianBestDissim, boolean deepSolve) {
        int[] bestPlacement = null;
        double bestTotalQuality = Double.NEGATIVE_INFINITY;
        int bestIslandRemainder = Integer.MAX_VALUE;

        // Kruskal confidence tiers -> rigid islands -> Paikin-Tal bounded growth -> cyclic + slice + 2-opt
        double[] tiers = deepSolve ? new double[] { 0.03, 0.08, 0.16, 0.28 } : new double[] { 0.06, 0.16 };
        for (double minTierCompat : tiers) {
            List<Component> islands = buildRigidIslands(n, w, h, sortedBuddyEdges, hDissim, vDissim, hCompat, vCompat,
                    medianBestDissim, minTierCompat);
            int[] p = assembleFromIslands(n, w, h, islands, hDissim, vDissim, hCompat, vCompat, medianBestDissim);
            p = refinePlacement(n, w, h, p, hDissim, vDissim, hCompat, vCompat, deepSolve);
            double q = totalGridQuality(w, h, p, hDissim, vDissim, hCompat, vCompat);
            if (q > bestTotalQuality) {
                bestTotalQuality = q;
                bestPlacement = p;
                bestIslandRemainder = islands.size();
            }

            // When dimensions are fixed by the player, also test starting from the 2nd largest rigid island
            if (deepSolve && islands.size() >= 2 && islands.get(1).tiles.size() >= 4) {
                List<Component> altOrder = new ArrayList<>(islands);
                Component second = altOrder.remove(1);
                altOrder.addFirst(second);
                int[] p2 = assembleFromIslands(n, w, h, altOrder, hDissim, vDissim, hCompat, vCompat, medianBestDissim);
                p2 = refinePlacement(n, w, h, p2, hDissim, vDissim, hCompat, vCompat, true);
                double q2 = totalGridQuality(w, h, p2, hDissim, vDissim, hCompat, vCompat);
                if (q2 > bestTotalQuality) {
                    bestTotalQuality = q2;
                    bestPlacement = p2;
                }
            }
        }

        // Contrast seed trials (extra seeds when solving user's known dimensions)
        int seedTrials = deepSolve
                ? (n <= 400 ? Math.min(n, 6) : 2)
                : (n <= 32 ? Math.min(n, 4) : (n <= 150 ? 2 : 1));
        for (int s = 0; s < seedTrials; ++s) {
            Component singleSeed = new Component(seedOrder.get(s));
            int[] p = assembleFromIslands(n, w, h, List.of(singleSeed), hDissim, vDissim, hCompat, vCompat,
                    medianBestDissim);
            p = refinePlacement(n, w, h, p, hDissim, vDissim, hCompat, vCompat, deepSolve);
            double q = totalGridQuality(w, h, p, hDissim, vDissim, hCompat, vCompat);
            if (q > bestTotalQuality) {
                bestTotalQuality = q;
                bestPlacement = p;
            }
        }

        // Compute summary statistics (buddy ratio & avg seam dissimilarity)
        int seamCount = 0;
        int buddyMatches = 0;
        double dissimSum = 0.0;
        for (int r = 0; r < h; ++r) {
            for (int c = 0; c < w; ++c) {
                int a = bestPlacement[r * w + c];
                if (a < 0)
                    continue;
                if (c + 1 < w) {
                    int b = bestPlacement[r * w + c + 1];
                    if (b >= 0) {
                        seamCount++;
                        dissimSum += hDissim[a][b];
                        if (hCompat[a][b] > 0.0) {
                            buddyMatches++;
                        }
                    }
                }
                if (r + 1 < h) {
                    int b = bestPlacement[(r + 1) * w + c];
                    if (b >= 0) {
                        seamCount++;
                        dissimSum += vDissim[a][b];
                        if (vCompat[a][b] > 0.0) {
                            buddyMatches++;
                        }
                    }
                }
            }
        }

        double avgDissim = seamCount > 0 ? dissimSum / seamCount : 999.0;
        double buddyRatio = seamCount > 0 ? (double) buddyMatches / seamCount : 0.0;
        return new DimScore(w, h, bestPlacement, bestTotalQuality, avgDissim, buddyRatio, bestIslandRemainder);
    }

    /**
     * Collision-free multi-seam verified Kruskal island builder constrained to bounding box <= (w, h).
     */
    private static List<Component> buildRigidIslands(int n, int w, int h, List<SeamEdge> sortedEdges,
            double[][] hDissim, double[][] vDissim, double[][] hCompat, double[][] vCompat,
            double medianBestDissim, double minCompat) {
        Component[] owner = new Component[n];
        for (int i = 0; i < n; ++i) {
            owner[i] = new Component(i);
        }

        double maxAllowedBadDissim = medianBestDissim * 3.8 + 45.0;

        // Pass 1: single/multi-edge high confidence merges; Pass 2: multi-neighbor seam merges at compat > 0
        for (int pass = 0; pass < 2; ++pass) {
            double threshold = pass == 0 ? minCompat : 0.005;
            for (SeamEdge edge : sortedEdges) {
                if (edge.compat() < threshold)
                    break;
                Component compA = owner[edge.u()];
                Component compB = owner[edge.v()];
                if (compA == compB)
                    continue;

                // Keep larger component as A
                Coord posU = compA.tiles.get(edge.u());
                Coord posV = compB.tiles.get(edge.v());
                int offX = posU.x() + (edge.horizontal() ? 1 : 0) - posV.x();
                int offY = posU.y() + (edge.horizontal() ? 0 : 1) - posV.y();

                int newMinX = Math.min(compA.minX, compB.minX + offX);
                int newMaxX = Math.max(compA.maxX, compB.maxX + offX);
                int newMinY = Math.min(compA.minY, compB.minY + offY);
                int newMaxY = Math.max(compA.maxY, compB.maxY + offY);
                if (newMaxX - newMinX + 1 > w || newMaxY - newMinY + 1 > h)
                    continue;

                // Check overlap & evaluate ALL newly created seams between compA and compB
                boolean collision = false;
                int touchCount = 0;
                double sumCompat = 0.0;
                boolean severeClash = false;

                for (var entry : compB.tiles.entrySet()) {
                    int tb = entry.getKey();
                    Coord cb = entry.getValue();
                    int nx = cb.x() + offX;
                    int ny = cb.y() + offY;
                    if (compA.coords.containsKey(new Coord(nx, ny))) {
                        collision = true;
                        break;
                    }
                    Integer left = compA.coords.get(new Coord(nx - 1, ny));
                    if (left != null) {
                        touchCount++;
                        sumCompat += hCompat[left][tb];
                        if (hDissim[left][tb] > maxAllowedBadDissim && hCompat[left][tb] < -0.35)
                            severeClash = true;
                    }
                    Integer right = compA.coords.get(new Coord(nx + 1, ny));
                    if (right != null) {
                        touchCount++;
                        sumCompat += hCompat[tb][right];
                        if (hDissim[tb][right] > maxAllowedBadDissim && hCompat[tb][right] < -0.35)
                            severeClash = true;
                    }
                    Integer top = compA.coords.get(new Coord(nx, ny - 1));
                    if (top != null) {
                        touchCount++;
                        sumCompat += vCompat[top][tb];
                        if (vDissim[top][tb] > maxAllowedBadDissim && vCompat[top][tb] < -0.35)
                            severeClash = true;
                    }
                    Integer bottom = compA.coords.get(new Coord(nx, ny + 1));
                    if (bottom != null) {
                        touchCount++;
                        sumCompat += vCompat[tb][bottom];
                        if (vDissim[tb][bottom] > maxAllowedBadDissim && vCompat[tb][bottom] < -0.35)
                            severeClash = true;
                    }
                }
                if (collision || severeClash || touchCount == 0)
                    continue;
                if (pass == 1 && touchCount < 2 && edge.compat() < minCompat)
                    continue;
                if (touchCount >= 2 && (sumCompat / touchCount) < -0.10)
                    continue;

                // Perform merge (absorb smaller into larger, translating coordinates cleanly)
                if (compB.tiles.size() > compA.tiles.size()) {
                    // Swap roles so we mutate the larger component and update fewer owner pointers
                    Component tmp = compA;
                    compA = compB;
                    compB = tmp;
                    offX = -offX;
                    offY = -offY;
                }
                for (var entry : compB.tiles.entrySet()) {
                    int tb = entry.getKey();
                    Coord cb = entry.getValue();
                    Coord mergedCoord = new Coord(cb.x() + offX, cb.y() + offY);
                    compA.tiles.put(tb, mergedCoord);
                    compA.coords.put(mergedCoord, tb);
                    owner[tb] = compA;
                }
                compA.minX = Math.min(compA.minX, compB.minX + offX);
                compA.maxX = Math.max(compA.maxX, compB.maxX + offX);
                compA.minY = Math.min(compA.minY, compB.minY + offY);
                compA.maxY = Math.max(compA.maxY, compB.maxY + offY);
            }
        }

        Set<Component> uniqueComps = new HashSet<>(Arrays.asList(owner));
        List<Component> result = new ArrayList<>(uniqueComps);
        result.sort((a, b) -> Integer.compare(b.tiles.size(), a.tiles.size()));
        return result;
    }

    /**
     * Anchors at the largest rigid island and runs Paikin-Tal bounded best-buddy growth inside WxH.
     * Also snaps whole secondary islands in when an unplaced tile connects cleanly to a secondary island
     * without overflowing WxH or colliding with already placed tiles.
     */
    private static int[] assembleFromIslands(int n, int w, int h, List<Component> islands,
            double[][] hDissim, double[][] vDissim, double[][] hCompat, double[][] vCompat,
            double medianBestDissim) {
        Map<Integer, Component> islandByTile = new HashMap<>(n * 2);
        for (Component c : islands) {
            if (c.tiles.size() >= 2) {
                for (int t : c.tiles.keySet()) {
                    islandByTile.put(t, c);
                }
            }
        }

        Component anchor = islands.getFirst();
        Map<Coord, Integer> placed = new HashMap<>(n * 2);
        Set<Coord> frontier = new HashSet<>();
        boolean[] used = new boolean[n];
        int usedCount = 0;

        int minX = anchor.minX, maxX = anchor.maxX, minY = anchor.minY, maxY = anchor.maxY;
        for (var e : anchor.coords.entrySet()) {
            placed.put(e.getKey(), e.getValue());
            used[e.getValue()] = true;
            usedCount++;
        }
        for (Coord c : anchor.coords.keySet()) {
            addFrontierNeighbors(c, placed, frontier);
        }

        double maxSecondarySnapBad = medianBestDissim * 3.5 + 45.0;

        while (usedCount < n && !frontier.isEmpty()) {
            Coord bestCell = null;
            int bestTile = -1;
            double bestPriority = Double.NEGATIVE_INFINITY;

            for (Coord cell : frontier) {
                int nMinX = Math.min(minX, cell.x());
                int nMaxX = Math.max(maxX, cell.x());
                int nMinY = Math.min(minY, cell.y());
                int nMaxY = Math.max(maxY, cell.y());
                if (nMaxX - nMinX + 1 > w || nMaxY - nMinY + 1 > h)
                    continue;

                boolean expandsBox = cell.x() < minX || cell.x() > maxX || cell.y() < minY || cell.y() > maxY;
                Integer left = placed.get(new Coord(cell.x() - 1, cell.y()));
                Integer right = placed.get(new Coord(cell.x() + 1, cell.y()));
                Integer top = placed.get(new Coord(cell.x(), cell.y() - 1));
                Integer bottom = placed.get(new Coord(cell.x(), cell.y() + 1));

                int touchCount = (left != null ? 1 : 0) + (right != null ? 1 : 0)
                        + (top != null ? 1 : 0) + (bottom != null ? 1 : 0);
                if (touchCount == 0)
                    continue;

                int localBestTile = -1;
                double localBestScore = Double.NEGATIVE_INFINITY;
                for (int cand = 0; cand < n; ++cand) {
                    if (used[cand])
                        continue;
                    double compatSum = 0.0;
                    double dissimSum = 0.0;
                    int strongNeighbors = 0;
                    if (left != null) {
                        double cp = hCompat[left][cand];
                        compatSum += cp;
                        dissimSum += hDissim[left][cand];
                        if (cp > 0.0)
                            strongNeighbors++;
                    }
                    if (right != null) {
                        double cp = hCompat[cand][right];
                        compatSum += cp;
                        dissimSum += hDissim[cand][right];
                        if (cp > 0.0)
                            strongNeighbors++;
                    }
                    if (top != null) {
                        double cp = vCompat[top][cand];
                        compatSum += cp;
                        dissimSum += vDissim[top][cand];
                        if (cp > 0.0)
                            strongNeighbors++;
                    }
                    if (bottom != null) {
                        double cp = vCompat[cand][bottom];
                        compatSum += cp;
                        dissimSum += vDissim[cand][bottom];
                        if (cp > 0.0)
                            strongNeighbors++;
                    }
                    double meanDissim = dissimSum / touchCount;
                    double boxBonus = expandsBox ? (compatSum > 0.05 ? 0.0 : -0.15) : 0.08;
                    // Mutual best buddies ALWAYS go before ambiguous flat seams; interior pockets go before box expansion
                    double priority = compatSum + strongNeighbors * 0.14 + (touchCount - 1) * 0.08
                            - meanDissim * 0.0025 + boxBonus;
                    if (priority > localBestScore) {
                        localBestScore = priority;
                        localBestTile = cand;
                    }
                }
                if (localBestTile != -1 && localBestScore > bestPriority) {
                    bestPriority = localBestScore;
                    bestCell = cell;
                    bestTile = localBestTile;
                }
            }

            if (bestCell == null || bestTile == -1)
                break;

            // Check if bestTile belongs to an unplaced rigid island that fits completely right here
            Component secIsland = islandByTile.get(bestTile);
            boolean snappedIsland = false;
            if (secIsland != null && secIsland != anchor) {
                Coord tileLocal = secIsland.tiles.get(bestTile);
                int offX = bestCell.x() - tileLocal.x();
                int offY = bestCell.y() - tileLocal.y();
                int sMinX = Math.min(minX, secIsland.minX + offX);
                int sMaxX = Math.max(maxX, secIsland.maxX + offX);
                int sMinY = Math.min(minY, secIsland.minY + offY);
                int sMaxY = Math.max(maxY, secIsland.maxY + offY);
                if (sMaxX - sMinX + 1 <= w && sMaxY - sMinY + 1 <= h) {
                    boolean ok = true;
                    for (var entry : secIsland.tiles.entrySet()) {
                        int tb = entry.getKey();
                        if (used[tb]) {
                            ok = false;
                            break;
                        }
                        Coord target = new Coord(entry.getValue().x() + offX, entry.getValue().y() + offY);
                        if (placed.containsKey(target)) {
                            ok = false;
                            break;
                        }
                        Integer l = placed.get(new Coord(target.x() - 1, target.y()));
                        if (l != null && hDissim[l][tb] > maxSecondarySnapBad) {
                            ok = false;
                            break;
                        }
                        Integer r = placed.get(new Coord(target.x() + 1, target.y()));
                        if (r != null && hDissim[tb][r] > maxSecondarySnapBad) {
                            ok = false;
                            break;
                        }
                        Integer t = placed.get(new Coord(target.x(), target.y() - 1));
                        if (t != null && vDissim[t][tb] > maxSecondarySnapBad) {
                            ok = false;
                            break;
                        }
                        Integer b = placed.get(new Coord(target.x(), target.y() + 1));
                        if (b != null && vDissim[tb][b] > maxSecondarySnapBad) {
                            ok = false;
                            break;
                        }
                    }
                    if (ok) {
                        for (var entry : secIsland.tiles.entrySet()) {
                            int tb = entry.getKey();
                            Coord target = new Coord(entry.getValue().x() + offX, entry.getValue().y() + offY);
                            placed.put(target, tb);
                            used[tb] = true;
                            usedCount++;
                            frontier.remove(target);
                            minX = Math.min(minX, target.x());
                            maxX = Math.max(maxX, target.x());
                            minY = Math.min(minY, target.y());
                            maxY = Math.max(maxY, target.y());
                        }
                        for (Coord cb : secIsland.tiles.values()) {
                            addFrontierNeighbors(new Coord(cb.x() + offX, cb.y() + offY), placed, frontier);
                        }
                        snappedIsland = true;
                    }
                }
            }

            if (!snappedIsland) {
                placed.put(bestCell, bestTile);
                used[bestTile] = true;
                usedCount++;
                frontier.remove(bestCell);
                minX = Math.min(minX, bestCell.x());
                maxX = Math.max(maxX, bestCell.x());
                minY = Math.min(minY, bestCell.y());
                maxY = Math.max(maxY, bestCell.y());
                addFrontierNeighbors(bestCell, placed, frontier);
            }
        }

        int[] out = new int[w * h];
        Arrays.fill(out, -1);
        for (var e : placed.entrySet()) {
            int col = e.getKey().x() - minX;
            int row = e.getKey().y() - minY;
            if (col >= 0 && col < w && row >= 0 && row < h) {
                out[row * w + col] = e.getValue();
            }
        }

        // Match any straggler tiles into the best-fitting empty slots instead of arbitrary linear dumping
        for (int tile = 0; tile < n; ++tile) {
            if (used[tile])
                continue;
            int bestSlot = -1;
            double bestSlotScore = Double.NEGATIVE_INFINITY;
            for (int slot = 0; slot < out.length; ++slot) {
                if (out[slot] != -1)
                    continue;
                int r = slot / w;
                int c = slot % w;
                double q = 0.0;
                int touches = 0;
                if (c > 0 && out[r * w + c - 1] >= 0) {
                    q += seamQuality(out[r * w + c - 1], tile, true, hDissim, vDissim, hCompat, vCompat);
                    touches++;
                }
                if (c + 1 < w && out[r * w + c + 1] >= 0) {
                    q += seamQuality(tile, out[r * w + c + 1], true, hDissim, vDissim, hCompat, vCompat);
                    touches++;
                }
                if (r > 0 && out[(r - 1) * w + c] >= 0) {
                    q += seamQuality(out[(r - 1) * w + c], tile, false, hDissim, vDissim, hCompat, vCompat);
                    touches++;
                }
                if (r + 1 < h && out[(r + 1) * w + c] >= 0) {
                    q += seamQuality(tile, out[(r + 1) * w + c], false, hDissim, vDissim, hCompat, vCompat);
                    touches++;
                }
                double s = touches == 0 ? -1e6 : q;
                if (s > bestSlotScore || bestSlot == -1) {
                    bestSlotScore = s;
                    bestSlot = slot;
                }
            }
            if (bestSlot != -1) {
                out[bestSlot] = tile;
                used[tile] = true;
            }
        }
        return out;
    }

    private static void addFrontierNeighbors(Coord c, Map<Coord, Integer> placed, Set<Coord> frontier) {
        Coord[] dirs = {
                new Coord(c.x() - 1, c.y()),
                new Coord(c.x() + 1, c.y()),
                new Coord(c.x(), c.y() - 1),
                new Coord(c.x(), c.y() + 1)
        };
        for (Coord nb : dirs) {
            if (!placed.containsKey(nb)) {
                frontier.add(nb);
            }
        }
    }

    /**
     * Global cyclic 2D shift optimization (fixes toroidal border wraps), row/column band slides,
     * and targeted 2-opt seam polish.
     */
    private static int[] refinePlacement(int n, int w, int h, int[] initial, double[][] hDissim, double[][] vDissim,
            double[][] hCompat, double[][] vCompat, boolean deepSolve) {
        int[] cur = initial.clone();
        double curQuality = totalGridQuality(w, h, cur, hDissim, vDissim, hCompat, vCompat);
        int totalSlots = w * h;

        boolean improved = true;
        int rounds = deepSolve ? (n <= 400 ? 7 : 3) : (n <= 60 ? 8 : (n <= 400 ? 4 : 2));
        while (improved && rounds-- > 0) {
            improved = false;

            // Cyclic 2D wrap shift for ALL grids up to 4096 cells (critical when islands start near a border)
            if (totalSlots <= 4096) {
                int[] bestShift = cur;
                double bestShiftQ = curQuality;
                for (int dy = 0; dy < h; ++dy) {
                    for (int dx = 0; dx < w; ++dx) {
                        if (dx == 0 && dy == 0)
                            continue;
                        int[] shifted = new int[totalSlots];
                        for (int r = 0; r < h; ++r) {
                            int nr = (r + dy) % h;
                            for (int c = 0; c < w; ++c) {
                                int nc = (c + dx) % w;
                                shifted[nr * w + nc] = cur[r * w + c];
                            }
                        }
                        double q = totalGridQuality(w, h, shifted, hDissim, vDissim, hCompat, vCompat);
                        if (q > bestShiftQ + 1e-6) {
                            bestShiftQ = q;
                            bestShift = shifted;
                        }
                    }
                }
                if (bestShift != cur) {
                    cur = bestShift;
                    curQuality = bestShiftQ;
                    improved = true;
                }
            }

            // Whole-row and whole-column relocation slides (fixes misplaced edge rows/cols cleanly)
            if (deepSolve && w <= 80 && h <= 80 && (w > 1 || h > 1)) {
                int[] afterRow = h > 1 ? slideBestBand(w, h, cur, true, hDissim, vDissim, hCompat, vCompat) : cur;
                if (afterRow != cur) {
                    cur = afterRow;
                    curQuality = totalGridQuality(w, h, cur, hDissim, vDissim, hCompat, vCompat);
                    improved = true;
                }
                int[] afterCol = w > 1 ? slideBestBand(w, h, cur, false, hDissim, vDissim, hCompat, vCompat) : cur;
                if (afterCol != cur) {
                    cur = afterCol;
                    curQuality = totalGridQuality(w, h, cur, hDissim, vDissim, hCompat, vCompat);
                    improved = true;
                }
            }

            // Pairwise 2-opt swaps focused on all slots (for <= 400 slots) or weakest-neighbor slots first
            for (int i = 0; i < totalSlots; ++i) {
                int ri = i / w, ci = i % w;
                if (totalSlots > 400 && cur[i] >= 0 && !hasWeakNeighbor(w, h, cur, ri, ci, hCompat, vCompat)) {
                    continue;
                }
                for (int j = i + 1; j < totalSlots; ++j) {
                    if (cur[i] == -1 && cur[j] == -1)
                        continue;
                    int rj = j / w, cj = j % w;
                    double before = localCellQuality(w, h, cur, ri, ci, hDissim, vDissim, hCompat, vCompat)
                            + localCellQuality(w, h, cur, rj, cj, hDissim, vDissim, hCompat, vCompat)
                            - sharedSeamQuality(w, h, cur, ri, ci, rj, cj, hDissim, vDissim, hCompat, vCompat);

                    int tmp = cur[i];
                    cur[i] = cur[j];
                    cur[j] = tmp;

                    double after = localCellQuality(w, h, cur, ri, ci, hDissim, vDissim, hCompat, vCompat)
                            + localCellQuality(w, h, cur, rj, cj, hDissim, vDissim, hCompat, vCompat)
                            - sharedSeamQuality(w, h, cur, ri, ci, rj, cj, hDissim, vDissim, hCompat, vCompat);

                    if (after > before + 1e-6) {
                        curQuality += (after - before);
                        improved = true;
                    } else {
                        cur[j] = cur[i];
                        cur[i] = tmp;
                    }
                }
            }
        }
        return cur;
    }

    private static int[] slideBestBand(int w, int h, int[] cur, boolean moveRow,
            double[][] hDissim, double[][] vDissim, double[][] hCompat, double[][] vCompat) {
        int[] best = cur;
        double bestQ = totalGridQuality(w, h, cur, hDissim, vDissim, hCompat, vCompat);
        int len = moveRow ? h : w;
        int[] buf = new int[w * h];
        for (int src = 0; src < len; ++src) {
            for (int dst = 0; dst < len; ++dst) {
                if (src == dst)
                    continue;
                for (int i = 0; i < len; ++i) {
                    int origIdx;
                    if (i == dst) {
                        origIdx = src;
                    } else if (src < dst) {
                        origIdx = (i >= src && i < dst) ? i + 1 : i;
                    } else {
                        origIdx = (i > dst && i <= src) ? i - 1 : i;
                    }
                    if (moveRow) {
                        System.arraycopy(cur, origIdx * w, buf, i * w, w);
                    } else {
                        for (int r = 0; r < h; ++r) {
                            buf[r * w + i] = cur[r * w + origIdx];
                        }
                    }
                }
                double q = totalGridQuality(w, h, buf, hDissim, vDissim, hCompat, vCompat);
                if (q > bestQ + 1e-6) {
                    bestQ = q;
                    best = buf.clone();
                }
            }
        }
        return best;
    }

    private static boolean hasWeakNeighbor(int w, int h, int[] cur, int r, int c,
            double[][] hCompat, double[][] vCompat) {
        int a = cur[r * w + c];
        if (a < 0)
            return true;
        if (c > 0 && cur[r * w + c - 1] >= 0 && hCompat[cur[r * w + c - 1]][a] <= 0.0)
            return true;
        if (c + 1 < w && cur[r * w + c + 1] >= 0 && hCompat[a][cur[r * w + c + 1]] <= 0.0)
            return true;
        if (r > 0 && cur[(r - 1) * w + c] >= 0 && vCompat[cur[(r - 1) * w + c]][a] <= 0.0)
            return true;
        if (r + 1 < h && cur[(r + 1) * w + c] >= 0 && vCompat[a][cur[(r + 1) * w + c]] <= 0.0)
            return true;
        return false;
    }

    private static double seamQuality(int a, int b, boolean horiz, double[][] hDissim, double[][] vDissim,
            double[][] hCompat, double[][] vCompat) {
        double compat = horiz ? hCompat[a][b] : vCompat[a][b];
        double dissim = horiz ? hDissim[a][b] : vDissim[a][b];
        // Valid matches stay positive so filled cells prefer remaining contiguous over empty holes
        return (compat > 0.0 ? compat * 280.0 : 0.0) + (220.0 - dissim);
    }

    private static double sharedSeamQuality(int w, int h, int[] p, int ri, int ci, int rj, int cj,
            double[][] hDissim, double[][] vDissim, double[][] hCompat, double[][] vCompat) {
        if (ri == rj && Math.abs(ci - cj) == 1) {
            int l = ci < cj ? p[ri * w + ci] : p[rj * w + cj];
            int r = ci < cj ? p[rj * w + cj] : p[ri * w + ci];
            return (l >= 0 && r >= 0) ? seamQuality(l, r, true, hDissim, vDissim, hCompat, vCompat) : 0.0;
        }
        if (ci == cj && Math.abs(ri - rj) == 1) {
            int t = ri < rj ? p[ri * w + ci] : p[rj * w + cj];
            int b = ri < rj ? p[rj * w + cj] : p[ri * w + ci];
            return (t >= 0 && b >= 0) ? seamQuality(t, b, false, hDissim, vDissim, hCompat, vCompat) : 0.0;
        }
        return 0.0;
    }

    private static double localCellQuality(int w, int h, int[] p, int r, int c,
            double[][] hDissim, double[][] vDissim, double[][] hCompat, double[][] vCompat) {
        int idx = p[r * w + c];
        if (idx < 0)
            return 0.0;
        double sum = 0.0;
        if (c > 0 && p[r * w + c - 1] >= 0)
            sum += seamQuality(p[r * w + c - 1], idx, true, hDissim, vDissim, hCompat, vCompat);
        if (c + 1 < w && p[r * w + c + 1] >= 0)
            sum += seamQuality(idx, p[r * w + c + 1], true, hDissim, vDissim, hCompat, vCompat);
        if (r > 0 && p[(r - 1) * w + c] >= 0)
            sum += seamQuality(p[(r - 1) * w + c], idx, false, hDissim, vDissim, hCompat, vCompat);
        if (r + 1 < h && p[(r + 1) * w + c] >= 0)
            sum += seamQuality(idx, p[(r + 1) * w + c], false, hDissim, vDissim, hCompat, vCompat);
        return sum;
    }

    private static double totalGridQuality(int w, int h, int[] p,
            double[][] hDissim, double[][] vDissim, double[][] hCompat, double[][] vCompat) {
        double sum = 0.0;
        for (int r = 0; r < h; ++r) {
            for (int c = 0; c < w; ++c) {
                int a = p[r * w + c];
                if (a < 0)
                    continue;
                if (c + 1 < w) {
                    int b = p[r * w + c + 1];
                    if (b >= 0)
                        sum += seamQuality(a, b, true, hDissim, vDissim, hCompat, vCompat);
                }
                if (r + 1 < h) {
                    int b = p[(r + 1) * w + c];
                    if (b >= 0)
                        sum += seamQuality(a, b, false, hDissim, vDissim, hCompat, vCompat);
                }
            }
        }
        return sum;
    }

    private static int countActiveSeams(int w, int h, int[] p) {
        int count = 0;
        for (int r = 0; r < h; ++r) {
            for (int c = 0; c < w; ++c) {
                if (p[r * w + c] < 0)
                    continue;
                if (c + 1 < w && p[r * w + c + 1] >= 0)
                    count++;
                if (r + 1 < h && p[(r + 1) * w + c] >= 0)
                    count++;
            }
        }
        return count;
    }

    private static double computeEdgeDissim(int[] aOuter, int[] aInner, boolean[] aTrans,
            int[] bOuter, int[] bInner, boolean[] bTrans, int bins, boolean valid) {
        if (!valid)
            return 250.0;
        double sum = 0.0;
        for (int k = 0; k < bins; ++k) {
            if (aTrans[k] && bTrans[k]) {
                continue;
            }
            if (aTrans[k] != bTrans[k]) {
                sum += 140.0;
                continue;
            }
            int idx = k * 3;
            int ar = aOuter[idx], ag = aOuter[idx + 1], ab = aOuter[idx + 2];
            int br = bOuter[idx], bg = bOuter[idx + 1], bb = bOuter[idx + 2];

            double direct = redmeanDistance(ar, ag, ab, br, bg, bb);

            // Extrapolate local color slope conservatively from interior into border
            int predBr = Math.clamp(ar + ((ar - aInner[idx]) >> 1), 0, 255);
            int predBg = Math.clamp(ag + ((ag - aInner[idx + 1]) >> 1), 0, 255);
            int predBb = Math.clamp(ab + ((ab - aInner[idx + 2]) >> 1), 0, 255);

            int predAr = Math.clamp(br + ((br - bInner[idx]) >> 1), 0, 255);
            int predAg = Math.clamp(bg + ((bg - bInner[idx + 1]) >> 1), 0, 255);
            int predAb = Math.clamp(bb + ((bb - bInner[idx + 2]) >> 1), 0, 255);

            double gradErr = 0.5 * (redmeanDistance(br, bg, bb, predBr, predBg, predBb)
                    + redmeanDistance(ar, ag, ab, predAr, predAg, predAb));

            // Huber-capped per-bin error prevents 1-pixel outlier aliasing from dominating the whole seam
            double sampleErr = Math.min(240.0, direct * 1.15 + gradErr * 0.45);
            sum += sampleErr;
        }
        return sum / bins;
    }

    private static double redmeanDistance(int r1, int g1, int b1, int r2, int g2, int b2) {
        int rMean = (r1 + r2) >> 1;
        int dr = r1 - r2;
        int dg = g1 - g2;
        int db = b1 - b2;
        long dSq = (((512L + rMean) * dr * dr) >> 8) + 4L * dg * dg + (((767L - rMean) * db * db) >> 8);
        return Math.sqrt(Math.max(0L, dSq));
    }

    private static int computeConfidencePct(DimScore best, DimScore second, double bestRank, double secondRank) {
        double buddyPart = best.buddyRatio() * 62.0;
        double smoothPart = Math.clamp((90.0 - best.avgDissim()) / 85.0, 0.0, 1.0) * 20.0;
        double marginPart;
        if (second == null) {
            marginPart = best.buddyRatio() >= 0.4 ? 18.0 : 6.0;
        } else {
            double denom = Math.max(80.0, Math.abs(bestRank) * 0.30);
            marginPart = Math.clamp((bestRank - secondRank) / denom, 0.0, 1.0) * 18.0;
        }
        int pct = (int) Math.round(buddyPart + smoothPart + marginPart);
        return Math.clamp(pct, 5, 99);
    }

    public static int autoOrientRotations(int width, int height, GridCell[][] grid,
            Map<UUID, StudioMapEntry> lookup) {
        int changed = 0;
        for (int pass = 0; pass < 2; ++pass) {
            for (int r = 0; r < height; ++r) {
                for (int c = 0; c < width; ++c) {
                    GridCell cell = grid[r][c];
                    if (cell == null)
                        continue;
                    StudioMapEntry entry = lookup.get(cell.colorsId());
                    if (entry == null || entry.state == null || entry.state.colors == null)
                        continue;

                    int bestRot = cell.rotSteps();
                    double bestDissim = Double.POSITIVE_INFINITY;
                    for (int rot = 0; rot < 4; ++rot) {
                        byte[] cand = rot == 0 ? entry.state.colors
                                : MapStudioRenderUtils.rotatedCopy(entry.state.colors, rot);
                        double d = neighborDissimSum(width, height, grid, lookup, r, c, cand);
                        if (d < bestDissim - 1e-6 || (Math.abs(d - bestDissim) <= 1e-6 && rot == cell.rotSteps())) {
                            bestDissim = d;
                            bestRot = rot;
                        }
                    }
                    if (bestRot != cell.rotSteps()) {
                        grid[r][c] = cell.withRotation(bestRot);
                        changed++;
                    }
                }
            }
        }
        return changed;
    }

    private static double neighborDissimSum(int w, int h, GridCell[][] grid, Map<UUID, StudioMapEntry> lookup,
            int r, int c, byte[] cand) {
        TileEdges candEdges = new TileEdges(cand, BINS_COARSE);
        double dissim = 0.0;
        if (c > 0) {
            TileEdges l = cellEdges(grid[r][c - 1], lookup, BINS_COARSE);
            if (l != null)
                dissim += computeEdgeDissim(l.rightOuter, l.rightInner, l.rightTrans,
                        candEdges.leftOuter, candEdges.leftInner, candEdges.leftTrans, BINS_COARSE, true);
        }
        if (c + 1 < w) {
            TileEdges ri = cellEdges(grid[r][c + 1], lookup, BINS_COARSE);
            if (ri != null)
                dissim += computeEdgeDissim(candEdges.rightOuter, candEdges.rightInner, candEdges.rightTrans,
                        ri.leftOuter, ri.leftInner, ri.leftTrans, BINS_COARSE, true);
        }
        if (r > 0) {
            TileEdges t = cellEdges(grid[r - 1][c], lookup, BINS_COARSE);
            if (t != null)
                dissim += computeEdgeDissim(t.bottomOuter, t.bottomInner, t.bottomTrans,
                        candEdges.topOuter, candEdges.topInner, candEdges.topTrans, BINS_COARSE, true);
        }
        if (r + 1 < h) {
            TileEdges b = cellEdges(grid[r + 1][c], lookup, BINS_COARSE);
            if (b != null)
                dissim += computeEdgeDissim(candEdges.bottomOuter, candEdges.bottomInner, candEdges.bottomTrans,
                        b.topOuter, b.topInner, b.topTrans, BINS_COARSE, true);
        }
        return dissim;
    }

    /**
     * Used by the Seams overlay: higher score = smoother continuity (>= 260 green, >= 80 yellow, < 80 red).
     */
    public static int pairEdgeScore(GridCell a, GridCell b, boolean horizontal, Map<UUID, StudioMapEntry> lookup) {
        TileEdges ea = cellEdges(a, lookup, BINS_COARSE);
        TileEdges eb = cellEdges(b, lookup, BINS_COARSE);
        if (ea == null || eb == null || !ea.hasColors || !eb.hasColors)
            return -1;
        double dissim = horizontal
                ? computeEdgeDissim(ea.rightOuter, ea.rightInner, ea.rightTrans,
                        eb.leftOuter, eb.leftInner, eb.leftTrans, BINS_COARSE, true)
                : computeEdgeDissim(ea.bottomOuter, ea.bottomInner, ea.bottomTrans,
                        eb.topOuter, eb.topInner, eb.topTrans, BINS_COARSE, true);
        return (int) Math.clamp(Math.round(320.0 - dissim * 3.0), 0, 320);
    }

    private static TileEdges cellEdges(GridCell cell, Map<UUID, StudioMapEntry> lookup, int bins) {
        if (cell == null || cell.colorsId() == null)
            return null;
        StudioMapEntry e = lookup.get(cell.colorsId());
        if (e == null || e.state == null || e.state.colors == null)
            return null;
        byte[] colors = cell.rotSteps() == 0 ? e.state.colors
                : MapStudioRenderUtils.rotatedCopy(e.state.colors, cell.rotSteps());
        return new TileEdges(colors, bins);
    }

    private static List<StudioMapEntry> deduplicateOrdered(List<StudioMapEntry> in) {
        Map<UUID, StudioMapEntry> seen = new HashMap<>();
        List<StudioMapEntry> out = new ArrayList<>(in.size());
        for (StudioMapEntry e : in) {
            if (e != null && seen.putIfAbsent(e.colorsId, e) == null) {
                out.add(e);
            }
        }
        return out;
    }

    private static GridCell toCell(StudioMapEntry e) {
        return new GridCell(e.colorsId, 0, e.getPrimaryName(), e.getPrimaryMapId());
    }
}
