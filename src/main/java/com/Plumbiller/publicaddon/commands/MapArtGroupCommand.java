package com.Plumbiller.publicaddon.commands;

import com.Plumbiller.publicaddon.compat.CompatCommand;
import com.Plumbiller.publicaddon.mapart.MapFrameSelector;
import com.Plumbiller.publicaddon.mapart.MapFrameSelector.SelectionBox;
import com.Plumbiller.publicaddon.mapart.MapFrameSelector.SelectionExtraction;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils.UnlockedMapHandling;
import com.Plumbiller.publicaddon.mapart.MapPlacementManager;
import com.Plumbiller.publicaddon.mapart.MapStateTracker;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.LayoutCellDto;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioLayoutDto;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioRenderUtils;
import com.Plumbiller.publicaddon.mapart.studio.StudioBlueprint;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Manages binary 128-bit UUID mapart collection hash groups using world Left/Right-click corner selections.
 */
public class MapArtGroupCommand extends CompatCommand {
    private static final CompatSuggestionProvider SUGGEST_GROUPS = (ctx, sb) -> {
        Path dir = MapGroupUtils.resolveGroupPath("_").getParent();
        if (dir == null || !Files.isDirectory(dir))
            return sb.buildFuture();
        try (var stream = Files.list(dir)) {
            List<String> names = stream.filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .map(n -> n.endsWith(".group") ? n.substring(0, n.length() - 6) : n)
                    .toList();
            return SharedSuggestionProvider.suggest(names, sb);
        } catch (IOException e) {
            return sb.buildFuture();
        }
    };

    public MapArtGroupCommand() {
        super("mapartgroup", "Select mapart corners in-world and create, manage, or compare mapart groups.");
    }

