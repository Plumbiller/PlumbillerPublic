package com.Plumbiller.publicaddon.commands;

import com.Plumbiller.publicaddon.compat.CompatCommand;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import java.util.ArrayList;
import java.util.List;

/**
 * Lists nearby hung item frames holding filled maps with missing/deleted server MapStates.
 */
public class DeletedMapsNearbyCommand extends CompatCommand {
    public DeletedMapsNearbyCommand() {
        super("deletedmapsnearby", "Lists nearby item frames holding maps whose MapState is null/deleted.");
    }

    @Override
    public void buildCompat(CompatLiteral builder) {
        builder.executes(ctx -> {
            if (mc.player == null || mc.level == null) {
                error("Not in a world.");
                return SINGLE_SUCCESS;
            }
            List<ItemFrame> frames = mc.level.getEntitiesOfClass(
                    ItemFrame.class, mc.player.getBoundingBox().inflate(128, 64, 128), e -> true);
            List<String> hits = new ArrayList<>();
            for (ItemFrame ife : frames) {
                ItemStack stack = ife.getItem();
                if (!stack.is(Items.FILLED_MAP))
                    continue;
                MapId id = stack.get(DataComponents.MAP_ID);
                if (id == null)
                    continue;
                if (MapItem.getSavedData(id, mc.level) == null && MapGroupUtils.isConfirmedNull(id.id())) {
                    hits.add(String.format("#%d at (%d, %d, %d) [%s]", id.id(),
                            ife.getBlockX(), ife.getBlockY(), ife.getBlockZ(), stack.getHoverName().getString()));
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
