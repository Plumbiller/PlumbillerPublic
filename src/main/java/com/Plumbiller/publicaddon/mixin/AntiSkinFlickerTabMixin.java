package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.modules.AntiSkinFlicker;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(PlayerTabOverlay.class)
public abstract class AntiSkinFlickerTabMixin {
    @Redirect(method = CompatGraphics.TAB_RENDER_METHOD, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/PlayerInfo;showHat()Z"), require = 0)
    private boolean plumbiller$tabHat(PlayerInfo info) {
        boolean original = info.showHat();
        AntiSkinFlicker module = Modules.get().get(AntiSkinFlicker.class);
        if (module == null || !module.isActive() || !module.tabEnabled()) return original;
        var profile = info.getProfile();
        var id = MultiVersionCompat.getProfileId(profile);
        var player = Minecraft.getInstance().player;
        boolean self = player != null && id.equals(MultiVersionCompat.getProfileId(player.getGameProfile()));
        return module.override(PlayerModelPart.HAT, original, id, MultiVersionCompat.getProfileName(profile), self);
    }
}
