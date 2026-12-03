package com.Plumbiller.publicaddon.commands;

import com.Plumbiller.publicaddon.chat.PlumbillerChatManager;
import com.Plumbiller.publicaddon.compat.CompatCommand;

/**
 * Opens the PlumbillerChat GUI (or first-time setup screen if RSA keys are not yet configured).
 * Behaves identically to activating the PlumbillerChat module.
 */
public class PlumbillerChatCommand extends CompatCommand {
    public PlumbillerChatCommand() {
        super("plumbillerchat", "Opens the PlumbillerChat E2E-encrypted chat screen.", "pchat", "plumbiller-chat");
    }

    @Override
    public void buildCompat(CompatLiteral builder) {
        builder.executes(ctx -> {
            PlumbillerChatManager.openChatOrSetup(null);
            return SINGLE_SUCCESS;
        });
    }
}
