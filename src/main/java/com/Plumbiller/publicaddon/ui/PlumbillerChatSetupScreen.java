package com.Plumbiller.publicaddon.ui;

import com.Plumbiller.publicaddon.chat.PlumbillerChatManager;
import com.Plumbiller.publicaddon.chat.PlumbillerChatManager.UsernameCheckResult;
import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme;
import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme.Palette;
import com.Plumbiller.publicaddon.modules.PlumbillerChat;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * First-time setup screen for PlumbillerChat:
 * - Pre-fills player's in-game username
 * - Lets user configure/verify Cloudflare Worker Relay URL
 * - Checks username availability against the relay
 * - Shows "Continue" button only when username is valid & available, then
 * triggers mouse-entropy RSA keygen
 */
public class PlumbillerChatSetupScreen extends Screen {
    private static final MinecraftClient mc = MinecraftClient.getInstance();

    private final PlumbillerChat module;
    private TextFieldWidget relayUrlBox;
    private TextFieldWidget usernameBox;

    private String statusMessage = "Enter a username to check availability.";
    private boolean checking = false;
    private boolean usernameAvailable = false;
    private String lastCheckedUsername = "";
    private String lastCheckedRelay = "";
    private long pendingCheckAtMs = 0L;

    private boolean lastMouseLeftDown = false;
    private boolean lastEnterDown = false;

