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

    enum PartMode {
        FLICKER("Flicker"),
        ALWAYS_ON("Always ON"),
        ALWAYS_OFF("Always OFF");

        private final String title;

        PartMode(String title) {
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

    private final Setting<PartMode> hat = sgParts.add(new EnumSetting.Builder<PartMode>()
            .name("hat")
            .description("Behavior for hat layer.")
            .defaultValue(PartMode.FLICKER)
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<PartMode> jacket = sgParts.add(new EnumSetting.Builder<PartMode>()
            .name("jacket")
            .description("Behavior for jacket layer.")
            .defaultValue(PartMode.FLICKER)
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<PartMode> leftSleeve = sgParts.add(new EnumSetting.Builder<PartMode>()
            .name("left-sleeve")
            .description("Behavior for left sleeve layer.")
            .defaultValue(PartMode.FLICKER)
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<PartMode> rightSleeve = sgParts.add(new EnumSetting.Builder<PartMode>()
            .name("right-sleeve")
            .description("Behavior for right sleeve layer.")
            .defaultValue(PartMode.FLICKER)
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<PartMode> leftPants = sgParts.add(new EnumSetting.Builder<PartMode>()
            .name("left-pants")
            .description("Behavior for left pants leg layer.")
            .defaultValue(PartMode.FLICKER)
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<PartMode> rightPants = sgParts.add(new EnumSetting.Builder<PartMode>()
            .name("right-pants")
            .description("Behavior for right pants leg layer.")
            .defaultValue(PartMode.FLICKER)
            .onChanged(v -> onPartConfigChanged())
            .build());

    private final Setting<PartMode> cape = sgParts.add(new EnumSetting.Builder<PartMode>()
            .name("cape")
            .description("Behavior for cape layer.")
            .defaultValue(PartMode.FLICKER)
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
            PartMode partMode = getPartMode(part);
            if (partMode != PartMode.FLICKER) {
                boolean desiredState = partMode == PartMode.ALWAYS_ON;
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

        for (PlayerModelPart part : PlayerModelPart.values()) {
            if (isPartAvailable(part)) {
                available.add(part);
            }
        }

        return available;
    }

    private boolean isPartAvailable(PlayerModelPart part) {
        return getPartMode(part) == PartMode.FLICKER;
    }

    private PartMode getPartMode(PlayerModelPart part) {
        return switch (part) {
            case HAT -> hat.get();
            case JACKET -> jacket.get();
            case LEFT_SLEEVE -> leftSleeve.get();
            case RIGHT_SLEEVE -> rightSleeve.get();
            case LEFT_PANTS_LEG -> leftPants.get();
            case RIGHT_PANTS_LEG -> rightPants.get();
            case CAPE -> cape.get();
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
