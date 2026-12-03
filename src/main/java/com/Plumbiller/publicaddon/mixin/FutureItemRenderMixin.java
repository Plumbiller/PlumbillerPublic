package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.modules.DisplayFutureItems;
import com.Plumbiller.publicaddon.util.future.FutureItemRegistry;
import com.Plumbiller.publicaddon.util.future.FutureItems;
import com.Plumbiller.publicaddon.util.future.ViaFutureResolver;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts item model resolution to render future-version item/block models when running
 * an older client on a newer server. Short-circuits immediately when on the latest release.
 */
@Mixin(ItemModelResolver.class)
public abstract class FutureItemRenderMixin {
    @Inject(method = "appendItemLayers", at = @At("HEAD"), cancellable = true)
    private void plumbiller$renderFutureItem(
            ItemStackRenderState renderState,
            ItemStack stack,
            ItemDisplayContext displayContext,
            Level level,
            ItemOwner owner,
            int seed,
            CallbackInfo ci) {
        if (FutureItemRegistry.isUpToDate() || !FutureItemRegistry.isReady()) {
            return;
        }
        DisplayFutureItems module = DisplayFutureItems.get();
        if (module == null || !module.isActive() || !module.overrideItems.get()) {
            return;
        }
        String futureId = ViaFutureResolver.resolveFutureItemId(stack, -1, -1);
        if (futureId != null && FutureItems.populateRenderState(futureId, renderState, stack, displayContext)) {
            ci.cancel();
        }
    }
}
