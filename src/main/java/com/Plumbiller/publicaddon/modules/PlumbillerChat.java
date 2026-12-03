package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.chat.ChatStorage;
import com.Plumbiller.publicaddon.chat.PlumbillerChatManager;
import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;

import java.nio.file.Path;

public class PlumbillerChat extends Module {

        public enum DateFormatMode {
                DD_MM_YYYY("DD/MM/YYYY", "dd/MM/yyyy"),
                MM_DD_YYYY("MM/DD/YYYY", "MM/dd/yyyy"),
                YYYY_MM_DD("YYYY-MM-DD", "yyyy-MM-dd");

                private final String title;
                private final String pattern;

                DateFormatMode(String title, String pattern) {
                        this.title = title;
                        this.pattern = pattern;
                }

                public String getPattern() {
                        return pattern;
                }

                @Override
                public String toString() {
                        return title;
                }
        }

        public enum RsaKeySize {
                RSA_2048("2048-bit (Recommended)", 2048),
                RSA_3072("3072-bit", 3072),
                RSA_4096("4096-bit (Slower Keygen)", 4096);

                private final String title;
                private final int bits;

                RsaKeySize(String title, int bits) {
                        this.title = title;
                        this.bits = bits;
                }

                public int getBits() {
                        return bits;
                }

                @Override
                public String toString() {
                        return title;
                }
        }

        public enum PresenceState {
                ONLINE("Online", "ONLINE"),
                IDLE("Idle", "IDLE"),
                DND("Do Not Disturb", "DND"),
                INVISIBLE("Invisible", "INVISIBLE");

                private final String title;
                private final String apiValue;

                PresenceState(String title, String apiValue) {
                        this.title = title;
                        this.apiValue = apiValue;
                }

                public String getApiValue() {
                        return apiValue;
                }

                @Override
                public String toString() {
                        return title;
                }
        }

        public enum AvatarMode {
                MC_SKIN("Username MC Skin", "MC_SKIN"),
                CUSTOM_IGN("Custom MC Skin", "CUSTOM_IGN"),
                MONOGRAM("Colored Initials", "MONOGRAM");

                private final String title;
                private final String apiValue;

                AvatarMode(String title, String apiValue) {
                        this.title = title;
                        this.apiValue = apiValue;
                }

                public String getApiValue() {
                        return apiValue;
                }

                @Override
                public String toString() {
                        return title;
                }
        }

        private final SettingGroup sgProfile = settings.createGroup("Profile & Status");
        private final SettingGroup sgRelay = settings.createGroup("Relay & Network");
        private final SettingGroup sgPrivacy = settings.createGroup("Privacy & Friends");
        private final SettingGroup sgNotifications = settings.createGroup("Notifications & HUD");
        private final SettingGroup sgDisplay = settings.createGroup("Display & Timestamps");
        private final SettingGroup sgCrypto = settings.createGroup("Cryptography");
        private final SettingGroup sgTheme = settings.createGroup("Theme & Colors");

        // --- Profile & Status ---
        public final Setting<PresenceState> presenceState = sgProfile.add(new EnumSetting.Builder<PresenceState>()
                        .name("status-mode")
                        .description("Your Discord-style presence status (DND mutes chat/sound alerts; Invisible appears offline).")
                        .defaultValue(PresenceState.ONLINE)
                        .build());

        public final Setting<String> profileDisplayName = sgProfile.add(new StringSetting.Builder()
                        .name("display-name")
                        .description("Optional nickname shown on your profile and messages (max 24 chars).")
                        .defaultValue("")
                        .build());

        public final Setting<String> profileCustomStatus = sgProfile.add(new StringSetting.Builder()
                        .name("custom-status")
                        .description("Short custom status line shown under your name (max 60 chars).")
                        .defaultValue("")
                        .build());

        public final Setting<String> profilePronouns = sgProfile.add(new StringSetting.Builder()
                        .name("pronouns-tag")
                        .description("Optional pronouns or short tag shown on your profile card (max 24 chars).")
                        .defaultValue("")
                        .build());

