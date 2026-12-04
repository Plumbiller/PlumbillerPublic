package com.Plumbiller.publicaddon.ui.info;

import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme;
import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme.Palette;
import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme.Preset;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses Markdown documents with full Minecraft color/formatting code support (&0-&f, &l/&o/&n/&m/&k/&r, &#RRGGBB),
 * inline markdown (`code`, **bold**, *italic*, ~~strike~~, [links](url), bare URLs),
 * block elements (headings, bullets, ordered lists, blockquotes, fenced code blocks, dividers, images),
 * and embedded Meteor module config placeholders ([[ModuleName]]).
 */
public final class InfoMarkdownParser {
    private static final Pattern IMAGE_PATTERN = Pattern.compile("^!\\[(.*?)\\]\\((.*?)\\)$");
    private static final Pattern MODULE_PATTERN = Pattern.compile("\\[\\[(.*?)\\]\\]");
    private static final Pattern HEADING_PATTERN = Pattern.compile("^(#{1,4})\\s+(.*)$");
    private static final Pattern ORDERED_LIST_PATTERN = Pattern.compile("^(\\s*)(\\d+\\.)\\s+(.*)$");
    private static final Pattern UNORDERED_LIST_PATTERN = Pattern.compile("^(\\s*)[-*+]\\s+(.*)$");
    private static final Pattern HR_PATTERN = Pattern.compile("^([-*_])(?:\\s*\\1){2,}$");

    public static final int DEFAULT_TEXT_COLOR = 0xFFE2E8F0;
    public static final int HEADING_H1_COLOR = 0xFFF8FAFC;
    public static final int HEADING_H2_COLOR = 0xFF38BDF8;
    public static final int HEADING_H3_COLOR = 0xFFCBA6F7;
    public static final int INLINE_CODE_COLOR = 0xFF7DD3FC;
    public static final int LINK_COLOR = 0xFF38BDF8;
    public static final int QUOTE_TEXT_COLOR = 0xFFCBD5E1;

    public record LinkRef(String label, String url) {
    }

    public sealed interface DocBlock permits
            HeadingBlock,
            ParagraphBlock,
            BulletBlock,
            QuoteBlock,
            CodeBlock,
            SeparatorBlock,
            SpacerBlock,
            ModuleConfigBlock,
            ImageBlock {
    }

    public record HeadingBlock(int level, Component text, List<LinkRef> links) implements DocBlock {
    }

    public record ParagraphBlock(Component text, List<LinkRef> links) implements DocBlock {
    }

    public record BulletBlock(int indentLevel, String marker, Component text, List<LinkRef> links) implements DocBlock {
    }

    public record QuoteBlock(Component text, List<LinkRef> links) implements DocBlock {
    }

    public record CodeBlock(String language, List<String> lines) implements DocBlock {
    }

    public record SeparatorBlock() implements DocBlock {
    }

    public record SpacerBlock(int heightPx) implements DocBlock {
    }

    public record ModuleConfigBlock(String moduleQuery) implements DocBlock {
    }

    public record ImageBlock(String alt, String target) implements DocBlock {
    }

    private InfoMarkdownParser() {
    }

    public static List<DocBlock> parse(String rawMarkdown) {
        return parse(rawMarkdown, PlumbillerChatTheme.preset(Preset.DISCORD_DARK));
    }

    public static List<DocBlock> parse(String rawMarkdown, Palette palette) {
        Palette pal = palette != null ? palette : PlumbillerChatTheme.preset(Preset.DISCORD_DARK);
        List<DocBlock> blocks = new ArrayList<>();
        if (rawMarkdown == null || rawMarkdown.isEmpty()) {
            return blocks;
        }

        int bodyColor = pal.textPrimary;
        int h1Color = pal.textPrimary;
        int h2Color = pal.accent;
        int h3Color = pal.myName;
        int quoteColor = pal.textSecondary;
        int codeColor = pal.accent;
        int linkColor = pal.accent;

        String normalized = rawMarkdown.replace("\r\n", "\n").replace("\r", "\n");
        String[] lines = normalized.split("\n", -1);

        boolean inCodeFence = false;
        String codeLang = "";
        List<String> codeLines = new ArrayList<>();
        boolean lastWasSpacer = true;

        for (String rawLine : lines) {
            String trimmed = rawLine.trim();

            // Fenced code block toggle
            if (trimmed.startsWith("```")) {
                if (!inCodeFence) {
                    inCodeFence = true;
                    codeLang = trimmed.substring(3).trim();
                    codeLines = new ArrayList<>();
                } else {
                    blocks.add(new CodeBlock(codeLang, List.copyOf(codeLines)));
                    inCodeFence = false;
                    codeLang = "";
                    codeLines = new ArrayList<>();
                    lastWasSpacer = false;
                }
                continue;
            }

            if (inCodeFence) {
                codeLines.add(rawLine);
                continue;
            }

            // Empty line -> single collapsed spacer
            if (trimmed.isEmpty()) {
                if (!lastWasSpacer) {
                    blocks.add(new SpacerBlock(6));
                    lastWasSpacer = true;
                }
                continue;
            }

            // Embedded Meteor module configuration: [[ModuleName]]
            Matcher modMatcher = MODULE_PATTERN.matcher(trimmed);
            if (modMatcher.find() && trimmed.startsWith("[[") && trimmed.endsWith("]]")) {
                String moduleName = modMatcher.group(1).trim();
                if (!moduleName.isEmpty()) {
                    blocks.add(new ModuleConfigBlock(moduleName));
                    lastWasSpacer = false;
                }
                continue;
            }

            // Image: ![alt](target)
            Matcher imgMatcher = IMAGE_PATTERN.matcher(trimmed);
            if (imgMatcher.matches()) {
                blocks.add(new ImageBlock(imgMatcher.group(1).trim(), imgMatcher.group(2).trim()));
                lastWasSpacer = false;
                continue;
            }

            // Horizontal rule: --- / *** / ___
            if (HR_PATTERN.matcher(trimmed).matches()) {
                blocks.add(new SeparatorBlock());
                lastWasSpacer = false;
                continue;
            }

            // Headings: # / ## / ### / ####
            Matcher headingMatcher = HEADING_PATTERN.matcher(trimmed);
            if (headingMatcher.matches()) {
                int level = headingMatcher.group(1).length();
                String body = headingMatcher.group(2).trim();
                int defaultCol = switch (level) {
                    case 1 -> h1Color;
                    case 2 -> h2Color;
                    default -> h3Color;
                };
                Style baseStyle = Style.EMPTY.withColor(TextColor.fromRgb(defaultCol & 0xFFFFFF)).withBold(true);
                List<LinkRef> links = new ArrayList<>();
                Component comp = parseInline(body, baseStyle, links, codeColor, linkColor);
                blocks.add(new HeadingBlock(level, comp, List.copyOf(links)));
                lastWasSpacer = false;
                continue;
            }

            // Blockquote: > text
            if (trimmed.startsWith(">")) {
                String body = trimmed.substring(1).trim();
                Style baseStyle = Style.EMPTY.withColor(TextColor.fromRgb(quoteColor & 0xFFFFFF)).withItalic(true);
                List<LinkRef> links = new ArrayList<>();
                Component comp = parseInline(body, baseStyle, links, codeColor, linkColor);
                blocks.add(new QuoteBlock(comp, List.copyOf(links)));
                lastWasSpacer = false;
                continue;
            }

            // Unordered list: - item / * item / + item
            Matcher ulMatcher = UNORDERED_LIST_PATTERN.matcher(rawLine);
            if (ulMatcher.matches()) {
                int indent = ulMatcher.group(1).replace("\t", "  ").length() / 2;
                String body = ulMatcher.group(2).trim();
                Style baseStyle = Style.EMPTY.withColor(TextColor.fromRgb(bodyColor & 0xFFFFFF));
                List<LinkRef> links = new ArrayList<>();
                Component comp = parseInline(body, baseStyle, links, codeColor, linkColor);
                String marker = indent == 0 ? "•" : (indent == 1 ? "◦" : "▪");
                blocks.add(new BulletBlock(Math.min(indent, 4), marker, comp, List.copyOf(links)));
                lastWasSpacer = false;
                continue;
            }

            // Ordered list: 1. item
            Matcher olMatcher = ORDERED_LIST_PATTERN.matcher(rawLine);
            if (olMatcher.matches()) {
                int indent = olMatcher.group(1).replace("\t", "  ").length() / 2;
                String marker = olMatcher.group(2);
                String body = olMatcher.group(3).trim();
                Style baseStyle = Style.EMPTY.withColor(TextColor.fromRgb(bodyColor & 0xFFFFFF));
                List<LinkRef> links = new ArrayList<>();
                Component comp = parseInline(body, baseStyle, links, codeColor, linkColor);
                blocks.add(new BulletBlock(Math.min(indent, 4), marker, comp, List.copyOf(links)));
                lastWasSpacer = false;
                continue;
            }

            // Inline module reference embedded inside a line (rare fallback)
            if (modMatcher.reset(trimmed).find()) {
                String moduleName = modMatcher.group(1).trim();
                if (!moduleName.isEmpty()) {
                    blocks.add(new ModuleConfigBlock(moduleName));
                    lastWasSpacer = false;
                    continue;
                }
            }

            // Standard paragraph line
            Style baseStyle = Style.EMPTY.withColor(TextColor.fromRgb(bodyColor & 0xFFFFFF));
            List<LinkRef> links = new ArrayList<>();
            Component comp = parseInline(trimmed, baseStyle, links, codeColor, linkColor);
            blocks.add(new ParagraphBlock(comp, List.copyOf(links)));
            lastWasSpacer = false;
        }

        // Unclosed code fence safety flush
        if (inCodeFence && !codeLines.isEmpty()) {
            blocks.add(new CodeBlock(codeLang, List.copyOf(codeLines)));
        }

        // Trim trailing spacer
        while (!blocks.isEmpty() && blocks.get(blocks.size() - 1) instanceof SpacerBlock) {
            blocks.remove(blocks.size() - 1);
        }

        return blocks;
    }

    /**
     * Parses Minecraft color/format codes (& / § / &#RRGGBB) and inline markdown (`code`, **bold**,
     * *italic*, ~~strike~~, [label](url), bare https:// URLs) into a native Minecraft Component.
     */
    public static MutableComponent parseInline(String text, Style baseStyle, List<LinkRef> outLinks) {
        return parseInline(text, baseStyle, outLinks, INLINE_CODE_COLOR, LINK_COLOR);
    }

    public static MutableComponent parseInline(String text, Style baseStyle, List<LinkRef> outLinks,
            int codeColor, int linkColor) {
        MutableComponent root = Component.empty();
        if (text == null || text.isEmpty()) {
            return root;
        }

        Style current = baseStyle != null ? baseStyle : Style.EMPTY;
        StringBuilder buf = new StringBuilder();
        int len = text.length();

        for (int i = 0; i < len; i++) {
            char c = text.charAt(i);

            // Escaped formatting character: \&, \*, \`, \\
            if (c == '\\' && i + 1 < len) {
                char next = text.charAt(i + 1);
                if (next == '&' || next == '§' || next == '*' || next == '`' || next == '~' || next == '[' || next == '\\') {
                    buf.append(next);
                    i++;
                    continue;
                }
            }

            // Minecraft hex color code: &#RRGGBB or §#RRGGBB
            if ((c == '&' || c == '§') && i + 7 < len && text.charAt(i + 1) == '#') {
                String hex = text.substring(i + 2, i + 8);
                Integer rgb = tryParseHexRgb(hex);
                if (rgb != null) {
                    flushBuffer(root, buf, current);
                    current = current.withColor(TextColor.fromRgb(rgb));
                    i += 7;
                    continue;
                }
            }

            // Minecraft single-char color/format code: &0-&f, &l, &o, &n, &m, &k, &r (and § equivalents)
            if ((c == '&' || c == '§') && i + 1 < len) {
                char code = text.charAt(i + 1);
                ChatFormatting fmt = ChatFormatting.getByCode(code);
                if (fmt != null) {
                    flushBuffer(root, buf, current);
                    if (fmt == ChatFormatting.RESET) {
                        current = baseStyle != null ? baseStyle : Style.EMPTY;
                    } else if (MultiVersionCompat.isColorFormatting(fmt)) {
                        current = current.withColor(fmt);
                    } else if (MultiVersionCompat.isFormatFormatting(fmt)) {
                        current = current.applyFormat(fmt);
                    }
                    i++;
                    continue;
                }
            }

            // Inline code span: `code` (raw text inside, does not parse * or &)
            if (c == '`') {
                int close = text.indexOf('`', i + 1);
                if (close > i + 1) {
                    flushBuffer(root, buf, current);
                    String codeContent = text.substring(i + 1, close);
                    Style codeStyle = Style.EMPTY.withColor(TextColor.fromRgb(codeColor & 0xFFFFFF));
                    root.append(Component.literal(codeContent).setStyle(codeStyle));
                    i = close;
                    continue;
                }
            }

            // Markdown link: [label](https://...)
            if (c == '[') {
                int closeBracket = text.indexOf(']', i + 1);
                if (closeBracket > i + 1 && closeBracket + 1 < len && text.charAt(closeBracket + 1) == '(') {
                    int closeParen = text.indexOf(')', closeBracket + 2);
                    if (closeParen > closeBracket + 2) {
                        String label = text.substring(i + 1, closeBracket);
                        String url = text.substring(closeBracket + 2, closeParen).trim();
                        if (isHttpUrl(url)) {
                            flushBuffer(root, buf, current);
                            Style linkStyle = current
                                    .withColor(TextColor.fromRgb(linkColor & 0xFFFFFF))
                                    .withUnderlined(true);
                            root.append(parseInline(label, linkStyle, null, codeColor, linkColor));
                            if (outLinks != null) {
                                outLinks.add(new LinkRef(label, url));
                            }
                            i = closeParen;
                            continue;
                        }
                    }
                }
            }

            // Bare URL: https://... or http://...
            if ((c == 'h' || c == 'H') && (regionMatchesIgnoreCase(text, i, "https://") || regionMatchesIgnoreCase(text, i, "http://"))) {
                int end = i;
                while (end < len && !Character.isWhitespace(text.charAt(end))) {
                    end++;
                }
                // Strip trailing punctuation like '.', ',', ')', ']', ';'
                while (end > i + 8 && isTrailingUrlPunct(text.charAt(end - 1))) {
                    end--;
                }
                String url = text.substring(i, end);
                flushBuffer(root, buf, current);
                Style linkStyle = current
                        .withColor(TextColor.fromRgb(linkColor & 0xFFFFFF))
                        .withUnderlined(true);
                root.append(Component.literal(url).setStyle(linkStyle));
                if (outLinks != null) {
                    outLinks.add(new LinkRef(url, url));
                }
                i = end - 1;
                continue;
            }

            // Bold: **text**
            if (c == '*' && i + 1 < len && text.charAt(i + 1) == '*') {
                int close = text.indexOf("**", i + 2);
                if (close > i + 2) {
                    flushBuffer(root, buf, current);
                    String inner = text.substring(i + 2, close);
                    root.append(parseInline(inner, current.withBold(true), outLinks, codeColor, linkColor));
                    i = close + 1;
                    continue;
                }
            }

            // Strikethrough: ~~text~~
            if (c == '~' && i + 1 < len && text.charAt(i + 1) == '~') {
                int close = text.indexOf("~~", i + 2);
                if (close > i + 2) {
                    flushBuffer(root, buf, current);
                    String inner = text.substring(i + 2, close);
                    root.append(parseInline(inner, current.withStrikethrough(true), outLinks, codeColor, linkColor));
                    i = close + 1;
                    continue;
                }
            }

            // Italic: *text* (only when cleanly delimited so wildcards like Saturn* are never mangled)
            if (c == '*' && (i == 0 || !Character.isLetterOrDigit(text.charAt(i - 1)))
                    && i + 1 < len && !Character.isWhitespace(text.charAt(i + 1)) && text.charAt(i + 1) != '*') {
                int close = findClosingSingleAsterisk(text, i + 1);
                if (close > i + 1) {
                    flushBuffer(root, buf, current);
                    String inner = text.substring(i + 1, close);
                    root.append(parseInline(inner, current.withItalic(true), outLinks, codeColor, linkColor));
                    i = close;
                    continue;
                }
            }

            buf.append(c);
        }

        flushBuffer(root, buf, current);
        return root;
    }

    private static int findClosingSingleAsterisk(String text, int from) {
        int len = text.length();
        for (int j = from; j < len; j++) {
            if (text.charAt(j) == '*') {
                // Skip **
                if (j + 1 < len && text.charAt(j + 1) == '*') {
                    j++;
                    continue;
                }
                boolean prevNotSpace = !Character.isWhitespace(text.charAt(j - 1));
                boolean nextNotAlnum = (j + 1 >= len) || !Character.isLetterOrDigit(text.charAt(j + 1));
                if (prevNotSpace && nextNotAlnum) {
                    return j;
                }
            }
        }
        return -1;
    }

    private static void flushBuffer(MutableComponent root, StringBuilder buf, Style style) {
        if (buf.length() > 0) {
            root.append(Component.literal(buf.toString()).setStyle(style));
            buf.setLength(0);
        }
    }

    private static Integer tryParseHexRgb(String hex) {
        if (hex.length() != 6) {
            return null;
        }
        try {
            return Integer.parseInt(hex, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean isHttpUrl(String s) {
        return regionMatchesIgnoreCase(s, 0, "https://") || regionMatchesIgnoreCase(s, 0, "http://");
    }

    private static boolean regionMatchesIgnoreCase(String text, int offset, String target) {
        return text.regionMatches(true, offset, target, 0, target.length());
    }

    private static boolean isTrailingUrlPunct(char c) {
        return c == '.' || c == ',' || c == ';' || c == ':' || c == ')' || c == ']' || c == '!';
    }
}
