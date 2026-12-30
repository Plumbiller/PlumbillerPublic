package com.Plumbiller.publicaddon;

import com.Plumbiller.publicaddon.commands.*;
import com.Plumbiller.publicaddon.core.hud.Hud;
import com.Plumbiller.publicaddon.core.hud.HudGroup;
import com.Plumbiller.publicaddon.core.hud.XAnchor;
import com.Plumbiller.publicaddon.core.hud.YAnchor;
import com.Plumbiller.publicaddon.core.systems.Category;
import com.Plumbiller.publicaddon.core.systems.Commands;
import com.Plumbiller.publicaddon.core.systems.ConfigStorage;
import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.core.util.MeteorPresence;
import com.Plumbiller.publicaddon.hud.*;
import com.Plumbiller.publicaddon.modules.*;
import com.Plumbiller.publicaddon.util.FileManager;
import com.Plumbiller.publicaddon.util.RestrictedAreaManager;
import com.Plumbiller.publicaddon.util.UpdateManager;
import com.Plumbiller.publicaddon.util.future.FutureItemRegistry;
import com.mojang.logging.LogUtils;
import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;

public class Main implements ClientModInitializer {
    public static final Logger LOG = LogUtils.getLogger();
    public static final Category CATEGORY = new Category("PlumbillerPublic");
    public static final HudGroup HUD_GROUP = new HudGroup("PlumbillerPublic");

    private static boolean coreInitialized = false;

    public static synchronized void ensureCoreInitialized() {
        if (coreInitialized)
            return;
        coreInitialized = true;

        boolean meteorLoaded = MeteorPresence.isMeteorLoaded();
        LOG.info("Initializing PlumbillerPublic (mode={})", meteorLoaded ? "Meteor Addon" : "Standalone Fabric");

        FileManager.initialize();
        RestrictedAreaManager.load();
        UpdateManager.checkForUpdatesAsync();

        Modules.registerCategory(CATEGORY);
        Modules.get().add(new AutoRename());
        Modules.get().add(new AutoShoot());
        Modules.get().add(new RestrictedAreas());
        Modules.get().add(new BetterTabFix());
        Modules.get().add(new SkinFlicker());
        Modules.get().add(new AntiSkinFlicker());
        Modules.get().add(new Naked());
        Modules.get().add(new WhisperLogger());
        Modules.get().add(new Ignore());
        Modules.get().add(new MapartHelper());
        Modules.get().add(new PlumbillerChat());
        Modules.get().add(new DisplayFutureItems());
        Modules.get().add(new Spleef());
        Modules.get().add(new AutoBeacon());
        Modules.get().add(new ChatHighlight());
        Modules.get().add(new FeetLicker());
        Modules.get().add(new CactusNoHurt());
        Modules.get().add(new CustomCapes());
        FutureItemRegistry.ensureInitialized();

        if (!meteorLoaded) {
            ConfigStorage.load();
            Runtime.getRuntime().addShutdownHook(new Thread(ConfigStorage::saveNow, "Plumbiller config save"));
        }

        Commands.add(new restrictedarea());
        Commands.add(new IgnoreCommand());
        Commands.add(new AsfCommand());
        Commands.add(new MapHashCodeCommand());
        Commands.add(new ExportMapNamesCommand());
        Commands.add(new ExportMapImgCommand());
        Commands.add(new MapArtGroupCommand());
        Commands.add(new MapArtStudioCommand());
        Commands.add(new DeletedMapsNearbyCommand());
        Commands.add(new PlumbillerChatCommand());

        Hud.get().register(RestrictedArea.INFO);
        Hud.get().register(PlumbillerChatUnreadHud.INFO);
        Hud.get().add(RestrictedArea.INFO, 5, 190, XAnchor.Left, YAnchor.Top);
        Hud.get().add(PlumbillerChatUnreadHud.INFO, 5, 210, XAnchor.Left, YAnchor.Top);
    }

    @Override
    public void onInitializeClient() {
        ensureCoreInitialized();
    }
}