        public final Setting<String> profileBio = sgProfile.add(new StringSetting.Builder()
                        .name("about-me-bio")
                        .description("Bio / About Me text shown when others open your profile (max 240 chars).")
                        .defaultValue("")
                        .build());

        public final Setting<String> profileBannerColor = sgProfile.add(new StringSetting.Builder()
                        .name("banner-hex-color")
                        .description("Hex color for your profile banner (e.g. #5865F2).")
                        .defaultValue("#5865F2")
                        .build());

        public final Setting<AvatarMode> profileAvatarMode = sgProfile.add(new EnumSetting.Builder<AvatarMode>()
                        .name("avatar-mode")
                        .description("How your avatar is rendered to you and other users.")
                        .defaultValue(AvatarMode.MC_SKIN)
                        .build());

        public final Setting<String> profileAvatarValue = sgProfile.add(new StringSetting.Builder()
                        .name("avatar-value")
                        .description("Custom Minecraft IGN (for Custom MC Skin) or hex color (for Colored Initials, e.g. #23A55A).")
                        .defaultValue("")
                        .visible(() -> profileAvatarMode.get() != AvatarMode.MC_SKIN)
                        .build());

        // --- Relay & Network ---
        public final Setting<String> relayUrl = sgRelay.add(new StringSetting.Builder()
                        .name("relay-url")
                        .description("URL of your PlumbillerChat Cloudflare Worker relay.")
                        .defaultValue("https://plumbiller-chat-worker.plumbiller-chat.workers.dev")
                        .build());

        public final Setting<Integer> syncIntervalSeconds = sgRelay.add(new IntSetting.Builder()
                        .name("sync-interval")
                        .description("Background sync interval in seconds when the chat screen is closed.")
                        .defaultValue(4)
                        .min(2)
                        .max(30)
                        .sliderRange(2, 30)
                        .build());

        public final Setting<Integer> fastSyncIntervalSeconds = sgRelay.add(new IntSetting.Builder()
                        .name("fast-sync-interval")
                        .description("Sync interval in seconds while the chat screen is open.")
                        .defaultValue(2)
                        .min(1)
                        .max(10)
                        .sliderRange(1, 10)
                        .build());

        // --- Privacy & Friends ---
        public final Setting<Boolean> showOnlineStatus = sgPrivacy.add(new BoolSetting.Builder()
                        .name("show-online-status")
                        .description("Allow other PlumbillerChat users to see when you are online.")
                        .defaultValue(true)
                        .build());

        public final Setting<Boolean> showCurrentServer = sgPrivacy.add(new BoolSetting.Builder()
                        .name("show-current-server")
                        .description("Allow other users to see which Minecraft server you are currently playing on.")
                        .defaultValue(true)
                        .visible(showOnlineStatus::get)
                        .build());

        public final Setting<Boolean> hideSingleplayerWorld = sgPrivacy.add(new BoolSetting.Builder()
                        .name("hide-singleplayer-world")
                        .description("Display 'Singleplayer' instead of your local world folder name.")
                        .defaultValue(true)
                        .visible(() -> showOnlineStatus.get() && showCurrentServer.get())
                        .build());

        public final Setting<Boolean> acceptFriendRequests = sgPrivacy.add(new BoolSetting.Builder()
                        .name("accept-friend-requests")
                        .description("Allow other users to send you friend requests.")
                        .defaultValue(true)
                        .build());

        public final Setting<Boolean> allowNonFriendDms = sgPrivacy.add(new BoolSetting.Builder()
                        .name("allow-non-friend-dms")
                        .description("Allow direct messages from users who are not on your friends list.")
                        .defaultValue(false)
                        .build());

        public final Setting<Boolean> respectIgnoreList = sgPrivacy.add(new BoolSetting.Builder()
                        .name("respect-ignore-list")
                        .description("Automatically filter messages and friend requests from players in IgnoredPlayers.txt.")
                        .defaultValue(true)
                        .build());

        public final Setting<Boolean> sendTypingIndicator = sgPrivacy.add(new BoolSetting.Builder()
                        .name("send-typing-indicator")
                        .description("Show others when you are actively typing in a DM or group chat.")
                        .defaultValue(true)
                        .build());

