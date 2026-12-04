package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.ui.ModInfoScreen;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.UpdateManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScreen.class)
public abstract class PauseScreenMixin extends Screen {

    public PauseScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void addModInfoButton(CallbackInfo ci) {
        Button infoButton = Button
                .builder(Component.literal("PlumbillerPublic"),
                        button -> MultiVersionCompat.setScreen(Minecraft.getInstance(), new ModInfoScreen(this)))
                .bounds(10, 10, 100, 20)
                .build();

        this.addRenderableWidget(infoButton);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void checkUpdatePromptOnTick(CallbackInfo ci) {
        UpdateManager.tryOpenPromptIfReady();
    }
}
