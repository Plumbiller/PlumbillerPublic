package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.mapart.MapStateTracker;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Renders container title highlight asterisks over container headers when Maps in the container are highlighted.
 */
@Mixin(HandledScreen.class)
public abstract class HandledScreenTitleMixin extends Screen {
    @Shadow
    protected int titleX;
    @Shadow
    protected int titleY;

    protected HandledScreenTitleMixin(Text title) {
        super(title);
    }

    @Inject(method = "drawForeground", at = @At("TAIL"))
    private void plumbiller$drawMapTitleAsterisks(DrawContext context, int mouseX, int mouseY, CallbackInfo ci) {
        MapartHelper module = MapartHelper.get();
        if (module == null || !module.isActive() || !module.highlightContainerTitle.get())
            return;
        MutableText customTitle = MapStateTracker.getCustomContainerTitle();
        if (customTitle == null)
            return;
        context.drawText(this.textRenderer, customTitle, this.titleX, this.titleY, 0xFF404040, false);
    }
}
