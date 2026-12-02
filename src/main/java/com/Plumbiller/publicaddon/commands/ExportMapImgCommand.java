package com.Plumbiller.publicaddon.commands;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.mapart.MapFrameSelector;
import com.Plumbiller.publicaddon.mapart.MapRelationUtils;
import com.Plumbiller.publicaddon.mapart.MapRelationUtils.RelatedMapsData;
import com.Plumbiller.publicaddon.util.FileManager;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import net.minecraft.block.MapColor;
import net.minecraft.command.CommandSource;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.component.type.MapIdComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.map.MapState;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Direction.Axis;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Vec3i;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Exports mapart PNG images (and optional tile TSV metadata) from inventory, shulkers, bundles, or item frame walls.
 */
public class ExportMapImgCommand extends Command {
    private static final Pattern SHAPE_PATTERN = Pattern.compile("(?:as_)?([1-9][0-9]*)[x*]([1-9][0-9]*)");
    private static final BinaryOperator<ItemFrameEntity> PICK_FIRST = (a, b) -> a;

    private record Shape(int w, int h) {
    }

    private record MapWall(Direction dir, int axisCoord) {
    }

    private int overwritten;

    public ExportMapImgCommand() {
        super("exportmapimg", "Exports mapart images as PNG from hung item frames, inventory, shulkers, or bundles.");
    }

    @Override
    public void build(LiteralArgumentBuilder<CommandSource> builder) {
        builder.executes(ctx -> runNoArg(null));

        builder.then(literal("help").executes(ctx -> printHelp()));
        builder.then(literal("inv").executes(ctx -> runInInventory()));
        builder.then(literal("in_inv").executes(ctx -> runInInventory()));

        builder.then(literal("all_walls")
                .executes(ctx -> runAllWalls(null))
                .then(argument("as_NxM", StringArgumentType.word())
                        .executes(ctx -> runAllWalls(parseShape(StringArgumentType.getString(ctx, "as_NxM"))))));

        builder.then(literal("all_names").executes(ctx -> runAllNames()));

        builder.then(literal("by_name")
                .then(argument("map_name", StringArgumentType.greedyString())
                        .executes(ctx -> runByName(StringArgumentType.getString(ctx, "map_name")))));

        builder.then(argument("x1", IntegerArgumentType.integer())
                .then(argument("y1", IntegerArgumentType.integer())
                        .then(argument("z1", IntegerArgumentType.integer())
                                .then(argument("x2", IntegerArgumentType.integer())
                                        .then(argument("y2", IntegerArgumentType.integer())
                                                .then(argument("z2", IntegerArgumentType.integer())
                                                        .executes(ctx -> runArea(ctx, null))
                                                        .then(argument("as_NxM", StringArgumentType.word())
                                                                .executes(ctx -> runArea(ctx, parseShape(
                                                                        StringArgumentType.getString(ctx, "as_NxM")))))))))));

        builder.then(argument("as_NxM", StringArgumentType.word())
                .executes(ctx -> {
                    String arg = StringArgumentType.getString(ctx, "as_NxM");
                    Shape shape = parseShape(arg);
                    if (shape == null) {
                        error("Unknown subcommand or invalid NxM shape: " + arg);
                        return printHelp();
                    }
                    return runNoArg(shape);
                }));
    }

    private int printHelp() {
        info("Export Mapart PNGs (.minecraft/PlumbillerAddon/mapart_exports/):");
        info("  .exportmapimg             - Export the map wall you are looking at (or inventory if none)");
        info("  .exportmapimg inv         - Export loaded maps from your inventory / shulkers / bundles");
        info("  .exportmapimg all_walls   - Export every loaded map wall nearby");
        info("  .exportmapimg all_names   - Export each named mapart set nearby");
        info("  .exportmapimg by_name <n> - Export a named mapart set matching <n>");
        info("  .exportmapimg <x1> <y1> <z1> <x2> <y2> <z2> [NxM]");
        return SINGLE_SUCCESS;
    }