        public final Setting<Boolean> showTypingIndicator = sgDisplay.add(new BoolSetting.Builder()
                        .name("show-typing-indicator")
                        .description("Display 'X is typing...' above the chat input box.")
                        .defaultValue(true)
                        .build());

        // --- Notifications & HUD ---
        public final Setting<Boolean> toastNotifications = sgNotifications.add(new BoolSetting.Builder()
                        .name("chat-notifications")
                        .description("Show an in-game chat notification when a new message arrives while the GUI is closed.")
                        .defaultValue(true)
                        .build());

        public final Setting<Boolean> privacyHidePreview = sgNotifications.add(new BoolSetting.Builder()
                        .name("hide-notification-preview")
                        .description("Hide message text in in-game chat notifications (shows sender only).")
                        .defaultValue(false)
                        .visible(toastNotifications::get)
                        .build());

        public final Setting<Boolean> friendRequestAlerts = sgNotifications.add(new BoolSetting.Builder()
                        .name("friend-request-alerts")
                        .description("Notify in-game when a new friend request arrives.")
                        .defaultValue(true)
                        .build());

        public final Setting<Boolean> soundNotifications = sgNotifications.add(new BoolSetting.Builder()
                        .name("sound-notifications")
                        .description("Play a notification sound when a new message or request arrives.")
                        .defaultValue(true)
                        .build());

        public final Setting<Double> soundVolume = sgNotifications.add(new DoubleSetting.Builder()
                        .name("sound-volume")
                        .description("Notification sound volume.")
                        .defaultValue(0.8)
                        .min(0.0)
                        .max(2.0)
                        .sliderRange(0.0, 2.0)
                        .visible(soundNotifications::get)
                        .build());

        public final Setting<Double> soundPitch = sgNotifications.add(new DoubleSetting.Builder()
                        .name("sound-pitch")
                        .description("Notification sound pitch.")
                        .defaultValue(1.1)
                        .min(0.5)
                        .max(2.0)
                        .sliderRange(0.5, 2.0)
                        .visible(soundNotifications::get)
                        .build());

        public final Setting<Boolean> showUnreadHud = sgNotifications.add(new BoolSetting.Builder()
                        .name("show-unread-hud")
                        .description("Display the optional PlumbillerChat Unread Badge HUD element.")
                        .defaultValue(true)
                        .build());

        public final Setting<Boolean> hudOnlyWhenUnread = sgNotifications.add(new BoolSetting.Builder()
                        .name("hud-only-when-unread")
                        .description("Only render the Unread HUD badge when there is at least 1 unread message or request.")
                        .defaultValue(true)
                        .visible(showUnreadHud::get)
                        .build());

        public final Setting<Double> hudScale = sgNotifications.add(new DoubleSetting.Builder()
                        .name("hud-scale")
                        .description("Scale of the PlumbillerChat Unread HUD badge.")
                        .defaultValue(1.0)
                        .min(0.5)
                        .max(2.5)
                        .sliderRange(0.5, 2.5)
                        .visible(showUnreadHud::get)
                        .build());

        // --- Display & Timestamps ---
        public final Setting<Boolean> showTimestamps = sgDisplay.add(new BoolSetting.Builder()
                        .name("show-timestamps")
                        .description("Display message timestamps in the chat log.")
                        .defaultValue(true)
                        .build());

        public final Setting<Boolean> use24HourTime = sgDisplay.add(new BoolSetting.Builder()
                        .name("24-hour-time")
                        .description("Format timestamps in 24-hour clock instead of 12-hour AM/PM.")
                        .defaultValue(true)
                        .visible(showTimestamps::get)
                        .build());

        public final Setting<DateFormatMode> dateFormat = sgDisplay.add(new EnumSetting.Builder<DateFormatMode>()
                        .name("date-format")
                        .description("Date format used for messages older than yesterday.")
                        .defaultValue(DateFormatMode.DD_MM_YYYY)
                        .visible(showTimestamps::get)
                        .build());

        public final Setting<Boolean> showMinecraftAvatars = sgDisplay.add(new BoolSetting.Builder()
                        .name("show-skin-avatars")
                        .description("Render Minecraft player skin heads instead of letter avatars.")
                        .defaultValue(true)
                        .build());

