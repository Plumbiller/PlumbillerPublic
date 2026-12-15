package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.util.ChatMessageUtil;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.RestrictedAreaManager;
import com.Plumbiller.publicaddon.core.event.Render3DEvent;
import com.Plumbiller.publicaddon.core.event.ReceiveMessageEvent;
import com.Plumbiller.publicaddon.core.event.TickEvent;
import com.Plumbiller.publicaddon.core.util.ShapeMode;
import com.Plumbiller.publicaddon.core.settings.BoolSetting;
import com.Plumbiller.publicaddon.core.settings.ColorSetting;
import com.Plumbiller.publicaddon.core.settings.Setting;
import com.Plumbiller.publicaddon.core.settings.SettingGroup;
import com.Plumbiller.publicaddon.core.settings.DoubleSetting;
import com.Plumbiller.publicaddon.core.settings.EnumSetting;
import com.Plumbiller.publicaddon.core.settings.IntSetting;
import com.Plumbiller.publicaddon.core.settings.StringSetting;
import com.Plumbiller.publicaddon.core.systems.Module;
import com.Plumbiller.publicaddon.core.util.Color;
import com.Plumbiller.publicaddon.core.util.SettingColor;
import com.Plumbiller.publicaddon.core.event.EventHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import java.util.LinkedList;
import java.util.regex.Pattern;

enum RenderStyle {
    Solid,
    Pulsing
}

enum RequestState {
    ENABLED,
    DISABLED,
    UNKNOWN
}

public class RestrictedAreas extends Module {
    private static final Pattern PLAYER_CHAT = Pattern.compile("^(?:\\[[^\\]]{0,32}\\]\\s*)*"
            + "(?:<[^<>\\s]{1,40}>|[.*]?[A-Za-z0-9_]{1,16}\\s*(?:\u00BB|whispers|whispered)|(?:You whisper to|To) )");

    private final Map<String, Boolean> playerInArea = new HashMap<>();
    private final Queue<String> commandBuffer = new LinkedList<>();
    private long lastCommandTime = 0;
    private RequestState requestState = RequestState.UNKNOWN;

    private String pendingAcceptCommand = null;
    private long pendingAcceptTime = 0;
    private boolean cancelAccept = false;

    private final SettingGroup sgHud = settings.createGroup("HUD");
    private final SettingGroup sgRender = settings.createGroup("Render");
    private final SettingGroup sgTitle = settings.createGroup("Title");
    private final SettingGroup sgTeleport = settings.createGroup("Teleport Requests");

    private final Setting<Boolean> showHud = sgHud.add(new BoolSetting.Builder()
            .name("show-hud")
            .description("Show the HUD element displaying the current restricted area.")
            .defaultValue(true)
            .build());

    private final Setting<Double> hudScale = sgHud.add(new DoubleSetting.Builder()
            .name("hud-scale")
            .description("Scale of the HUD text.")
            .defaultValue(1.0)
            .min(0.5)
            .max(3.0)
            .sliderMin(0.5)
            .sliderMax(3.0)
            .visible(showHud::get)
            .build());

    private final Setting<Double> hudOpacity = sgHud.add(new DoubleSetting.Builder()
            .name("hud-opacity")
            .description("Opacity of the HUD background.")
            .defaultValue(0.4)
            .min(0.0)
            .max(1.0)
            .sliderMin(0.0)
            .sliderMax(1.0)
            .visible(showHud::get)
            .build());

