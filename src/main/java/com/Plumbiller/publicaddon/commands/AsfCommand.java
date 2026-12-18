package com.Plumbiller.publicaddon.commands;

import com.Plumbiller.publicaddon.core.systems.Command;
import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.modules.AntiSkinFlicker;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.SharedSuggestionProvider;

public final class AsfCommand extends Command {
    public AsfCommand() { super("asf", "Manage the Anti Skin Flicker player list."); }

    @Override
    public void build(LiteralArgumentBuilder<SharedSuggestionProvider> builder) {
        builder.then(playerAction(true));
        builder.then(playerAction(false));
    }

    private LiteralArgumentBuilder<SharedSuggestionProvider> playerAction(boolean add) {
        return literal(add ? "addplayer" : "removeplayer").then(argument("ign", StringArgumentType.word())
                .suggests((ctx, suggestions) -> mc.getConnection() == null ? suggestions.buildFuture()
                        : SharedSuggestionProvider.suggest(mc.getConnection().getOnlinePlayers().stream()
                                .map(p -> MultiVersionCompat.getProfileName(p.getProfile())), suggestions))
                .executes(ctx -> {
                    String name = StringArgumentType.getString(ctx, "ign");
                    var module = Modules.get().get(AntiSkinFlicker.class);
                    if (!AntiSkinFlicker.validName(name)) error("Invalid player name.");
                    else if (!add) {
                        if (module.removePlayer(name)) info("Removed %s from the player list.", name);
                        else error("%s is not in the player list.", name);
                    } else if (IgnoreCommand.isProtected(name) && module.isWhitelist()) error(AntiSkinFlicker.randomSentence());
                    else if (IgnoreCommand.isProtected(name)) {
                        if (module.addPlayer(name)) info("Added %s to the blacklist. %s", name, AntiSkinFlicker.randomSentence(true));
                        else info("Already blacklisted. %s", AntiSkinFlicker.randomSentence(true));
                    }
                    else if (module.addPlayer(name)) info("Added %s to the player list.", name);
                    else info("%s is already listed.", name);
                    return SINGLE_SUCCESS;
                }));
    }
}
