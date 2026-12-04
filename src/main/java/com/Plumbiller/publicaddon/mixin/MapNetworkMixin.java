package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.mapart.MapColorUtils;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.MapStateCacher;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;


@Mixin(ClientPacketListener.class)
public abstract class MapNetworkMixin {
    @ModifyExpressionValue(method = "handleMapItemData", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getMapData(Lnet/minecraft/world/level/saveddata/maps/MapId;)Lnet/minecraft/world/level/saveddata/maps/MapItemSavedData;"),
            require = 0)
    private MapItemSavedData plumbiller$replaceCachedMapState(MapItemSavedData existing) {
        if (existing != null && MapStateCacher.hasCacheMarker(existing)) {
            MapStateCacher.markCachedStateReplaced();
            return null;
        }
        return existing;
    }

    @Inject(method = "handleMapItemData", at = @At("TAIL"))
    private void plumbiller$afterMapUpdate(ClientboundMapItemDataPacket packet, CallbackInfo ci) {
        MapartHelper module = MapartHelper.get();
        if (module == null || !module.isActive())
            return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null)
            return;
        MapItemSavedData state = mc.level.getMapData(packet.mapId());
        if (state == null || state.colors == null)
            return;
        MapColorUtils.imageChanged(state);
        int id = packet.mapId().id();
        if (MapGroupUtils.markMapLoaded(id) && MapColorUtils.isFullyTransparent(state.colors)) {
            Main.LOG.debug("MapNetworkMixin: received fully transparent map state id={}", id);
        }
        MapGroupUtils.markMapAvailable(id);
        if (module.cacheById.get()) {
            MapStateCacher.addMapStateById(id, state);
        }
    }
}
