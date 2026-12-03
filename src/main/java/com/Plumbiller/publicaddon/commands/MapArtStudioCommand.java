package com.Plumbiller.publicaddon.commands;

import com.Plumbiller.publicaddon.compat.CompatCommand;
import com.Plumbiller.publicaddon.ui.MapArtStudioScreen;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;

/**
 * Opens the custom MapArt Studio screen for browsing loaded/cached maps, managing groups,
 * arranging NxM layouts, and arming world placement blueprints.
 */
public class MapArtStudioCommand extends CompatCommand {
    public MapArtStudioCommand() {
        super("mapartstudio", "Opens the MapArt Studio screen.");
    }

    @Override
    public void buildCompat(CompatLiteral builder) {
        builder.executes(ctx -> {
            mc.schedule(() -> MultiVersionCompat.setScreen(mc, new MapArtStudioScreen()));
            return SINGLE_SUCCESS;
        });
    }
}
