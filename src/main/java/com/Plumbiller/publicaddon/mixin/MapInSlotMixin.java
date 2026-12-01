package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.MapIdComponent;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.map.MapState;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws loaded filled-map content directly over the map item icon inside GUI slots.
 */
@Mixin(DrawContext.class)
public abstract class MapInSlotMixin {
    @Inject(method = "drawStackOverlay(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/item/ItemStack;IILjava/lang/String;)V", at = @At("HEAD"))
    private void plumbiller$drawMapInSlot(TextRenderer textRenderer, ItemStack stack, int x, int y,
            String stackCountText, CallbackInfo ci) {
        if (stack == null || !stack.isOf(Items.FILLED_MAP))
            return;
        MapartHelper module = MapartHelper.get();
        if (module == null || !module.shouldDrawMapInSlot())
            return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null || !(mc.currentScreen instanceof HandledScreen<?>))
            return;
        if (mc.player != null && mc.player.currentScreenHandler != null
                && stack == mc.player.currentScreenHandler.getCursorStack())
            return;
        MapIdComponent mapId = stack.get(DataComponentTypes.MAP_ID);
        MapState state = mapId == null ? null : FilledMapItem.getMapState(mapId, mc.world);
        if (state == null)
            return;
        Identifier texture = mc.getMapTextureManager().getTextureId(mapId, state);
        MultiVersionCompat.drawTexture((DrawContext) (Object) this, texture, x, y, 16, 16, true);
    }
}
