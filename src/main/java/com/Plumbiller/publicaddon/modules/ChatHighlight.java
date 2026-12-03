package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.util.ChatMessageUtil;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import meteordevelopment.meteorclient.events.game.ReceiveMessageEvent;
import meteordevelopment.meteorclient.events.game.SendMessageEvent;
import meteordevelopment.meteorclient.gui.utils.StarscriptTextBoxRenderer;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringListSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.MeteorStarscript;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.ChatFormatting;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.sounds.SoundEvents;
import org.meteordev.starscript.Script;
import org.meteordev.starscript.Section;
import org.meteordev.starscript.compiler.Compiler;
import org.meteordev.starscript.compiler.Parser;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ChatHighlight extends Module {
    private static final char SECTION_SIGN = '\u00A7';
    private static final int MAX_SCRIPT_CACHE_SIZE = 128;
    private static final long SENT_MESSAGE_TTL_MS = 5000L;
    private static final int MAX_RECENT_SENT_MESSAGES = 20;

    private static final Pattern ANGLE_SENDER_PATTERN = Pattern.compile(
            "^(?:(?:\\[[^\\]]*\\]|\\([^)]*\\)|[^A-Za-z0-9_\\[\\]()<>:\\s]+)\\s*)*<(?<sender>[^<>\\s]+)>\\s");
    private static final Pattern DELIMITED_SENDER_PATTERN = Pattern.compile(
            "^(?:(?:\\[[^\\]]*\\]|\\([^)]*\\)|[^A-Za-z0-9_\\[\\]()<>:\\s]+)\\s*)*(?<sender>[A-Za-z0-9_.]{1,32})\\s*(?:»|:|>|->|\\|)\\s");
    private static final Pattern OUTGOING_WHISPER_PATTERN = Pattern.compile(
            "^(?:(?:you whisper to|you\\s*->|to)\\s+[A-Za-z0-9_.]+\\s*(?::|»|->)|\\[(?:you|me)\\s*->\\s*[A-Za-z0-9_.]+\\])\\s",
            Pattern.CASE_INSENSITIVE);

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<SettingColor> highlightColor = sgGeneral.add(new ColorSetting.Builder()
            .name("highlight-color")
            .description("Color used to highlight matching text in chat.")
            .defaultValue(new SettingColor(255, 0, 0, 255))
            .build());

    private final Setting<List<String>> highlights = sgGeneral.add(new StringListSetting.Builder()
            .name("highlights")
            .description("Text entries to highlight in chat. Supports Starscript (e.g. {player}).")
            .defaultValue(new ArrayList<>(List.of("{player}")))
            .renderer(StarscriptTextBoxRenderer.class)
            .build());

    private final Setting<Boolean> ping = sgGeneral.add(new BoolSetting.Builder()
            .name("ping")
            .description("Emits a ping sound when a highlighted word appears in chat.")
            .defaultValue(true)
            .build());

    private final Setting<Boolean> ignoreSelf = sgGeneral.add(new BoolSetting.Builder()
            .name("ignore-self")
            .description("Ignores chat messages sent by yourself.")
            .defaultValue(true)
            .build());

    private final Map<String, Optional<Script>> scriptCache = new HashMap<>();
    private final Deque<SentMessage> recentSentMessages = new ArrayDeque<>();

    public ChatHighlight() {
        super(Main.CATEGORY, "chat-highlight",
                "Highlights specified words or Starscript values in chat and optionally plays a ping sound.");
    }

    @Override
    public void onDeactivate() {
        scriptCache.clear();
        recentSentMessages.clear();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onSendMessage(SendMessageEvent event) {
        if (!ignoreSelf.get() || event.isCancelled() || event.message == null) {
            return;
        }

        String trimmed = event.message.trim();
        if (trimmed.isEmpty()) {
            return;
        }

        long now = System.currentTimeMillis();
        pruneExpiredSentMessages(now);
        recentSentMessages.addLast(new SentMessage(trimmed, now));
        while (recentSentMessages.size() > MAX_RECENT_SENT_MESSAGES) {
            recentSentMessages.removeFirst();
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    private void onReceiveMessage(ReceiveMessageEvent event) {
        if (event.isCancelled()) {
            return;
        }

        Component message = event.getMessage();
        if (message == null) {
            return;
        }

        List<String> targets = resolveTargets();
        if (targets.isEmpty()) {
            return;
        }

        List<StyledSpan> spans = extractSpans(message);
        if (spans.isEmpty()) {
            return;
        }

        StringBuilder fullBuilder = new StringBuilder();
        List<SpanRange> ranges = new ArrayList<>(spans.size());
        for (StyledSpan span : spans) {
            int start = fullBuilder.length();
            fullBuilder.append(span.text());
            ranges.add(new SpanRange(start, fullBuilder.length(), span.style()));
        }

        String fullText = fullBuilder.toString();
        if (fullText.isEmpty() || (ignoreSelf.get() && isSelfSentMessage(fullText))) {
            return;
        }

        List<MatchInterval> matches = findMatches(fullText, targets);
        if (matches.isEmpty()) {
            return;
        }

        TextColor targetColor = getHighlightTextColor();
        MutableComponent rebuilt = rebuildHighlightedComponent(fullText, ranges, matches, targetColor);
        event.setMessage(rebuilt);

        if (ping.get()) {
            playPingSound();
        }
    }

    private List<String> resolveTargets() {
        List<String> rawEntries = highlights.get();
        if (rawEntries == null || rawEntries.isEmpty()) {
            return List.of();
        }

        if (scriptCache.size() > MAX_SCRIPT_CACHE_SIZE) {
            scriptCache.clear();
        }

        List<String> resolved = new ArrayList<>(rawEntries.size());
        for (String raw : rawEntries) {
            if (raw == null || raw.isEmpty()) {
                continue;
            }

            String evaluated = evaluateStarscript(raw);
            if (evaluated != null && !evaluated.isEmpty()) {
                resolved.add(evaluated);
            }
        }
        return resolved;
    }

    private String evaluateStarscript(String source) {
        Optional<Script> cached = scriptCache.get(source);
        if (cached == null) {
            Parser.Result result = Parser.parse(source);
            if (result.hasErrors()) {
                cached = Optional.empty();
            } else {
                cached = Optional.ofNullable(Compiler.compile(result));
            }
            scriptCache.put(source, cached);
        }

        if (cached.isEmpty()) {
            // Fall back to literal text if Starscript syntax is incomplete/invalid.
            return source;
        }

        try {
            Section section = MeteorStarscript.ss.run(cached.get(), new StringBuilder());
            return section != null ? section.toString() : null;
        } catch (RuntimeException ignored) {
            return source;
        }
    }

    private TextColor getHighlightTextColor() {
        SettingColor c = highlightColor.get();
        c.update();
        int rgb = ((c.r & 0xFF) << 16) | ((c.g & 0xFF) << 8) | (c.b & 0xFF);
        return TextColor.fromRgb(rgb);
    }

    private void playPingSound() {
        if (mc == null || mc.getSoundManager() == null) {
            return;
        }
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.1f));
    }

    private static List<StyledSpan> extractSpans(Component message) {
        List<StyledSpan> spans = new ArrayList<>();
        message.visit((style, text) -> {
            if (text != null && !text.isEmpty()) {
                appendLegacyFormattedSpans(spans, text, style != null ? style : Style.EMPTY);
            }
            return Optional.empty();
        }, Style.EMPTY);
        return spans;
    }

    private static void appendLegacyFormattedSpans(List<StyledSpan> out, String text, Style baseStyle) {
        if (text.indexOf(SECTION_SIGN) < 0) {
            out.add(new StyledSpan(text, baseStyle));
            return;
        }

        Style currentStyle = baseStyle;
        StringBuilder buffer = new StringBuilder(text.length());

        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == SECTION_SIGN && i + 1 < text.length()) {
                char code = text.charAt(i + 1);

                // Handle Spigot/Bungee §x§R§R§G§G§B§B hex sequences if present.
                if ((code == 'x' || code == 'X') && i + 13 < text.length()) {
                    Integer hexRgb = parseLegacyHexColor(text, i + 2);
                    if (hexRgb != null) {
                        flushSpan(out, buffer, currentStyle);
                        currentStyle = currentStyle.applyLegacyFormat(ChatFormatting.WHITE)
                                .withColor(TextColor.fromRgb(hexRgb));
                        i += 13;
                        continue;
                    }
                }

                ChatFormatting formatting = ChatFormatting.getByCode(code);
                if (formatting != null) {
                    flushSpan(out, buffer, currentStyle);
                    if (formatting == ChatFormatting.RESET) {
                        currentStyle = baseStyle;
                    } else if (MultiVersionCompat.isFormatFormatting(formatting)) {
                        currentStyle = currentStyle.applyFormat(formatting);
                    } else {
                        currentStyle = currentStyle.applyLegacyFormat(formatting);
                    }
                    i++;
                    continue;
                }
            }
            buffer.append(ch);
        }

        flushSpan(out, buffer, currentStyle);
    }

    private static Integer parseLegacyHexColor(String text, int startIndex) {
        int rgb = 0;
        for (int pair = 0; pair < 6; pair++) {
            int sectionIdx = startIndex + pair * 2;
            if (text.charAt(sectionIdx) != SECTION_SIGN) {
                return null;
            }
            int digit = Character.digit(text.charAt(sectionIdx + 1), 16);
            if (digit < 0) {
                return null;
            }
            rgb = (rgb << 4) | digit;
        }
        return rgb;
    }

    private static void flushSpan(List<StyledSpan> out, StringBuilder buffer, Style style) {
        if (!buffer.isEmpty()) {
            out.add(new StyledSpan(buffer.toString(), style));
            buffer.setLength(0);
        }
    }

    private static List<MatchInterval> findMatches(String fullText, List<String> targets) {
        List<MatchInterval> rawMatches = new ArrayList<>();
        for (String target : targets) {
            Pattern pattern = Pattern.compile(Pattern.quote(target), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            Matcher matcher = pattern.matcher(fullText);
            while (matcher.find()) {
                if (matcher.start() < matcher.end()) {
                    rawMatches.add(new MatchInterval(matcher.start(), matcher.end()));
                }
            }
        }

        if (rawMatches.isEmpty()) {
            return List.of();
        }

        rawMatches.sort(Comparator.comparingInt(MatchInterval::start).thenComparingInt(MatchInterval::end));

        List<MatchInterval> merged = new ArrayList<>(rawMatches.size());
        MatchInterval current = rawMatches.get(0);
        for (int i = 1; i < rawMatches.size(); i++) {
            MatchInterval next = rawMatches.get(i);
            if (next.start() <= current.end()) {
                current = new MatchInterval(current.start(), Math.max(current.end(), next.end()));
            } else {
                merged.add(current);
                current = next;
            }
        }
        merged.add(current);
        return merged;
    }

    private static MutableComponent rebuildHighlightedComponent(
            String fullText,
            List<SpanRange> ranges,
            List<MatchInterval> matches,
            TextColor highlightColor) {
        MutableComponent root = Component.empty();
        int matchIdx = 0;

        for (SpanRange range : ranges) {
            int pos = range.start();
            int spanEnd = range.end();
            Style baseStyle = range.style();
            Style highlightedStyle = baseStyle.withColor(highlightColor);

            while (matchIdx < matches.size() && matches.get(matchIdx).end() <= pos) {
                matchIdx++;
            }

            while (pos < spanEnd) {
                if (matchIdx >= matches.size() || matches.get(matchIdx).start() >= spanEnd) {
                    root.append(Component.literal(fullText.substring(pos, spanEnd)).setStyle(baseStyle));
                    pos = spanEnd;
                } else {
                    MatchInterval match = matches.get(matchIdx);
                    if (pos < match.start()) {
                        root.append(Component.literal(fullText.substring(pos, match.start())).setStyle(baseStyle));
                        pos = match.start();
                    }

                    int highlightEnd = Math.min(spanEnd, match.end());
                    root.append(Component.literal(fullText.substring(pos, highlightEnd)).setStyle(highlightedStyle));
                    pos = highlightEnd;

                    if (pos >= match.end()) {
                        matchIdx++;
                    }
                }
            }
        }

        return root;
    }

    private boolean isSelfSentMessage(String fullText) {
        String normalized = ChatMessageUtil.normalizeChatMessage(fullText);
        if (normalized == null || normalized.isEmpty()) {
            return false;
        }

        String trimmed = normalized.trim();
        if (OUTGOING_WHISPER_PATTERN.matcher(trimmed).find()) {
            return true;
        }

        String myName = getOwnUsername();
        if (myName == null || myName.isEmpty()) {
            return false;
        }

        Matcher angleMatcher = ANGLE_SENDER_PATTERN.matcher(trimmed);
        if (angleMatcher.find()) {
            String sender = ChatMessageUtil.cleanPlayerName(angleMatcher.group("sender"));
            if (!sender.isEmpty()) {
                return sender.equalsIgnoreCase(myName);
            }
        }

        Matcher delimitedMatcher = DELIMITED_SENDER_PATTERN.matcher(trimmed);
        if (delimitedMatcher.find()) {
            String sender = ChatMessageUtil.cleanPlayerName(delimitedMatcher.group("sender"));
            if (!sender.isEmpty()) {
                return sender.equalsIgnoreCase(myName);
            }
        }

        return isRecentSelfEcho(trimmed, myName);
    }

    private String getOwnUsername() {
        if (mc != null && mc.getUser() != null && mc.getUser().getName() != null
                && !mc.getUser().getName().isEmpty()) {
            return mc.getUser().getName();
        }
        if (mc != null && mc.player != null) {
            return MultiVersionCompat.getProfileName(mc.player.getGameProfile());
        }
        return null;
    }

    private boolean isRecentSelfEcho(String normalized, String myName) {
        long now = System.currentTimeMillis();
        pruneExpiredSentMessages(now);
        if (recentSentMessages.isEmpty()) {
            return false;
        }

        Pattern ownNamePattern = Pattern.compile(
                "(?<![A-Za-z0-9_])" + Pattern.quote(myName) + "(?![A-Za-z0-9_])",
                Pattern.CASE_INSENSITIVE);
        Matcher ownNameMatcher = ownNamePattern.matcher(normalized);
        if (!ownNameMatcher.find()) {
            return false;
        }

        int afterNameIndex = ownNameMatcher.end();
        Iterator<SentMessage> it = recentSentMessages.iterator();
        while (it.hasNext()) {
            SentMessage sent = it.next();
            String sentText = sent.text();
            if (normalized.length() - afterNameIndex >= sentText.length()
                    && normalized.regionMatches(true, normalized.length() - sentText.length(), sentText, 0,
                            sentText.length())) {
                it.remove();
                return true;
            }
        }
        return false;
    }

    private void pruneExpiredSentMessages(long now) {
        while (!recentSentMessages.isEmpty() && now - recentSentMessages.peekFirst().timestampMs() > SENT_MESSAGE_TTL_MS) {
            recentSentMessages.removeFirst();
        }
    }

    private record SentMessage(String text, long timestampMs) {
    }

    private record StyledSpan(String text, Style style) {
    }

    private record SpanRange(int start, int end, Style style) {
    }

    private record MatchInterval(int start, int end) {
    }
}
