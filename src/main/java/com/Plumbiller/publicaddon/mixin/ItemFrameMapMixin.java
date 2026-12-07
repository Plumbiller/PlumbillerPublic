package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.mapart.MapColorUtils;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.MapStateCacher;
import com.Plumbiller.publicaddon.mapart.MapStateTracker;
import com.Plumbiller.publicaddon.mapart.MapStateTracker.FrameHighlight;
import com.Plumbiller.publicaddon.mapart.studio.BlueprintHologramCache;
import com.Plumbiller.publicaddon.mapart.studio.StudioBlueprint;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.Plumbiller.publicaddon.modules.MapartHelper.InvisibleIframeMode;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.ItemFrameRenderer;
import net.minecraft.client.renderer.entity.state.ItemFrameRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;


@Mixin(ItemFrameRenderer.class)
public abstract class ItemFrameMapMixin<T extends ItemFrame> {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/decoration/ItemFrame;Lnet/minecraft/client/renderer/entity/state/ItemFrameRenderState;F)V", at = @At("TAIL"))
    private void plumbiller$applyInvisibleIframe(T entity, ItemFrameRenderState state, float tickDelta,
            CallbackInfo ci) {
        MapartHelper module = MapartHelper.get();
        if (module == null)
            return;

        Minecraft mc = Minecraft.getInstance();
        if (entity.getItem().isEmpty() && module.isActive() && module.blueprintHologram.get()
                && mc != null && mc.level != null) {
            StudioBlueprint bp = module.getPlacementManager().getStudioBlueprint();
            if (bp != null && bp.isAnchored()) {
                StudioBlueprint.CellTarget cell = bp.findCellAt(entity);
                if (cell != null) {
                    BlueprintHologramCache.HologramEntry holo = BlueprintHologramCache
                            .getOrCreate(bp.getCellUuid(cell.col(), cell.row()));
                    if (holo != null) {
                        state.mapId = holo.mapId();
                        state.rotation = cell.targetRotSteps();
                        mc.getMapRenderer().extractRenderState(holo.mapId(), holo.state(), state.mapRenderState);
                    }
                }
            }
        }

        InvisibleIframeMode mode = module.getInvisibleIframesMode();
        if (mode == InvisibleIframeMode.OFF)
            return;

        if (mode == InvisibleIframeMode.ALL) {
            if (!entity.getItem().isEmpty()) {
                state.isInvisible = true;
            }
            return;
        }
        if (state.mapId != null && !entity.getItem().isEmpty() && mc != null && mc.level != null) {
            MapItemSavedData mapState = MapItem.getSavedData(state.mapId, mc.level);
            if (MapColorUtils.isSemiTransparent(mapState)) {
                state.isInvisible = true;
            }
        }
    }

    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/decoration/ItemFrame;D)Z", at = @At("HEAD"), cancellable = true)
    private void plumbiller$modifyFrameHasLabel(T entity, double squaredDistanceToCamera,
            CallbackInfoReturnable<Boolean> cir) {
        MapartHelper module = MapartHelper.get();
        Minecraft mc = Minecraft.getInstance();
        if (module == null || !module.isActive() || !module.highlightIframes.get()
                || mc == null || mc.player == null || MultiVersionCompat.isHudHidden(mc)) {
            return;
        }
        ItemStack stack = entity.getItem();
        if (stack.isEmpty())
            return;
        MapId id = stack.get(DataComponents.MAP_ID);
        MapItemSavedData mapState = id == null ? null : MapItem.getSavedData(id, MultiVersionCompat.getEntityWorld(entity));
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
            double distSq = mc.player.distanceToSqr(entity);
            if (distSq <= 16.0 && stack.get(DataComponents.CUSTOM_NAME) != null) {
                if (!mapState.locked) {
                    MapGroupUtils.getIdForMapState(mapState, true);
                }
            } else if (hl == FrameHighlight.NOT_IN_CURR_GROUP) {
                cir.setReturnValue(true);
                show = true;
            } else if (distSq <= 400.0 && mc.player.hasLineOfSight(entity)) {
                cir.setReturnValue(true);
                show = true;
            }
        }
        MapStateTracker.putCachedHasLabel(entity.getId(), cir.isCancelled() ? show : null);
    }

    @Inject(method = "getNameTag(Lnet/minecraft/world/entity/decoration/ItemFrame;)Lnet/minecraft/network/chat/Component;", at = @At("RETURN"), cancellable = true)
    private void plumbiller$modifyFrameDisplayName(T entity, CallbackInfoReturnable<Component> cir) {
        MapartHelper module = MapartHelper.get();
        if (module == null || !module.isActive() || !module.highlightIframes.get())
            return;
        FrameHighlight hl = MapStateTracker.getFrameHighlight(entity.getId());
        if (hl == null)
            return;

        Component cached = MapStateTracker.getCachedDisplayName(entity.getId());
        if (cached != null) {
            cir.setReturnValue(cached);
            return;
        }

        ItemStack stack = entity.getItem();
        MapId id = stack.get(DataComponents.MAP_ID);
        MapItemSavedData state = id == null ? null : MapItem.getSavedData(id, MultiVersionCompat.getEntityWorld(entity));
        if (state != null && module.cacheByName.get() && stack.get(DataComponents.CUSTOM_NAME) != null) {
            MapStateCacher.addMapStateByName(stack, state);
        }

        Component styled = module.getFrameHighlightDisplayName(entity, cir.getReturnValue());
        if (styled != null) {
            MapStateTracker.putCachedDisplayName(entity.getId(), styled);
            cir.setReturnValue(styled);
        }
    }

    private static boolean isLookingNear(Minecraft mc, ItemFrame entity) {
        Vec3 look = mc.player.getViewVector(1.0F).normalize();
        Vec3 delta = new Vec3(entity.getX() - mc.player.getX(),
                entity.getEyeY() - mc.player.getEyeY(),
                entity.getZ() - mc.player.getZ());
        double len = delta.length();
        if (len < 1e-4)
            return true;
        double dot = look.dot(delta.scale(1.0 / len));
        double threshold = delta.lengthSqr() > 25.0 ? 0.3 : 0.1;
        return dot > 1.0 - threshold / len;
    }
}
