package com.Plumbiller.publicaddon.commands;

import com.Plumbiller.publicaddon.ui.MapArtStudioScreen;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import net.minecraft.command.CommandSource;

/**
 * Opens the custom MapArt Studio screen for browsing loaded/cached maps, managing groups,
 * arranging NxM layouts, and arming world placement blueprints.
 */
public class MapArtStudioCommand extends Command {
    public MapArtStudioCommand() {
        super("mapartstudio", "Opens the MapArt Studio screen.");
    }

    @Override
    public void build(LiteralArgumentBuilder<CommandSource> builder) {
        builder.executes(ctx -> {
            mc.send(() -> mc.setScreen(new MapArtStudioScreen()));
            return SINGLE_SUCCESS;
        });
    }
}
