package com.Plumbiller.publicaddon.mapart.studio;

import com.Plumbiller.publicaddon.mapart.MapColorUtils;
import com.Plumbiller.publicaddon.mapart.MapColorUtils.MapColorData;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;


public final class MapStudioModels {
    private MapStudioModels() {
    }

    public enum MapSource {
        LIVE_WORLD("World", 0xFF55FF55),
        INVENTORY("Inv", 0xFF4ADE80),
        NESTED_INVENTORY("Shulker/Bundle", 0xFF22D3EE),
        OPEN_CONTAINER("Container", 0xFF38BDF8),
        ITEM_FRAME("Frame", 0xFFC084FC),
        CACHE_BY_ID("Cache ID", 0xFF60A5FA),
        CACHE_BY_NAME("Cache Name", 0xFFFBBF24),
        CACHE_EC("EC Cache", 0xFFFACC15),
        CACHE_INV_SLOTS("Inv Cache", 0xFFA3E635),
        CACHE_CONTAINERS("Cont Cache", 0xFFFB923C);

        private final String label;
        private final int color;

        MapSource(String label, int color) {
            this.label = label;
            this.color = color;
        }

        public String label() {
            return label;
        }

        public int color() {
            return color;
        }
    }

    public enum ReadinessStatus {
        HUNG_NEARBY("Hung", 0xFFA855F7),
        IN_INVENTORY("In Inv", 0xFF22C55E),
        IN_NESTED("In Shulker/Bundle", 0xFF06B6D4),
        IN_CACHE_EC("In EC/Cont Cache", 0xFFEAB308),
        CACHED_ONLY("Cached Only", 0xFFF97316),
        MISSING("Missing", 0xFFEF4444);

        private final String label;
        private final int color;

        ReadinessStatus(String label, int color) {
            this.label = label;
            this.color = color;
        }

        public String label() {
            return label;
        }

        public int color() {
            return color;
        }
    }

    public record FrameRef(BlockPos pos, Direction facing, int rotation) {
    }

    public static final class StudioMapEntry {
        public final UUID colorsId;
        public final UUID toggledLockId;
        public MapItemSavedData state;
        public final LinkedHashSet<Integer> knownMapIds = new LinkedHashSet<>();
        public final LinkedHashSet<String> knownNames = new LinkedHashSet<>();
        public final EnumSet<MapSource> sources = EnumSet.noneOf(MapSource.class);
        public final List<FrameRef> itemFrames = new ArrayList<>();
        public final LinkedHashSet<String> memberOfGroups = new LinkedHashSet<>();

        public boolean hasLiveState;
        public boolean isCachedPlaceholder;
        public boolean isCensored;
        public boolean isMonoColor;
        public boolean isSemiTransparent;
        public boolean isFullyTransparent;

        private MapColorData colorData;
        private List<MapStudioRenderUtils.ColorSwatch> topSwatches;

        public StudioMapEntry(UUID colorsId, MapItemSavedData state) {
            this.colorsId = colorsId;
            this.toggledLockId = new UUID(
                    InvUtils.toggleLsb(colorsId.getMostSignificantBits()),
                    colorsId.getLeastSignificantBits());
            this.state = state;
            refreshFlags();
        }

        public void refreshFlags() {
            topSwatches = null;
            colorData = null;
            if (state != null && state.colors != null) {
                isMonoColor = MapColorUtils.isMonoColor(state.colors);
                isSemiTransparent = MapColorUtils.isSemiTransparent(state.colors);
                isFullyTransparent = MapColorUtils.isFullyTransparent(state.colors);
            }
        }

        public MapColorData getColorData() {
            if (colorData == null && state != null && state.colors != null) {
                colorData = MapColorUtils.getColorData(state.colors);
            }
            return colorData;
        }

        public List<MapStudioRenderUtils.ColorSwatch> getTopSwatches() {
            if (topSwatches == null && state != null && state.colors != null) {
                topSwatches = MapStudioRenderUtils.computeTopSwatches(state.colors, 12);
            }
            return topSwatches != null ? topSwatches : List.of();
        }

        public String getPrimaryName() {
            if (!knownNames.isEmpty()) {
                return knownNames.iterator().next();
            }
            Integer id = getPrimaryMapId();
            return id != null ? "Map #" + id : colorsId.toString().substring(0, 8);
        }

        public Integer getPrimaryMapId() {
            return knownMapIds.isEmpty() ? null : knownMapIds.iterator().next();
        }

        public boolean isLocked() {
            return state != null && state.locked;
        }

        public boolean isPlacedInWorld() {
            return !itemFrames.isEmpty();
        }

        public boolean isInActiveGroup() {
            Set<UUID> active = MapGroupUtils.getCurrentGroup();
            if (active == null)
                return false;
            if (active.contains(colorsId))
                return true;
            return MapGroupUtils.getUnlockedHandling() != MapGroupUtils.UnlockedMapHandling.UNIQUE
                    && active.contains(toggledLockId);
        }

        public ReadinessStatus getReadiness() {
            if (!itemFrames.isEmpty())
                return ReadinessStatus.HUNG_NEARBY;
            if (sources.contains(MapSource.INVENTORY))
                return ReadinessStatus.IN_INVENTORY;
            if (sources.contains(MapSource.NESTED_INVENTORY))
                return ReadinessStatus.IN_NESTED;
            if (sources.contains(MapSource.CACHE_EC) || sources.contains(MapSource.CACHE_CONTAINERS)
                    || sources.contains(MapSource.OPEN_CONTAINER))
                return ReadinessStatus.IN_CACHE_EC;
            return ReadinessStatus.CACHED_ONLY;
        }
    }

    public record GridCell(UUID colorsId, int rotSteps, String hintName, Integer hintMapId) {
        public GridCell {
            rotSteps = Math.floorMod(rotSteps, 4);
        }

        public GridCell withRotation(int newRotSteps) {
            return new GridCell(colorsId, Math.floorMod(newRotSteps, 4), hintName, hintMapId);
        }
    }

    public record GroupInfo(String name, Set<UUID> uuids, List<StudioMapEntry> resolved, List<UUID> missing) {
    }

    public record ArtworkCluster(String title, List<StudioMapEntry> entries) {
    }

    public record WallInfo(String label, Direction facing, int width, int height,
            List<BlockPos> positions, List<GridCell> cells) {
    }

    public static final class StudioLayoutDto {
        public int width;
        public int height;
        public String linkedGroup;
        public List<LayoutCellDto> cells = new ArrayList<>();
    }

    public static final class LayoutCellDto {
        public int col;
        public int row;
        public String uuid;
        public int rotSteps;
        public String hintName;
        public Integer hintMapId;
    }
}
