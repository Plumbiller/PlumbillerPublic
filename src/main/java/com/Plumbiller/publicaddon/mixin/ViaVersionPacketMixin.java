package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.modules.DisplayFutureItems;
import com.Plumbiller.publicaddon.util.future.FutureItemRegistry;
import com.Plumbiller.publicaddon.util.future.ViaFutureResolver;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Tracks container content/slot packets to correlate future-version items across slots.
 * Short-circuits immediately when running on the latest Minecraft release.
 */
@Mixin(ClientPacketListener.class)
public abstract class ViaVersionPacketMixin {
    @Inject(method = "handleContainerContent", at = @At("TAIL"))
    private void plumbiller$onContainerContent(ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
        if (FutureItemRegistry.isUpToDate() || !FutureItemRegistry.isReady()) {
            return;
        }
        DisplayFutureItems module = DisplayFutureItems.get();
        if (module == null || !module.isActive()) {
            return;
        }
        int containerId = packet.containerId();
        DisplayFutureItems.clearContainerSlots(containerId);
        List<ItemStack> items = packet.items();
        for (int slot = 0; slot < items.size(); slot++) {
            ItemStack stack = items.get(slot);
            if (stack != null && !stack.isEmpty()) {
                String resolved = ViaFutureResolver.resolveFutureItemId(stack, -1, -1);
                if (resolved != null) {
                    DisplayFutureItems.registerFutureItemSlot(containerId, slot, resolved);
                }
            }
        }
    }

    @Inject(method = "handleContainerSetSlot", at = @At("TAIL"))
    private void plumbiller$onContainerSetSlot(ClientboundContainerSetSlotPacket packet, CallbackInfo ci) {
        if (FutureItemRegistry.isUpToDate() || !FutureItemRegistry.isReady()) {
            return;
        }
        DisplayFutureItems module = DisplayFutureItems.get();
        if (module == null || !module.isActive()) {
            return;
        }
        int containerId = packet.getContainerId();
        int slot = packet.getSlot();
        ItemStack stack = packet.getItem();
        if (stack == null || stack.isEmpty()) {
            DisplayFutureItems.registerFutureItemSlot(containerId, slot, null);
        } else {
            String resolved = ViaFutureResolver.resolveFutureItemId(stack, -1, -1);
            DisplayFutureItems.registerFutureItemSlot(containerId, slot, resolved);
        }
    }
}
