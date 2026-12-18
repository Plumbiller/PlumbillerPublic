package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.modules.AntiSkinFlicker;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Avatar.class)
public abstract class AntiSkinFlickerMixin {
    @Inject(method = "isModelPartShown", at = @At("RETURN"), cancellable = true)
    private void plumbiller$overrideRemoteSkinPart(PlayerModelPart part, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Player player) {
            AntiSkinFlicker module = Modules.get().get(AntiSkinFlicker.class);
            if (module != null && module.isActive()) {
                var profile = player.getGameProfile();
                var id = MultiVersionCompat.getProfileId(profile);
                module.observe(id, part, cir.getReturnValue());
                cir.setReturnValue(module.override(part, cir.getReturnValue(), id,
                        MultiVersionCompat.getProfileName(profile), player == Minecraft.getInstance().player));
            }
        }
    }
}
