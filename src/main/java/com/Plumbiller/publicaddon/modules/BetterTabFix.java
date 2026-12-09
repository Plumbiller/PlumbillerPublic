package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.util.MultiVersionCompat;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.core.systems.Modules;

import com.Plumbiller.publicaddon.core.event.MouseScrollEvent;
import com.Plumbiller.publicaddon.core.event.TickEvent;
import com.Plumbiller.publicaddon.core.settings.*;


import com.Plumbiller.publicaddon.core.util.Friends;
import com.Plumbiller.publicaddon.core.systems.Module;
import com.Plumbiller.publicaddon.core.util.Color;
import com.Plumbiller.publicaddon.core.util.SettingColor;
import com.Plumbiller.publicaddon.core.event.EventHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.ObjectContents;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class BetterTabFix extends Module {

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private int lastValidTabHeight = 20;

    public final Setting<Integer> tabSize = sgGeneral.add(new IntSetting.Builder()
            .name("tablist-size")
            .description("How many players in total to display in the tablist.")
            .defaultValue(100)
            .min(1)
            .sliderRange(1, 1000)
            .onChanged(this::onTabSizeChanged)
            .build());

    public final Setting<Integer> tabHeight = sgGeneral.add(new IntSetting.Builder()
            .name("column-height")
            .description("How many players to display in each column.")
            .defaultValue(20)
            .min(1)
            .sliderRange(1, 1000)
            .onChanged(this::onTabHeightChanged)
            .build());

    private void onTabSizeChanged(Integer newSize) {
        if (newSize % tabHeight.get() != 0) {
            int currentHeight = tabHeight.get();
            int newHeight = findNearestDivisor(newSize, currentHeight);

            if (newHeight != currentHeight) {
                warning("Column height adjusted to %d to match new tab size.", newHeight);
                tabHeight.set(newHeight);
            }
        }

    }

    private void onTabHeightChanged(Integer newHeight) {
        if (tabSize.get() % newHeight != 0) {
            error("Tab size must be divisible by column height! Reverting to %d.", lastValidTabHeight);
            if (tabHeight.get() != lastValidTabHeight) {
                tabHeight.set(lastValidTabHeight);
            }
        } else {
            lastValidTabHeight = newHeight;
        }
    }

    private int findNearestDivisor(int n, int target) {
        int best = 1;
        int minDiff = Integer.MAX_VALUE;
        for (int i = 1; i <= n; i++) {
            if (n % i == 0) {
                int diff = Math.abs(i - target);
                if (diff < minDiff) {
                    minDiff = diff;
                    best = i;
                }
            }
        }
        return best;
    }

    private final Setting<Boolean> self = sgGeneral.add(new BoolSetting.Builder()
            .name("highlight-self")
            .description("Highlights yourself in the tablist.")
            .defaultValue(true)
            .build());

    private final Setting<SettingColor> selfColor = sgGeneral.add(new ColorSetting.Builder()
            .name("self-color")
            .description("The color to highlight your name with.")
            .defaultValue(new SettingColor(250, 130, 30))
            .visible(self::get)
            .build());

    private final Setting<Boolean> friends = sgGeneral.add(new BoolSetting.Builder()
            .name("highlight-friends")
            .description("Highlights friends in the tablist.")
            .defaultValue(true)
            .build());

    public final Setting<Boolean> scrollableTab = sgGeneral.add(new BoolSetting.Builder()
            .name("scrollable-tab")
            .description("Allows scrolling through the tab list.")
            .defaultValue(true)
            .build());

    public final Setting<ScrollMode> scrollMode = sgGeneral.add(new EnumSetting.Builder<ScrollMode>()
            .name("scroll-mode")
            .description("How the scrolling should function.")
            .defaultValue(ScrollMode.OneByOne)
            .visible(scrollableTab::get)
            .build());

    private final Setting<Boolean> gamemode = sgGeneral.add(new BoolSetting.Builder()
            .name("gamemode")
            .description("Display gamemode next to the nick.")
            .defaultValue(false)
            .build());

    public final Setting<SortMode> sortMode = sgGeneral.add(new EnumSetting.Builder<SortMode>()
            .name("sort")
            .description("How to sort the tablist.")
            .defaultValue(SortMode.ByRank)
            .build());

    private final Setting<List<String>> rankHierarchy = sgGeneral.add(new StringListSetting.Builder()
            .name("rank-hierarchy")
            .description(
                    "Order of ranks from highest to lowest. Use # for custom icons  and prefixes liek for Legend Ultra ranks.")
            .defaultValue(new ArrayList<>(Arrays.asList(
                    "Friends", "#", "LEGEND", "LGND", "LEG", "APX", "APEX", "APE",
                    "Elite Ultra", "Elite", "Prime Ultra", "Prime", "YouTuber", "TikTok", "Bot")))
            .visible(() -> sortMode.get() == SortMode.ByRank)
            .onChanged(this::updatePriorities)
            .build());

    private final Setting<Boolean> displayBotRole = sgGeneral.add(new BoolSetting.Builder()
            .name("custom-bot-rank")
            .description("Whether to assign a specific rank to defined bots.")
            .defaultValue(true)
            .build());

    private final Setting<List<String>> botUsernames = sgGeneral.add(new StringListSetting.Builder()
            .name("bot-usernames")
            .description("List of usernames to be treated as Bots. Use # for single digit, * for any characters.")
            .defaultValue(
                    new ArrayList<>(Arrays.asList("NotSus####", "Saturn*", "kazwqi", "moooomoooo", "*Bot*", "*bot*")))
            .visible(displayBotRole::get)
            .onChanged(this::updateBotPatterns)
            .build());

    private final Map<String, Integer> rankPriority = new HashMap<>();
    private final Map<UUID, Component> originalDisplayNames = new HashMap<>();
    private List<Pattern> botPatterns = new ArrayList<>();
    private final Pattern rankPattern = Pattern.compile("\\[(.*?)\\]");
    private static final String TEAM_PREFIX = "TF_";

    public int scrollOffset = 0;
    public int totalPlayerCount = 0;

    public BetterTabFix() {
        super(Main.CATEGORY, "better-tab-fix", "Fixes tab list sorting and adds various improvements.");
    }

    @Override
    public void onActivate() {
        originalDisplayNames.clear();
        updatePriorities(rankHierarchy.get());
        updateBotPatterns(botUsernames.get());
    }

    @Override
    public void onDeactivate() {
        scrollOffset = 0;
        totalPlayerCount = 0;

        if (mc.level == null)
            return;
        Scoreboard scoreboard = mc.level.getScoreboard();

        List<PlayerTeam> teamsToRemove = new ArrayList<>();
        for (PlayerTeam team : scoreboard.getPlayerTeams()) {
            if (team.getName().startsWith(TEAM_PREFIX)) {
                teamsToRemove.add(team);
            }
        }

        for (PlayerTeam team : teamsToRemove) {
            scoreboard.removePlayerTeam(team);
        }

        if (mc.player != null && mc.player.connection != null) {
            for (PlayerInfo entry : mc.player.connection.getOnlinePlayers()) {
                if (originalDisplayNames.containsKey(MultiVersionCompat.getProfileId(entry.getProfile()))) {
                    entry.setTabListDisplayName(
                            originalDisplayNames.get(MultiVersionCompat.getProfileId(entry.getProfile())));
                }
            }
        }
        originalDisplayNames.clear();
    }

    @EventHandler
    private void onMouseScroll(MouseScrollEvent event) {
        if (!scrollableTab.get())
            return;

        if (mc.options.keyPlayerList.isDown()) {
            int step = 1;
            switch (scrollMode.get()) {
                case ByColumns -> step = tabHeight.get();
                case FullTab -> step = tabSize.get();
                default -> step = 1;
            }

            if (event.value > 0) {
                if (scrollOffset > 0) {
                    scrollOffset -= step;
                    if (scrollOffset < 0)
                        scrollOffset = 0;
                }
            } else if (event.value < 0) {
                int maxOffset = Math.max(0, totalPlayerCount - tabSize.get());
                if (scrollOffset < maxOffset) {
                    scrollOffset += step;
                    if (scrollOffset > maxOffset)
                        scrollOffset = maxOffset;
                }
            }
            event.cancel();
        }
    }

    private void updatePriorities(List<String> ranks) {
        rankPriority.clear();
        for (int i = 0; i < ranks.size(); i++) {
            rankPriority.put(ranks.get(i), i + 1);
        }
    }

    private boolean containsNonAscii(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) > 127) {
                return true;
            }
        }
        return false;
    }

    private void updateBotPatterns(List<String> patterns) {
        List<Pattern> newPatterns = new ArrayList<>();
        for (String p : patterns) {
            StringBuilder sb = new StringBuilder("^");
            for (char c : p.toCharArray()) {
                if (c == '*') {
                    sb.append(".*");
                } else if (c == '#') {
                    sb.append("\\d");
                } else {
                    if (Character.isLetterOrDigit(c)) {
                        sb.append(c);
                    } else {
                        sb.append(Pattern.quote(String.valueOf(c)));
                    }
                }
            }
            sb.append("$");
            try {
                newPatterns.add(Pattern.compile(sb.toString()));
            } catch (Exception e) {
            }
        }
        this.botPatterns = newPatterns;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.level == null || mc.player == null || mc.player.connection == null)
            return;

        Scoreboard scoreboard = mc.level.getScoreboard();
        Collection<PlayerInfo> entries = mc.player.connection.getOnlinePlayers();

        for (PlayerInfo entry : entries) {
            String name = MultiVersionCompat.getProfileName(entry.getProfile());

            if (originalDisplayNames.containsKey(MultiVersionCompat.getProfileId(entry.getProfile()))) {
                boolean matchesBot = false;
                List<Pattern> currentPatterns = this.botPatterns;
                if (displayBotRole.get()) {
                    for (Pattern pattern : currentPatterns) {
                        if (pattern.matcher(name).matches()) {
                            matchesBot = true;
                            break;
                        }
                    }
                }

                if (!matchesBot) {
                    entry.setTabListDisplayName(
                            originalDisplayNames.remove(MultiVersionCompat.getProfileId(entry.getProfile())));
                }
            }

            String displayName = entry.getTabListDisplayName() != null ? entry.getTabListDisplayName().getString()
                    : null;

            if (displayName == null) {
                displayName = name;
            }

            int priority = 999;

            if (displayName != null && sortMode.get() == SortMode.ByRank) {
                String stripped = ChatFormatting.stripFormatting(displayName);
                String cleanName = (stripped != null ? stripped : displayName).replaceAll("§.", "").trim();
                int nameIdx = cleanName.lastIndexOf(name);
                if (nameIdx > 0) {
                    String prefixPart = cleanName.substring(0, nameIdx).trim();
                    Matcher matcher = rankPattern.matcher(prefixPart);

                    boolean matchedNamedRank = false;
                    boolean hasBracket = false;
                    boolean hasIcon = !matcher.replaceAll("").trim().isEmpty();

                    matcher.reset();
                    while (matcher.find()) {
                        hasBracket = true;
                        String capturedRank = matcher.group(1).trim();
                        if (capturedRank.contains("@") || containsNonAscii(capturedRank)) {
                            hasIcon = true;
                        }
                        for (Map.Entry<String, Integer> rankEntry : rankPriority.entrySet()) {
                            String key = rankEntry.getKey();
                            if (!"#".equals(key) && capturedRank.startsWith(key)) {
                                priority = Math.min(priority, rankEntry.getValue());
                                matchedNamedRank = true;
                            }
                        }
                    }

                    if (!matchedNamedRank && hasBracket && hasIcon && rankPriority.containsKey("#")) {
                        priority = Math.min(priority, rankPriority.get("#"));
                    }
                }
            }

            boolean isBot = false;
            List<Pattern> currentPatterns = this.botPatterns;
            if (displayBotRole.get()) {
                for (Pattern pattern : currentPatterns) {
                    if (pattern.matcher(name).matches()) {
                        isBot = true;
                        break;
                    }
                }
            }

            if (isBot) {
                if (rankPriority.containsKey("Bot") && sortMode.get() == SortMode.ByRank) {
                    priority = Math.min(priority, rankPriority.get("Bot"));
                }

                if (!originalDisplayNames.containsKey(MultiVersionCompat.getProfileId(entry.getProfile()))) {
                    originalDisplayNames.put(MultiVersionCompat.getProfileId(entry.getProfile()),
                            entry.getTabListDisplayName());
                }

                Component currentDisplay = entry.getTabListDisplayName();
                if (currentDisplay == null || !currentDisplay.getString().startsWith("[Bot]")) {
                    Component newDisplayName = Component.literal("[Bot] ").withStyle(ChatFormatting.DARK_GREEN)
                            .append(Component.literal(name).withStyle(ChatFormatting.GREEN));
                    entry.setTabListDisplayName(newDisplayName);
                }
            }

            if (Friends.get().isFriend(name)) {
                if (rankPriority.containsKey("Friends") && sortMode.get() == SortMode.ByRank) {
                    priority = Math.min(priority, rankPriority.get("Friends"));
                }
            }

            String teamName = String.format("%s%03d", TEAM_PREFIX, priority);

            PlayerTeam team = scoreboard.getPlayerTeam(teamName);
            if (team == null) {
                team = scoreboard.addPlayerTeam(teamName);
            }

            if (!team.getPlayers().contains(name)) {
                scoreboard.addPlayerToTeam(name, team);
            }
        }
    }

    public Component getPlayerName(PlayerInfo playerListEntry) {
        Component name;
        Color color = null;

        name = playerListEntry.getTabListDisplayName();
        if (name == null)
            name = Component.literal(MultiVersionCompat.getProfileName(playerListEntry.getProfile()));

        if (MultiVersionCompat.getProfileId(playerListEntry.getProfile()).toString()
                .equals(MultiVersionCompat.getProfileId(mc.player.getGameProfile()).toString())
                && self.get()) {
            color = selfColor.get();
        } else if (friends.get() && Friends.get().isFriend(playerListEntry)) {
            color = com.Plumbiller.publicaddon.core.util.MeteorPresence.getFriendColor();
        }

        if (color != null) {
            name = recolorComponent(name, TextColor.fromRgb(color.getPacked()), null);
        }

        if (gamemode.get()) {
            GameType gm = playerListEntry.getGameMode();
            String gmText = "?";
            if (gm != null) {
                gmText = switch (gm) {
                    case SPECTATOR -> "Sp";
                    case SURVIVAL -> "S";
                    case CREATIVE -> "C";
                    case ADVENTURE -> "A";
                };
            }
            MutableComponent text = Component.literal("");
            text.append(name);
            text.append(" [" + gmText + "]");
            name = text;
        }

        return name;
    }

    private MutableComponent recolorComponent(Component component, TextColor targetColor, TextColor inheritedOriginalColor) {
        ComponentContents contents = component.getContents();
        Style originalStyle = component.getStyle();
        TextColor effectiveOriginalColor = originalStyle.getColor() != null
                ? originalStyle.getColor()
                : inheritedOriginalColor;

        MutableComponent copy;
        if (contents instanceof ObjectContents) {
            copy = component.plainCopy();
            TextColor objectColor = effectiveOriginalColor != null
                    ? effectiveOriginalColor
                    : TextColor.fromLegacyFormat(ChatFormatting.WHITE);
            copy.setStyle(originalStyle.withColor(objectColor));
        } else if (contents instanceof PlainTextContents plain) {
            copy = Component.literal(stripColorCodes(plain.text()));
            copy.setStyle(originalStyle.withColor(targetColor));
        } else {
            copy = component.plainCopy();
            copy.setStyle(originalStyle.withColor(targetColor));
        }

        for (Component sibling : component.getSiblings()) {
            copy.append(recolorComponent(sibling, targetColor, effectiveOriginalColor));
        }

        return copy;
    }

    private String stripColorCodes(String text) {
        if (text.isEmpty() || text.indexOf('§') == -1) {
            return text;
        }
        String result = text;
        for (ChatFormatting format : ChatFormatting.values()) {
            if (MultiVersionCompat.isColorFormatting(format)) {
                result = result.replace(format.toString(), "");
            }
        }
        return result;
    }

    public enum SortMode {
        ByRank("By rank"),
        Alphabetically("Alphabetically");

        private final String title;

        SortMode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public enum ScrollMode {
        OneByOne("One by one"),
        ByColumns("By columns"),
        FullTab("Full tab");

        private final String title;

        ScrollMode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }
}
