package com.Plumbiller.publicaddon.commands;

import com.Plumbiller.publicaddon.mapart.MapColorUtils;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import net.minecraft.command.CommandSource;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.MapIdComponent;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.map.MapState;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.EntityHitResult;

import java.util.UUID;

/**
 * Displays and copies the 128-bit image-content hash of the held or targeted map.
 */
public class MapHashCodeCommand extends Command {
    public MapHashCodeCommand() {
        super("maphashcode", "Shows a map's 128-bit image-content hash UUID.");
    }

    @Override
    public void build(LiteralArgumentBuilder<CommandSource> builder) {
        builder.executes(ctx -> {
            if (mc.player == null || mc.world == null) {
                error("Not in a world.");
                return SINGLE_SUCCESS;
            }
            ItemStack target = ItemStack.EMPTY;
            if (mc.crosshairTarget instanceof EntityHitResult ehr && ehr.getEntity() instanceof ItemFrameEntity ife
                    && ife.getHeldItemStack().isOf(Items.FILLED_MAP)) {
                target = ife.getHeldItemStack();
            } else if (mc.player.getMainHandStack().isOf(Items.FILLED_MAP)) {
                target = mc.player.getMainHandStack();
            } else if (mc.player.getOffHandStack().isOf(Items.FILLED_MAP)) {
                target = mc.player.getOffHandStack();
            }

            if (target.isEmpty()) {
                error("Hold a filled map or look at one in an item frame.");
                return SINGLE_SUCCESS;
            }
            MapIdComponent id = target.get(DataComponentTypes.MAP_ID);
            MapState state = id == null ? null : FilledMapItem.getMapState(id, mc.world);
            if (state == null) {
                error("Map state is not loaded yet (map ID: " + (id == null ? "none" : id.id()) + ").");
                return SINGLE_SUCCESS;
            }

            UUID hash = MapGroupUtils.getIdForMapState(state, true);
            String hashStr = String.valueOf(hash);
            MutableText msg = Text.literal("Map #" + id.id() + " hash: ").formatted(Formatting.GRAY)
                    .append(Text.literal(hashStr).formatted(Formatting.GREEN));
            if (!state.locked) {
                msg.append(Text.literal(" (unlocked)").formatted(Formatting.YELLOW));
            }
            if (MapColorUtils.isSemiTransparent(state)) {
                msg.append(Text.literal(" [semi-transparent]").formatted(Formatting.AQUA));
            }

            var click = MultiVersionCompat.copyToClipboard(hashStr);
            var hover = MultiVersionCompat.showText(Text.literal("Click to copy hash: " + hashStr));
            msg = msg.styled(s -> {
                if (click != null)
                    s = s.withClickEvent(click);
                if (hover != null)
                    s = s.withHoverEvent(hover);
                return s;
            });
            mc.player.sendMessage(msg, false);
            return SINGLE_SUCCESS;
        });
    }
}
