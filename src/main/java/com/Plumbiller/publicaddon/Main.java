package com.Plumbiller.publicaddon;

import com.Plumbiller.publicaddon.commands.*;
import com.Plumbiller.publicaddon.hud.*;
import com.Plumbiller.publicaddon.modules.*;
import com.Plumbiller.publicaddon.util.future.FutureItemRegistry;
import com.Plumbiller.publicaddon.util.*;
import com.mojang.logging.LogUtils;
import meteordevelopment.meteorclient.addons.GithubRepo;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.commands.Commands;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.HudGroup;
import meteordevelopment.meteorclient.systems.hud.XAnchor;
import meteordevelopment.meteorclient.systems.hud.YAnchor;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.PostInit;
import org.slf4j.Logger;

public class Main extends MeteorAddon {
    public static final Logger LOG = LogUtils.getLogger();
    public static final Category CATEGORY = new Category("PlumbillerPublic");
    public static final HudGroup HUD_GROUP = new HudGroup("PlumbillerPublic");

    @Override
    public void onInitialize() {
        LOG.info("Initializing PlumbillerPublic addon");

        FileManager.initialize();
        RestrictedAreaManager.load();
        UpdateManager.checkForUpdatesAsync();

        Modules.get().add(new AutoRename());
        Modules.get().add(new RestrictedAreas());
        Modules.get().add(new BetterTabFix());
        Modules.get().add(new SkinFlicker());
        Modules.get().add(new WhisperLogger());
        Modules.get().add(new Ignore());
        Modules.get().add(new MapartHelper());
        Modules.get().add(new PlumbillerChat());
        Modules.get().add(new DisplayFutureItems());
        Modules.get().add(new Spleef());
        Modules.get().add(new ChatPlumbillificator());
        Modules.get().add(new ChatHighlight());
        FutureItemRegistry.ensureInitialized();

        Commands.add(new restrictedarea());
        Commands.add(new IgnoreCommand());
        Commands.add(new MapHashCodeCommand());
        Commands.add(new ExportMapNamesCommand());
        Commands.add(new ExportMapImgCommand());
        Commands.add(new MapArtGroupCommand());
        Commands.add(new MapArtStudioCommand());
        Commands.add(new DeletedMapsNearbyCommand());
        Commands.add(new PlumbillerChatCommand());

        Hud.get().register(RestrictedArea.INFO);
        Hud.get().register(PlumbillerChatUnreadHud.INFO);
    }

    @PostInit
    public static void postInit() {

        boolean hasRestrictedArea = false;
        boolean hasPlumbillerChatHud = false;
        for (var element : Hud.get()) {
            if (element instanceof RestrictedArea) {
                hasRestrictedArea = true;
            }
            if (element instanceof PlumbillerChatUnreadHud) {
                hasPlumbillerChatHud = true;
            }
        }

        if (!hasRestrictedArea) {
            Hud.get().add(RestrictedArea.INFO, 5, 190, XAnchor.Left, YAnchor.Top);
            LOG.info("Added RestrictedArea HUD element by default");
        }
        if (!hasPlumbillerChatHud) {
            Hud.get().add(PlumbillerChatUnreadHud.INFO, 5, 210, XAnchor.Left, YAnchor.Top);
            LOG.info("Added PlumbillerChatUnreadHud HUD element by default");
        }
    }

    @Override
    public void onRegisterCategories() {
        Modules.registerCategory(CATEGORY);
    }

    @Override
    public String getPackage() {
        return "com.Plumbiller.publicaddon";
    }

    @Override
    public GithubRepo getRepo() {
        return new GithubRepo("Plumbiller", "public-addon");
    }
}
