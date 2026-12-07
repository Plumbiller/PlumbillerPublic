package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.util.CoreTooltipData;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientTooltipComponent.class)
public interface CoreTooltipComponentMixin {
    @Inject(method = "create(Lnet/minecraft/world/inventory/tooltip/TooltipComponent;)Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipComponent;", at = @At("HEAD"), cancellable = true)
    private static void plumbiller$createCoreTooltip(TooltipComponent data,
            CallbackInfoReturnable<ClientTooltipComponent> cir) {
        if (data instanceof CoreTooltipData coreData) {
            ClientTooltipComponent comp = coreData.getComponent();
            if (comp != null) {
                cir.setReturnValue(comp);
            }
        }
    }
}