    public PlumbillerChatSetupScreen(PlumbillerChat module) {
        super(Text.literal("PlumbillerChat Setup"));
        this.module = module;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    protected void init() {
        super.init();

        String suggestedName = "";
        if (mc != null && mc.player != null) {
            suggestedName = MultiVersionCompat.getProfileName(mc.player.getGameProfile());
        } else if (mc != null && mc.getSession() != null) {
            suggestedName = mc.getSession().getUsername();
        }
        if (suggestedName == null)
            suggestedName = "";
        suggestedName = suggestedName.replaceAll("[^a-zA-Z0-9_]", "");
        if (suggestedName.length() > 20)
            suggestedName = suggestedName.substring(0, 20);

        String currentRelay = module != null ? module.relayUrl.get() : PlumbillerChatManager.getRelayBaseUrl();

        int cardW = Math.min(440, this.width - 40);
        int cardX = (this.width - cardW) / 2;
        int cardY = Math.max(24, (this.height - 290) / 2);

        this.relayUrlBox = new TextFieldWidget(this.textRenderer, cardX + 26, cardY + 78, cardW - 52, 18,
                Text.literal("Relay URL"));
        this.relayUrlBox.setMaxLength(180);
        this.relayUrlBox.setDrawsBackground(false);
        this.relayUrlBox.setText(currentRelay != null ? currentRelay : "");
        this.relayUrlBox.setChangedListener(val -> {
            if (module != null) {
                module.relayUrl.set(val.trim());
            }
            usernameAvailable = false;
            pendingCheckAtMs = System.currentTimeMillis() + 450L;
        });
        this.addDrawableChild(this.relayUrlBox);

        this.usernameBox = new TextFieldWidget(this.textRenderer, cardX + 26, cardY + 144, cardW - 134, 18,
                Text.literal("Username"));
        this.usernameBox.setMaxLength(20);
        this.usernameBox.setDrawsBackground(false);
        this.usernameBox.setText(suggestedName);
        this.usernameBox.setChangedListener(val -> {
            usernameAvailable = false;
            statusMessage = "Checking username...";
            pendingCheckAtMs = System.currentTimeMillis() + 350L;
        });
        this.addDrawableChild(this.usernameBox);

        this.setFocused(this.usernameBox);
        triggerAvailabilityCheck();
    }

    private void triggerAvailabilityCheck() {
        String relay = relayUrlBox != null ? relayUrlBox.getText().trim() : "";
        String uname = usernameBox != null ? usernameBox.getText().trim() : "";

        if (module != null) {
            module.relayUrl.set(relay);
        }

        if (relay.isEmpty()) {
            checking = false;
            usernameAvailable = false;
            statusMessage = "Enter your Cloudflare Worker Relay URL first.";
            return;
        }
        if (uname.isEmpty()) {
            checking = false;
            usernameAvailable = false;
            statusMessage = "Username cannot be empty (3-20 chars, letters/numbers/_).";
            return;
        }

        checking = true;
        usernameAvailable = false;
        lastCheckedUsername = uname;
        lastCheckedRelay = relay;
        statusMessage = "Checking '" + uname + "' on relay...";

        PlumbillerChatManager.checkUsernameAvailability(uname).thenAccept(res -> {
            if (mc != null) {
                mc.execute(() -> {
                    String curName = usernameBox != null ? usernameBox.getText().trim() : "";
                    String curRelay = relayUrlBox != null ? relayUrlBox.getText().trim() : "";
                    if (!curName.equals(uname) || !curRelay.equals(relay)) {
                        return;
                    }
                    checking = false;
                    UsernameCheckResult r = res;
                    if (r != null && r.valid && r.available) {
                        usernameAvailable = true;
                        statusMessage = "Username '" + uname + "' is available!";
                    } else {
                        usernameAvailable = false;
                        statusMessage = r != null && r.reason != null ? r.reason : "Username unavailable.";
                    }
                });
            }
        });
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (pendingCheckAtMs > 0L && System.currentTimeMillis() >= pendingCheckAtMs) {
            pendingCheckAtMs = 0L;
            String curName = usernameBox != null ? usernameBox.getText().trim() : "";
            String curRelay = relayUrlBox != null ? relayUrlBox.getText().trim() : "";
            if (!curName.equals(lastCheckedUsername) || !curRelay.equals(lastCheckedRelay)) {
                triggerAvailabilityCheck();
            }
        }

        handleMouseInput(mouseX, mouseY);
        handleKeyboardInput();

        Palette pal = PlumbillerChatTheme.resolve(module);

        // Backdrop
        context.fill(0, 0, this.width, this.height, pal.railBg);

        int cardW = Math.min(440, this.width - 40);
        int cardH = 290;
        int cardX = (this.width - cardW) / 2;
        int cardY = Math.max(24, (this.height - cardH) / 2);

        // Card border & body
        context.fill(cardX - 1, cardY - 1, cardX + cardW + 1, cardY + cardH + 1, pal.accent);
        context.fill(cardX, cardY, cardX + cardW, cardY + cardH, pal.sidebarBg);

        // Top close button
        int closeX = cardX + cardW - 30;
        int closeY = cardY + 10;
        boolean hClose = mouseX >= closeX && mouseX <= closeX + 20 && mouseY >= closeY && mouseY <= closeY + 20;
        context.fill(closeX, closeY, closeX + 20, closeY + 20, hClose ? pal.danger : pal.cardBg);
        context.drawText(this.textRenderer, "✕", closeX + 7, closeY + 6, 0xFFFFFFFF, false);

        // Title & Subtitle
        context.drawText(this.textRenderer, "PLUMBILLERCHAT FIRST-TIME SETUP", cardX + 20, cardY + 14, pal.textPrimary,
                false);
        context.drawText(this.textRenderer, "End-to-End Encrypted P2P-Style Chat (RSA + AES-GCM)", cardX + 20,
                cardY + 30, pal.textMuted, false);
        context.fill(cardX + 20, cardY + 46, cardX + cardW - 20, cardY + 47, pal.divider);

        // Relay URL Field
        context.drawText(this.textRenderer, "Cloudflare Worker Relay URL:", cardX + 20, cardY + 56, pal.textSecondary,
                false);
        context.fill(cardX + 20, cardY + 72, cardX + cardW - 20, cardY + 96, pal.inputBg);
        if (relayUrlBox != null) {
            relayUrlBox.setX(cardX + 26);
            relayUrlBox.setY(cardY + 79);
            relayUrlBox.setWidth(cardW - 52);
            if (!relayUrlBox.isFocused() && relayUrlBox.getText().isEmpty()) {
                context.drawText(this.textRenderer, "https://plumbiller-chat-worker.plumbiller-chat.workers.dev",
                        cardX + 26, cardY + 80, pal.textMuted, false);
            }
        }

        // Username Field + Check Button
        context.drawText(this.textRenderer, "Choose Your Username (suggested from IGN):", cardX + 20, cardY + 122,
                pal.textSecondary, false);
        int checkBtnW = 74;
        int unameBoxW = cardW - 40 - checkBtnW - 8;
        context.fill(cardX + 20, cardY + 138, cardX + 20 + unameBoxW, cardY + 162, pal.inputBg);
        if (usernameBox != null) {
            usernameBox.setX(cardX + 26);
            usernameBox.setY(cardY + 145);
            usernameBox.setWidth(unameBoxW - 12);
        }

        int checkBtnX = cardX + 20 + unameBoxW + 8;
        int checkBtnY = cardY + 138;
        boolean hCheck = mouseX >= checkBtnX && mouseX <= checkBtnX + checkBtnW && mouseY >= checkBtnY
                && mouseY <= checkBtnY + 24;
        context.fill(checkBtnX, checkBtnY, checkBtnX + checkBtnW, checkBtnY + 24,
                hCheck ? pal.cardSelectedBg : pal.cardHoverBg);
        context.drawText(this.textRenderer, "Check", checkBtnX + 22, checkBtnY + 8, pal.textPrimary, false);

        // Status Feedback
        int statusCol = checking ? pal.warning : (usernameAvailable ? pal.success : pal.danger);
        String clippedStatus = this.textRenderer.trimToWidth(statusMessage, cardW - 40);
        context.drawText(this.textRenderer, clippedStatus, cardX + 20, cardY + 174, statusCol, false);

        // Info text about RSA keygen
        int bits = module != null ? module.rsaKeySize.get().getBits() : 2048;
        context.drawText(this.textRenderer, "Next: Generate your " + bits + "-bit RSA keys in-game.", cardX + 20,
                cardY + 200, pal.textMuted, false);
        context.drawText(this.textRenderer, "Saved in PlumbillerAddon/PlumbillerChat/identity.json", cardX + 20,
                cardY + 214, pal.textMuted, false);

        // Continue Button (ONLY shown when username is confirmed not taken!)
        if (usernameAvailable && !checking) {
            int contW = cardW - 40;
            int contH = 30;
            int contX = cardX + 20;
            int contY = cardY + cardH - 46;
            boolean hCont = mouseX >= contX && mouseX <= contX + contW && mouseY >= contY && mouseY <= contY + contH;
            context.fill(contX, contY, contX + contW, contY + contH, hCont ? pal.accentHover : pal.accent);
            String label = "Continue -> Generate RSA Keys";
            int lw = this.textRenderer.getWidth(label);
            context.drawText(this.textRenderer, label, contX + (contW - lw) / 2, contY + 11, 0xFFFFFFFF, false);
        }

        super.render(context, mouseX, mouseY, delta);
    }

    private void handleKeyboardInput() {
        if (this.client == null)
            return;
        long win = this.client.getWindow().getHandle();
        boolean enterDown = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_ENTER) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(win, GLFW.GLFW_KEY_KP_ENTER) == GLFW.GLFW_PRESS;
        if (enterDown && !lastEnterDown) {
            if (usernameAvailable && !checking) {
                startContinue();
            } else {
                triggerAvailabilityCheck();
            }
        }
        lastEnterDown = enterDown;
    }

