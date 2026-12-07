package com.Plumbiller.publicaddon.core.util;

import com.Plumbiller.publicaddon.chat.PlumbillerChatManager;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.Player;

public final class Friends {
    private static final Friends INSTANCE = new Friends();

    private Friends() {
    }

    public static Friends get() {
        return INSTANCE;
    }

    public boolean isFriend(Player player) {
        if (player == null)
            return false;
        return isFriend(player.getGameProfile().name());
    }

    public boolean isFriend(PlayerInfo info) {
        if (info == null || info.getProfile() == null)
            return false;
        return isFriend(MultiVersionCompat.getProfileName(info.getProfile()));
    }

    public boolean isFriend(String name) {
        if (name == null || name.isBlank())
            return false;
        return MeteorPresence.isMeteorFriend(name) || PlumbillerChatManager.isFriend(name);
    }
}
