package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.mapart.MapColorUtils;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.MapStateCacher;
import com.Plumbiller.publicaddon.mapart.MapStateTracker;
import com.Plumbiller.publicaddon.mapart.MapStateTracker.FrameHighlight;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.Plumbiller.publicaddon.modules.MapartHelper.InvisibleIframeMode;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.ItemFrameEntityRenderer;
import net.minecraft.client.render.entity.state.ItemFrameEntityRenderState;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.MapIdComponent;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.map.MapState;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Handles invisible item frames for semi-transparent/all maps and status-highlighted item frame labels.
 */
@Mixin(ItemFrameEntityRenderer.class)
public abstract class ItemFrameMapMixin<T extends ItemFrameEntity> {
    @Inject(method = "updateRenderState(Lnet/minecraft/entity/decoration/ItemFrameEntity;Lnet/minecraft/client/render/entity/state/ItemFrameEntityRenderState;F)V", at = @At("TAIL"))
    private void plumbiller$applyInvisibleIframe(T entity, ItemFrameEntityRenderState state, float tickDelta,
            CallbackInfo ci) {
        MapartHelper module = MapartHelper.get();
        if (module == null)
            return;
        InvisibleIframeMode mode = module.getInvisibleIframesMode();
        if (mode == InvisibleIframeMode.OFF)
            return;

        if (mode == InvisibleIframeMode.ALL) {
            if (!entity.getHeldItemStack().isEmpty()) {
                state.invisible = true;
            }
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (state.mapId != null && mc != null && mc.world != null) {
            MapState mapState = FilledMapItem.getMapState(state.mapId, mc.world);
            if (MapColorUtils.isSemiTransparent(mapState)) {
                state.invisible = true;
            }
        }
    }

    @Inject(method = "hasLabel(Lnet/minecraft/entity/decoration/ItemFrameEntity;D)Z", at = @At("HEAD"), cancellable = true)
    private void plumbiller$modifyFrameHasLabel(T entity, double squaredDistanceToCamera,
            CallbackInfoReturnable<Boolean> cir) {
        MapartHelper module = MapartHelper.get();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (module == null || !module.isActive() || !module.highlightIframes.get()
                || mc == null || mc.player == null || mc.options.hudHidden) {
            return;
        }
        ItemStack stack = entity.getHeldItemStack();
        if (stack.isEmpty())
            return;
        MapIdComponent id = stack.get(DataComponentTypes.MAP_ID);
        MapState mapState = id == null ? null : FilledMapItem.getMapState(id, MultiVersionCompat.getEntityWorld(entity));
        if (mapState == null)
            return;

        FrameHighlight hl = MapStateTracker.getFrameHighlight(entity.getId());
        if (hl == null)
            return;

        Boolean cached = MapStateTracker.getCachedHasLabel(entity.getId());
        if (cached != null) {
            cir.setReturnValue(cached);
            return;
        }

        boolean show = false;
        if (hl == FrameHighlight.MULTI_HUNG && module.skipMonoColorMaps.get()
                && MapColorUtils.isMonoColor(mapState.colors)) {
            show = false;
        } else if (hl == FrameHighlight.INV_OR_NESTED_INV) {
            cir.setReturnValue(true);
            show = true;
        } else if (isLookingNear(mc, entity)) {
            double distSq = mc.player.squaredDistanceTo(entity);
            if (distSq <= 16.0 && stack.get(DataComponentTypes.CUSTOM_NAME) != null) {
                if (!mapState.locked) {
                    MapGroupUtils.getIdForMapState(mapState, true);
                }
            } else if (hl == FrameHighlight.NOT_IN_CURR_GROUP) {
                cir.setReturnValue(true);
                show = true;
            } else if (distSq <= 400.0 && mc.player.canSee(entity)) {
                cir.setReturnValue(true);
                show = true;
            }
        }
        MapStateTracker.putCachedHasLabel(entity.getId(), cir.isCancelled() ? show : null);
    }

    @Inject(method = "getDisplayName(Lnet/minecraft/entity/decoration/ItemFrameEntity;)Lnet/minecraft/text/Text;", at = @At("RETURN"), cancellable = true)
    private void plumbiller$modifyFrameDisplayName(T entity, CallbackInfoReturnable<Text> cir) {
        MapartHelper module = MapartHelper.get();
        if (module == null || !module.isActive() || !module.highlightIframes.get())
            return;
        FrameHighlight hl = MapStateTracker.getFrameHighlight(entity.getId());
        if (hl == null)
            return;

        Text cached = MapStateTracker.getCachedDisplayName(entity.getId());
        if (cached != null) {
            cir.setReturnValue(cached);
            return;
        }

        ItemStack stack = entity.getHeldItemStack();
        MapIdComponent id = stack.get(DataComponentTypes.MAP_ID);
        MapState state = id == null ? null : FilledMapItem.getMapState(id, MultiVersionCompat.getEntityWorld(entity));
        if (state != null && module.cacheByName.get() && stack.get(DataComponentTypes.CUSTOM_NAME) != null) {
            MapStateCacher.addMapStateByName(stack, state);
        }

        Text styled = module.getFrameHighlightDisplayName(entity, cir.getReturnValue());
        if (styled != null) {
            MapStateTracker.putCachedDisplayName(entity.getId(), styled);
            cir.setReturnValue(styled);
        }
    }

    private static boolean isLookingNear(MinecraftClient mc, ItemFrameEntity entity) {
        Vec3d look = mc.player.getRotationVec(1.0F).normalize();
        Vec3d delta = new Vec3d(entity.getX() - mc.player.getX(),
                entity.getEyeY() - mc.player.getEyeY(),
                entity.getZ() - mc.player.getZ());
        double len = delta.length();
        if (len < 1e-4)
            return true;
        double dot = look.dotProduct(delta.multiply(1.0 / len));
        double threshold = delta.lengthSquared() > 25.0 ? 0.3 : 0.1;
        return dot > 1.0 - threshold / len;
    }
}
