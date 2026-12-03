package com.Plumbiller.publicaddon.compat;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import meteordevelopment.meteorclient.commands.Command;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

import java.util.concurrent.CompletableFuture;

/**
 * Brigadier command compatibility bridge for Minecraft 26.x ({@link ClientSuggestionProvider}).
 */
public abstract class CompatCommand extends Command {
    protected CompatCommand(String name, String description, String... aliases) {
        super(name, description, aliases);
    }

    @Override
    public final void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        buildCompat(new CompatLiteral(builder));
    }

    public abstract void buildCompat(CompatLiteral builder);

    protected static CompatLiteral compatLiteral(String name) {
        return new CompatLiteral(literal(name));
    }

    protected static <T> CompatArgument<T> compatArgument(String name, ArgumentType<T> type) {
        return new CompatArgument<>(argument(name, type));
    }

    @FunctionalInterface
    public interface CompatExecutor {
        int run(CommandContext<?> context) throws CommandSyntaxException;
    }

    @FunctionalInterface
    public interface CompatSuggestionProvider {
        CompletableFuture<Suggestions> getSuggestions(CommandContext<?> context, SuggestionsBuilder builder)
                throws CommandSyntaxException;
    }

    public static final class CompatLiteral {
        private final LiteralArgumentBuilder<ClientSuggestionProvider> delegate;

        CompatLiteral(LiteralArgumentBuilder<ClientSuggestionProvider> delegate) {
            this.delegate = delegate;
        }

        public CompatLiteral then(CompatLiteral child) {
            delegate.then(child.delegate);
            return this;
        }

        public CompatLiteral then(CompatArgument<?> child) {
            delegate.then(child.delegate);
            return this;
        }

        public CompatLiteral executes(CompatExecutor executor) {
            delegate.executes(executor::run);
            return this;
        }
    }

    public static final class CompatArgument<T> {
        private final RequiredArgumentBuilder<ClientSuggestionProvider, T> delegate;

        CompatArgument(RequiredArgumentBuilder<ClientSuggestionProvider, T> delegate) {
            this.delegate = delegate;
        }

        public CompatArgument<T> then(CompatLiteral child) {
            delegate.then(child.delegate);
            return this;
        }

        public CompatArgument<T> then(CompatArgument<?> child) {
            delegate.then(child.delegate);
            return this;
        }

        public CompatArgument<T> executes(CompatExecutor executor) {
            delegate.executes(executor::run);
            return this;
        }

        public CompatArgument<T> suggests(CompatSuggestionProvider provider) {
            delegate.suggests(provider::getSuggestions);
            return this;
        }
    }
}
