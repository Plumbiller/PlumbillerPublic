package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.mapart.MapColorUtils;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cancels problematic QUICK_CRAFT drags on nonstackables/banners/maps (26.x).
 */
@Mixin(AbstractContainerMenu.class)
public abstract class ScreenHandlerMapMixin {
    @Shadow
    public abstract ItemStack getCarried();

    @Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onSlotClick(int slotIndex, int button, ContainerInput actionType, Player player,
            CallbackInfo ci) {
        MapartHelper module = MapartHelper.get();
        if (module == null || !module.isActive() || player == null
                || !player.getAbilities().instabuild && player != Minecraft.getInstance().player)
            return;

        if (actionType == ContainerInput.QUICK_CRAFT && module.isGhostItemFixEnabled()
                && !player.getAbilities().instabuild) {
            ItemStack cursor = getCarried();
            if (!cursor.isEmpty()) {
                boolean block = cursor.getMaxStackSize() == 1 || cursor.getItem() instanceof BannerItem;
                if (!block && cursor.is(Items.FILLED_MAP) && Minecraft.getInstance().level != null) {
                    MapId mapId = cursor.get(DataComponents.MAP_ID);
                    MapItemSavedData state = mapId == null ? null
                            : MapItem.getSavedData(mapId, Minecraft.getInstance().level);
                    if (state != null && !MapColorUtils.isMonoColor(state.colors)) {
                        block = true;
                    }
                }
                if (block) {
                    ci.cancel();
                }
            }
        }
    }
}