    private final Setting<Boolean> renderArea = sgRender.add(new BoolSetting.Builder()
            .name("render-area")
            .description("Render the restricted area boundaries.")
            .defaultValue(true)
            .build());

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
            .name("line-color")
            .description("Color of the area boundary lines.")
            .defaultValue(new SettingColor(218, 165, 32, 255))
            .visible(renderArea::get)
            .build());

    private final Setting<Integer> unrenderDistance = sgRender.add(new IntSetting.Builder()
            .name("unrender-chunks-distance")
            .description("Unrenders lines that are further than this distance in chunks.")
            .defaultValue(8)
            .min(1)
            .max(16)
            .sliderMin(1)
            .sliderMax(16)
            .visible(renderArea::get)
            .build());

    private final Setting<SettingColor> boundaryColor = sgRender.add(new ColorSetting.Builder()
            .name("boundary-color")
            .description("Color of the area boundary faces.")
            .defaultValue(new SettingColor(255, 180, 0, 80))
            .visible(renderArea::get)
            .build());

    private final Setting<Double> borderThreshold = sgRender.add(new DoubleSetting.Builder()
            .name("distance-to-border")
            .description("Distance threshold to render the border faces.")
            .defaultValue(3.0)
            .min(1.0)
            .max(10.0)
            .sliderMin(1.0)
            .sliderMax(10.0)
            .visible(renderArea::get)
            .build());

    private final Setting<Double> borderSize = sgRender.add(new DoubleSetting.Builder()
            .name("border-size")
            .description("Size of the rendered border faces.")
            .defaultValue(4.0)
            .min(1.0)
            .max(10.0)
            .sliderMin(1.0)
            .sliderMax(10.0)
            .visible(renderArea::get)
            .build());

    private final Setting<RenderStyle> renderStyle = sgRender
            .add(new EnumSetting.Builder<RenderStyle>()
                    .name("render-style")
                    .description("Visual style for rendering area boundaries.")
                    .defaultValue(RenderStyle.Solid)
                    .visible(renderArea::get)
                    .build());

    private final Setting<Boolean> showTitle = sgTitle.add(new BoolSetting.Builder()
            .name("show-title")
            .description("Show title when entering or exiting a restricted area.")
            .defaultValue(true)
            .build());

    private final Setting<Boolean> autoAcceptTp = sgTeleport.add(new BoolSetting.Builder()
            .name("auto-accept-tp")
            .description("Auto accept teleport requests from authorized players.")
            .defaultValue(true)
            .build());

    private final Setting<String> acceptCommand = sgTeleport.add(new StringSetting.Builder()
            .name("accept-command")
            .description("Command to accept teleport requests.")
            .defaultValue("/tpy")
            .visible(autoAcceptTp::get)
            .build());

    private final Setting<Boolean> autoDenyTp = sgTeleport.add(new BoolSetting.Builder()
            .name("auto-deny-tp")
            .description("Auto deny teleport requests from non-authorized players.")
            .defaultValue(true)
            .build());

    private final Setting<String> denyCommand = sgTeleport.add(new StringSetting.Builder()
            .name("deny-command")
            .description("Command to deny teleport requests.")
            .defaultValue("/tpn")
            .visible(autoDenyTp::get)
            .build());

    private final Setting<Boolean> autoToggleTp = sgTeleport.add(new BoolSetting.Builder()
            .name("auto-toggle-tp")
            .description("Auto toggle teleport requests when entering areas with no players authorized.")
            .defaultValue(true)
            .build());

    private final Setting<String> toggleCommand = sgTeleport.add(new StringSetting.Builder()
            .name("toggle-command")
            .description("Command to toggle teleport requests.")
            .defaultValue("/tpt")
            .visible(autoToggleTp::get)
            .build());

    private final Setting<String> toggleMessage = sgTeleport.add(new StringSetting.Builder()
            .name("toggle-message")
            .description(
                    "Expected message from server when running toggle command. Use (enabled/disabled) as placeholder.")
            .defaultValue("Requests are now (enabled/disabled)!")
            .visible(autoToggleTp::get)
            .build());

    public RestrictedAreas() {
        super(Main.CATEGORY, "restricted-areas", "Visualizes restricted areas with boxes.");
    }

    @Override
    public void onActivate() {
        playerInArea.clear();
    }

    @Override
    public void onDeactivate() {
        playerInArea.clear();
        commandBuffer.clear();
        requestState = RequestState.UNKNOWN;
    }

    public boolean shouldShowHud() {
        return isActive() && showHud.get();
    }

    public double getHudScale() {
        return hudScale.get();
    }

    public double getHudOpacity() {
        return hudOpacity.get();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (pendingAcceptCommand != null && System.currentTimeMillis() - pendingAcceptTime >= 10000) {
            if (!cancelAccept) {
                queueCommand(pendingAcceptCommand);
            }
            pendingAcceptCommand = null;
            cancelAccept = false;
        }

        if (!autoToggleTp.get() || commandBuffer.isEmpty() || mc.player == null)
            return;

        long currentTime = System.currentTimeMillis();
        if (currentTime - lastCommandTime >= 1000) {
            String command = commandBuffer.poll();
            sendCommand(command);
            lastCommandTime = currentTime;
        }
    }

    /** Lines a player wrote: they can name any command, so they never answer a teleport request. */
    static boolean isPlayerChat(String message) {
        String text = ChatMessageUtil.normalizeChatMessage(message);
        return text != null && PLAYER_CHAT.matcher(text.trim()).find();
    }

    @EventHandler
    private void onReceiveMessage(ReceiveMessageEvent event) {
        if (!autoToggleTp.get() && !autoDenyTp.get() && !autoAcceptTp.get())
            return;

        String message = event.getMessage().getString();
        if (isPlayerChat(message))
            return;
        String toggleMsg = toggleMessage.get();

        if (autoToggleTp.get()) {
            String enabledPattern = toggleMsg.replace("(enabled/disabled)", "enabled");
            if (message.contains(enabledPattern)) {
                requestState = RequestState.ENABLED;
                validateAndFixToggleState();
                return;
            }

            String disabledPattern = toggleMsg.replace("(enabled/disabled)", "disabled");
            if (message.contains(disabledPattern)) {
                requestState = RequestState.DISABLED;
                validateAndFixToggleState();
                return;
            }
        }

        if (autoAcceptTp.get()) {
            String acceptCmd = acceptCommand.get();
            if (acceptCmd != null && !acceptCmd.isEmpty() && mc.player != null) {
                String baseCommand = acceptCmd.split(" ")[0];
                if (baseCommand.startsWith("/")) {
                    baseCommand = baseCommand.substring(1);
                }

                String[] words = message.split(" ");
                String playerName = null;

                for (int i = 0; i < words.length; i++) {
                    String word = words[i];
                    String cleanWord = word.replaceAll("§.", "").replaceAll("[^a-zA-Z0-9_]", "");

                    if (cleanWord.equals(baseCommand) && i + 1 < words.length) {
                        playerName = words[i + 1].replaceAll("§.", "").replaceAll("[^a-zA-Z0-9_]", "");
                        break;
                    }
                }

                if (playerName != null && !playerName.isEmpty()) {
                    String serverIp = getServerIp();
                    if (serverIp == null)
                        return;

                    var serverData = RestrictedAreaManager.getServerData(serverIp);
                    if (serverData.isEmpty())
                        return;

                    String currentDimension = com.Plumbiller.publicaddon.util.MultiVersionCompat
                            .getEntityWorld(mc.player).dimension().identifier().toString();
                    for (var area : serverData.get().getRestrictedAreas()) {
                        var coords = area.getCoordinates();
                        if (!coords.getDimension().equals(currentDimension))
                            continue;

                        int size = area.getArea();
                        double minX = coords.getX() - size;
                        double minY = coords.getY() - size;
                        double minZ = coords.getZ() - size;
                        double maxX = coords.getX() + size;
                        double maxY = coords.getY() + size;
                        double maxZ = coords.getZ() + size;

                        double playerX = mc.player.getX();
                        double playerY = mc.player.getY();
                        double playerZ = mc.player.getZ();

                        boolean isInside = playerX >= minX && playerX <= maxX &&
                                playerY >= minY && playerY <= maxY &&
                                playerZ >= minZ && playerZ <= maxZ;

                        if (isInside && area.getAllowedPlayers().contains(playerName)) {
                            cancelAccept = false;
                            pendingAcceptCommand = acceptCmd + " " + playerName;
                            pendingAcceptTime = System.currentTimeMillis();

                            MutableComponent playerText = Component.literal(playerName).withStyle(ChatFormatting.AQUA);
                            MutableComponent areaText = Component.literal(area.getName()).withStyle(ChatFormatting.GOLD);

                            MutableComponent messageText = Component.literal("");
                            messageText.append(playerText);
                            messageText.append(Component.literal(" is allowed in "));
                            messageText.append(areaText);
                            messageText.append(Component.literal(". Teleport request will be "));
                            messageText.append(Component.literal("automatically accepted").withStyle(ChatFormatting.GREEN,
                                    ChatFormatting.BOLD));
                            messageText.append(Component.literal(" in 10 seconds. Run "));
                            messageText.append(Component.literal(".ra cancel").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
                            messageText.append(Component.literal(" to cancel it."));

                            MultiVersionCompat.displayClientMessage(mc.player, messageText, false);
                            return;
                        }
                    }
                }
            }
        }

        if (autoDenyTp.get()) {
            String denyCmd = denyCommand.get();
            if (denyCmd != null && !denyCmd.isEmpty() && mc.player != null) {
                String baseCommand = denyCmd.split(" ")[0];
                if (baseCommand.startsWith("/")) {
                    baseCommand = baseCommand.substring(1);
                }

                String[] words = message.split(" ");
                String playerName = null;

                for (int i = 0; i < words.length; i++) {
                    String word = words[i];
                    String cleanWord = word.replaceAll("§.", "").replaceAll("[^a-zA-Z0-9_]", "");

                    if (cleanWord.equals(baseCommand) && i + 1 < words.length) {
                        playerName = words[i + 1].replaceAll("§.", "").replaceAll("[^a-zA-Z0-9_]", "");
                        break;
                    }
                }

                if (playerName != null && !playerName.isEmpty()) {
                    String serverIp = getServerIp();
                    if (serverIp == null)
                        return;

                    var serverData = RestrictedAreaManager.getServerData(serverIp);
                    if (serverData.isEmpty())
                        return;

                    String currentDimension = com.Plumbiller.publicaddon.util.MultiVersionCompat
                            .getEntityWorld(mc.player).dimension().identifier().toString();
                    for (var area : serverData.get().getRestrictedAreas()) {
                        var coords = area.getCoordinates();
                        if (!coords.getDimension().equals(currentDimension))
                            continue;

                        int size = area.getArea();
                        double minX = coords.getX() - size;
                        double minY = coords.getY() - size;
                        double minZ = coords.getZ() - size;
                        double maxX = coords.getX() + size;
                        double maxY = coords.getY() + size;
                        double maxZ = coords.getZ() + size;

                        double playerX = mc.player.getX();
                        double playerY = mc.player.getY();
                        double playerZ = mc.player.getZ();

                        boolean isInside = playerX >= minX && playerX <= maxX &&
                                playerY >= minY && playerY <= maxY &&
                                playerZ >= minZ && playerZ <= maxZ;

                        if (isInside && !area.getAllowedPlayers().contains(playerName)) {
                            String denyCommandFull = denyCmd + " " + playerName;
                            queueCommand(denyCommandFull);
                            return;
                        }
                    }
                }
            }
        }
    }

    public void validateAndFixToggleState() {
        if (!autoToggleTp.get() || mc.player == null)
            return;

        String serverIp = getServerIp();
        if (serverIp == null)
            return;

        var serverData = RestrictedAreaManager.getServerData(serverIp);
        if (serverData.isEmpty())
            return;

        String currentDimension = com.Plumbiller.publicaddon.util.MultiVersionCompat.getEntityWorld(mc.player)
                .dimension().identifier().toString();
        double playerX = mc.player.getX();
        double playerY = mc.player.getY();
        double playerZ = mc.player.getZ();

        boolean isInRestrictedAreaWithNoPlayers = false;
        for (var area : serverData.get().getRestrictedAreas()) {
            var coords = area.getCoordinates();
            if (!coords.getDimension().equals(currentDimension))
                continue;

            int size = area.getArea();
            double minX = coords.getX() - size;
            double minY = coords.getY() - size;
            double minZ = coords.getZ() - size;
            double maxX = coords.getX() + size;
            double maxY = coords.getY() + size;
            double maxZ = coords.getZ() + size;

            boolean isInside = playerX >= minX && playerX <= maxX &&
                    playerY >= minY && playerY <= maxY &&
                    playerZ >= minZ && playerZ <= maxZ;

            if (isInside && area.getAllowedPlayers().isEmpty()) {
                isInRestrictedAreaWithNoPlayers = true;
                break;
            }
        }

        RequestState targetState = isInRestrictedAreaWithNoPlayers ? RequestState.DISABLED : RequestState.ENABLED;

        if (requestState != targetState) {
            removeRedundantToggleCommands();

            String command = toggleCommand.get();
            if (command != null && !command.isEmpty()) {
                queueCommand(command);
            }
        }
    }

    private void removeRedundantToggleCommands() {
        String toggleCmd = toggleCommand.get();
        if (toggleCmd == null || toggleCmd.isEmpty())
            return;

        String baseToggleCmd = toggleCmd.split(" ")[0];
        if (baseToggleCmd.startsWith("/")) {
            baseToggleCmd = baseToggleCmd.substring(1);
        }

        final String finalBaseToggleCmd = baseToggleCmd;
        int toggleCount = 0;
        for (String cmd : commandBuffer) {
            String baseCmdInBuffer = cmd.split(" ")[0];
            if (baseCmdInBuffer.startsWith("/")) {
                baseCmdInBuffer = baseCmdInBuffer.substring(1);
            }
            if (baseCmdInBuffer.equals(finalBaseToggleCmd)) {
                toggleCount++;
            }
        }

        if (toggleCount > 0) {
            commandBuffer.removeIf(cmd -> {
                String baseCmdInBuffer = cmd.split(" ")[0];
                if (baseCmdInBuffer.startsWith("/")) {
                    baseCmdInBuffer = baseCmdInBuffer.substring(1);
                }
                return baseCmdInBuffer.equals(finalBaseToggleCmd);
            });
        }
    }

    private void sendCommand(String command) {
        if (mc.player == null)
            return;
        if (command.startsWith("/")) {
            command = command.substring(1);
        }
        mc.player.connection.sendCommand(command);
    }

    private void queueCommand(String command) {
        commandBuffer.add(command);
    }

    public String cancelPendingAccept() {
        if (pendingAcceptCommand != null) {
            cancelAccept = true;
            String[] parts = pendingAcceptCommand.split(" ");
            String playerName = parts.length > 1 ? parts[parts.length - 1] : null;
            pendingAcceptCommand = null;
            return playerName;
        }
        return null;
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.player == null || mc.level == null)
            return;

        String serverIp = getServerIp();
        if (serverIp == null)
            return;

        var serverData = RestrictedAreaManager.getServerData(serverIp);
        if (serverData.isEmpty())
            return;

        String currentDimension = com.Plumbiller.publicaddon.util.MultiVersionCompat.getEntityWorld(mc.player)
                .dimension().identifier().toString();

        for (var area : serverData.get().getRestrictedAreas()) {
            var coords = area.getCoordinates();

            if (!coords.getDimension().equals(currentDimension))
                continue;

            int size = area.getArea();
            double minX = coords.getX() - size;
            double minY = coords.getY() - size;
            double minZ = coords.getZ() - size;
            double maxX = coords.getX() + size;
            double maxY = coords.getY() + size;
            double maxZ = coords.getZ() + size;

            double playerX = mc.player.getX();
            double playerY = mc.player.getY();
            double playerZ = mc.player.getZ();

            boolean isInside = playerX >= minX && playerX <= maxX &&
                    playerY >= minY && playerY <= maxY &&
                    playerZ >= minZ && playerZ <= maxZ;

            boolean wasInside = playerInArea.getOrDefault(area.getName(), false);

            if (isInside != wasInside) {
                if (showTitle.get()) {
                    if (isInside) {
                        MultiVersionCompat.showTitle(mc, Component.literal(area.getName()).withStyle(ChatFormatting.GOLD), null, 5, 20, 5);
                    } else {
                        MultiVersionCompat.showTitle(mc, Component.literal("Wilderness").withStyle(ChatFormatting.DARK_GREEN), null, 5, 20, 5);
                    }
                }

                if (autoToggleTp.get() && area.getAllowedPlayers().isEmpty()) {
                    String toggleCmd = toggleCommand.get();
                    if (toggleCmd != null && !toggleCmd.isEmpty()) {
                        String baseToggleCmd = toggleCmd.split(" ")[0];
                        if (baseToggleCmd.startsWith("/")) {
                            baseToggleCmd = baseToggleCmd.substring(1);
                        }

                        final String finalBaseToggleCmd = baseToggleCmd;
                        boolean hasToggleInBuffer = commandBuffer.stream().anyMatch(cmd -> {
                            String baseCmdInBuffer = cmd.split(" ")[0];
                            if (baseCmdInBuffer.startsWith("/")) {
                                baseCmdInBuffer = baseCmdInBuffer.substring(1);
                            }
                            return baseCmdInBuffer.equals(finalBaseToggleCmd);
                        });

                        if (!hasToggleInBuffer) {
                            queueCommand(toggleCmd);
                        }
                    }
                }

                playerInArea.put(area.getName(), isInside);
            }

            if (!renderArea.get())
                continue;

            double alphaMultiplier = 1.0;
            if (renderStyle.get() == RenderStyle.Pulsing) {
                double pulseSpeed = 2.0;
                alphaMultiplier = 0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 1000.0 * pulseSpeed);
            }

            Color lineCol = new Color(
                    lineColor.get().r,
                    lineColor.get().g,
                    lineColor.get().b,
                    (int) (lineColor.get().a * alphaMultiplier));
            Color faceCol = new Color(
                    boundaryColor.get().r,
                    boundaryColor.get().g,
                    boundaryColor.get().b,
                    (int) (boundaryColor.get().a * alphaMultiplier));

            double closestX = Math.max(minX, Math.min(playerX, maxX));
            double closestY = Math.max(minY, Math.min(playerY, maxY));
            double closestZ = Math.max(minZ, Math.min(playerZ, maxZ));

            double distSq = (playerX - closestX) * (playerX - closestX) +
                    (playerY - closestY) * (playerY - closestY) +
                    (playerZ - closestZ) * (playerZ - closestZ);

            double maxDist = unrenderDistance.get() * 16.0;

            if (distSq <= maxDist * maxDist) {
                event.renderer.box(minX, minY, minZ, maxX, maxY, maxZ, lineCol, lineCol, ShapeMode.Lines, 2);
            }

            double threshold = borderThreshold.get();
            double renderSize = borderSize.get();

            double distToMinX = Math.abs(playerX - minX);
            double distToMaxX = Math.abs(playerX - maxX);
            double distToMinY = Math.abs(playerY - minY);
            double distToMaxY = Math.abs(playerY - maxY);
            double distToMinZ = Math.abs(playerZ - minZ);
            double distToMaxZ = Math.abs(playerZ - maxZ);

            boolean inXRange = playerX >= minX - threshold && playerX <= maxX + threshold;
            boolean inYRange = playerY >= minY - threshold && playerY <= maxY + threshold;
            boolean inZRange = playerZ >= minZ - threshold && playerZ <= maxZ + threshold;

            if (distToMinX < threshold && inYRange && inZRange) {
                double localMinY = Math.max(minY, playerY - renderSize);
                double localMaxY = Math.min(maxY, playerY + renderSize);
                double localMinZ = Math.max(minZ, playerZ - renderSize);
                double localMaxZ = Math.min(maxZ, playerZ + renderSize);
                event.renderer.quadVertical(minX, localMinY, localMinZ, minX, localMaxY, localMaxZ, faceCol);
            }
            if (distToMaxX < threshold && inYRange && inZRange) {
                double localMinY = Math.max(minY, playerY - renderSize);
                double localMaxY = Math.min(maxY, playerY + renderSize);
                double localMinZ = Math.max(minZ, playerZ - renderSize);
                double localMaxZ = Math.min(maxZ, playerZ + renderSize);
                event.renderer.quadVertical(maxX, localMinY, localMinZ, maxX, localMaxY, localMaxZ, faceCol);
            }
            if (distToMinZ < threshold && inXRange && inYRange) {
                double localMinX = Math.max(minX, playerX - renderSize);
                double localMaxX = Math.min(maxX, playerX + renderSize);
                double localMinY = Math.max(minY, playerY - renderSize);
                double localMaxY = Math.min(maxY, playerY + renderSize);
                event.renderer.quadVertical(localMinX, localMinY, minZ, localMaxX, localMaxY, minZ, faceCol);
            }
            if (distToMaxZ < threshold && inXRange && inYRange) {
                double localMinX = Math.max(minX, playerX - renderSize);
                double localMaxX = Math.min(maxX, playerX + renderSize);
                double localMinY = Math.max(minY, playerY - renderSize);
                double localMaxY = Math.min(maxY, playerY + renderSize);
                event.renderer.quadVertical(localMinX, localMinY, maxZ, localMaxX, localMaxY, maxZ, faceCol);
            }
            if (distToMinY < threshold && inXRange && inZRange) {
                double localMinX = Math.max(minX, playerX - renderSize);
                double localMaxX = Math.min(maxX, playerX + renderSize);
                double localMinZ = Math.max(minZ, playerZ - renderSize);
                double localMaxZ = Math.min(maxZ, playerZ + renderSize);
                event.renderer.quadHorizontal(localMinX, minY, localMinZ, localMaxX, localMaxZ, faceCol);
            }
            if (distToMaxY < threshold && inXRange && inZRange) {
                double localMinX = Math.max(minX, playerX - renderSize);
                double localMaxX = Math.min(maxX, playerX + renderSize);
                double localMinZ = Math.max(minZ, playerZ - renderSize);
                double localMaxZ = Math.min(maxZ, playerZ + renderSize);
                event.renderer.quadHorizontal(localMinX, maxY, localMinZ, localMaxX, localMaxZ, faceCol);
            }
        }
    }

    private String getServerIp() {
        if (mc.hasSingleplayerServer()) {
            return "singleplayer";
        }

        ServerData serverInfo = mc.getCurrentServer();
        if (serverInfo != null) {
            return serverInfo.ip;
        }

        return null;
    }
}