    private void handleMouseInput(int mouseX, int mouseY) {
        if (this.client == null)
            return;
        boolean leftDown = GLFW.glfwGetMouseButton(this.client.getWindow().getHandle(),
                GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        if (leftDown && !lastMouseLeftDown) {
            onLeftClick(mouseX, mouseY);
        }
        lastMouseLeftDown = leftDown;
    }

    private void onLeftClick(int mouseX, int mouseY) {
        int cardW = Math.min(440, this.width - 40);
        int cardH = 290;
        int cardX = (this.width - cardW) / 2;
        int cardY = Math.max(24, (this.height - cardH) / 2);

        // Close button
        int closeX = cardX + cardW - 30;
        int closeY = cardY + 10;
        if (mouseX >= closeX && mouseX <= closeX + 20 && mouseY >= closeY && mouseY <= closeY + 20) {
            playClickSound();
            this.close();
            return;
        }

        // Focus fields explicitly for cross-version safety
        if (relayUrlBox != null && mouseX >= cardX + 20 && mouseX <= cardX + cardW - 20 && mouseY >= cardY + 72
                && mouseY <= cardY + 96) {
            this.setFocused(relayUrlBox);
            relayUrlBox.setFocused(true);
            if (usernameBox != null)
                usernameBox.setFocused(false);
            return;
        }

        int checkBtnW = 74;
        int unameBoxW = cardW - 40 - checkBtnW - 8;
        if (usernameBox != null && mouseX >= cardX + 20 && mouseX <= cardX + 20 + unameBoxW && mouseY >= cardY + 138
                && mouseY <= cardY + 162) {
            this.setFocused(usernameBox);
            usernameBox.setFocused(true);
            if (relayUrlBox != null)
                relayUrlBox.setFocused(false);
            return;
        }

        // Check button
        int checkBtnX = cardX + 20 + unameBoxW + 8;
        int checkBtnY = cardY + 138;
        if (mouseX >= checkBtnX && mouseX <= checkBtnX + checkBtnW && mouseY >= checkBtnY && mouseY <= checkBtnY + 24) {
            playClickSound();
            triggerAvailabilityCheck();
            return;
        }

        // Continue button (only active when available)
        if (usernameAvailable && !checking) {
            int contW = cardW - 40;
            int contH = 30;
            int contX = cardX + 20;
            int contY = cardY + cardH - 46;
            if (mouseX >= contX && mouseX <= contX + contW && mouseY >= contY && mouseY <= contY + contH) {
                playClickSound();
                startContinue();
            }
        }
    }

    private void startContinue() {
        String uname = usernameBox != null ? usernameBox.getText().trim() : "";
        if (!usernameAvailable || uname.isEmpty())
            return;
        PlumbillerChatManager.beginMouseEntropyKeygen(uname, module);
    }

    private void playClickSound() {
        if (this.client != null) {
            this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }
}
