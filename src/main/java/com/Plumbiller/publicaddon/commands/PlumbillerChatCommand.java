package com.Plumbiller.publicaddon.commands;

import com.Plumbiller.publicaddon.chat.PlumbillerChatManager;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import net.minecraft.command.CommandSource;

/**
 * Opens the PlumbillerChat GUI (or first-time setup screen if RSA keys are not yet configured).
 * Behaves identically to activating the PlumbillerChat module.
 */
public class PlumbillerChatCommand extends Command {
    public PlumbillerChatCommand() {
        super("plumbillerchat", "Opens the PlumbillerChat E2E-encrypted chat screen.", "pchat", "plumbiller-chat");
    }

    @Override
    public void build(LiteralArgumentBuilder<CommandSource> builder) {
        builder.executes(ctx -> {
            PlumbillerChatManager.openChatOrSetup(null);
            return SINGLE_SUCCESS;
        });
    }
}