    @Override
    public void buildCompat(CompatLiteral builder) {
        builder.executes(ctx -> printUsage());

        builder.then(compatLiteral("list").executes(ctx -> printUsage()));
        builder.then(compatLiteral("help").executes(ctx -> printUsage()));

        builder.then(compatLiteral("selector")
                .executes(ctx -> setSelectorMode(null))
                .then(compatLiteral("on").executes(ctx -> setSelectorMode(true)))
                .then(compatLiteral("off").executes(ctx -> setSelectorMode(false)))
                .then(compatLiteral("toggle").executes(ctx -> setSelectorMode(null))));
        builder.then(compatLiteral("wand").executes(ctx -> setSelectorMode(null)));

        builder.then(compatLiteral("deselect").executes(ctx -> deselect()));
        builder.then(compatLiteral("cancel").executes(ctx -> cancelSelector()));
        builder.then(compatLiteral("addbox").executes(ctx -> commitBox()));

        builder.then(compatLiteral("select").then(compatArgument("group", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                .executes(ctx -> selectGroup(StringArgumentType.getString(ctx, "group")))));
        builder.then(compatLiteral("set").then(compatArgument("group", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                .executes(ctx -> selectGroup(StringArgumentType.getString(ctx, "group")))));
        builder.then(compatLiteral("use").then(compatArgument("group", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                .executes(ctx -> selectGroup(StringArgumentType.getString(ctx, "group")))));

        builder.then(compatLiteral("create").then(compatArgument("group", StringArgumentType.word())
                .executes(ctx -> createFromSelection(StringArgumentType.getString(ctx, "group"), true))));
        builder.then(compatLiteral("createkeep").then(compatArgument("group", StringArgumentType.word())
                .executes(ctx -> createFromSelection(StringArgumentType.getString(ctx, "group"), false))));
        builder.then(compatLiteral("createmulti").then(compatArgument("prefix", StringArgumentType.word())
                .executes(ctx -> createMultiFromBoxes(StringArgumentType.getString(ctx, "prefix")))));

        builder.then(compatLiteral("append").then(compatArgument("group", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                .executes(ctx -> appendSelection(StringArgumentType.getString(ctx, "group")))));
        builder.then(compatLiteral("add").then(compatArgument("group", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                .executes(ctx -> appendSelection(StringArgumentType.getString(ctx, "group")))));

        builder.then(compatLiteral("delete").then(compatArgument("group", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                .executes(ctx -> deleteGroup(StringArgumentType.getString(ctx, "group")))));

        builder.then(compatLiteral("insert").executes(ctx -> insertHeldMap()));

        builder.then(compatLiteral("compare")
                .then(compatArgument("group1", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                        .then(compatArgument("group2", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                                .executes(ctx -> compareGroups(
                                        StringArgumentType.getString(ctx, "group1"),
                                        StringArgumentType.getString(ctx, "group2"))))));

        builder.then(compatLiteral("reset").executes(ctx -> resetGroup()));
        builder.then(compatLiteral("clear").executes(ctx -> resetGroup()));

        builder.then(compatLiteral("hang")
                .executes(ctx -> hangGroup(null))
                .then(compatLiteral("stop").executes(ctx -> stopHang()))
                .then(compatArgument("group", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                        .executes(ctx -> hangGroup(StringArgumentType.getString(ctx, "group")))));
        builder.then(compatLiteral("disarm").executes(ctx -> stopHang()));

        builder.then(compatLiteral("unhang")
                .executes(ctx -> unhangGroup(null))
                .then(compatLiteral("stop").executes(ctx -> stopUnhang()))
                .then(compatArgument("group", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                        .executes(ctx -> unhangGroup(StringArgumentType.getString(ctx, "group")))));

        builder.then(compatLiteral("info").executes(ctx -> {
            HashSet<UUID> cur = MapGroupUtils.getCurrentGroup();
            String name = MapGroupUtils.getCurrentGroupName();
            if (cur == null) {
                info("No mapart group is currently active.");
            } else {
                info("Active group '%s' (%d unique map hashes).", name == null ? "unnamed" : name, cur.size());
            }
            if (mc.level != null && MapFrameSelector.hasCompleteSelection(mc.level)) {
                SelectionExtraction ex = MapFrameSelector.extractUuidsFromSelection(mc,
                        MapGroupUtils.getUnlockedHandling() == UnlockedMapHandling.SKIP);
                info("World selection: %d box(es), %d filled frame(s), %d unique map(s).",
                        MapFrameSelector.getBoxCount(mc.level), ex.filledMapFrames(), ex.uuids().size());
            } else if (MapFrameSelector.hasAnyCorner()) {
                info("World selection: 1 corner set — pick the opposite corner to complete the box.");
            }
            return SINGLE_SUCCESS;
        }));
    }

    private int setSelectorMode(Boolean target) {
        MapartHelper cfg = MapartHelper.get();
        if (cfg == null) {
            error("MapartHelper module not found.");
            return SINGLE_SUCCESS;
        }
        boolean next = target != null ? target : !cfg.selectorEnabled.get();
        if (next && !cfg.isActive()) {
            cfg.toggle();
        }
        cfg.selectorEnabled.set(next);
        return SINGLE_SUCCESS;
    }

    private int deselect() {
        MapFrameSelector.clearSelection();
        info("Cleared mapart corner selection.");
        return SINGLE_SUCCESS;
    }

    private int cancelSelector() {
        MapFrameSelector.clearSelection();
        MapartHelper cfg = MapartHelper.get();
        if (cfg != null) {
            if (cfg.selectorEnabled.get()) {
                cfg.selectorEnabled.set(false);
            }
            cfg.getPlacementManager().stopGroupUnhang();
            cfg.getPlacementManager().clearStudioBlueprint();
            cfg.getPlacementManager().clearCanvasWarning();
        }
        info("Cancelled selection and cleared active selector/hang/unhang tasks.");
        return SINGLE_SUCCESS;
    }

    private int commitBox() {
        if (mc.level == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        if (MapFrameSelector.commitCurrentBox(mc.level)) {
            info("Locked current selection box (total: %d). Left & Right click another wall to add more.",
                    MapFrameSelector.getBoxCount(mc.level));
        } else {
            error("Complete both Corner 1 (Left-Click) and Corner 2 (Right-Click) first.");
        }
        return SINGLE_SUCCESS;
    }

    private int selectGroup(String name) {
        byte[] data = MapGroupUtils.loadGroupBytes(name);
        if (data == null) {
            error("Group file not found: " + name);
            return SINGLE_SUCCESS;
        }
        HashSet<UUID> set = MapGroupUtils.decodeGroupBytes(data);
        MapGroupUtils.setCurrentGroup(set, name);
        MapStateTracker.invalidateHighlightCaches();
        info("Selected group '%s' (%d maps).", name, set.size());
        return SINGLE_SUCCESS;
    }

    private int deleteGroup(String name) {
        if (MapGroupUtils.deleteGroup(name)) {
            MapStateTracker.invalidateHighlightCaches();
            info("Deleted group '%s'.", name);
        } else {
            error("Group file not found: " + name);
        }
        return SINGLE_SUCCESS;
    }

    private int createFromSelection(String name, boolean allowAutoClear) {
        if (mc.level == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        if (!MapFrameSelector.hasCompleteSelection(mc.level)) {
            warnNoSelection();
            return SINGLE_SUCCESS;
        }
        boolean skipUnlocked = MapGroupUtils.getUnlockedHandling() == UnlockedMapHandling.SKIP;
        SelectionExtraction ex = MapFrameSelector.extractUuidsFromSelection(mc, skipUnlocked);
        if (ex.uuids().isEmpty()) {
            error("No valid maps found inside selection (%d frame(s), %d unloaded, %d unlocked skipped).",
                    ex.filledMapFrames(), ex.unloadedMaps(), ex.skippedUnlocked());
            return SINGLE_SUCCESS;
        }
        HashSet<UUID> set = new HashSet<>(ex.uuids());
        if (!MapGroupUtils.saveGroupBytes(name, MapGroupUtils.encodeGroupSet(set))) {
            error("Failed to save group '%s'.", name);
            return SINGLE_SUCCESS;
        }
        MapGroupUtils.setCurrentGroup(set, name);
        MapStateTracker.invalidateHighlightCaches();
        boolean layoutSaved = MapFrameSelector.saveWallLayoutForGroup(mc, name);
        info("Created & activated group '%s' with %d unique map(s) from %d frame(s)%s.",
                name, set.size(), ex.filledMapFrames(),
                layoutSaved ? " (saved WxH layout for Studio)" : "");
        if (ex.skippedUnlocked() > 0 || ex.unloadedMaps() > 0) {
            info("  (Skipped %d unlocked, %d unloaded)", ex.skippedUnlocked(), ex.unloadedMaps());
        }
        MapartHelper cfg = MapartHelper.get();
        if (allowAutoClear && cfg != null && cfg.selectorAutoClearOnCreate.get()) {
            MapFrameSelector.clearSelection();
            info("Selection cleared — ready for the next mapart.");
        }
        return SINGLE_SUCCESS;
    }

    private int createMultiFromBoxes(String prefix) {
        if (mc.level == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        if (!MapFrameSelector.hasCompleteSelection(mc.level)) {
            warnNoSelection();
            return SINGLE_SUCCESS;
        }
        boolean skipUnlocked = MapGroupUtils.getUnlockedHandling() == UnlockedMapHandling.SKIP;
        SelectionExtraction ex = MapFrameSelector.extractUuidsFromSelection(mc, skipUnlocked);
        List<SelectionBox> worldBoxes = MapFrameSelector.getAllBoxes(MultiVersionCompat.getWorldDimensionId(mc.level));
        List<Set<UUID>> boxes = ex.perBoxUuids();
        int created = 0;
        String lastCreatedName = null;
        HashSet<UUID> lastSet = null;
        for (int i = 0; i < boxes.size(); ++i) {
            Set<UUID> boxSet = boxes.get(i);
            if (boxSet.isEmpty())
                continue;
            String groupName = boxes.size() == 1 ? prefix : (prefix + "_" + (i + 1));
            if (MapGroupUtils.saveGroupBytes(groupName, MapGroupUtils.encodeGroupSet(boxSet))) {
                if (i < worldBoxes.size()) {
                    MapFrameSelector.saveWallLayoutForBox(mc, worldBoxes.get(i), groupName);
                }
                created++;
                lastCreatedName = groupName;
                lastSet = new HashSet<>(boxSet);
                info("  Saved '%s' (%d map(s))", groupName, boxSet.size());
            }
        }
        if (created == 0) {
            error("No valid maps found in any selected box.");
            return SINGLE_SUCCESS;
        }
        if (lastCreatedName != null && lastSet != null) {
            MapGroupUtils.setCurrentGroup(lastSet, lastCreatedName);
            MapStateTracker.invalidateHighlightCaches();
        }
        info("Created %d group(s) from %d selected box(es).", created, boxes.size());
        MapartHelper cfg = MapartHelper.get();
        if (cfg != null && cfg.selectorAutoClearOnCreate.get()) {
            MapFrameSelector.clearSelection();
        }
        return SINGLE_SUCCESS;
    }

    private int appendSelection(String name) {
        if (mc.level == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        if (!MapFrameSelector.hasCompleteSelection(mc.level)) {
            warnNoSelection();
            return SINGLE_SUCCESS;
        }
        boolean skipUnlocked = MapGroupUtils.getUnlockedHandling() == UnlockedMapHandling.SKIP;
        SelectionExtraction ex = MapFrameSelector.extractUuidsFromSelection(mc, skipUnlocked);
        if (ex.uuids().isEmpty()) {
            error("No valid maps found inside selection.");
            return SINGLE_SUCCESS;
        }
        byte[] existing = MapGroupUtils.loadGroupBytes(name);
        HashSet<UUID> set = existing != null ? MapGroupUtils.decodeGroupBytes(existing) : new HashSet<>();
        int before = set.size();
        set.addAll(ex.uuids());
        if (!MapGroupUtils.saveGroupBytes(name, MapGroupUtils.encodeGroupSet(set))) {
            error("Failed to save group '%s'.", name);
            return SINGLE_SUCCESS;
        }
        MapGroupUtils.setCurrentGroup(set, name);
        MapStateTracker.invalidateHighlightCaches();
        info("Appended %d new map(s) to '%s' (total: %d).", set.size() - before, name, set.size());
        MapartHelper cfg = MapartHelper.get();
        if (cfg != null && cfg.selectorAutoClearOnCreate.get()) {
            MapFrameSelector.clearSelection();
        }
        return SINGLE_SUCCESS;
    }

    private void warnNoSelection() {
        error("No world mapart corners selected yet.");
        if (mc.player != null) {
            MutableComponent hint = Component.literal("Enable selector with ")
                    .withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(".mapartgroup selector")
                            .withStyle(ChatFormatting.AQUA, ChatFormatting.UNDERLINE)
                            .withStyle(s -> s
                                    .withClickEvent(new ClickEvent.SuggestCommand(".mapartgroup selector"))
                                    .withHoverEvent(new HoverEvent.ShowText(Component.literal("Toggle World Selector")))))
                    .append(Component.literal(", then Left-Click Corner 1 & Right-Click Corner 2 on item frames.")
                            .withStyle(ChatFormatting.GRAY));
            MultiVersionCompat.displayClientMessage(mc.player, hint, false);
        }
    }

    private int insertHeldMap() {
        if (mc.player == null || mc.level == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        HashSet<UUID> cur = MapGroupUtils.getCurrentGroup();
        String name = MapGroupUtils.getCurrentGroupName();
        if (cur == null || name == null) {
            error("Select a group first with .mapartgroup select <group>");
            return SINGLE_SUCCESS;
        }
        ItemStack held = mc.player.getMainHandItem();
        if (!held.is(Items.FILLED_MAP)) {
            error("Hold a filled map in your main hand.");
            return SINGLE_SUCCESS;
        }
        MapItemSavedData state = MapItem.getSavedData(held.get(DataComponents.MAP_ID), mc.level);
        UUID id = MapGroupUtils.getIdForMapState(state);
        if (id == null) {
            error("Cannot resolve hash for held map (ensure it is loaded/locked).");
            return SINGLE_SUCCESS;
        }
        if (cur.add(id)) {
            MapGroupUtils.setCurrentGroup(cur, name);
            MapGroupUtils.saveGroupBytes(name, MapGroupUtils.encodeGroupSet(cur));
            MapStateTracker.invalidateHighlightCaches();
            info("Inserted map hash into '%s' (total: %d).", name, cur.size());
        } else {
            info("Held map is already in '%s'.", name);
        }
        return SINGLE_SUCCESS;
    }

    private int compareGroups(String g1, String g2) {
        byte[] b1 = MapGroupUtils.loadGroupBytes(g1);
        byte[] b2 = MapGroupUtils.loadGroupBytes(g2);
        if (b1 == null || b2 == null) {
            error("Could not load both groups (%s, %s).", g1, g2);
            return SINGLE_SUCCESS;
        }
        HashSet<UUID> set1 = MapGroupUtils.decodeGroupBytes(b1);
        HashSet<UUID> set2 = MapGroupUtils.decodeGroupBytes(b2);

        HashSet<UUID> intersection = new HashSet<>(set1);
        intersection.retainAll(set2);

        HashSet<UUID> onlyIn1 = new HashSet<>(set1);
        onlyIn1.removeAll(set2);

        HashSet<UUID> onlyIn2 = new HashSet<>(set2);
        onlyIn2.removeAll(set1);

        String base = g1 + "_vs_" + g2;
        MapGroupUtils.saveGroupBytes(base + "_shared", MapGroupUtils.encodeGroupSet(intersection));
        MapGroupUtils.saveGroupBytes(base + "_only_" + g1, MapGroupUtils.encodeGroupSet(onlyIn1));
        MapGroupUtils.saveGroupBytes(base + "_only_" + g2, MapGroupUtils.encodeGroupSet(onlyIn2));

        MapGroupUtils.setCurrentGroup(onlyIn2, base + "_only_" + g2);
        MapStateTracker.invalidateHighlightCaches();
        info("Compared '%s' (%d) vs '%s' (%d): %d shared, %d only in %s, %d only in %s (selected).",
                g1, set1.size(), g2, set2.size(), intersection.size(), onlyIn1.size(), g1, onlyIn2.size(), g2);
        return SINGLE_SUCCESS;
    }

    private int resetGroup() {
        MapGroupUtils.setCurrentGroup(null, null);
        MapStateTracker.invalidateHighlightCaches();
        info("Cleared active mapart group.");
        return SINGLE_SUCCESS;
    }

    private int hangGroup(String requestedGroup) {
        if (mc.player == null || mc.level == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        MapartHelper cfg = MapartHelper.get();
        if (cfg == null) {
            error("MapartHelper module not found.");
            return SINGLE_SUCCESS;
        }
        String groupName = requestedGroup != null ? requestedGroup : MapGroupUtils.getCurrentGroupName();
        if (groupName == null || groupName.isBlank()) {
            error("No active group selected. Use .mapartgroup hang <group> or select a group first.");
            return SINGLE_SUCCESS;
        }

        // Select the group if requested or not active yet
        if (!groupName.equals(MapGroupUtils.getCurrentGroupName())) {
            byte[] data = MapGroupUtils.loadGroupBytes(groupName);
            if (data != null) {
                HashSet<UUID> set = MapGroupUtils.decodeGroupBytes(data);
                MapGroupUtils.setCurrentGroup(set, groupName);
                MapStateTracker.invalidateHighlightCaches();
            }
        }

        StudioLayoutDto dto;
        try {
            dto = MapStudioRenderUtils.loadLayout(groupName);
        } catch (IOException e) {
            error("Failed loading saved layout for '%s': %s", groupName, e.getMessage());
            return SINGLE_SUCCESS;
        }
        if (dto == null || dto.cells == null || dto.cells.isEmpty()) {
            error("No WxH wall layout saved for '%s'. Re-create it from a wall or arrange & save in .mapartstudio first.",
                    groupName);
            return SINGLE_SUCCESS;
        }

        int w = Math.max(1, dto.width);
        int h = Math.max(1, dto.height);
        GridCell[][] grid = new GridCell[h][w];
        for (LayoutCellDto lc : dto.cells) {
            if (lc.col >= 0 && lc.col < w && lc.row >= 0 && lc.row < h && lc.uuid != null) {
                grid[lc.row][lc.col] = new GridCell(UUID.fromString(lc.uuid), lc.rotSteps, lc.hintName, lc.hintMapId);
            }
        }

        if (!cfg.isActive()) {
            cfg.toggle();
        }
        if (cfg.selectorEnabled.get()) {
            cfg.selectorEnabled.set(false);
        }

        StudioBlueprint bp = new StudioBlueprint(w, h, grid, groupName);
        cfg.getPlacementManager().tryArmBlueprintWithWallCheck(mc, bp, true);
        return SINGLE_SUCCESS;
    }

    private int stopHang() {
        MapartHelper cfg = MapartHelper.get();
        if (cfg != null) {
            cfg.getPlacementManager().clearStudioBlueprint();
            cfg.getPlacementManager().clearCanvasWarning();
        }
        info("Disarmed group placer.");
        return SINGLE_SUCCESS;
    }

    private int unhangGroup(String requestedGroup) {
        if (mc.player == null || mc.level == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        MapartHelper cfg = MapartHelper.get();
        if (cfg == null) {
            error("MapartHelper module not found.");
            return SINGLE_SUCCESS;
        }
        if (!cfg.isActive()) {
            cfg.toggle();
        }
        MapPlacementManager pm = cfg.getPlacementManager();

        // 1) Explicit corner selection takes priority when no <group> argument was passed
        if (requestedGroup == null && MapFrameSelector.hasCompleteSelection(mc.level)) {
            List<ItemFrame> targets = MapFrameSelector.getSelectedFrames(mc.level).stream()
                    .filter(ife -> ife.getItem().is(Items.FILLED_MAP))
                    .toList();
            if (targets.isEmpty()) {
                error("No hung filled maps found inside your world selection.");
                return SINGLE_SUCCESS;
            }
            MapFrameSelector.clearSelection();
            if (cfg.selectorEnabled.get()) {
                cfg.selectorEnabled.set(false);
            }
            pm.startGroupUnhang(targets, "selection");
            info("Started unhanging %d map(s) from selection (remaining frames highlighted in red).", targets.size());
            return SINGLE_SUCCESS;
        }

        // 2) Otherwise unhang all nearby frames belonging to <requestedGroup> or the active group
        String groupName = requestedGroup != null ? requestedGroup : MapGroupUtils.getCurrentGroupName();
        HashSet<UUID> groupSet;
        if (requestedGroup != null) {
            byte[] data = MapGroupUtils.loadGroupBytes(requestedGroup);
            if (data == null) {
                error("Group file not found: " + requestedGroup);
                return SINGLE_SUCCESS;
            }
            groupSet = MapGroupUtils.decodeGroupBytes(data);
            MapGroupUtils.setCurrentGroup(groupSet, requestedGroup);
            MapStateTracker.invalidateHighlightCaches();
        } else {
            groupSet = MapGroupUtils.getCurrentGroup();
        }

        if (groupSet == null || groupSet.isEmpty()) {
            error("Select a group (.mapartgroup select <name>) or corner selection first.");
            return SINGLE_SUCCESS;
        }

        List<ItemFrame> nearby = mc.level.getEntitiesOfClass(
                ItemFrame.class, mc.player.getBoundingBox().inflate(128, 64, 128),
                ife -> ife.getItem().is(Items.FILLED_MAP));
        List<ItemFrame> targets = new ArrayList<>();
        for (ItemFrame ife : nearby) {
            MapItemSavedData st = MapItem.getSavedData(ife.getItem(), mc.level);
            UUID uuid = st == null ? null : MapGroupUtils.getIdForMapState(st, false);
            if (uuid == null)
                continue;
            for (UUID gId : groupSet) {
                if (StudioBlueprint.matchesCell(gId, uuid)) {
                    targets.add(ife);
                    break;
                }
            }
        }
        if (targets.isEmpty()) {
            error("No nearby hung item frames matched group '%s'.", groupName == null ? "active" : groupName);
            return SINGLE_SUCCESS;
        }

        if (cfg.selectorEnabled.get()) {
            cfg.selectorEnabled.set(false);
        }
        pm.startGroupUnhang(targets, groupName == null ? "group" : groupName);
        info("Started unhanging %d map(s) from group '%s' (remaining frames highlighted in red).",
                targets.size(), groupName == null ? "active" : groupName);
        return SINGLE_SUCCESS;
    }

    private int stopUnhang() {
        MapartHelper cfg = MapartHelper.get();
        if (cfg != null) {
            cfg.getPlacementManager().stopGroupUnhang();
        }
        info("Stopped group unhanging.");
        return SINGLE_SUCCESS;
    }

    private int printUsage() {
        HashSet<UUID> cur = MapGroupUtils.getCurrentGroup();
        String name = MapGroupUtils.getCurrentGroupName();
        info("Active group: %s", cur == null ? "none" : name + " (" + cur.size() + " maps)");
        MapartHelper cfg = MapartHelper.get();
        boolean selOn = cfg != null && cfg.selectorEnabled.get();
        info("Selector: %s | Selection: %s",
                selOn ? "ON" : "OFF",
                mc.level != null && MapFrameSelector.hasCompleteSelection(mc.level)
                        ? MapFrameSelector.getBoxCount(mc.level) + " box(es)"
                        : (MapFrameSelector.hasAnyCorner() ? "1 corner" : "none"));
        List<String> saved = MapGroupUtils.listSavedGroupNames();
        if (!saved.isEmpty()) {
            info("Saved groups: %s", String.join(", ", saved));
        }
        info("Usage:");
        info("  .mapartgroup selector [on|off] - Toggle L/R-Click item frame corner selector");
        info("  .mapartgroup create <name>     - Create group from selected world corners");
        info("  .mapartgroup hang [group|stop] - Verify wall room & arm placer (green targets)");
        info("  .mapartgroup unhang [grp|stop] - Auto-unhang selection or group (red targets)");
        info("  .mapartgroup createkeep <name> | createmulti <pfx> | append <name> | addbox");
        info("  .mapartgroup deselect | cancel - Clear selection (cancel exits & stops tasks)");
        info("  .mapartgroup select <name> | delete <name> | compare <g1> <g2> | insert | reset");
        return SINGLE_SUCCESS;
    }
}
