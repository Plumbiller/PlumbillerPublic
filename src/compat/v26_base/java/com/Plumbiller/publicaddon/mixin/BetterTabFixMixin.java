package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.modules.BetterTabFix;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

@Mixin(PlayerTabOverlay.class)
public class BetterTabFixMixin {

    @Inject(method = "getNameForDisplay", at = @At("HEAD"), cancellable = true)
    private void onGetPlayerName(PlayerInfo entry, CallbackInfoReturnable<Component> info) {
        BetterTabFix module = Modules.get().get(BetterTabFix.class);
        if (module != null && module.isActive()) {
            info.setReturnValue(module.getPlayerName(entry));
        }
    }

    @ModifyVariable(method = "extractRenderState", at = @At("STORE"), ordinal = 0)
    private List<PlayerInfo> modifyPlayerList(List<PlayerInfo> visibleEntries) {
        BetterTabFix module = Modules.get().get(BetterTabFix.class);
        if (module != null && module.isActive()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.player.connection == null)
                return visibleEntries;

            List<PlayerInfo> allEntries = new ArrayList<>(mc.player.connection.getOnlinePlayers());

            allEntries.sort(Comparator.comparingInt(
                    (PlayerInfo entry) -> entry.getGameMode() == GameType.SPECTATOR ? 1 : 0)
                    .thenComparing(
                            entry -> entry.getTeam() != null ? entry.getTeam().getName() : "")
                    .thenComparing(entry -> MultiVersionCompat.getProfileName(entry.getProfile()),
                            String::compareToIgnoreCase));

            module.totalPlayerCount = allEntries.size();

            int offset = module.scrollableTab.get() ? module.scrollOffset : 0;
            int limit = module.tabSize.get();

            int maxOffset = Math.max(0, allEntries.size() - limit);
            if (offset > maxOffset) {
                offset = maxOffset;
                if (module.scrollableTab.get()) {
                    module.scrollOffset = offset;
                }
            }

            return allEntries.stream()
                    .skip(offset)
                    .limit(limit)
                    .collect(Collectors.toList());
        }
        return visibleEntries;
    }

    @ModifyConstant(method = "extractRenderState", constant = @Constant(intValue = 20))
    private int modifyTabHeight(int value) {
        BetterTabFix module = Modules.get().get(BetterTabFix.class);
        if (module != null && module.isActive()) {
            return module.tabHeight.get();
        }
        return value;
    }
}
