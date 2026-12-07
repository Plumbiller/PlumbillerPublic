package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.core.event.TickEvent;
import com.Plumbiller.publicaddon.core.settings.BoolSetting;
import com.Plumbiller.publicaddon.core.settings.EnumSetting;
import com.Plumbiller.publicaddon.core.settings.IntSetting;
import com.Plumbiller.publicaddon.core.settings.Setting;
import com.Plumbiller.publicaddon.core.settings.SettingGroup;
import com.Plumbiller.publicaddon.core.systems.Module;
import com.Plumbiller.publicaddon.core.event.EventHandler;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.world.entity.player.PlayerModelPart;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class SkinFlicker extends Module {
    private final SettingGroup sgMode = settings.getDefaultGroup();
    private final SettingGroup sgMultipleParts = settings.createGroup("Multiple Parts");
    private final SettingGroup sgDelay = settings.createGroup("Delay");
    private final SettingGroup sgParts = settings.createGroup("Parts");

    enum FlickerMode {
        HORIZONTAL("Horizontal"),
        VERTICAL("Vertical"),
        TYPHOON("Typhoon"),
        ALL_SIMULTANEOUSLY("All Simultaneously"),
        RANDOM("Random");

        private final String title;

        FlickerMode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    enum HorizontalDirection {
        LEFT_TO_RIGHT("Left -> Right"),
        RIGHT_TO_LEFT("Right -> Left");

        private final String title;

        HorizontalDirection(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    enum VerticalDirection {
        TOP_TO_BOTTOM("Top -> Bottom"),
        BOTTOM_TO_TOP("Bottom -> Top");

        private final String title;

        VerticalDirection(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    enum TyphoonDirection {
        CLOCKWISE("Clockwise"),
        COUNTERCLOCKWISE("Counterclockwise");

        private final String title;

        TyphoonDirection(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    enum PartsMode {
        ONE_BY_ONE("One by One"),
        MULTIPLE_PARTS("Multiple Parts");

        private final String title;

        PartsMode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    private final Setting<FlickerMode> mode = sgMode.add(new EnumSetting.Builder<FlickerMode>()
            .name("mode")
            .description("The flicker mode.")
            .defaultValue(FlickerMode.HORIZONTAL)
            .onChanged(v -> resetFlickerState())
            .build());

    private final Setting<HorizontalDirection> horizontalDirection = sgMode
            .add(new EnumSetting.Builder<HorizontalDirection>()
                    .name("horizontal-direction")
                    .description("Direction of the horizontal flicker.")
                    .defaultValue(HorizontalDirection.LEFT_TO_RIGHT)
                    .visible(() -> mode.get() == FlickerMode.HORIZONTAL)
                    .onChanged(v -> resetFlickerState())
                    .build());

    private final Setting<VerticalDirection> verticalDirection = sgMode.add(new EnumSetting.Builder<VerticalDirection>()
            .name("vertical-direction")
            .description("Direction of the vertical flicker.")
            .defaultValue(VerticalDirection.TOP_TO_BOTTOM)
            .visible(() -> mode.get() == FlickerMode.VERTICAL)
            .onChanged(v -> resetFlickerState())
            .build());

    private final Setting<TyphoonDirection> typhoonDirection = sgMode.add(new EnumSetting.Builder<TyphoonDirection>()
            .name("typhoon-direction")
            .description("Direction of the typhoon flicker.")
            .defaultValue(TyphoonDirection.CLOCKWISE)
            .visible(() -> mode.get() == FlickerMode.TYPHOON)
            .onChanged(v -> resetFlickerState())
            .build());

    private final Setting<PartsMode> partsMode = sgMultipleParts.add(new EnumSetting.Builder<PartsMode>()
            .name("parts-mode")
            .description("How many parts to toggle at once.")
            .defaultValue(PartsMode.ONE_BY_ONE)
            .visible(() -> mode.get() != FlickerMode.TYPHOON && mode.get() != FlickerMode.ALL_SIMULTANEOUSLY)
            .onChanged(v -> resetFlickerState())
            .build());

    private final Setting<Boolean> randomizeDelay = sgDelay.add(new BoolSetting.Builder()
            .name("randomize-delay")
            .description("Randomize the delay between toggles.")
            .defaultValue(false)
            .build());

    private final Setting<Integer> delay = sgDelay.add(new IntSetting.Builder()
            .name("delay")
            .description("Skin layer toggle delay, in milliseconds.")
            .defaultValue(10)
            .min(0)
            .max(500)
            .sliderRange(0, 500)
            .visible(() -> !randomizeDelay.get())
            .build());

    private final Setting<Integer> minRandomDelay = sgDelay.add(new IntSetting.Builder()
            .name("min-delay")
            .description("Minimum delay (milliseconds).")
            .defaultValue(5)
            .min(0)
            .max(500)
            .sliderRange(0, 500)
            .visible(() -> randomizeDelay.get())
            .build());

    private final Setting<Integer> maxRandomDelay = sgDelay.add(new IntSetting.Builder()
            .name("max-delay")
            .description("Maximum delay (milliseconds).")
            .defaultValue(50)
            .min(0)
            .max(500)
            .sliderRange(0, 500)
            .visible(() -> randomizeDelay.get())
            .build());

    private final Setting<Boolean> hatEnabled = sgParts.add(new BoolSetting.Builder()
            .name("hat")
            .description("Include hat in flicker.")
            .defaultValue(true)
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<Boolean> keepHatAlwaysOn = sgParts.add(new BoolSetting.Builder()
            .name("       -hat-always-ON")
            .description("Keep hat always ON when not flickering.")
            .defaultValue(false)
            .visible(() -> !hatEnabled.get())
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<Boolean> jacketEnabled = sgParts.add(new BoolSetting.Builder()
            .name("jacket")
            .description("Include jacket in flicker.")
            .defaultValue(true)
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<Boolean> keepJacketAlwaysOn = sgParts.add(new BoolSetting.Builder()
            .name("       -jacket-always-ON")
            .description("Keep jacket always ON when not flickering.")
            .defaultValue(false)
            .visible(() -> !jacketEnabled.get())
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<Boolean> leftSleeveEnabled = sgParts.add(new BoolSetting.Builder()
            .name("left-sleeve")
            .description("Include left sleeve in flicker.")
            .defaultValue(true)
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<Boolean> keepLeftSleeveAlwaysOn = sgParts.add(new BoolSetting.Builder()
            .name("       -left-sleeve-always-ON")
            .description("Keep left sleeve always ON when not flickering.")
            .defaultValue(false)
            .visible(() -> !leftSleeveEnabled.get())
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<Boolean> rightSleeveEnabled = sgParts.add(new BoolSetting.Builder()
            .name("right-sleeve")
            .description("Include right sleeve in flicker.")
            .defaultValue(true)
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<Boolean> keepRightSleeveAlwaysOn = sgParts.add(new BoolSetting.Builder()
            .name("       -right-sleeve-always-ON")
            .description("Keep right sleeve always ON when not flickering.")
            .defaultValue(false)
            .visible(() -> !rightSleeveEnabled.get())
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<Boolean> leftPantsEnabled = sgParts.add(new BoolSetting.Builder()
            .name("left-pants")
            .description("Include left pants leg in flicker.")
            .defaultValue(true)
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<Boolean> keepLeftPantsAlwaysOn = sgParts.add(new BoolSetting.Builder()
            .name("       -left-pants-always-ON")
            .description("Keep left pants leg always ON when not flickering.")
            .defaultValue(false)
            .visible(() -> !leftPantsEnabled.get())
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<Boolean> rightPantsEnabled = sgParts.add(new BoolSetting.Builder()
            .name("right-pants")
            .description("Include right pants leg in flicker.")
            .defaultValue(true)
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<Boolean> keepRightPantsAlwaysOn = sgParts.add(new BoolSetting.Builder()
            .name("       -right-pants-always-ON")
            .description("Keep right pants leg always ON when not flickering.")
            .defaultValue(false)
            .visible(() -> !rightPantsEnabled.get())
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<Boolean> capeEnabled = sgParts.add(new BoolSetting.Builder()
            .name("cape")
            .description("Include cape in flicker.")
            .defaultValue(true)
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<Boolean> keepCapeAlwaysOn = sgParts.add(new BoolSetting.Builder()
            .name("       -cape-always-ON")
            .description("Keep cape always ON when not flickering.")
            .defaultValue(false)
            .visible(() -> !capeEnabled.get())
            .onChanged(v -> onPartConfigChanged())
            .build());

    private static final PlayerModelPart[] HORIZONTAL_PARTS = {
            PlayerModelPart.LEFT_SLEEVE,
            PlayerModelPart.LEFT_PANTS_LEG,
            PlayerModelPart.JACKET,
            PlayerModelPart.HAT,
            PlayerModelPart.CAPE,
            PlayerModelPart.RIGHT_PANTS_LEG,
            PlayerModelPart.RIGHT_SLEEVE
    };

    private static final PlayerModelPart[] VERTICAL_PARTS = {
            PlayerModelPart.HAT,
            PlayerModelPart.JACKET,
            PlayerModelPart.CAPE,
            PlayerModelPart.LEFT_SLEEVE,
            PlayerModelPart.RIGHT_SLEEVE,
            PlayerModelPart.LEFT_PANTS_LEG,
            PlayerModelPart.RIGHT_PANTS_LEG
    };

    private static final PlayerModelPart[] TYPHOON_PARTS = {
            PlayerModelPart.LEFT_SLEEVE,
            PlayerModelPart.HAT,
            PlayerModelPart.RIGHT_SLEEVE,
            PlayerModelPart.RIGHT_PANTS_LEG,
            PlayerModelPart.LEFT_PANTS_LEG,
            PlayerModelPart.JACKET,
            PlayerModelPart.CAPE
    };

    private static final PlayerModelPart[] HORIZONTAL_LEFT = { PlayerModelPart.LEFT_SLEEVE };
    private static final PlayerModelPart[] HORIZONTAL_RIGHT = { PlayerModelPart.RIGHT_SLEEVE };
    private static final PlayerModelPart[] HORIZONTAL_CENTER = {
            PlayerModelPart.LEFT_PANTS_LEG,
            PlayerModelPart.RIGHT_PANTS_LEG,
            PlayerModelPart.JACKET,
            PlayerModelPart.HAT,
            PlayerModelPart.CAPE
    };
    private static final PlayerModelPart[][] HORIZONTAL_GROUPS = {
            HORIZONTAL_LEFT,
            HORIZONTAL_CENTER,
            HORIZONTAL_RIGHT
    };

    private static final PlayerModelPart[] VERTICAL_TOP = { PlayerModelPart.HAT };
    private static final PlayerModelPart[] VERTICAL_BOTTOM = { PlayerModelPart.LEFT_PANTS_LEG,
            PlayerModelPart.RIGHT_PANTS_LEG };
    private static final PlayerModelPart[] VERTICAL_MIDDLE = {
            PlayerModelPart.JACKET,
            PlayerModelPart.LEFT_SLEEVE,
            PlayerModelPart.RIGHT_SLEEVE,
            PlayerModelPart.CAPE
    };
    private static final PlayerModelPart[][] VERTICAL_GROUPS = {
            VERTICAL_TOP,
            VERTICAL_MIDDLE,
            VERTICAL_BOTTOM
    };

    private long lastToggleTime = 0;
    private int lastIndex = 0;
    private boolean allPartsEnabled = false;

    public SkinFlicker() {
        super(Main.CATEGORY, "skin-flicker",
                "Toggle your skin layers for a very cool looking skin effect. Works on tab list. This feature was in paid clients only, so fck them. OPEN SOURCE FTW.");
    }

    @Override
    public void onActivate() {
        lastToggleTime = 0;
        lastIndex = 0;
        allPartsEnabled = false;
        if (mc.options == null)
            return;

        if (applyFixedPartStates() && mc.player != null && mc.player.connection != null) {
            sendClientSettingsPacket();
        }
    }

    @Override
    public void onDeactivate() {
        if (mc.player == null || mc.options == null)
            return;

        for (PlayerModelPart part : PlayerModelPart.values()) {
            if (isPartAvailable(part)) {
                mc.options.setModelPart(part, true);
            }
        }
        if (mc.player.connection != null) {
            sendClientSettingsPacket();
        }
    }

    private void resetFlickerState() {
        if (isActive() && mc.options != null) {
            List<PlayerModelPart> availableParts = getAvailableParts();
            for (PlayerModelPart part : availableParts) {
                mc.options.setModelPart(part, false);
            }
            applyFixedPartStates();
            lastIndex = 0;
            allPartsEnabled = false;
        }
    }

    private void onPartConfigChanged() {
        if (!isActive() || mc.options == null)
            return;

        if (applyFixedPartStates() && mc.player != null && mc.player.connection != null) {
            sendClientSettingsPacket();
        }
    }

    private boolean applyFixedPartStates() {
        boolean changed = false;
        for (PlayerModelPart part : PlayerModelPart.values()) {
            if (!isPartAvailable(part)) {
                boolean desiredState = shouldKeepPartOn(part);
                if (mc.options.isModelPartEnabled(part) != desiredState) {
                    mc.options.setModelPart(part, desiredState);
                    changed = true;
                }
            }
        }
        return changed;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.options == null)
            return;

        boolean fixedChanged = applyFixedPartStates();

        long currentTime = System.currentTimeMillis();
        int currentDelay = delay.get();

        if (randomizeDelay.get()) {
            int min = Math.min(minRandomDelay.get(), maxRandomDelay.get());
            int max = Math.max(minRandomDelay.get(), maxRandomDelay.get());
            currentDelay = min + (int) (Math.random() * (max - min + 1));
        }

        boolean flickered = false;
        if (currentTime - lastToggleTime >= currentDelay) {
            lastToggleTime = currentTime;
            List<PlayerModelPart> availableParts = getAvailableParts();

            if (!availableParts.isEmpty()) {
                flickered = true;
                switch (mode.get()) {
                    case ALL_SIMULTANEOUSLY -> toggleAllSkinParts(availableParts);
                    case RANDOM -> toggleRandomParts(availableParts);
                    case VERTICAL -> {
                        boolean forward = verticalDirection.get() == VerticalDirection.TOP_TO_BOTTOM;
                        if (partsMode.get() == PartsMode.MULTIPLE_PARTS) {
                            toggleNextSequentialGroup(VERTICAL_GROUPS, forward);
                        } else {
                            toggleNextSequentialPart(VERTICAL_PARTS, forward);
                        }
                    }
                    case HORIZONTAL -> {
                        boolean forward = horizontalDirection.get() == HorizontalDirection.LEFT_TO_RIGHT;
                        if (partsMode.get() == PartsMode.MULTIPLE_PARTS) {
                            toggleNextSequentialGroup(HORIZONTAL_GROUPS, forward);
                        } else {
                            toggleNextSequentialPart(HORIZONTAL_PARTS, forward);
                        }
                    }
                    case TYPHOON -> {
                        boolean forward = typhoonDirection.get() == TyphoonDirection.CLOCKWISE;
                        toggleNextSequentialPart(TYPHOON_PARTS, forward);
                    }
                }
            }
        }

        if ((fixedChanged || flickered) && mc.player.connection != null) {
            sendClientSettingsPacket();
        }
    }

    private void toggleRandomParts(List<PlayerModelPart> availableParts) {
        if (partsMode.get() == PartsMode.MULTIPLE_PARTS) {
            int partsToToggle = 1 + (int) (Math.random() * availableParts.size());
            Collections.shuffle(availableParts);
            for (int i = 0; i < Math.min(partsToToggle, availableParts.size()); i++) {
                togglePart(availableParts.get(i));
            }
        } else {
            PlayerModelPart part = availableParts.get((int) (Math.random() * availableParts.size()));
            togglePart(part);
        }
    }

    private void toggleNextSequentialPart(PlayerModelPart[] parts, boolean forward) {
        int len = parts.length;
        if (lastIndex >= len)
            lastIndex = 0;

        for (int attempt = 0; attempt < len; attempt++) {
            int index = forward ? lastIndex : (len - 1 - lastIndex);
            lastIndex = (lastIndex + 1) % len;

            PlayerModelPart part = parts[index];
            if (isPartAvailable(part)) {
                togglePart(part);
                return;
            }
        }
    }

    private void toggleNextSequentialGroup(PlayerModelPart[][] groups, boolean forward) {
        int maxSteps = groups.length;
        if (lastIndex >= maxSteps)
            lastIndex = 0;

        for (int attempt = 0; attempt < maxSteps; attempt++) {
            int step = forward ? lastIndex : (maxSteps - 1 - lastIndex);
            lastIndex = (lastIndex + 1) % maxSteps;

            boolean toggledAny = false;
            for (PlayerModelPart part : groups[step]) {
                if (isPartAvailable(part)) {
                    togglePart(part);
                    toggledAny = true;
                }
            }
            if (toggledAny) {
                return;
            }
        }
    }

    private void togglePart(PlayerModelPart part) {
        boolean isEnabled = mc.options.isModelPartEnabled(part);
        mc.options.setModelPart(part, !isEnabled);
    }

    private void toggleAllSkinParts(List<PlayerModelPart> availableParts) {
        allPartsEnabled = !allPartsEnabled;
        for (PlayerModelPart part : availableParts) {
            mc.options.setModelPart(part, allPartsEnabled);
        }
    }

    private List<PlayerModelPart> getAvailableParts() {
        List<PlayerModelPart> available = new ArrayList<>();

        if (hatEnabled.get())
            available.add(PlayerModelPart.HAT);
        if (jacketEnabled.get())
            available.add(PlayerModelPart.JACKET);
        if (leftSleeveEnabled.get())
            available.add(PlayerModelPart.LEFT_SLEEVE);
        if (rightSleeveEnabled.get())
            available.add(PlayerModelPart.RIGHT_SLEEVE);
        if (leftPantsEnabled.get())
            available.add(PlayerModelPart.LEFT_PANTS_LEG);
        if (rightPantsEnabled.get())
            available.add(PlayerModelPart.RIGHT_PANTS_LEG);
        if (capeEnabled.get())
            available.add(PlayerModelPart.CAPE);

        return available;
    }

    private boolean isPartAvailable(PlayerModelPart part) {
        return switch (part) {
            case HAT -> hatEnabled.get();
            case JACKET -> jacketEnabled.get();
            case LEFT_SLEEVE -> leftSleeveEnabled.get();
            case RIGHT_SLEEVE -> rightSleeveEnabled.get();
            case LEFT_PANTS_LEG -> leftPantsEnabled.get();
            case RIGHT_PANTS_LEG -> rightPantsEnabled.get();
            case CAPE -> capeEnabled.get();
        };
    }

    private boolean shouldKeepPartOn(PlayerModelPart part) {
        return switch (part) {
            case HAT -> keepHatAlwaysOn.get();
            case JACKET -> keepJacketAlwaysOn.get();
            case LEFT_SLEEVE -> keepLeftSleeveAlwaysOn.get();
            case RIGHT_SLEEVE -> keepRightSleeveAlwaysOn.get();
            case LEFT_PANTS_LEG -> keepLeftPantsAlwaysOn.get();
            case RIGHT_PANTS_LEG -> keepRightPantsAlwaysOn.get();
            case CAPE -> keepCapeAlwaysOn.get();
        };
    }

    private void sendClientSettingsPacket() {
        if (mc.player == null || mc.player.connection == null || mc.options == null)
            return;

        try {

            ClientInformation syncedClientOptions = mc.options.buildPlayerInformation();
            ServerboundClientInformationPacket packet = new ServerboundClientInformationPacket(syncedClientOptions);
            mc.player.connection.send(packet);
        } catch (Exception e) {

        }
    }

}
