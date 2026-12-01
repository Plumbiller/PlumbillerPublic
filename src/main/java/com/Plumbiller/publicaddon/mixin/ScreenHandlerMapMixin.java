package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.mapart.MapColorUtils;
import com.Plumbiller.publicaddon.mapart.MapGuiActions;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.MapIdComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BannerItem;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.map.MapState;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Handles Alt-Click-Place neighbor map transfers and cancels problematic QUICK_CRAFT drags on nonstackables/banners/maps.
 */
@Mixin(ScreenHandler.class)
public abstract class ScreenHandlerMapMixin {
    @Shadow
    public abstract ItemStack getCursorStack();

    @Shadow
    public abstract net.minecraft.screen.slot.Slot getSlot(int index);

    @Inject(method = "onSlotClick", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity player,
            CallbackInfo ci) {
        MapartHelper module = MapartHelper.get();
        if (module == null || !module.isActive() || player == null || !player.getAbilities().creativeMode && player != MinecraftClient.getInstance().player)
            return;

        if (actionType == SlotActionType.QUICK_CRAFT && module.isGhostItemFixEnabled()
                && !player.getAbilities().creativeMode) {
            ItemStack cursor = getCursorStack();
            if (!cursor.isEmpty()) {
                boolean block = cursor.getMaxCount() == 1 || cursor.getItem() instanceof BannerItem;
                if (!block && cursor.isOf(Items.FILLED_MAP) && MinecraftClient.getInstance().world != null) {
                    MapIdComponent mapId = cursor.get(DataComponentTypes.MAP_ID);
                    MapState state = mapId == null ? null
                            : FilledMapItem.getMapState(mapId, MinecraftClient.getInstance().world);
                    if (state != null && !MapColorUtils.isMonoColor(state.colors)) {
                        block = true;
                    }
                }
                if (block) {
                    ci.cancel();
                    return;
                }
            }
        }

        }
}
