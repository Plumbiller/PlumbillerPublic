package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.core.settings.EnumSetting;
import com.Plumbiller.publicaddon.core.settings.BoolSetting;
import com.Plumbiller.publicaddon.core.settings.IntSetting;
import com.Plumbiller.publicaddon.core.settings.StringSetting;
import java.util.LinkedHashMap;
import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.HashMap;
import java.util.UUID;
import com.Plumbiller.publicaddon.core.settings.Setting;
import com.Plumbiller.publicaddon.core.settings.SettingGroup;
import com.Plumbiller.publicaddon.core.systems.Module;
import net.minecraft.world.entity.player.PlayerModelPart;

public final class AntiSkinFlicker extends Module {
    public enum Mode {
        ON, OFF, DEFAULT;

        @Override
        public String toString() {
            return switch (this) {
                case ON -> "On";
                case OFF -> "Off";
                case DEFAULT -> "Default";
            };
        }
    }

    public enum ListMode { WHITELIST, BLACKLIST }

    private final SettingGroup general = settings.getDefaultGroup();
    private final SettingGroup parts = settings.createGroup("Manual");
    private final SettingGroup automatic = settings.createGroup("Auto");
    private final Setting<Boolean> manual = parts.add(new BoolSetting.Builder()
            .name("manual").description("Override non-flickering players.").defaultValue(true).build());
    private final Setting<Boolean> auto = automatic.add(new BoolSetting.Builder()
            .name("auto").description("Override detected flickering players.").defaultValue(true).build());
    private final Setting<Boolean> tab = settings.getDefaultGroup().add(new BoolSetting.Builder()
            .name("tablist").description("Apply overrides to tablist hats too.").defaultValue(true).build());
    private final Setting<Boolean> autoSelf = automatic.add(new BoolSetting.Builder()
            .name("auto-self").description("Apply auto overrides to yourself too.").defaultValue(false).visible(auto::get).build());
    private final Setting<Integer> threshold = automatic.add(new IntSetting.Builder()
            .name("flicker-window").description("Maximum milliseconds between changes to count as flickering.")
            .defaultValue(1500).range(100, 3000).sliderRange(100, 3000).visible(auto::get).build());
    private boolean editingNames;
    private boolean finishRequested;
    private final Setting<ListMode> listMode = settings.getDefaultGroup().add(new EnumSetting.Builder<ListMode>()
            .name("list-mode").description("Whitelist only listed players, or blacklist them.").defaultValue(ListMode.BLACKLIST)
            .onChanged(value -> markEditing()).build());
    private final Setting<String> names = settings.getDefaultGroup().add(new StringSetting.Builder()
            .name("players").description("Comma-separated player names.")
            .onChanged(value -> markEditing())
            .placeholder("Enter IGNs separated by commas; use .asf to add or remove IGNs").build());
    private final HashMap<UUID, Sample> samples = new HashMap<>();

    private static final class Sample {
        int bits, known;
        final int[] changes = new int[PlayerModelPart.values().length];
        final long[] lastChange = new long[PlayerModelPart.values().length];
        long detected;
        Sample(int bits) { this.bits = bits; }
    }

    @SuppressWarnings("unchecked")
    private Setting<Mode>[] autoParts() {
        Setting<Mode>[] result = new Setting[PlayerModelPart.values().length];
        for (PlayerModelPart part : new PlayerModelPart[] {
                PlayerModelPart.HAT, PlayerModelPart.JACKET,
                PlayerModelPart.LEFT_SLEEVE, PlayerModelPart.RIGHT_SLEEVE,
                PlayerModelPart.LEFT_PANTS_LEG, PlayerModelPart.RIGHT_PANTS_LEG, PlayerModelPart.CAPE }) {
            String description = switch (part) {
                case HAT -> hat.description;
                case JACKET -> jacket.description;
                case LEFT_SLEEVE -> leftSleeve.description;
                case RIGHT_SLEEVE -> rightSleeve.description;
                case LEFT_PANTS_LEG -> leftPants.description;
                case RIGHT_PANTS_LEG -> rightPants.description;
                case CAPE -> cape.description;
            };
            result[part.ordinal()] = automatic.add(new EnumSetting.Builder<Mode>()
                    .name("auto-" + part.getId()).description(description)
                    .defaultValue(Mode.DEFAULT).visible(auto::get).build());
            result[part.ordinal()].title = switch (part) {
                case LEFT_PANTS_LEG -> "Left Pants";
                case RIGHT_PANTS_LEG -> "Right Pants";
                default -> com.Plumbiller.publicaddon.core.util.CoreUtils.nameToTitle(part.getId());
            };
        }
        return result;
    }