        public final Setting<Boolean> compactMode = sgDisplay.add(new BoolSetting.Builder()
                        .name("compact-mode")
                        .description("Use tighter vertical spacing between messages.")
                        .defaultValue(false)
                        .build());

        public final Setting<Boolean> showKeyFingerprints = sgDisplay.add(new BoolSetting.Builder()
                        .name("show-key-fingerprints")
                        .description("Show E2E RSA key fingerprints and verification status in headers and profiles.")
                        .defaultValue(true)
                        .build());

        public final Setting<Boolean> saveLocalHistory = sgDisplay.add(new BoolSetting.Builder()
                        .name("save-local-history")
                        .description("Persist decrypted message history locally in PlumbillerAddon/PlumbillerChat/.")
                        .defaultValue(true)
                        .build());

        // --- Cryptography ---
        public final Setting<RsaKeySize> rsaKeySize = sgCrypto.add(new EnumSetting.Builder<RsaKeySize>()
                        .name("rsa-key-size")
                        .description("RSA key size generated during first-time setup.")
                        .defaultValue(RsaKeySize.RSA_2048)
                        .build());

        public final Setting<Integer> mouseEntropySamples = sgCrypto.add(new IntSetting.Builder()
                        .name("mouse-entropy-samples")
                        .description("Mouse movement samples collected before generating RSA keys.")
                        .defaultValue(60)
                        .min(20)
                        .max(200)
                        .sliderRange(20, 200)
                        .build());

        // --- Theme & Colors ---
        public final Setting<PlumbillerChatTheme.Preset> themePreset = sgTheme
                        .add(new EnumSetting.Builder<PlumbillerChatTheme.Preset>()
                                        .name("theme-preset")
                                        .description("Visual color theme for the PlumbillerChat screen.")
                                        .defaultValue(PlumbillerChatTheme.Preset.DISCORD_DARK)
                                        .build());

        public final Setting<SettingColor> customRailBg = sgTheme.add(new ColorSetting.Builder()
                        .name("custom-rail-bg")
                        .description("Left icon rail background color.")
                        .defaultValue(new SettingColor(30, 31, 34, 255))
                        .visible(() -> themePreset.get() == PlumbillerChatTheme.Preset.CUSTOM)
                        .build());

        public final Setting<SettingColor> customSidebarBg = sgTheme.add(new ColorSetting.Builder()
                        .name("custom-sidebar-bg")
                        .description("DM sidebar background color.")
                        .defaultValue(new SettingColor(43, 45, 49, 255))
                        .visible(() -> themePreset.get() == PlumbillerChatTheme.Preset.CUSTOM)
                        .build());

        public final Setting<SettingColor> customMainBg = sgTheme.add(new ColorSetting.Builder()
                        .name("custom-main-bg")
                        .description("Main chat panel background color.")
                        .defaultValue(new SettingColor(49, 51, 56, 255))
                        .visible(() -> themePreset.get() == PlumbillerChatTheme.Preset.CUSTOM)
                        .build());

        public final Setting<SettingColor> customHeaderBg = sgTheme.add(new ColorSetting.Builder()
                        .name("custom-header-bg")
                        .description("Top header bar background color.")
                        .defaultValue(new SettingColor(49, 51, 56, 255))
                        .visible(() -> themePreset.get() == PlumbillerChatTheme.Preset.CUSTOM)
                        .build());

        public final Setting<SettingColor> customCardBg = sgTheme.add(new ColorSetting.Builder()
                        .name("custom-card-bg")
                        .description("Cards and list items background color.")
                        .defaultValue(new SettingColor(43, 45, 49, 255))
                        .visible(() -> themePreset.get() == PlumbillerChatTheme.Preset.CUSTOM)
                        .build());

        public final Setting<SettingColor> customInputBg = sgTheme.add(new ColorSetting.Builder()
                        .name("custom-input-bg")
                        .description("Message & search input box background color.")
                        .defaultValue(new SettingColor(56, 58, 64, 255))
                        .visible(() -> themePreset.get() == PlumbillerChatTheme.Preset.CUSTOM)
                        .build());

