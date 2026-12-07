package com.Plumbiller.publicaddon.compat;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.commands.SharedSuggestionProvider;

public final class BridgedMeteorCommand extends Command {
    private final com.Plumbiller.publicaddon.core.systems.Command core;

    public BridgedMeteorCommand(com.Plumbiller.publicaddon.core.systems.Command core) {
        super(core.getName(), core.getDescription(), core.getAliases().toArray(String[]::new));
        this.core = core;
    }

    @Override
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        core.build((LiteralArgumentBuilder<SharedSuggestionProvider>) (LiteralArgumentBuilder) builder);
    }
}
