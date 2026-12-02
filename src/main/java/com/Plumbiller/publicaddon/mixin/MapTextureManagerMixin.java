package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.mapart.MapTagManager;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import net.minecraft.client.texture.MapTextureManager;
import net.minecraft.component.type.MapIdComponent;
import net.minecraft.item.map.MapState;
import net.minecraft.util.Identifier;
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
    public abstract Identifier getTextureId(MapIdComponent id, MapState state);

    @Inject(method = "getTextureId(Lnet/minecraft/component/type/MapIdComponent;Lnet/minecraft/item/map/MapState;)Lnet/minecraft/util/Identifier;", at = @At("HEAD"), cancellable = true)
    private void plumbiller$blurNsfwMapTexture(MapIdComponent id, MapState state,
            CallbackInfoReturnable<Identifier> cir) {
        if (state == null || MapTagManager.isSyntheticBlur(state))
            return;
        if (!MapartHelper.isBlurNsfwActive())
            return;
        if (!MapTagManager.isNsfw(state))
            return;

        MapIdComponent blurredId = MapTagManager.getBlurredMapId(state);
        MapState blurredState = MapTagManager.getBlurredMapState(state);
        if (blurredId != null && blurredState != null) {
            cir.setReturnValue(this.getTextureId(blurredId, blurredState));
        }
    }
}
