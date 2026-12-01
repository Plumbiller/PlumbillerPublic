package com.Plumbiller.publicaddon.commands;

import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.MapStateTracker;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import meteordevelopment.meteorclient.commands.Command;
import net.minecraft.command.CommandSource;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.map.MapState;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Manages binary 128-bit UUID mapart collection hash groups.
 */
public class MapArtGroupCommand extends Command {
    private static final SuggestionProvider<CommandSource> SUGGEST_GROUPS = (ctx, sb) -> {
        Path dir = MapGroupUtils.resolveGroupPath("_").getParent();
        if (dir == null || !Files.isDirectory(dir))
            return sb.buildFuture();
        try (var stream = Files.list(dir)) {
            List<String> names = stream.filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .map(n -> n.endsWith(".group") ? n.substring(0, n.length() - 6) : n)
                    .toList();
            return CommandSource.suggestMatching(names, sb);
        } catch (IOException e) {
            return sb.buildFuture();
        }
    };

    public MapArtGroupCommand() {
        super("mapartgroup", "Creates, selects, appends, inserts, or compares mapart hash groups.");
    }

    @Override
    public void build(LiteralArgumentBuilder<CommandSource> builder) {
        builder.executes(ctx -> printUsage());

        builder.then(literal("list").executes(ctx -> printUsage()));
        builder.then(literal("help").executes(ctx -> printUsage()));

        builder.then(literal("select").then(argument("group", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                .executes(ctx -> selectGroup(StringArgumentType.getString(ctx, "group")))));

        builder.then(literal("set").then(argument("group", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                .executes(ctx -> selectGroup(StringArgumentType.getString(ctx, "group")))));

        builder.then(literal("create").then(argument("group", StringArgumentType.word())
                .executes(ctx -> createGroup(StringArgumentType.getString(ctx, "group")))));

        builder.then(literal("append").then(argument("group", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                .executes(ctx -> appendGroup(StringArgumentType.getString(ctx, "group")))));

        builder.then(literal("expand").then(argument("group", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                .executes(ctx -> appendGroup(StringArgumentType.getString(ctx, "group")))));

        builder.then(literal("insert").executes(ctx -> insertHeldMap()));

        builder.then(literal("compare")
                .then(argument("group1", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                        .then(argument("group2", StringArgumentType.word()).suggests(SUGGEST_GROUPS)
                                .executes(ctx -> compareGroups(
                                        StringArgumentType.getString(ctx, "group1"),
                                        StringArgumentType.getString(ctx, "group2"))))));

        builder.then(literal("reset").executes(ctx -> resetGroup()));
        builder.then(literal("clear").executes(ctx -> resetGroup()));

        builder.then(literal("info").executes(ctx -> {
            HashSet<UUID> cur = MapGroupUtils.getCurrentGroup();
            String name = MapGroupUtils.getCurrentGroupName();
            if (cur == null) {
                info("No mapart group is currently selected.");
            } else {
                info("Selected group '%s' (%d unique map hashes).", name == null ? "unnamed" : name, cur.size());
            }
            return SINGLE_SUCCESS;
        }));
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

    private int createGroup(String name) {
        if (mc.world == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        Set<UUID> loaded = MapGroupUtils.getLegitLoadedMaps(mc.world);
        if (loaded.isEmpty()) {
            error("No valid locked maps loaded in this session.");
            return SINGLE_SUCCESS;
        }
        byte[] encoded = MapGroupUtils.encodeGroupSet(loaded);
        if (!MapGroupUtils.saveGroupBytes(name, encoded)) {
            error("Failed to save group '%s'.", name);
            return SINGLE_SUCCESS;
        }
        HashSet<UUID> set = new HashSet<>(loaded);
        MapGroupUtils.setCurrentGroup(set, name);
        MapStateTracker.invalidateHighlightCaches();
        info("Created and selected group '%s' with %d maps.", name, set.size());
        return SINGLE_SUCCESS;
    }

    private int appendGroup(String name) {
        if (mc.world == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        byte[] existing = MapGroupUtils.loadGroupBytes(name);
        HashSet<UUID> set = existing != null ? MapGroupUtils.decodeGroupBytes(existing) : new HashSet<>();
        int before = set.size();
        set.addAll(MapGroupUtils.getLegitLoadedMaps(mc.world));
        if (!MapGroupUtils.saveGroupBytes(name, MapGroupUtils.encodeGroupSet(set))) {
            error("Failed to save group '%s'.", name);
            return SINGLE_SUCCESS;
        }
        MapGroupUtils.setCurrentGroup(set, name);
        MapStateTracker.invalidateHighlightCaches();
        info("Appended %d new map(s) to '%s' (total: %d).", set.size() - before, name, set.size());
        return SINGLE_SUCCESS;
    }

    private int insertHeldMap() {
        if (mc.player == null || mc.world == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        HashSet<UUID> cur = MapGroupUtils.getCurrentGroup();
        String name = MapGroupUtils.getCurrentGroupName();
        if (cur == null || name == null) {
            error("Select a group first with .mapartgroup select <group>");
            return SINGLE_SUCCESS;
        }
        ItemStack held = mc.player.getMainHandStack();
        if (!held.isOf(Items.FILLED_MAP)) {
            error("Hold a filled map in your main hand.");
            return SINGLE_SUCCESS;
        }
        MapState state = FilledMapItem.getMapState(held.get(DataComponentTypes.MAP_ID), mc.world);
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
        info("Cleared selected mapart group.");
        return SINGLE_SUCCESS;
    }

    private int printUsage() {
        HashSet<UUID> cur = MapGroupUtils.getCurrentGroup();
        String name = MapGroupUtils.getCurrentGroupName();
        info("Active group: %s", cur == null ? "none" : name + " (" + cur.size() + " maps)");
        Path dir = MapGroupUtils.resolveGroupPath("_").getParent();
        if (dir != null && Files.isDirectory(dir)) {
            try (var stream = Files.list(dir)) {
                List<String> saved = stream.filter(Files::isRegularFile)
                        .map(p -> p.getFileName().toString())
                        .map(n -> n.endsWith(".group") ? n.substring(0, n.length() - 6) : n)
                        .sorted(String.CASE_INSENSITIVE_ORDER)
                        .toList();
                if (!saved.isEmpty()) {
                    info("Saved groups: %s", String.join(", ", saved));
                }
            } catch (IOException ignored) {
            }
        }
        info("Usage: .mapartgroup create <name> | select <name> | append <name> | insert | compare <g1> <g2> | reset");
        return SINGLE_SUCCESS;
    }
}
