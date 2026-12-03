package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.mapart.MapStateTracker;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Renders container title highlight asterisks over container headers when Maps in the container are highlighted (26.x).
 */
@Mixin(AbstractContainerScreen.class)
public abstract class HandledScreenTitleMixin extends Screen {
    @Shadow
    protected int titleLabelX;
    @Shadow
    protected int titleLabelY;

    protected HandledScreenTitleMixin(Component title) {
        super(title);
    }

    @Inject(method = "extractLabels", at = @At("TAIL"))
    private void plumbiller$drawMapTitleAsterisks(GuiGraphicsExtractor context, int mouseX, int mouseY,
            CallbackInfo ci) {
        MapartHelper module = MapartHelper.get();
        if (module == null || !module.isActive() || !module.highlightContainerTitle.get())
            return;
        MutableComponent customTitle = MapStateTracker.getCustomContainerTitle();
        if (customTitle == null)
            return;
        context.text(this.font, customTitle, this.titleLabelX, this.titleLabelY, 0xFF404040, false);
    }
}