        public final Setting<SettingColor> customAccent = sgTheme.add(new ColorSetting.Builder()
                        .name("custom-accent")
                        .description("Primary accent color for buttons and active selections.")
                        .defaultValue(new SettingColor(88, 101, 242, 255))
                        .visible(() -> themePreset.get() == PlumbillerChatTheme.Preset.CUSTOM)
                        .build());

        public final Setting<SettingColor> customTextPrimary = sgTheme.add(new ColorSetting.Builder()
                        .name("custom-text-primary")
                        .description("Primary text color.")
                        .defaultValue(new SettingColor(242, 243, 245, 255))
                        .visible(() -> themePreset.get() == PlumbillerChatTheme.Preset.CUSTOM)
                        .build());

        public final Setting<SettingColor> customTextSecondary = sgTheme.add(new ColorSetting.Builder()
                        .name("custom-text-secondary")
                        .description("Secondary/message text color.")
                        .defaultValue(new SettingColor(219, 222, 225, 255))
                        .visible(() -> themePreset.get() == PlumbillerChatTheme.Preset.CUSTOM)
                        .build());

        public final Setting<SettingColor> customOnlineDot = sgTheme.add(new ColorSetting.Builder()
                        .name("custom-online-dot")
                        .description("Online status indicator color.")
                        .defaultValue(new SettingColor(35, 165, 90, 255))
                        .visible(() -> themePreset.get() == PlumbillerChatTheme.Preset.CUSTOM)
                        .build());

        public final Setting<SettingColor> customUnreadBadge = sgTheme.add(new ColorSetting.Builder()
                        .name("custom-unread-badge")
                        .description("Unread count badge color.")
                        .defaultValue(new SettingColor(242, 63, 67, 255))
                        .visible(() -> themePreset.get() == PlumbillerChatTheme.Preset.CUSTOM)
                        .build());

        public final Setting<SettingColor> customMyName = sgTheme.add(new ColorSetting.Builder()
                        .name("custom-my-name")
                        .description("Your username color in chat messages.")
                        .defaultValue(new SettingColor(88, 101, 242, 255))
                        .visible(() -> themePreset.get() == PlumbillerChatTheme.Preset.CUSTOM)
                        .build());

        public final Setting<SettingColor> customOtherName = sgTheme.add(new ColorSetting.Builder()
                        .name("custom-other-name")
                        .description("Other users' username color in chat messages.")
                        .defaultValue(new SettingColor(242, 243, 245, 255))
                        .visible(() -> themePreset.get() == PlumbillerChatTheme.Preset.CUSTOM)
                        .build());

        public PlumbillerChat() {
                super(Main.CATEGORY, "plumbiller-chat",
                                "Opens the PlumbillerChat E2E-encrypted messaging GUI. Chat to other players with PlumbillerPublic. Communication is encrypted, cross-server and for offline players. Basically a Discord in minecraft.");
                PlumbillerChatManager.init();
        }

        @Override
        public WWidget getWidget(GuiTheme theme) {
                WHorizontalList row = theme.horizontalList();
                WButton openChat = row.add(theme.button("Open PlumbillerChat")).expandX().widget();
                openChat.action = () -> PlumbillerChatManager.openChatOrSetup(this);

                WButton backupKey = row.add(theme.button("Backup Key")).widget();
                backupKey.action = () -> {
                        ChatStorage.LocalIdentity id = PlumbillerChatManager.getIdentity();
                        if (id == null) {
                                ChatUtils.warning("No PlumbillerChat RSA identity generated yet.");
                                return;
                        }
                        Path out = ChatStorage.exportIdentityBackup(id);
                        if (out != null) {
                                ChatUtils.info("Exported PlumbillerChat key backup to (highlight)%s(default)",
                                                out.toAbsolutePath());
                        } else {
                                ChatUtils.error("Failed to export PlumbillerChat key backup.");
                        }
                };
                return row;
        }

        @Override
        public void onActivate() {
                PlumbillerChatManager.init();
                PlumbillerChatManager.openChatOrSetup(this);
                toggle(); // Immediately deactivate module toggle state so keybinding works smoothly like
                          // BabelChat
        }
}