    @Override
    public void onDeactivate() { samples.clear(); }

    public boolean tabEnabled() { return tab.get(); }

    public void observe(UUID id, PlayerModelPart part, boolean original) {
        if (!auto.get()) return;
        int mask = 1 << part.ordinal();
        Sample sample = samples.computeIfAbsent(id, key -> new Sample(0));
        if ((sample.known & mask) == 0) {
            sample.known |= mask;
            if (original) sample.bits |= mask;
            return;
        }
        if (((sample.bits & mask) != 0) == original) return;
        sample.bits ^= mask;
        long now = System.currentTimeMillis();
        int index = part.ordinal();
        sample.changes[index] = now - sample.lastChange[index] <= threshold.get() ? sample.changes[index] + 1 : 1;
        sample.lastChange[index] = now;
        if (sample.changes[index] >= 3) sample.detected = now;
    }
    private final Setting<Boolean> self = parts.add(new BoolSetting.Builder()
            .name("self").description("Apply the overrides to your skin too.").defaultValue(false).visible(manual::get).build());
    private final Setting<Mode> hat = add("hat", "Hat layer", Mode.DEFAULT);
    private final Setting<Mode> jacket = add("jacket", "Body layer", Mode.DEFAULT);
    private final Setting<Mode> leftSleeve = add("left-sleeve", "Left arm layer", Mode.DEFAULT);
    private final Setting<Mode> rightSleeve = add("right-sleeve", "Right arm layer", Mode.DEFAULT);
    private final Setting<Mode> leftPants = add("left-pants", "Left leg layer", Mode.DEFAULT);
    private final Setting<Mode> rightPants = add("right-pants", "Right leg layer", Mode.DEFAULT);
    private final Setting<Mode> cape = add("cape", "Cape layer", Mode.DEFAULT);
    private final Setting<Mode>[] autoParts = autoParts();

    public AntiSkinFlicker() {
        super(Main.CATEGORY, "anti-skin-flicker",
                "Override the other player's selected 3d skin layers to prevent flickering. Made by _SYSTUMMM");
        autoSelf.title = "Self";
    }

    private Setting<Mode> add(String name, String description, Mode defaultValue) {
        return parts.add(new EnumSetting.Builder<Mode>()
                .name(name).description(description).defaultValue(defaultValue).visible(manual::get).build());
    }

    public void finishEditing() {
        if (!editingNames) return;
        editingNames = false;
        finishRequested = false;
        String value = names.get();
        String compact = value.replaceAll("\\s+", "");
        var entries = Arrays.stream(compact.split(",", -1)).toList();
        boolean protectedName = entries.stream().anyMatch(com.Plumbiller.publicaddon.commands.IgnoreCommand::isProtected);
        boolean whitelist = isWhitelist();
        String clean = entries.stream().filter(n -> !whitelist || !com.Plumbiller.publicaddon.commands.IgnoreCommand.isProtected(n))
                .collect(Collectors.joining(","));
        if (!clean.equals(value)) names.set(clean);
        if (protectedName) {
            String removed = entries.stream().filter(com.Plumbiller.publicaddon.commands.IgnoreCommand::isProtected)
                    .collect(Collectors.joining(", "));
            com.Plumbiller.publicaddon.core.util.ChatUtils.warning("Anti Skin Flicker",
                    whitelist ? "Removed IGNs: %s. %s" : "Kept blacklisted IGNs: %s. %s", removed, randomSentence(!whitelist));
        }
        editingNames = false;
    }

