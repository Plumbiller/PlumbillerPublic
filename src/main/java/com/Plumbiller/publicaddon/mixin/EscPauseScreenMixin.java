package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.ui.ModInfoScreen;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PauseScreen.class)
public abstract class EscPauseScreenMixin extends Screen {

    protected EscPauseScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void plumbiller$addPauseModInfoButton(CallbackInfo ci) {
        Button infoButton = Button
                .builder(Component.literal("PlumbillerPublic"),
                        button -> MultiVersionCompat.setScreen(Minecraft.getInstance(), new ModInfoScreen(this)))
                .bounds(10, 10, 100, 20)
                .build();

        this.addRenderableWidget(infoButton);
    }
}
