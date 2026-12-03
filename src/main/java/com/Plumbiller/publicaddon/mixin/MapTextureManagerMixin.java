package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.mapart.MapTagManager;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import net.minecraft.client.resources.MapTextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Intercepts map texture lookups to display a blurred substitute when a map is tagged NSFW
 * and MapartHelper's blur-nsfw-maps option is enabled.
 */
@Mixin(MapTextureManager.class)
public abstract class MapTextureManagerMixin {
    @Shadow
    public abstract Identifier prepareMapTexture(MapId id, MapItemSavedData state);

    @Inject(method = "prepareMapTexture(Lnet/minecraft/world/level/saveddata/maps/MapId;Lnet/minecraft/world/level/saveddata/maps/MapItemSavedData;)Lnet/minecraft/resources/Identifier;", at = @At("HEAD"), cancellable = true)
    private void plumbiller$blurNsfwMapTexture(MapId id, MapItemSavedData state,
            CallbackInfoReturnable<Identifier> cir) {
        if (state == null || MapTagManager.isSyntheticBlur(state))
            return;
        if (!MapartHelper.isBlurNsfwActive())
            return;
        if (!MapTagManager.isNsfw(state))
            return;

        MapId blurredId = MapTagManager.getBlurredMapId(state);
        MapItemSavedData blurredState = MapTagManager.getBlurredMapState(state);
        if (blurredId != null && blurredState != null) {
            cir.setReturnValue(this.prepareMapTexture(blurredId, blurredState));
        }
    }
}
