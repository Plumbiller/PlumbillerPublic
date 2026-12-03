package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.mapart.MapColorUtils;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.MapStateCacher;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces cached placeholder MapStates when genuine server map updates arrive and tracks session MapState updates.
 */
@Mixin(ClientPacketListener.class)
public abstract class MapNetworkMixin {
    @Redirect(method = "handleMapItemData", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getMapState(Lnet/minecraft/item/map/MapIdComponent;)Lnet/minecraft/world/level/saveddata/maps/MapItemSavedData;"),
            require = 0)
    private MapItemSavedData plumbiller$replaceCachedMapState(ClientLevel world, MapId id) {
        MapItemSavedData existing = world.getMapData(id);
        if (existing != null && MapStateCacher.hasCacheMarker(existing)) {
            MapStateCacher.markCachedStateReplaced();
            return null;
        }
        return existing;
    }

    @Inject(method = "handleMapItemData", at = @At("TAIL"))
    private void plumbiller$afterMapUpdate(ClientboundMapItemDataPacket packet, CallbackInfo ci) {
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
        MapartHelper module = MapartHelper.get();
        if (module != null && module.isActive() && module.cacheById.get()) {
            MapStateCacher.addMapStateById(id, state);
        }
    }
}
