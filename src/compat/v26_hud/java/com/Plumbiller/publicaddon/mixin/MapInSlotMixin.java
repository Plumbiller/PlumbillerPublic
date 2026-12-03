package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws loaded filled-map content directly over the map item icon inside GUI slots (26.x).
 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class MapInSlotMixin {
    @Inject(method = "itemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V", at = @At("HEAD"))
    private void plumbiller$drawMapInSlot(Font textRenderer, ItemStack stack, int x, int y,
            String stackCountText, CallbackInfo ci) {
        if (stack == null || !stack.is(Items.FILLED_MAP))
            return;
        MapartHelper module = MapartHelper.get();
        if (module == null || !module.shouldDrawMapInSlot())
            return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || !(mc.gui.screen() instanceof AbstractContainerScreen<?>))
            return;
        if (mc.player != null && mc.player.containerMenu != null
                && stack == mc.player.containerMenu.getCarried())
            return;
        MapId mapId = stack.get(DataComponents.MAP_ID);
        MapItemSavedData state = mapId == null ? null : MapItem.getSavedData(mapId, mc.level);
        if (state == null)
            return;
        Identifier texture = mc.getMapTextureManager().prepareMapTexture(mapId, state);
        new CompatGraphics((GuiGraphicsExtractor) (Object) this).drawTexture(texture, x, y, 16, 16);
    }
}