    private void markEditing() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (MultiVersionCompat.getScreen(mc) != null) editingNames = true;
    }

    public boolean isWhitelist() {
        return listMode.get() == ListMode.WHITELIST;
    }

    public void requestFinishEditing() {
        if (editingNames) finishRequested = true;
    }

    public void finishRequestedEditing() {
        if (finishRequested) finishEditing();
    }

    public static boolean validName(String name) {
        return name != null && name.matches("\\.?[A-Za-z0-9_]{1,16}");
    }

    public static String randomSentence() {
        return randomSentence(false);
    }

    public static String randomSentence(boolean blacklist) {
        try (var stream = AntiSkinFlicker.class.getResourceAsStream(
                blacklist ? "/asf_blacklist_sentences.txt" : "/asf_funny_sentences.txt")) {
            if (stream == null) return "Nice try, skin gremlin.";
            var lines = new java.io.BufferedReader(new java.io.InputStreamReader(stream, java.nio.charset.StandardCharsets.UTF_8))
                    .lines().filter(s -> !s.isBlank()).toList();
            return lines.isEmpty() ? "Nice try, skin gremlin." : lines.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(lines.size()));
        } catch (java.io.IOException e) {
            return "Nice try, skin gremlin.";
        }
    }

    public boolean addPlayer(String name) {
        if (!validName(name)) return false;
        var players = Arrays.stream(names.get().split(",")).filter(s -> !s.isBlank())
                .collect(Collectors.toMap(s -> s.toLowerCase(java.util.Locale.ROOT), s -> s,
                        (a, b) -> a, LinkedHashMap::new));
        if (players.putIfAbsent(name.toLowerCase(java.util.Locale.ROOT), name) != null) return false;
        names.set(String.join(",", players.values()));
        return true;
    }

    public boolean removePlayer(String name) {
        var players = Arrays.stream(names.get().split(",")).filter(s -> !s.isBlank())
                .filter(s -> !s.equalsIgnoreCase(name)).toList();
        if (players.size() == Arrays.stream(names.get().split(",")).filter(s -> !s.isBlank()).count()) return false;
        names.set(String.join(",", players));
        return true;
    }

    public boolean override(PlayerModelPart part, boolean original, UUID id, String name, boolean selfPlayer) {
        if (!isActive() || com.Plumbiller.publicaddon.commands.IgnoreCommand.isProtected(name))
            return original;
        boolean listed = Arrays.stream(names.get().split(",")).anyMatch(n -> n.equalsIgnoreCase(name));
        if (listed != (listMode.get() == ListMode.WHITELIST)) return original;
        Sample sample = samples.get(id);
        boolean flickering = auto.get() && sample != null && sample.detected != 0
                && System.currentTimeMillis() - sample.detected <= threshold.get();
        if (flickering ? selfPlayer && !autoSelf.get() : selfPlayer && !self.get()) return original;
        if (!flickering && !manual.get()) return original;
        Mode mode = flickering ? autoParts[part.ordinal()].get() : switch (part) {
            case HAT -> hat.get();
            case JACKET -> jacket.get();
            case LEFT_SLEEVE -> leftSleeve.get();
            case RIGHT_SLEEVE -> rightSleeve.get();
            case LEFT_PANTS_LEG -> leftPants.get();
            case RIGHT_PANTS_LEG -> rightPants.get();
            case CAPE -> cape.get();
        };
        return switch (mode) {
            case ON -> true;
            case OFF -> false;
            case DEFAULT -> original;
        };
    }

    public boolean affectsSelf() {
        return self.get();
    }
}