    private static Shape parseShape(String arg) {
        if (arg == null)
            return null;
        Matcher m = SHAPE_PATTERN.matcher(arg);
        if (!m.find())
            return null;
        return new Shape(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
    }

    private static List<ItemFrameEntity> getItemFramesWithMaps() {
        if (MinecraftWorldHelper.notReady(mc))
            return List.of();
        List<ItemFrameEntity> out = new ArrayList<>();
        for (Entity e : mc.world.getEntities()) {
            if (e instanceof ItemFrameEntity ife && ife.getHeldItemStack().isOf(Items.FILLED_MAP)) {
                out.add(ife);
            }
        }
        return out;
    }

    private static void rotate90(byte[] matrix) {
        for (int i = 0; i < 128; ++i) {
            for (int j = i + 1; j < 128; ++j) {
                byte tmp = matrix[i * 128 + j];
                matrix[i * 128 + j] = matrix[j * 128 + i];
                matrix[j * 128 + i] = tmp;
            }
        }
        for (int i = 0; i < 128; ++i) {
            for (int j = 0; j < 64; ++j) {
                byte tmp = matrix[i * 128 + j];
                matrix[i * 128 + j] = matrix[i * 128 + 127 - j];
                matrix[i * 128 + 127 - j] = tmp;
            }
        }
    }

    private static void rotate180(byte[] matrix) {
        for (int i = 0; i < 64; ++i) {
            for (int j = 0; j < 128; ++j) {
                byte tmp = matrix[i * 128 + j];
                matrix[i * 128 + j] = matrix[128 * (127 - i) + j];
                matrix[128 * (127 - i) + j] = tmp;
            }
        }
        for (int i = 0; i < 128; ++i) {
            for (int j = 0; j < 64; ++j) {
                byte tmp = matrix[i * 128 + j];
                matrix[i * 128 + j] = matrix[i * 128 + 127 - j];
                matrix[i * 128 + 127 - j] = tmp;
            }
        }
    }

    private static void rotate270(byte[] matrix) {
        rotate90(matrix);
        rotate90(matrix);
        rotate90(matrix);
    }

    private static BufferedImage renderGrid(List<MapState> states, int width) {
        int height = (states.size() - 1) / width + 1;
        BufferedImage img = new BufferedImage(128 * width, 128 * height, BufferedImage.TYPE_INT_ARGB);
        Iterator<MapState> it = states.iterator();
        for (int y = 0; y < height; ++y) {
            for (int x = 0; x < width; ++x) {
                if (!it.hasNext())
                    return img;
                byte[] colors = it.next().colors;
                int xo = x * 128;
                int yo = y * 128;
                for (int px = 0; px < 128; ++px) {
                    for (int py = 0; py < 128; ++py) {
                        img.setRGB(xo + px, yo + py, MapColor.getRenderColor(colors[px + py * 128] & 0xFF));
                    }
                }
            }
        }
        return img;
    }

    private int exportInventoryList(List<ItemStack> stacks, String name, int width, boolean combine, List<Path> savedOut) {
        List<MapState> directMaps = stacks.stream()
                .map(s -> FilledMapItem.getMapState(s.get(DataComponentTypes.MAP_ID), mc.world))
                .filter(Objects::nonNull)
                .toList();
        List<MapState> allMaps = InvUtils.getAllNestedItems(stacks.stream())
                .map(s -> FilledMapItem.getMapState(s.get(DataComponentTypes.MAP_ID), mc.world))
                .filter(Objects::nonNull)
                .toList();

        int count = 0;
        if (!directMaps.isEmpty()) {
            int w = combine && allMaps.size() > directMaps.size()
                    ? (int) Math.ceil(Math.sqrt(allMaps.size()))
                    : Math.min(width, directMaps.size());
            BufferedImage img = renderGrid(combine ? allMaps : directMaps, w);
            Path out = writePng(sanitizeName(name), img);
            if (out != null) {
                savedOut.add(out);
                ++count;
            }
            if (combine || allMaps.size() == directMaps.size())
                return count;
        }

        for (int i = 0; i < stacks.size(); ++i) {
            ItemStack stack = stacks.get(i);
            ContainerComponent container = stack.get(DataComponentTypes.CONTAINER);
            BundleContentsComponent bundle = stack.get(DataComponentTypes.BUNDLE_CONTENTS);
            if (container == null && bundle == null)
                continue;

            Text customName = stack.get(DataComponentTypes.CUSTOM_NAME);
            String containerName = customName != null ? customName.getString()
                    : name + "-slot" + i + "-" + stack.getItem().getName().getString();
            if (container != null) {
                List<ItemStack> sub = InvUtils.containerNonEmptyItems(container).toList();
                boolean subCombine = sub.stream()
                        .noneMatch(s -> FilledMapItem.getMapState(s.get(DataComponentTypes.MAP_ID), mc.world) != null);
                int w = subCombine ? (int) Math.ceil(Math.sqrt(Math.max(1, sub.size()))) : 9;
                count += exportInventoryList(sub, containerName, w, subCombine, savedOut);
            } else {
                List<ItemStack> sub = InvUtils.bundleItems(bundle).toList();
                int w = (int) Math.ceil(Math.sqrt(Math.max(1, sub.size())));
                count += exportInventoryList(sub, containerName, w, true, savedOut);
            }
        }
        return count;
    }

    private int runInInventory() {
        if (mc.player == null || mc.world == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        List<Path> saved = new ArrayList<>();
        exportInventoryList(MultiVersionCompat.getMainStacks(mc.player.getInventory()), "inventory", 9, false, saved);
        if (saved.isEmpty()) {
            error("No loaded filled maps found in inventory, shulkers, or bundles.");
        } else if (saved.size() == 1) {
            sendSavedMessage("Saved inventory map image to ", saved.get(0));
        } else {
            sendSavedMessage("Saved " + saved.size() + " map images to ", FileManager.getMapExportsDir());
        }
        return SINGLE_SUCCESS;
    }

    private int runNoArg(Shape shape) {
        if (mc.player == null || mc.world == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        if (MapFrameSelector.hasCompleteSelection(mc.world)) {
            List<ItemFrameEntity> selected = MapFrameSelector.getSelectedFrames(mc.world).stream()
                    .filter(f -> f.getHeldItemStack().isOf(Items.FILLED_MAP))
                    .toList();
            if (!selected.isEmpty()) {
                exportWallFrames(selected, shape, "selection_");
                return SINGLE_SUCCESS;
            }
        }
        ItemFrameEntity target = null;
        double bestScore = 0.0;
        Vec3d look = mc.player.getRotationVec(1.0F).normalize();
        List<ItemFrameEntity> frames = getItemFramesWithMaps();
        for (ItemFrameEntity ife : frames) {
            if (!mc.player.canSee(ife))
                continue;
            Vec3d delta = new Vec3d(ife.getX() - mc.player.getX(),
                    ife.getEyeY() - mc.player.getEyeY(),
                    ife.getZ() - mc.player.getZ());
            double dist = delta.length();
            if (dist < 1e-4)
                continue;
            double dot = look.dotProduct(delta.multiply(1.0 / dist));
            double score = (1.0 - 0.1 / dist) - dot;
            if (score < bestScore) {
                bestScore = score;
                target = ife;
            }
        }
        if (target == null) {
            int status = runInInventory();
            warning("No map wall in front of cursor; exported loaded inventory maps instead.");
            return status;
        }

        Direction facing = target.getFacing();
        Axis axis = facing.getAxis();
        int axisCoord = target.getBlockPos().getComponentAlongAxis(axis);
        Map<Vec3i, ItemFrameEntity> lookup = frames.stream()
                .filter(f -> f.getFacing() == facing && f.getBlockPos().getComponentAlongAxis(axis) == axisCoord)
                .collect(Collectors.toMap(ItemFrameEntity::getBlockPos, Function.identity(), PICK_FIRST));
        List<ItemFrameEntity> wall = getConnectedFrames(lookup, target);
        exportWallFrames(wall, shape, "");
        return SINGLE_SUCCESS;
    }

    private int runAllWalls(Shape shape) {
        if (mc.player == null || mc.world == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        overwritten = 0;
        Map<MapWall, List<ItemFrameEntity>> walls = getItemFramesWithMaps().stream()
                .collect(Collectors.groupingBy(ife -> new MapWall(
                        ife.getFacing(), ife.getBlockPos().getComponentAlongAxis(ife.getFacing().getAxis()))));
        int saved = 0;
        for (List<ItemFrameEntity> group : walls.values()) {
            Map<Vec3i, ItemFrameEntity> lookup = group.stream()
                    .collect(Collectors.toMap(ItemFrameEntity::getBlockPos, Function.identity(), PICK_FIRST, HashMap::new));
            while (!lookup.isEmpty()) {
                List<ItemFrameEntity> section = getConnectedFrames(lookup, lookup.values().iterator().next());
                int n = exportWallFrames(section, shape, "wall_");
                saved += n;
                section.stream().map(ItemFrameEntity::getBlockPos).forEach(lookup::remove);
            }
        }
        info("Exported %d map wall image(s) (%d overwritten).", saved, overwritten);
        return SINGLE_SUCCESS;
    }

    private int runAllNames() {
        if (mc.player == null || mc.world == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        HashSet<String> seen = new HashSet<>();
        Map<MapWall, List<ItemFrameEntity>> walls = getItemFramesWithMaps().stream()
                .filter(ife -> ife.getHeldItemStack().get(DataComponentTypes.CUSTOM_NAME) != null)
                .filter(ife -> seen.add(ife.getHeldItemStack().get(DataComponentTypes.CUSTOM_NAME).getString()))
                .collect(Collectors.groupingBy(ife -> new MapWall(
                        ife.getFacing(), ife.getBlockPos().getComponentAlongAxis(ife.getFacing().getAxis()))));
        int saved = 0;
        for (List<ItemFrameEntity> group : walls.values()) {
            Map<Vec3i, ItemFrameEntity> lookup = group.stream()
                    .collect(Collectors.toMap(ItemFrameEntity::getBlockPos, Function.identity(), PICK_FIRST, HashMap::new));
            while (!lookup.isEmpty()) {
                List<ItemFrameEntity> section = getConnectedFrames(lookup, lookup.values().iterator().next());
                IdentityHashMap<ItemStack, ItemFrameEntity> stackToIfe = new IdentityHashMap<>();
                for (ItemFrameEntity ife : section) {
                    stackToIfe.put(ife.getHeldItemStack(), ife);
                }
                List<ItemStack> remaining = new LinkedList<>(stackToIfe.keySet());
                while (!remaining.isEmpty()) {
                    ItemStack first = remaining.getFirst();
                    String name = first.getName().getString();
                    MapState state = FilledMapItem.getMapState(first.get(DataComponentTypes.MAP_ID), mc.world);
                    Boolean locked = state == null ? null : state.locked;
                    RelatedMapsData data = MapRelationUtils.getRelatedMapsByName(remaining, name, 1, locked, mc.world);
                    if (data.slots().size() <= 1) {
                        saved += exportWallFrames(List.of(stackToIfe.get(first)), null, "named_");
                        remaining.removeFirst();
                    } else {
                        List<ItemStack> related = new ArrayList<>(data.slots().size());
                        Iterator<ItemStack> it = remaining.iterator();
                        for (int i = 0, j = 0; i < data.slots().size(); ++i, ++j) {
                            while (j < data.slots().get(i)) {
                                it.next();
                                ++j;
                            }
                            related.add(it.next());
                            it.remove();
                        }
                        saved += exportWallFrames(related.stream().map(stackToIfe::get).toList(), null, "named_");
                    }
                }
                section.stream().map(ItemFrameEntity::getBlockPos).forEach(lookup::remove);
            }
        }
        info("Exported %d named mapart image(s).", saved);
        return SINGLE_SUCCESS;
    }

    private int runByName(String mapName) {
        if (mc.player == null || mc.world == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        IdentityHashMap<ItemStack, ItemFrameEntity> stackToIfe = new IdentityHashMap<>();
        for (ItemFrameEntity ife : getItemFramesWithMaps()) {
            stackToIfe.put(ife.getHeldItemStack(), ife);
        }
        List<ItemStack> slots = new ArrayList<>(stackToIfe.keySet());
        RelatedMapsData data = MapRelationUtils.getRelatedMapsByName(slots, mapName, 1, null, mc.world);
        if (data.slots().isEmpty()) {
            error("Unable to find map frames matching name: " + mapName);
            return SINGLE_SUCCESS;
        }
        List<ItemFrameEntity> matching = data.slots().stream().map(i -> stackToIfe.get(slots.get(i))).toList();
        exportWallFrames(matching, null, "named_");
        return SINGLE_SUCCESS;
    }

    private int runArea(com.mojang.brigadier.context.CommandContext<CommandSource> ctx, Shape shape) {
        if (mc.player == null || mc.world == null) {
            error("Not in a world.");
            return SINGLE_SUCCESS;
        }
        BlockPos p1 = new BlockPos(IntegerArgumentType.getInteger(ctx, "x1"),
                IntegerArgumentType.getInteger(ctx, "y1"),
                IntegerArgumentType.getInteger(ctx, "z1"));
        BlockPos p2 = new BlockPos(IntegerArgumentType.getInteger(ctx, "x2"),
                IntegerArgumentType.getInteger(ctx, "y2"),
                IntegerArgumentType.getInteger(ctx, "z2"));
        if (p1.getX() != p2.getX() && p1.getY() != p2.getY() && p1.getZ() != p2.getZ()) {
            error("Selection box must be flat along one axis.");
            return SINGLE_SUCCESS;
        }
        Box box = new Box(
                Math.min(p1.getX(), p2.getX()), Math.min(p1.getY(), p2.getY()), Math.min(p1.getZ(), p2.getZ()),
                Math.max(p1.getX(), p2.getX()) + 1, Math.max(p1.getY(), p2.getY()) + 1,
                Math.max(p1.getZ(), p2.getZ()) + 1);
        List<ItemFrameEntity> frames = getItemFramesWithMaps().stream()
                .filter(ife -> box.contains(ife.getX(), ife.getY(), ife.getZ()))
                .collect(Collectors.toCollection(ArrayList::new));
        if (frames.isEmpty()) {
            error("No map item frames found inside that area.");
            return SINGLE_SUCCESS;
        }
        Direction facing = frames.stream()
                .collect(Collectors.groupingBy(ItemFrameEntity::getFacing, Collectors.counting()))
                .entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey();
        frames.removeIf(ife -> ife.getFacing() != facing);
        exportWallFrames(frames, shape, "area_");
        return SINGLE_SUCCESS;
    }

    private int exportWallFrames(List<ItemFrameEntity> frames, Shape shape, String prefix) {
        if (frames.isEmpty() || mc.world == null)
            return 0;
        Direction facing = frames.getFirst().getFacing();
        Axis axis = facing.getAxis();
        int minX = axis == Axis.X ? frames.getFirst().getBlockX()
                : frames.stream().mapToInt(ItemFrameEntity::getBlockX).min().getAsInt();
        int maxX = axis == Axis.X ? frames.getFirst().getBlockX()
                : frames.stream().mapToInt(ItemFrameEntity::getBlockX).max().getAsInt();
        int minY = axis == Axis.Y ? frames.getFirst().getBlockY()
                : frames.stream().mapToInt(ItemFrameEntity::getBlockY).min().getAsInt();
        int maxY = axis == Axis.Y ? frames.getFirst().getBlockY()
                : frames.stream().mapToInt(ItemFrameEntity::getBlockY).max().getAsInt();
        int minZ = axis == Axis.Z ? frames.getFirst().getBlockZ()
                : frames.stream().mapToInt(ItemFrameEntity::getBlockZ).min().getAsInt();
        int maxZ = axis == Axis.Z ? frames.getFirst().getBlockZ()
                : frames.stream().mapToInt(ItemFrameEntity::getBlockZ).max().getAsInt();

        Map<Vec3i, ItemFrameEntity> lookup = frames.stream()
                .collect(Collectors.toMap(ItemFrameEntity::getBlockPos, Function.identity(), PICK_FIRST));
        ArrayList<Vec3i> mapWall = new ArrayList<>();
        int w;
        switch (facing) {
            case UP -> {
                w = 1 + maxX - minX;
                for (int z = minZ; z <= maxZ; ++z)
                    for (int x = minX; x <= maxX; ++x)
                        mapWall.add(new Vec3i(x, minY, z));
            }
            case DOWN -> {
                w = 1 + maxX - minX;
                for (int z = maxZ; z >= minZ; --z)
                    for (int x = minX; x <= maxX; ++x)
                        mapWall.add(new Vec3i(x, minY, z));
            }
            case NORTH -> {
                w = 1 + maxX - minX;
                for (int y = maxY; y >= minY; --y)
                    for (int x = maxX; x >= minX; --x)
                        mapWall.add(new Vec3i(x, y, minZ));
            }
            case SOUTH -> {
                w = 1 + maxX - minX;
                for (int y = maxY; y >= minY; --y)
                    for (int x = minX; x <= maxX; ++x)
                        mapWall.add(new Vec3i(x, y, minZ));
            }
            case EAST -> {
                w = 1 + maxZ - minZ;
                for (int y = maxY; y >= minY; --y)
                    for (int z = maxZ; z >= minZ; --z)
                        mapWall.add(new Vec3i(minX, y, z));
            }
            case WEST -> {
                w = 1 + maxZ - minZ;
                for (int y = maxY; y >= minY; --y)
                    for (int z = minZ; z <= maxZ; ++z)
                        mapWall.add(new Vec3i(minX, y, z));
            }
            default -> {
                return 0;
            }
        }
        int h = mapWall.size() / w;

        if (shape != null) {
            if (w % shape.w() != 0 || h % shape.h() != 0) {
                error("Map wall (%dx%d) is not divisible by %dx%d.", w, h, shape.w(), shape.h());
                return 0;
            }
            int subSize = shape.w() * shape.h();
            ArrayList<Vec3i> subWall = new ArrayList<>(Collections.nCopies(subSize, null));
            int count = 0;
            for (int a0 = 0; a0 < w; a0 += shape.w()) {
                for (int b0 = 0; b0 < h; b0 += shape.h()) {
                    boolean any = false;
                    for (int a = 0; a < shape.w(); ++a) {
                        for (int b = 0; b < shape.h(); ++b) {
                            Vec3i pos = mapWall.get((a0 + a) + (b0 + b) * w);
                            subWall.set(a + b * shape.w(), pos);
                            any |= lookup.containsKey(pos);
                        }
                    }
                    if (any) {
                        buildWallImage(lookup, subWall, shape.w(), shape.h(),
                                "shape_" + shape.w() + "x" + shape.h() + "_");
                        ++count;
                    }
                }
            }
            return count;
        }

        buildWallImage(lookup, mapWall, w, h, prefix);
        return 1;
    }

    private void buildWallImage(Map<Vec3i, ItemFrameEntity> lookup, ArrayList<Vec3i> wall, int w, int h, String prefix) {
        BufferedImage img = new BufferedImage(128 * w, 128 * h, BufferedImage.TYPE_INT_ARGB);
        StringBuilder tiles = new StringBuilder("tile_x\ttile_y\tname\tmap_id\thas_image\trotation\n");
        for (int row = 0; row < h; ++row) {
            for (int col = 0; col < w; ++col) {
                ItemFrameEntity ife = lookup.get(wall.get(row * w + col));
                if (ife == null)
                    continue;
                ItemStack stack = ife.getHeldItemStack();
                MapIdComponent idComp = stack.get(DataComponentTypes.MAP_ID);
                MapState state = idComp == null ? null : FilledMapItem.getMapState(idComp, mc.world);
                Text name = stack.get(DataComponentTypes.CUSTOM_NAME);
                tiles.append(col).append('\t').append(row).append('\t')
                        .append(name == null ? "" : name.getString().replaceAll("[\\t\\r\\n]", " ")).append('\t')
                        .append(idComp == null ? -1 : idComp.id()).append('\t')
                        .append(state != null).append('\t')
                        .append(ife.getRotation() % 4).append('\n');
                if (state == null || state.colors == null)
                    continue;
                byte[] colors = (ife.getRotation() % 4 == 0) ? state.colors : state.colors.clone();
                switch (ife.getRotation() % 4) {
                    case 1 -> rotate90(colors);
                    case 2 -> rotate180(colors);
                    case 3 -> rotate270(colors);
                    default -> {
                    }
                }
                int xo = col * 128;
                int yo = row * 128;
                for (int px = 0; px < 128; ++px) {
                    for (int py = 0; py < 128; ++py) {
                        img.setRGB(xo + px, yo + py, MapColor.getRenderColor(colors[px + py * 128] & 0xFF));
                    }
                }
            }
        }

        ItemFrameEntity firstIfe = wall.stream().map(lookup::get).filter(Objects::nonNull).findFirst().orElse(null);
        String rawName = "mapwall";
        if (firstIfe != null) {
            ItemStack tl = firstIfe.getHeldItemStack();
            Text tlName = tl.get(DataComponentTypes.CUSTOM_NAME);
            if (wall.size() == 1 || tlName == null) {
                MapIdComponent mid = tl.get(DataComponentTypes.MAP_ID);
                rawName = tlName != null ? tlName.getString() : (mid != null ? String.valueOf(mid.id()) : "map");
            } else {
                ItemFrameEntity brIfe = wall.reversed().stream().map(lookup::get).filter(Objects::nonNull)
                        .findFirst().orElse(firstIfe);
                RelatedMapsData data = MapRelationUtils.getRelatedMapsByName0(
                        List.of(tl, brIfe.getHeldItemStack()), mc.world);
                rawName = MapRelationUtils.getCleanedName(tlName.getString(), data, true, true);
            }
        }

        String fileBase = prefix + sanitizeName(rawName);
        Path pngPath = writePng(fileBase, img);
        if (pngPath != null) {
            try {
                Files.writeString(pngPath.resolveSibling(fileBase + ".tsv"), tiles.toString(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                Main.LOG.error("ExportMapImg: Failed writing TSV for {}", fileBase, e);
            }
            sendSavedMessage("Saved mapwall to ", pngPath);
        }
    }

    private Path writePng(String baseName, BufferedImage img) {
        Path dir = FileManager.getMapExportsDir();
        Path out = dir.resolve(baseName + ".png");
        try {
            Files.createDirectories(dir);
            if (Files.exists(out))
                ++overwritten;
            ImageIO.write(img, "png", out.toFile());
            return out;
        } catch (IOException e) {
            error("Failed to write PNG " + out.getFileName() + ": " + e.getMessage());
            return null;
        }
    }

    private void sendSavedMessage(String prefix, Path path) {
        if (mc.player == null) {
            info(prefix + path);
            return;
        }
        MutableText msg = Text.literal(prefix).formatted(Formatting.GOLD)
                .append(Text.literal(path.getFileName().toString()).formatted(Formatting.GREEN)
                        .formatted(Formatting.UNDERLINE));
        var click = MultiVersionCompat.openFile(path.toAbsolutePath().toString());
        var hover = MultiVersionCompat.showText(Text.literal("Open " + path));
        msg = msg.styled(s -> {
            if (click != null)
                s = s.withClickEvent(click);
            if (hover != null)
                s = s.withHoverEvent(hover);
            return s;
        });
        mc.player.sendMessage(msg, false);
    }

    private static String sanitizeName(String name) {
        return name == null || name.isBlank() ? "map" : name.trim().replaceAll("[.\\\\/<>:\"|?*$]", "_");
    }

    private static List<ItemFrameEntity> getConnectedFrames(Map<Vec3i, ItemFrameEntity> lookup, ItemFrameEntity seed) {
        HashSet<Vec3i> visited = new HashSet<>();
        collectConnected(lookup, seed.getFacing().getAxis(), seed.getBlockPos(), visited);
        return visited.stream().map(lookup::get).filter(Objects::nonNull).toList();
    }

    private static void collectConnected(Map<Vec3i, ItemFrameEntity> lookup, Axis axis, Vec3i pos,
            HashSet<Vec3i> visited) {
        if (!visited.add(pos))
            return;
        for (Direction d : Direction.values()) {
            if (d.getAxis() == axis)
                continue;
            Vec3i next = new Vec3i(pos.getX() + d.getOffsetX(), pos.getY() + d.getOffsetY(),
                    pos.getZ() + d.getOffsetZ());
            if (!visited.contains(next) && lookup.containsKey(next)) {
                collectConnected(lookup, axis, next, visited);
            }
        }
    }

    private static final class MinecraftWorldHelper {
        static boolean notReady(net.minecraft.client.MinecraftClient mc) {
            return mc == null || mc.player == null || mc.world == null;
        }
    }
}
