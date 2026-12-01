package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.mapart.MapColorUtils;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.MapStateCacher;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.type.MapIdComponent;
import net.minecraft.item.map.MapState;
import net.minecraft.network.packet.s2c.play.MapUpdateS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces cached placeholder MapStates when genuine server map updates arrive and tracks session MapState updates.
 */
@Mixin(ClientPlayNetworkHandler.class)
public abstract class MapNetworkMixin {
    @Redirect(method = "onMapUpdate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/world/ClientWorld;getMapState(Lnet/minecraft/item/map/MapIdComponent;)Lnet/minecraft/item/map/MapState;"),
            require = 0)
    private MapState plumbiller$replaceCachedMapState(ClientWorld world, MapIdComponent id) {
        MapState existing = world.getMapState(id);
        if (existing != null && MapStateCacher.hasCacheMarker(existing)) {
            MapStateCacher.markCachedStateReplaced();
            return null;
        }
        return existing;
    }

    @Inject(method = "onMapUpdate", at = @At("TAIL"))
    private void plumbiller$afterMapUpdate(MapUpdateS2CPacket packet, CallbackInfo ci) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null)
            return;
        MapState state = mc.world.getMapState(packet.mapId());
        if (state == null || state.colors == null)
            return;
        MapColorUtils.imageChanged(state);
        int id = packet.mapId().id();
        if (MapGroupUtils.markMapLoaded(id) && MapColorUtils.isFullyTransparent(state.colors)) {
            Main.LOG.debug("MapNetworkMixin: received fully transparent map state id={}", id);
        }
        MapGroupUtils.markMapAvailable(id);
        MapartHelper module = MapartHelper.get();
        if (module != null && module.isActive() && module.cacheById.get()) {
            MapStateCacher.addMapStateById(id, state);
        }
    }
}
