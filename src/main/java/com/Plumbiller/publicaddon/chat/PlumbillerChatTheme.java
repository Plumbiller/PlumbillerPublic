package com.Plumbiller.publicaddon.chat;

import com.Plumbiller.publicaddon.modules.PlumbillerChat;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;

/**
 * Theme presets and resolved ARGB palette for PlumbillerChatScreen & SetupScreen.
 */
public final class PlumbillerChatTheme {

    public enum Preset {
        DISCORD_DARK("Discord Dark"),
        MIDNIGHT_AMOLED("Midnight AMOLED"),
        CATPPUCCIN_MOCHA("Catppuccin Mocha"),
        NORD("Nord"),
        PLUMBILLER_ACCENT("Plumbiller Gold"),
        LIGHT("Light"),
        CUSTOM("Custom");

        private final String title;

        Preset(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public static final class Palette {
        public final int railBg;
        public final int sidebarBg;
        public final int divider;
        public final int mainBg;
        public final int headerBg;
        public final int profileBarBg;
        public final int cardBg;
        public final int cardHoverBg;
        public final int cardSelectedBg;
        public final int msgHoverBg;
        public final int inputBg;
        public final int accent;
        public final int accentHover;
        public final int textPrimary;
        public final int textSecondary;
        public final int textMuted;
        public final int onlineDot;
        public final int offlineDot;
        public final int unreadBadge;
        public final int danger;
        public final int success;
        public final int warning;
        public final int myName;
        public final int otherName;

        public Palette(
                int railBg, int sidebarBg, int divider, int mainBg, int headerBg, int profileBarBg,
                int cardBg, int cardHoverBg, int cardSelectedBg, int msgHoverBg, int inputBg,
                int accent, int accentHover, int textPrimary, int textSecondary, int textMuted,
                int onlineDot, int offlineDot, int unreadBadge, int danger, int success, int warning,
                int myName, int otherName
        ) {
            this.railBg = railBg;
            this.sidebarBg = sidebarBg;
            this.divider = divider;
            this.mainBg = mainBg;
            this.headerBg = headerBg;
            this.profileBarBg = profileBarBg;
            this.cardBg = cardBg;
            this.cardHoverBg = cardHoverBg;
            this.cardSelectedBg = cardSelectedBg;
            this.msgHoverBg = msgHoverBg;
            this.inputBg = inputBg;
            this.accent = accent;
            this.accentHover = accentHover;
            this.textPrimary = textPrimary;
            this.textSecondary = textSecondary;
            this.textMuted = textMuted;
            this.onlineDot = onlineDot;
            this.offlineDot = offlineDot;
            this.unreadBadge = unreadBadge;
            this.danger = danger;
            this.success = success;
            this.warning = warning;
            this.myName = myName;
            this.otherName = otherName;
        }
    }

    private PlumbillerChatTheme() {
    }

    public static Palette resolve(PlumbillerChat module) {
        if (module == null) {
            return preset(Preset.DISCORD_DARK);
        }
        Preset p = module.themePreset.get();
        if (p != Preset.CUSTOM) {
            return preset(p);
        }

        int rail = toArgb(module.customRailBg.get());
        int side = toArgb(module.customSidebarBg.get());
        int main = toArgb(module.customMainBg.get());
        int header = toArgb(module.customHeaderBg.get());
        int card = toArgb(module.customCardBg.get());
        int input = toArgb(module.customInputBg.get());
        int accent = toArgb(module.customAccent.get());
        int textPri = toArgb(module.customTextPrimary.get());
        int textSec = toArgb(module.customTextSecondary.get());
        int online = toArgb(module.customOnlineDot.get());
        int unread = toArgb(module.customUnreadBadge.get());
        int myName = toArgb(module.customMyName.get());
        int otherName = toArgb(module.customOtherName.get());

        return new Palette(
                rail, side, darken(rail, 0.85f), main, header, darken(side, 0.88f),
                card, brighten(card, 1.15f), brighten(card, 1.32f), darken(main, 0.93f), input,
                accent, darken(accent, 0.85f), textPri, textSec, mix(textSec, main, 0.35f),
                online, 0xFF80848E, unread, 0xFFF23F43, online, 0xFFFEE75C,
                myName, otherName
        );
    }

    public static Palette preset(Preset p) {
        return switch (p) {
            case MIDNIGHT_AMOLED -> new Palette(
                    0xFF090A0C, 0xFF0F1115, 0xFF1A1D24, 0xFF13151A, 0xFF0F1115, 0xFF0A0B0E,
                    0xFF181B22, 0xFF222630, 0xFF2A303D, 0xFF191C23, 0xFF1C2029,
                    0xFF5865F2, 0xFF4752C4, 0xFFF3F4F6, 0xFF9CA3AF, 0xFF6B7280,
                    0xFF23A55A, 0xFF6B7280, 0xFFF23F43, 0xFFEF4444, 0xFF22C55E, 0xFFFACC15,
                    0xFF818CF8, 0xFFF3F4F6
            );
            case CATPPUCCIN_MOCHA -> new Palette(
                    0xFF11111B, 0xFF181825, 0xFF313244, 0xFF1E1E2E, 0xFF181825, 0xFF11111B,
                    0xFF242436, 0xFF313244, 0xFF45475A, 0xFF232334, 0xFF2A2B3C,
                    0xFFCBA6F7, 0xFFB4BEFE, 0xFFCDD6F4, 0xFFA6ADC8, 0xFF6C7086,
                    0xFFA6E3A1, 0xFF6C7086, 0xFFF38BA8, 0xFFF38BA8, 0xFFA6E3A1, 0xFFF9E2AF,
                    0xFFCBA6F7, 0xFF89B4FA
            );
            case NORD -> new Palette(
                    0xFF242933, 0xFF2E3440, 0xFF3B4252, 0xFF323946, 0xFF2E3440, 0xFF272C36,
                    0xFF3B4252, 0xFF434C5E, 0xFF4C566A, 0xFF38404E, 0xFF3B4252,
                    0xFF88C0D0, 0xFF81A1C1, 0xFFECEFF4, 0xFFD8DEE9, 0xFF9AA5B8,
                    0xFFA3BE8C, 0xFF7B88A1, 0xFFBF616A, 0xFFBF616A, 0xFFA3BE8C, 0xFFEBCB8B,
                    0xFF88C0D0, 0xFFECEFF4
            );
            case PLUMBILLER_ACCENT -> new Palette(
                    0xFF17161B, 0xFF201F26, 0xFF2D2B35, 0xFF26242D, 0xFF201F26, 0xFF1A1920,
                    0xFF2C2A35, 0xFF383544, 0xFF464255, 0xFF2A2833, 0xFF312E3A,
                    0xFFEAB308, 0xFFCA8A04, 0xFFFAF8F5, 0xFFD4CFC7, 0xFF918B82,
                    0xFF22C55E, 0xFF78716C, 0xFFEF4444, 0xFFEF4444, 0xFF22C55E, 0xFFFDE047,
                    0xFFFACC15, 0xFFFAF8F5
            );
            case LIGHT -> new Palette(
                    0xFFE3E5E8, 0xFFF2F3F5, 0xFFD4D7DC, 0xFFFFFFFF, 0xFFF8F9FA, 0xFFEBEDEF,
                    0xFFEAEDEF, 0xFFDFE2E6, 0xFFD5D9DF, 0xFFF3F4F6, 0xFFEBEDEF,
                    0xFF5865F2, 0xFF4752C4, 0xFF1E1F22, 0xFF4E5058, 0xFF747982,
                    0xFF23A55A, 0xFF80848E, 0xFFF23F43, 0xFFDA373C, 0xFF23A55A, 0xFFD97706,
                    0xFF4752C4, 0xFF1E1F22
            );
            default -> new Palette( // DISCORD_DARK
                    0xFF1E1F22, 0xFF2B2D31, 0xFF1F2023, 0xFF313338, 0xFF313338, 0xFF232428,
                    0xFF2B2D31, 0xFF35373C, 0xFF404249, 0xFF2E3035, 0xFF383A40,
                    0xFF5865F2, 0xFF4752C4, 0xFFF2F3F5, 0xFFDBDEE1, 0xFF949BA4,
                    0xFF23A55A, 0xFF80848E, 0xFFF23F43, 0xFFF23F43, 0xFF23A55A, 0xFFFEE75C,
                    0xFF5865F2, 0xFFF2F3F5
            );
        };
    }

    public static int toArgb(SettingColor c) {
        return (c.a << 24) | (c.r << 16) | (c.g << 8) | c.b;
    }

    public static int darken(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.min(255, Math.max(0, Math.round(((argb >>> 16) & 0xFF) * factor)));
        int g = Math.min(255, Math.max(0, Math.round(((argb >>> 8) & 0xFF) * factor)));
        int b = Math.min(255, Math.max(0, Math.round((argb & 0xFF) * factor)));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static int brighten(int argb, float factor) {
        return darken(argb, factor);
    }

    public static int mix(int c1, int c2, float t) {
        int a = Math.round(((c1 >>> 24) & 0xFF) * (1 - t) + ((c2 >>> 24) & 0xFF) * t);
        int r = Math.round(((c1 >>> 16) & 0xFF) * (1 - t) + ((c2 >>> 16) & 0xFF) * t);
        int g = Math.round(((c1 >>> 8) & 0xFF) * (1 - t) + ((c2 >>> 8) & 0xFF) * t);
        int b = Math.round((c1 & 0xFF) * (1 - t) + (c2 & 0xFF) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
