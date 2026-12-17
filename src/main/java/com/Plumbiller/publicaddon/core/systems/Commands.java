package com.Plumbiller.publicaddon.core.systems;

import com.Plumbiller.publicaddon.core.util.ChatUtils;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.SharedSuggestionProvider;

public final class Commands {
    public static final String PREFIX = ".";
    public static final CommandDispatcher<SharedSuggestionProvider> DISPATCHER = new CommandDispatcher<>();
    private static final List<Command> COMMANDS = new ArrayList<>();

    private Commands() {
    }

    public static void add(Command command) {
        if (command == null)
            return;
        COMMANDS.add(command);
        command.registerTo(DISPATCHER);
    }

    public static List<Command> getAll() {
        return COMMANDS;
    }

    public static boolean tryDispatch(String rawMessage) {
        if (rawMessage == null || !rawMessage.startsWith(PREFIX) || rawMessage.length() <= PREFIX.length()) {
            return false;
        }
        return tryDispatchCommand(rawMessage.substring(PREFIX.length()).trim());
    }

    public static boolean tryDispatchCommand(String input) {
        if (input == null || input.isEmpty())
            return false;

        String firstWord = input.split("\\s+", 2)[0];
        boolean known = false;
        for (Command c : COMMANDS) {
            if (c.getName().equalsIgnoreCase(firstWord)) {
                known = true;
                break;
            }
            for (String alias : c.getAliases()) {
                if (alias.equalsIgnoreCase(firstWord)) {
                    known = true;
                    break;
                }
            }
            if (known)
                break;
        }
        if (!known) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        SharedSuggestionProvider source = (mc != null && mc.player != null && mc.player.connection != null)
                ? mc.player.connection.getSuggestionsProvider()
                : null;
        try {
            DISPATCHER.execute(input, source);
        } catch (CommandSyntaxException e) {
            ChatUtils.error("Command", "%s", e.getMessage());
        } catch (Exception e) {
            ChatUtils.error("Command", "Error executing .%s: %s", input, e.getMessage());
        }
        return true;
    }
}
