package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.event.ItemStackTooltipEvent;
import com.Plumbiller.publicaddon.core.event.TooltipDataEvent;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
public abstract class CoreItemStackMixin {
    @Inject(method = "getTooltipLines", at = @At("RETURN"))
    private void plumbiller$onGetTooltipLines(Item.TooltipContext context, Player player, TooltipFlag flag,
            CallbackInfoReturnable<List<Component>> cir) {
        List<Component> list = cir.getReturnValue();
        if (list != null) {
            CoreBus.EVENT_BUS.post(new ItemStackTooltipEvent((ItemStack) (Object) this, list));
        }
    }

    @Inject(method = "getTooltipImage", at = @At("RETURN"), cancellable = true)
    private void plumbiller$onGetTooltipImage(CallbackInfoReturnable<Optional<TooltipComponent>> cir) {
        Optional<TooltipComponent> current = cir.getReturnValue();
        TooltipComponent existing = current != null && current.isPresent() ? current.get() : null;
        TooltipDataEvent ev = CoreBus.EVENT_BUS.post(new TooltipDataEvent((ItemStack) (Object) this, existing));
        if (ev != null && ev.tooltipData != existing) {
            cir.setReturnValue(Optional.ofNullable(ev.tooltipData));
        }
    }
}
