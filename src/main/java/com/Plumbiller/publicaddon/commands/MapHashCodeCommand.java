package com.Plumbiller.publicaddon.commands;

import com.Plumbiller.publicaddon.compat.CompatCommand;
import com.Plumbiller.publicaddon.mapart.MapColorUtils;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.EntityHitResult;
import java.util.UUID;

/**
 * Displays and copies the 128-bit image-content hash of the held or targeted map.
 */
public class MapHashCodeCommand extends CompatCommand {
    public MapHashCodeCommand() {
        super("maphashcode", "Shows a map's 128-bit image-content hash UUID.");
    }

    @Override
    public void buildCompat(CompatLiteral builder) {
        builder.executes(ctx -> {
            if (mc.player == null || mc.level == null) {
                error("Not in a world.");
                return SINGLE_SUCCESS;
            }
            ItemStack target = ItemStack.EMPTY;
            if (mc.hitResult instanceof EntityHitResult ehr && ehr.getEntity() instanceof ItemFrame ife
                    && ife.getItem().is(Items.FILLED_MAP)) {
                target = ife.getItem();
            } else if (mc.player.getMainHandItem().is(Items.FILLED_MAP)) {
                target = mc.player.getMainHandItem();
            } else if (mc.player.getOffhandItem().is(Items.FILLED_MAP)) {
                target = mc.player.getOffhandItem();
            }

            if (target.isEmpty()) {
                error("Hold a filled map or look at one in an item frame.");
                return SINGLE_SUCCESS;
            }
            MapId id = target.get(DataComponents.MAP_ID);
            MapItemSavedData state = id == null ? null : MapItem.getSavedData(id, mc.level);
            if (state == null) {
                error("Map state is not loaded yet (map ID: " + (id == null ? "none" : id.id()) + ").");
                return SINGLE_SUCCESS;
            }

            UUID hash = MapGroupUtils.getIdForMapState(state, true);
            String hashStr = String.valueOf(hash);
            MutableComponent msg = Component.literal("Map #" + id.id() + " hash: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(hashStr).withStyle(ChatFormatting.GREEN));
            if (!state.locked) {
                msg.append(Component.literal(" (unlocked)").withStyle(ChatFormatting.YELLOW));
            }
            if (MapColorUtils.isSemiTransparent(state)) {
                msg.append(Component.literal(" [semi-transparent]").withStyle(ChatFormatting.AQUA));
            }

            var click = MultiVersionCompat.copyToClipboard(hashStr);
            var hover = MultiVersionCompat.showText(Component.literal("Click to copy hash: " + hashStr));
            msg = msg.withStyle(s -> {
                if (click != null)
                    s = s.withClickEvent(click);
                if (hover != null)
                    s = s.withHoverEvent(hover);
                return s;
            });
            MultiVersionCompat.displayClientMessage(mc.player, msg, false);
            return SINGLE_SUCCESS;
        });
    }
}
