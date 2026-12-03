package com.Plumbiller.publicaddon.commands.arguments;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.Plumbiller.publicaddon.util.RestrictedAreaManager;
import com.Plumbiller.publicaddon.util.RestrictedAreaManager.RestrictedArea;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;

public class NotAllowedPlayerArgumentType implements ArgumentType<PlayerInfo> {

    public static NotAllowedPlayerArgumentType create() {
        return new NotAllowedPlayerArgumentType();
    }

    public static PlayerInfo get(CommandContext<?> context) {
        return context.getArgument("player", PlayerInfo.class);
    }

    @Override
    public PlayerInfo parse(StringReader reader) throws CommandSyntaxException {
        String playerName = reader.readString();
        Minecraft mc = Minecraft.getInstance();

        if (mc.getConnection() != null) {
            for (PlayerInfo entry : mc.getConnection().getOnlinePlayers()) {
                if (com.Plumbiller.publicaddon.util.MultiVersionCompat.getProfileName(entry.getProfile())
                        .equals(playerName)) {
                    return entry;
                }
            }
        }

        throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument().createWithContext(reader);
    }

    @Override
    public <S> CompletableFuture<Suggestions> listSuggestions(CommandContext<S> context, SuggestionsBuilder builder) {
        Minecraft mc = Minecraft.getInstance();

        if (mc.getConnection() != null) {
            try {
                String areaName = context.getArgument("area", String.class);
                String serverIp = getServerIp();

                if (serverIp != null && areaName != null) {
                    Optional<RestrictedArea> area = RestrictedAreaManager.getRestrictedArea(serverIp, areaName);

                    for (PlayerInfo entry : mc.getConnection().getOnlinePlayers()) {
                        String playerName = com.Plumbiller.publicaddon.util.MultiVersionCompat
                                .getProfileName(entry.getProfile());

                        if (area.isEmpty() || !area.get().getAllowedPlayers().contains(playerName)) {
                            builder.suggest(playerName);
                        }
                    }
                }
            } catch (IllegalArgumentException ignored) {
            }
        }

        return builder.buildFuture();
    }

    @Override
    public Collection<String> getExamples() {
        return List.of("Steve", "Alex");
    }

    private String getServerIp() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.hasSingleplayerServer()) {
            return "singleplayer";
        }

        ServerData serverInfo = mc.getCurrentServer();
        if (serverInfo != null) {
            return serverInfo.ip;
        }

        return null;
    }
}
