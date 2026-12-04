package com.Plumbiller.publicaddon.ui;

import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.Plumbiller.publicaddon.compat.CompatScreen;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.UpdateManager;
import com.Plumbiller.publicaddon.util.UpdateManager.UpdateInfo;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.net.URI;

/**
 * Optional auto-update prompt shown at launch when a newer PlumbillerPublic
 * release matching the client's Minecraft version is detected on GitHub.
 */
public class UpdateScreen extends CompatScreen {

    private static final int MAX_CARD_WIDTH = 460;
    private static final int CARD_HEIGHT = 292;
    private static final int CHECKBOX_SIZE = 14;
    private static final int CHECKBOX_GAP = 8;
    private static final String DONT_SHOW_AGAIN_LABEL = "Don't show again";

    private final Screen parent;
    private boolean lastMouseLeft = false;

    // Intentionally does nothing beyond toggling visually.
    private boolean pointless = false;

    public UpdateScreen(Screen parent) {
        super(Component.literal("PlumbillerPublic Update Available"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return !UpdateManager.isDownloading() && !UpdateManager.isUpdateComplete();
    }

    @Override
    public void onClose() {
        if (UpdateManager.isDownloading()) {
            return;
        }
        dismiss();
    }

    private void dismiss() {
        UpdateManager.dismissForSession();
        if (this.minecraft != null) {
            MultiVersionCompat.setScreen(this.minecraft, parent);
        }
    }

    @Override
    protected void init() {
        super.init();
        this.lastMouseLeft = MultiVersionCompat.isLeftMouseDown();
    }

    @Override
    protected void renderCompat(CompatGraphics ctx, int mouseX, int mouseY, float delta) {
        boolean mouseLeft = MultiVersionCompat.isLeftMouseDown();
        boolean clicked = mouseLeft && !lastMouseLeft;
        lastMouseLeft = mouseLeft;

        int screenW = this.width;
        int screenH = this.height;
        int centerX = screenW / 2;
        int centerY = screenH / 2;

        int cardW = Math.min(MAX_CARD_WIDTH, Math.max(300, screenW - 40));
        int cardH = CARD_HEIGHT;
        int cardX = centerX - (cardW / 2);
        int cardY = Math.max(16, centerY - (cardH / 2));

        boolean isComplete = UpdateManager.isUpdateComplete();
        boolean isDownloading = UpdateManager.isDownloading();
        boolean isFailed = UpdateManager.isDownloadFailed();

        int actionY = cardY + 190;
        int actionH = 34;

        // Single button layout (Complete state)
        int singleBtnW = Math.min(220, cardW - 56);
        int singleBtnX = centerX - (singleBtnW / 2);
        boolean hoverCloseBtn = isComplete && isInside(mouseX, mouseY, singleBtnX, actionY, singleBtnW, actionH);

        // Two-button layout (Available / Failed state)
        int btnGap = 12;
        int dualTotalW = Math.min(350, cardW - 56);
        int dualBtnW = (dualTotalW - btnGap) / 2;
        int updateBtnX = centerX - (dualTotalW / 2);
        int laterBtnX = updateBtnX + dualBtnW + btnGap;
        boolean hoverUpdateBtn = !isComplete && !isDownloading
                && isInside(mouseX, mouseY, updateBtnX, actionY, dualBtnW, actionH);
        boolean hoverLaterBtn = !isComplete && !isDownloading
                && isInside(mouseX, mouseY, laterBtnX, actionY, dualBtnW, actionH);

        // Checkbox layout ("Don't show again")
        int labelW = this.font.width(DONT_SHOW_AGAIN_LABEL);
        int checkboxTotalW = CHECKBOX_SIZE + CHECKBOX_GAP + labelW;
        int checkboxX = centerX - (checkboxTotalW / 2);
        int checkboxY = cardY + 244;
        boolean hoverCheckbox = !isComplete && !isDownloading
                && isInside(mouseX, mouseY, checkboxX - 4, checkboxY - 4, checkboxTotalW + 8, CHECKBOX_SIZE + 8);

        // Changelog link layout
        UpdateInfo info = UpdateManager.getUpdateInfo();
        String releaseUrl = info != null && info.releaseUrl != null && !info.releaseUrl.isBlank()
                ? info.releaseUrl
                : UpdateManager.RELEASES_LATEST_URL;
        String changelogPrefix = "Check changelog at ";
        String changelogLinkDisplay = releaseUrl.replaceFirst("^https?://", "");
        int prefixW = this.font.width(changelogPrefix);
        int rawLinkW = this.font.width(changelogLinkDisplay);
        boolean singleLineLink = (prefixW + rawLinkW + 24) <= cardW;
        String renderedLink = singleLineLink ? changelogLinkDisplay : this.font.plainSubstrByWidth(changelogLinkDisplay, cardW - 32);
        int linkW = this.font.width(renderedLink);
        int linkX = singleLineLink ? (centerX - (prefixW + linkW) / 2) + prefixW : centerX - (linkW / 2);
        int linkY = singleLineLink ? (cardY + 166) : (cardY + 170);
        boolean showChangelogLink = !isComplete && !isDownloading && !isFailed;
        boolean hoverChangelogLink = showChangelogLink
                && isInside(mouseX, mouseY, linkX - 2, linkY - 2, linkW + 4, 12);

        if (clicked) {
            if (hoverCloseBtn) {
                playClickSound();
                UpdateManager.closeGame();
                return;
            } else if (hoverUpdateBtn) {
                playClickSound();
                UpdateManager.executeUpdate(success -> {
                });
            } else if (hoverLaterBtn) {
                playClickSound();
                dismiss();
                return;
            } else if (hoverCheckbox) {
                playClickSound();
                pointless = !pointless;
            } else if (hoverChangelogLink) {
                playClickSound();
                try {
                    MultiVersionCompat.openUri(URI.create(releaseUrl));
                } catch (Exception ignored) {
                }
            }
        }

        // 1. Dark overlay backdrop (#0E0F12 at ~95% opacity)
        ctx.fill(0, 0, screenW, screenH, 0xF20E0F12);

        // 2. Central modal card (#18191C with accent border)
        int borderColor = isComplete ? 0xFF23A55A : (isFailed ? 0xFFF23F43 : 0xFFFFB703);
        ctx.fill(cardX - 2, cardY - 2, cardX + cardW + 2, cardY + cardH + 2, borderColor);
        ctx.fill(cardX, cardY, cardX + cardW, cardY + cardH, 0xFF18191C);

        // 3. Header banner (#23252A)
        ctx.fill(cardX, cardY, cardX + cardW, cardY + 52, 0xFF23252A);
        ctx.fill(cardX, cardY + 51, cardX + cardW, cardY + 52, 0xFF2F3136);

        String headerTitle;
        int headerColor;
        if (isComplete) {
            headerTitle = "Update installed successfully";
            headerColor = 0xFF23A55A;
        } else if (isDownloading) {
            headerTitle = "Installing PlumbillerPublic update";
            headerColor = 0xFFFFB703;
        } else {
            headerTitle = "PlumbillerPublic update available";
            headerColor = 0xFFFFB703;
        }
        drawCentered(ctx, headerTitle, centerX, cardY + 21, headerColor);

        // 4. Description lines
        String currentVer = info != null ? info.currentVersion : UpdateManager.getAddonVersion();
        String latestVer = info != null ? info.latestVersion : "NEW";
        String mcVer = info != null ? info.mcVersion : UpdateManager.getMinecraftVersion();

        String line1;
        String line2;
        int line2Color;
        if (isComplete) {
            line1 = "New version v" + latestVer + " was successfully installed!";
            line2 = "Please restart Minecraft in order to apply it.";
            line2Color = 0xFFFFB703;
        } else if (isDownloading) {
            line1 = "Downloading PlumbillerPublic v" + latestVer + "...";
            line2 = "Please wait while the update is saved to your mods folder.";
            line2Color = 0xFF949BA4;
        } else {
            line1 = "A new version of PlumbillerPublic is available on GitHub.";
            line2 = "Would you like to download and install it now?";
            line2Color = 0xFFDCDEE1;
        }

        drawCentered(ctx, line1, centerX, cardY + 68, 0xFFDCDEE1);
        drawCentered(ctx, line2, centerX, cardY + 83, line2Color);

        // 5. Version info badge (#2B2D31)
        int infoBoxW = cardW - 56;
        int infoBoxX = centerX - (infoBoxW / 2);
        int infoBoxY = cardY + 106;
        int infoBoxH = 42;
        ctx.fill(infoBoxX, infoBoxY, infoBoxX + infoBoxW, infoBoxY + infoBoxH, 0xFF2B2D31);

        String verInstalled = "Installed: v" + currentVer;
        String arrow = " -> ";
        String verLatest = "Latest: v" + latestVer;
        String mcText = "MC: " + mcVer;

        int wInstalled = this.font.width(verInstalled);
        int wArrow = this.font.width(arrow);
        int wLatest = this.font.width(verLatest);
        int wMc = this.font.width(mcText);
        int leftBlockW = wInstalled + wArrow + wLatest;

        if (leftBlockW + wMc + 36 <= infoBoxW) {
            int textY = infoBoxY + (infoBoxH - 8) / 2;
            int x = infoBoxX + 14;
            ctx.drawString(this.font, verInstalled, x, textY, 0xFFF23F43, false);
            x += wInstalled;
            ctx.drawString(this.font, arrow, x, textY, 0xFF80848E, false);
            x += wArrow;
            ctx.drawString(this.font, verLatest, x, textY, 0xFF23A55A, false);
            ctx.drawString(this.font, mcText, infoBoxX + infoBoxW - wMc - 14, textY, 0xFF949BA4, false);
        } else {
            int x = centerX - (leftBlockW / 2);
            ctx.drawString(this.font, verInstalled, x, infoBoxY + 9, 0xFFF23F43, false);
            x += wInstalled;
            ctx.drawString(this.font, arrow, x, infoBoxY + 9, 0xFF80848E, false);
            x += wArrow;
            ctx.drawString(this.font, verLatest, x, infoBoxY + 9, 0xFF23A55A, false);
            drawCentered(ctx, mcText, centerX, infoBoxY + 24, 0xFF949BA4);
        }

        // 6. Status / Action area
        if (isDownloading) {
            drawCentered(ctx, "Downloading update... Please wait.", centerX, cardY + 166, 0xFFFFB703);

            int barW = Math.min(280, cardW - 56);
            int barX = centerX - (barW / 2);
            float progress = UpdateManager.getDownloadProgress();

            ctx.fill(barX, actionY, barX + barW, actionY + actionH, 0xFF2B2D31);
            if (progress >= 0.0f) {
                float clamped = Math.min(Math.max(progress, 0.0f), 1.0f);
                int fillW = (int) (barW * clamped);
                if (fillW > 0) {
                    ctx.fill(barX, actionY, barX + fillW, actionY + actionH, 0xFF23A55A);
                }
                String pctText = String.format("%.0f%%", clamped * 100.0f);
                drawCentered(ctx, pctText, centerX, actionY + 13, 0xFFFFFFFF);
            } else {
                // Indeterminate animated progress bar when Content-Length is not provided
                int segW = Math.max(40, barW / 3);
                long t = (System.currentTimeMillis() / 12L) % (barW + segW);
                int segStart = Math.max(barX, barX + (int) t - segW);
                int segEnd = Math.min(barX + barW, barX + (int) t);
                if (segEnd > segStart) {
                    ctx.fill(segStart, actionY, segEnd, actionY + actionH, 0xFF23A55A);
                }
                drawCentered(ctx, "Downloading...", centerX, actionY + 13, 0xFFFFFFFF);
            }
        } else if (isComplete) {
            drawCentered(ctx, "Click CLOSE MINECRAFT to exit and apply the update.", centerX, cardY + 166, 0xFF949BA4);

            int btnColor = hoverCloseBtn ? 0xFF2CC069 : 0xFF23A55A;
            ctx.fill(singleBtnX, actionY, singleBtnX + singleBtnW, actionY + actionH, btnColor);
            drawCentered(ctx, "CLOSE MINECRAFT", centerX, actionY + 13, 0xFFFFFFFF);
        } else {
            if (isFailed) {
                String err = UpdateManager.getStatusText();
                if (err == null || err.isBlank()) {
                    err = "Download failed! Please check your connection and try again.";
                }
                drawCentered(ctx, this.font.plainSubstrByWidth(err, cardW - 40), centerX, cardY + 166, 0xFFF23F43);
            } else {
                int linkColor = hoverChangelogLink ? 0xFF79C0FF : 0xFF58A6FF;
                if (singleLineLink) {
                    int rowX = centerX - (prefixW + linkW) / 2;
                    ctx.drawString(this.font, changelogPrefix, rowX, linkY, 0xFF949BA4, false);
                    ctx.drawString(this.font, renderedLink, linkX, linkY, linkColor, false);
                } else {
                    drawCentered(ctx, "Check changelog at:", centerX, cardY + 158, 0xFF949BA4);
                    ctx.drawString(this.font, renderedLink, linkX, linkY, linkColor, false);
                }
                if (hoverChangelogLink) {
                    ctx.fill(linkX, linkY + 9, linkX + linkW, linkY + 10, linkColor);
                }
            }

            // Update button
            int updateColor = hoverUpdateBtn ? 0xFFFFC300 : 0xFFFFB703;
            ctx.fill(updateBtnX, actionY, updateBtnX + dualBtnW, actionY + actionH, updateColor);
            String updateLabel = isFailed ? "RETRY UPDATE" : "UPDATE";
            drawCentered(ctx, updateLabel, updateBtnX + (dualBtnW / 2), actionY + 13, 0xFF000000);

            // Not right now button
            ctx.fill(laterBtnX - 1, actionY - 1, laterBtnX + dualBtnW + 1, actionY + actionH + 1, 0xFF3F4249);
            int laterColor = hoverLaterBtn ? 0xFF3A3D44 : 0xFF2B2D31;
            ctx.fill(laterBtnX, actionY, laterBtnX + dualBtnW, actionY + actionH, laterColor);
            drawCentered(ctx, "NOT RIGHT NOW", laterBtnX + (dualBtnW / 2), actionY + 13, 0xFFE0E2E6);

            // "Don't show again" checkbox (internally `pointless`)
            int boxBorder = hoverCheckbox ? 0xFFFFB703 : (pointless ? 0xFFFFB703 : 0xFF5C606A);
            int boxFill = pointless ? 0xFFFFB703 : (hoverCheckbox ? 0xFF2E3036 : 0xFF23252A);
            ctx.fill(checkboxX, checkboxY, checkboxX + CHECKBOX_SIZE, checkboxY + CHECKBOX_SIZE, boxBorder);
            ctx.fill(checkboxX + 1, checkboxY + 1, checkboxX + CHECKBOX_SIZE - 1, checkboxY + CHECKBOX_SIZE - 1, boxFill);

            if (pointless) {
                drawCheckmark(ctx, checkboxX, checkboxY, 0xFF18191C);
            }

            int labelColor = hoverCheckbox ? 0xFFFFFFFF : 0xFFB5BAC1;
            ctx.drawString(this.font, DONT_SHOW_AGAIN_LABEL, checkboxX + CHECKBOX_SIZE + CHECKBOX_GAP, checkboxY + 3,
                    labelColor, false);
        }

        renderSuper(ctx, mouseX, mouseY, delta);
    }

    private void drawCentered(CompatGraphics ctx, String text, int centerX, int y, int color) {
        int w = this.font.width(text);
        ctx.drawString(this.font, text, centerX - (w / 2), y, color, false);
    }

    private static void drawCheckmark(CompatGraphics ctx, int bx, int by, int color) {
        // Crisp 2px-thick pixel checkmark inside a 14x14 checkbox
        ctx.fill(bx + 3, by + 7, bx + 5, by + 9, color);
        ctx.fill(bx + 4, by + 8, bx + 6, by + 10, color);
        ctx.fill(bx + 5, by + 9, bx + 7, by + 11, color);
        ctx.fill(bx + 6, by + 8, bx + 8, by + 10, color);
        ctx.fill(bx + 7, by + 7, bx + 9, by + 9, color);
        ctx.fill(bx + 8, by + 6, bx + 10, by + 8, color);
        ctx.fill(bx + 9, by + 5, bx + 11, by + 7, color);
        ctx.fill(bx + 10, by + 4, bx + 12, by + 6, color);
    }

    private static boolean isInside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void playClickSound() {
        if (this.minecraft != null && this.minecraft.getSoundManager() != null) {
            this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }
}
