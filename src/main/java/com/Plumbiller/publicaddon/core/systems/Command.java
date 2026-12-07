package com.Plumbiller.publicaddon.core.systems;

import com.Plumbiller.publicaddon.core.util.ChatUtils;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.SharedSuggestionProvider;

public abstract class Command {
    protected static final int SINGLE_SUCCESS = com.mojang.brigadier.Command.SINGLE_SUCCESS;
    protected static final Minecraft mc = Minecraft.getInstance();

    private final String name;
    private final String description;
    private final List<String> aliases;

    protected Command(String name, String description, String... aliases) {
        this.name = name;
        this.description = description != null ? description : "";
        this.aliases = aliases == null ? List.of() : Arrays.asList(aliases);
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public List<String> getAliases() {
        return aliases;
    }

    public abstract void build(LiteralArgumentBuilder<SharedSuggestionProvider> builder);

    public final void registerTo(CommandDispatcher<SharedSuggestionProvider> dispatcher) {
        register(dispatcher, name);
        for (String alias : aliases) {
            if (alias != null && !alias.isBlank()) {
                register(dispatcher, alias);
            }
        }
    }

    private void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String literalName) {
        LiteralArgumentBuilder<SharedSuggestionProvider> builder = literal(literalName);
        build(builder);
        dispatcher.register(builder);
    }

    protected static LiteralArgumentBuilder<SharedSuggestionProvider> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    protected static <T> RequiredArgumentBuilder<SharedSuggestionProvider, T> argument(String name,
            ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument(name, type);
    }

    public void info(String message, Object... args) {
        ChatUtils.info(name, message, args);
    }

    public void warning(String message, Object... args) {
        ChatUtils.warning(name, message, args);
    }

    public void error(String message, Object... args) {
        ChatUtils.error(name, message, args);
    }
}
