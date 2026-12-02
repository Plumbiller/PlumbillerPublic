package com.Plumbiller.publicaddon.hud;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.chat.PlumbillerChatManager;
import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme;
import com.Plumbiller.publicaddon.modules.PlumbillerChat;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.MinecraftClient;

/**
 * Optional, configurable HUD badge showing unread PlumbillerChat messages and pending friend requests.
 */
public class PlumbillerChatUnreadHud extends HudElement {
    private static final MinecraftClient mc = MinecraftClient.getInstance();

    public static final HudElementInfo<PlumbillerChatUnreadHud> INFO = new HudElementInfo<>(
            Main.HUD_GROUP,
            "plumbiller-chat-unread",
            "Displays unread PlumbillerChat messages and pending friend requests.",
            PlumbillerChatUnreadHud::new
    );

    public PlumbillerChatUnreadHud() {
        super(INFO);
    }

    @Override
    public void render(HudRenderer renderer) {
        if (mc == null || mc.player == null) return;

        PlumbillerChat mod = Modules.get() != null ? Modules.get().get(PlumbillerChat.class) : null;
        if (mod != null && !mod.showUnreadHud.get()) {
            return;
        }

        int unread = PlumbillerChatManager.getTotalUnreadMessages();
        int requests = PlumbillerChatManager.getPendingRequestCount();
        boolean onlyWhenUnread = mod == null || mod.hudOnlyWhenUnread.get();

        if (!isInEditor() && onlyWhenUnread && unread == 0 && requests == 0) {
            return;
        }

        double scale = mod != null ? mod.hudScale.get() : 1.0;
        String label = "PChat: ";
        String status;
        if (!PlumbillerChatManager.isConfigured()) {
            status = "Setup needed";
        } else if (unread == 0 && requests == 0) {
            status = "0 unread";
        } else if (requests > 0 && unread > 0) {
            status = unread + " unread, " + requests + " req";
        } else if (requests > 0) {
            status = requests + " friend req";
        } else {
            status = unread + " unread";
        }

        PlumbillerChatTheme.Palette pal = PlumbillerChatTheme.resolve(mod);
        Color bgCol = fromArgb(pal.railBg, 185);
        Color labelCol = fromArgb(pal.accent, 255);
        Color valCol = (unread > 0 || requests > 0) ? fromArgb(pal.unreadBadge, 255) : fromArgb(pal.textPrimary, 255);

        double padX = 4.0 * scale;
        double padY = 2.0 * scale;
        double w1 = renderer.textWidth(label, false, scale);
        double w2 = renderer.textWidth(status, false, scale);
        double h = renderer.textHeight(false, scale);

        double totalW = w1 + w2 + padX * 2;
        double totalH = h + padY * 2;

        renderer.quad(x, y, totalW, totalH, bgCol);
        renderer.text(label, x + padX, y + padY, labelCol, false, scale);
        renderer.text(status, x + padX + w1, y + padY, valCol, false, scale);
        setSize(totalW, totalH);
    }

    private static Color fromArgb(int argb, int alphaOverride) {
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return new Color(r, g, b, alphaOverride);
    }
}
