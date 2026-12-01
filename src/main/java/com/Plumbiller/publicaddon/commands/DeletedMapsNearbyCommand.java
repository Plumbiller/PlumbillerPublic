package com.Plumbiller.publicaddon.commands;

import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import net.minecraft.command.CommandSource;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.MapIdComponent;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * Lists nearby hung item frames holding filled maps with missing/deleted server MapStates.
 */
public class DeletedMapsNearbyCommand extends Command {
    public DeletedMapsNearbyCommand() {
        super("deletedmapsnearby", "Lists nearby item frames holding maps whose MapState is null/deleted.");
    }

    @Override
    public void build(LiteralArgumentBuilder<CommandSource> builder) {
        builder.executes(ctx -> {
            if (mc.player == null || mc.world == null) {
                error("Not in a world.");
                return SINGLE_SUCCESS;
            }
            List<ItemFrameEntity> frames = mc.world.getEntitiesByClass(
                    ItemFrameEntity.class, mc.player.getBoundingBox().expand(128, 64, 128), e -> true);
            List<String> hits = new ArrayList<>();
            for (ItemFrameEntity ife : frames) {
                ItemStack stack = ife.getHeldItemStack();
                if (!stack.isOf(Items.FILLED_MAP))
                    continue;
                MapIdComponent id = stack.get(DataComponentTypes.MAP_ID);
                if (id == null)
                    continue;
                if (FilledMapItem.getMapState(id, mc.world) == null && MapGroupUtils.isConfirmedNull(id.id())) {
                    hits.add(String.format("#%d at (%d, %d, %d) [%s]", id.id(),
                            ife.getBlockX(), ife.getBlockY(), ife.getBlockZ(), stack.getName().getString()));
                }
            }
            if (hits.isEmpty()) {
                info("No confirmed null/deleted maps detected in nearby item frames.");
            } else {
                info("Found %d deleted/null map frame(s):", hits.size());
                int shown = Math.min(hits.size(), 15);
                for (int i = 0; i < shown; ++i) {
                    info("  " + hits.get(i));
                }
                if (hits.size() > shown) {
                    info("  ...and %d more.", hits.size() - shown);
                }
            }
            return SINGLE_SUCCESS;
        });
    }
}
