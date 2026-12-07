package com.Plumbiller.publicaddon.meteor;

import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.modules.RestrictedAreas;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.RestrictedAreaManager;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

public final class BridgedRestrictedAreaHud extends HudElement {
    private static final Minecraft mc = Minecraft.getInstance();

    public static final HudElementInfo<BridgedRestrictedAreaHud> INFO = new HudElementInfo<>(
            MeteorBridgeAddon.HUD_GROUP,
            "restricted-area",
            "Displays the name of the restricted area you are currently in.",
            BridgedRestrictedAreaHud::new);

    public BridgedRestrictedAreaHud() {
        super(INFO);
        this.x = 5;
        this.y = 190;
    }

    @Override
    public void render(HudRenderer renderer) {
        RestrictedAreas module = Modules.get().get(RestrictedAreas.class);
        if (module == null || !module.shouldShowHud() || mc.player == null || mc.level == null)
            return;

        String serverIp = getServerIp();
        if (serverIp == null)
            return;

        var serverData = RestrictedAreaManager.getServerData(serverIp);
        if (serverData.isEmpty())
            return;

        String currentDimension = MultiVersionCompat.getEntityWorld(mc.player)
                .dimension().identifier().toString();
        double playerX = mc.player.getX();
        double playerY = mc.player.getY();
        double playerZ = mc.player.getZ();

        RestrictedAreaManager.RestrictedArea currentArea = null;
        for (var area : serverData.get().getRestrictedAreas()) {
            var coords = area.getCoordinates();
            if (!coords.getDimension().equals(currentDimension))
                continue;
            int size = area.getArea();
            if (playerX >= coords.getX() - size && playerX <= coords.getX() + size
                    && playerY >= coords.getY() - size && playerY <= coords.getY() + size
                    && playerZ >= coords.getZ() - size && playerZ <= coords.getZ() + size) {
                currentArea = area;
                break;
            }
        }
        if (currentArea == null)
            return;

        String areaName = currentArea.getName();
        String countText = " (" + currentArea.getAllowedPlayers().size() + ")";
        double scale = module.getHudScale();
        double opacity = module.getHudOpacity();

        double nameWidth = renderer.textWidth(areaName, false, scale);
        double countWidth = renderer.textWidth(countText, false, scale);
        double totalWidth = nameWidth + countWidth;
        double textHeight = renderer.textHeight(false, scale);

        renderer.quad(x, y, totalWidth, textHeight, new Color(0, 0, 0, (int) (opacity * 255)));
        renderer.text(areaName, x, y, new Color(255, 215, 0), false, scale);
        renderer.text(countText, x + nameWidth, y, new Color(0, 255, 255), false, scale);
        setSize(totalWidth, textHeight);
    }

    private String getServerIp() {
        if (mc.hasSingleplayerServer())
            return "singleplayer";
        ServerData serverInfo = mc.getCurrentServer();
        return serverInfo != null ? serverInfo.ip : null;
    }
}
