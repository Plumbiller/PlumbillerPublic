package com.Plumbiller.publicaddon.ui;

import com.Plumbiller.publicaddon.chat.AvatarCache;
import com.Plumbiller.publicaddon.chat.ChatCrypto;
import com.Plumbiller.publicaddon.chat.ChatStorage;
import com.Plumbiller.publicaddon.chat.ChatStorage.StoredChat;
import com.Plumbiller.publicaddon.chat.ChatStorage.StoredMessage;
import com.Plumbiller.publicaddon.chat.MapShareCodec;
import com.Plumbiller.publicaddon.chat.MapShareCodec.MapSharePayload;
import com.Plumbiller.publicaddon.chat.MapShareCodec.SharedGridCell;
import com.Plumbiller.publicaddon.chat.MapShareCodec.SharedMapTile;
import com.Plumbiller.publicaddon.chat.PlumbillerChatManager;
import com.Plumbiller.publicaddon.chat.PlumbillerChatManager.DirectoryUser;
import com.Plumbiller.publicaddon.chat.PlumbillerChatManager.GroupInfo;
import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme;
import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme.Palette;
import com.Plumbiller.publicaddon.mapart.MapTagManager;
import com.Plumbiller.publicaddon.mapart.MapTagManager.MapTag;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioCatalog;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioMapEntry;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioRenderUtils;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.Plumbiller.publicaddon.modules.PlumbillerChat;
import com.Plumbiller.publicaddon.modules.PlumbillerChat.AvatarMode;
import com.Plumbiller.publicaddon.modules.PlumbillerChat.PresenceState;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.Plumbiller.publicaddon.compat.CompatScreen;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.mojang.blaze3d.platform.InputConstants;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;


public class PlumbillerChatScreen extends CompatScreen {
    private static final Minecraft mc = Minecraft.getInstance();

    private static final String[] BANNER_SWATCHES = {
            "#5865F2", "#EAB308", "#23A55A", "#F23F43",
            "#FB7185", "#CBA6F7", "#38BDF8", "#1E1F22"
    };

    private final PlumbillerChat module;

    public enum Mode {
        CHAT_VIEW,
        DIRECTORY,
        NEW_GROUP,
        NETWORK_INFO,
        PROFILE_EDIT
    }

    private Mode currentMode = Mode.CHAT_VIEW;
    private StoredChat activeChat = null;
    private StoredMessage replyingTo = null;
    private DirectoryUser inspectedUser = null;

    private EditBox sidebarSearchBox;
    private EditBox inputMsgBox;
    private EditBox directorySearchBox;
    private EditBox groupNameBox;


    private EditBox profileDisplayBox;
    private EditBox profileStatusBox;
    private EditBox profilePronounsBox;
    private EditBox profileBioBox;
    private EditBox profileAvatarValBox;

    private final Set<String> selectedGroupMembers = new HashSet<>();
    private boolean showGroupMembersModal = false;
    private boolean groupModalAddMode = false;
    private int groupModalScrollOffset = 0;


    private MapSharePayload pendingMapShare = null;
    private boolean showMapPickerModal = false;
    private boolean pickerGroupTab = false;
    private int mapPickerScrollOffset = 0;
    private EditBox mapPickerSearchBox;
    private MapStudioCatalog pickerCatalog = null;
    private java.util.concurrent.CompletableFuture<MapStudioCatalog> pickerCatalogFuture = null;
    private MapSharePayload inspectedMapShare = null;
    private int inspectedShareCol = 0;
    private int inspectedShareRow = 0;

    private record CardHit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<CardHit> chatCardHits = new ArrayList<>();
    private final List<CardHit> modalHits = new ArrayList<>();

    private int chatScrollOffset = 0;
    private boolean isDraggingScrollbar = false;
    private double scrollDragStartY = 0;
    private int scrollDragStartOffset = 0;

    private int railScrollOffset = 0;
    private int sidebarScrollOffset = 0;
    private int directoryScrollOffset = 0;
    private int memberListScrollOffset = 0;
    private int profileScrollOffset = 0;

    private List<StoredChat> cachedDirectChats = Collections.emptyList();
    private List<StoredChat> cachedGroupChats = Collections.emptyList();
    private boolean chatsCacheReady = false;

    private boolean lastEnterState = false;
    private boolean suppressInputTypingSignal = false;

    private String bannerToast = null;
    private long bannerToastUntil = 0L;

    private static class ContextMenu {
        int x, y;
        StoredChat targetChat;
        StoredMessage targetMessage;
    }

    private ContextMenu activeContextMenu = null;
    private final AtomicBoolean refreshQueued = new AtomicBoolean(false);

    private final Runnable syncListener = () -> {
        if (mc != null && refreshQueued.compareAndSet(false, true)) {
            mc.execute(() -> {
                refreshQueued.set(false);
                refreshData();
            });
        }
    };

    public PlumbillerChatScreen(PlumbillerChat module) {
        super(Component.literal("PlumbillerChat"));
        this.module = module;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int railWidth() {
        return this.width < 700 ? 54 : 68;
    }

    private int sideWidth() {
        return Mth.clamp((int) (this.width * 0.27), 140, 210);
    }

    private int mainX() {
        return railWidth() + sideWidth();
    }

    private int mainWidth() {
        return Math.max(160, this.width - mainX());
    }

    @Override
    protected void init() {
        super.init();

        PlumbillerChatManager.addListener(syncListener);
        PlumbillerChatManager.setFastSync(true);

        int railW = railWidth();
        int sideW = sideWidth();
        int mainX = railW + sideW;
        int mainW = this.width - mainX;

        this.sidebarSearchBox = new EditBox(this.font, railW + 14, 17, Math.max(60, sideW - 28), 18, Component.literal("Filter"));
        this.sidebarSearchBox.setMaxLength(30);
        this.sidebarSearchBox.setBordered(false);
        this.addRenderableWidget(this.sidebarSearchBox);

        this.inputMsgBox = new EditBox(this.font, mainX + 48, this.height - 41, Math.max(80, mainW - 134), 20, Component.literal("Message"));
        this.inputMsgBox.setMaxLength(1000);
        this.inputMsgBox.setBordered(false);
        this.inputMsgBox.setResponder(text -> {
            if (!suppressInputTypingSignal && currentMode == Mode.CHAT_VIEW && activeChat != null) {
                if (text != null && !text.isBlank()) {
                    PlumbillerChatManager.notifyLocalTyping(activeChat.chatId);
                } else {
                    PlumbillerChatManager.clearLocalTyping(activeChat.chatId);
                }
            }
        });
        this.addRenderableWidget(this.inputMsgBox);

        int boxY = 48 + 56;
        this.directorySearchBox = new EditBox(this.font, mainX + 24, boxY + 5, Math.max(100, mainW - 48), 18, Component.literal("Search Users"));
        this.directorySearchBox.setMaxLength(40);
        this.directorySearchBox.setBordered(false);
        this.addRenderableWidget(this.directorySearchBox);

        this.groupNameBox = new EditBox(this.font, mainX + 24, boxY + 5, Math.max(100, mainW - 48), 18, Component.literal("Group Name"));
        this.groupNameBox.setMaxLength(40);
        this.groupNameBox.setBordered(false);
        this.addRenderableWidget(this.groupNameBox);

        this.profileDisplayBox = new EditBox(this.font, mainX + 24, 100, 180, 16, Component.literal("Display Name"));
        this.profileDisplayBox.setMaxLength(24);
        this.profileDisplayBox.setBordered(false);
        this.addRenderableWidget(this.profileDisplayBox);

        this.profileStatusBox = new EditBox(this.font, mainX + 24, 130, 180, 16, Component.literal("Custom Status"));
        this.profileStatusBox.setMaxLength(60);
        this.profileStatusBox.setBordered(false);
        this.addRenderableWidget(this.profileStatusBox);

        this.profilePronounsBox = new EditBox(this.font, mainX + 24, 160, 180, 16, Component.literal("Pronouns"));
        this.profilePronounsBox.setMaxLength(24);
        this.profilePronounsBox.setBordered(false);
        this.addRenderableWidget(this.profilePronounsBox);

        this.profileBioBox = new EditBox(this.font, mainX + 24, 190, 260, 16, Component.literal("About Me"));
        this.profileBioBox.setMaxLength(240);
        this.profileBioBox.setBordered(false);
        this.addRenderableWidget(this.profileBioBox);

        this.profileAvatarValBox = new EditBox(this.font, mainX + 24, 220, 180, 16, Component.literal("Avatar Value"));
        this.profileAvatarValBox.setMaxLength(32);
        this.profileAvatarValBox.setBordered(false);
        this.addRenderableWidget(this.profileAvatarValBox);

        this.mapPickerSearchBox = new EditBox(this.font, mainX + 40, 100, 180, 16, Component.literal("Search MapArts"));
        this.mapPickerSearchBox.setMaxLength(64);
        this.mapPickerSearchBox.setBordered(false);
        this.addRenderableWidget(this.mapPickerSearchBox);

        loadProfileFieldsFromModule();
        refreshData();
        switchMode(currentMode);
        PlumbillerChatManager.syncNowAsync();
    }

    private void loadProfileFieldsFromModule() {
        if (module == null) return;
        if (profileDisplayBox != null) profileDisplayBox.setValue(module.profileDisplayName.get());
        if (profileStatusBox != null) profileStatusBox.setValue(module.profileCustomStatus.get());
        if (profilePronounsBox != null) profilePronounsBox.setValue(module.profilePronouns.get());
        if (profileBioBox != null) profileBioBox.setValue(module.profileBio.get());
        if (profileAvatarValBox != null) profileAvatarValBox.setValue(module.profileAvatarValue.get());
    }

    @Override
    public void onClose() {
        if (inspectedMapShare != null) {
            inspectedMapShare = null;
            return;
        }
        if (showMapPickerModal) {
            showMapPickerModal = false;
            return;
        }
        if (showGroupMembersModal) {
            showGroupMembersModal = false;
            groupModalAddMode = false;
            return;
        }
        if (inspectedUser != null) {
            inspectedUser = null;
            return;
        }
        if (activeChat != null) {
            PlumbillerChatManager.clearLocalTyping(activeChat.chatId);
        }
        PlumbillerChatManager.removeListener(syncListener);
        PlumbillerChatManager.setFastSync(false);
        PlumbillerChatManager.setActiveChatId(null);
        MapShareCodec.flushPendingTextureReleases(mc);
        super.onClose();
    }

    private void showBanner(String msg) {
        this.bannerToast = msg;
        this.bannerToastUntil = System.currentTimeMillis() + 3500L;
    }

    private void refreshData() {
        List<StoredChat> all = PlumbillerChatManager.getAllChats();
        List<StoredChat> dms = new ArrayList<>();
        List<StoredChat> grps = new ArrayList<>();
        StoredChat found = null;
        for (StoredChat c : all) {
            if ("GROUP".equalsIgnoreCase(c.chatType)) {
                grps.add(c);
            } else if ("DIRECT".equalsIgnoreCase(c.chatType)) {
                dms.add(c);
            }
            if (activeChat != null && Objects.equals(c.chatId, activeChat.chatId)) {
                found = c;
            }
        }
        this.cachedDirectChats = dms;
        this.cachedGroupChats = grps;
        this.chatsCacheReady = true;

        if (found != null) {
            activeChat = found;
        } else {
            if (activeChat != null && "GROUP".equalsIgnoreCase(activeChat.chatType)) {
                String removedName = activeChat.title != null ? activeChat.title : "group";
                showGroupMembersModal = false;
                groupModalAddMode = false;
                replyingTo = null;
                activeContextMenu = null;
                showBanner("Removed from #" + removedName + ".");
            }
            activeChat = !all.isEmpty() ? all.get(0) : null;
        }
        if (inspectedUser != null && inspectedUser.usernameLower != null) {
            DirectoryUser updated = PlumbillerChatManager.findUserByLower(inspectedUser.usernameLower);
            if (updated != null) inspectedUser = updated;
        }
        PlumbillerChatManager.setActiveChatId(
                (currentMode == Mode.CHAT_VIEW && activeChat != null) ? activeChat.chatId : null);
    }

    private void switchMode(Mode mode) {
        this.currentMode = mode;
        this.activeContextMenu = null;
        this.showGroupMembersModal = false;
        this.groupModalAddMode = false;
        this.groupModalScrollOffset = 0;
        this.showMapPickerModal = false;
        this.inspectedMapShare = null;
        this.chatScrollOffset = 0;
        PlumbillerChatManager.setActiveChatId(
                (mode == Mode.CHAT_VIEW && activeChat != null) ? activeChat.chatId : null);

        if (directorySearchBox != null) {
            directorySearchBox.setVisible(mode == Mode.DIRECTORY);
            if (mode == Mode.DIRECTORY) directorySearchBox.setValue("");
        }
        if (inputMsgBox != null) {
            inputMsgBox.setVisible(mode == Mode.CHAT_VIEW && activeChat != null && inspectedUser == null);
        }
        if (groupNameBox != null) {
            groupNameBox.setVisible(mode == Mode.NEW_GROUP);
            if (mode == Mode.NEW_GROUP) groupNameBox.setValue("");
        }
        boolean isProfile = mode == Mode.PROFILE_EDIT && inspectedUser == null;
        if (profileDisplayBox != null) profileDisplayBox.setVisible(isProfile);
        if (profileStatusBox != null) profileStatusBox.setVisible(isProfile);
        if (profilePronounsBox != null) profilePronounsBox.setVisible(isProfile);
        if (profileBioBox != null) profileBioBox.setVisible(isProfile);
        if (profileAvatarValBox != null) {
            profileAvatarValBox.setVisible(isProfile && module != null && module.profileAvatarMode.get() != AvatarMode.MC_SKIN);
        }

        if (mode == Mode.PROFILE_EDIT) {
            loadProfileFieldsFromModule();
        } else if (mode == Mode.DIRECTORY && directorySearchBox != null) {
            this.setFocused(directorySearchBox);
        } else if (mode == Mode.NEW_GROUP) {
            selectedGroupMembers.clear();
            if (groupNameBox != null) this.setFocused(groupNameBox);
        } else if (mode == Mode.CHAT_VIEW && inputMsgBox != null) {
            this.setFocused(inputMsgBox);
        }
    }

    private void syncTextFieldVisibility() {
        boolean modalBlocking = inspectedUser != null || showGroupMembersModal
                || showMapPickerModal || inspectedMapShare != null;
        if (inputMsgBox != null) {
            inputMsgBox.setVisible(currentMode == Mode.CHAT_VIEW && activeChat != null && !modalBlocking);
        }
        if (mapPickerSearchBox != null) {
            mapPickerSearchBox.setVisible(showMapPickerModal && inspectedUser == null && inspectedMapShare == null);
            mapPickerSearchBox.setEditable(mapPickerSearchBox.visible);
        }
        if (directorySearchBox != null) {
            directorySearchBox.setVisible(currentMode == Mode.DIRECTORY && !modalBlocking);
        }
        if (groupNameBox != null) {
            groupNameBox.setVisible(currentMode == Mode.NEW_GROUP && !modalBlocking);
        }
        boolean isProfile = currentMode == Mode.PROFILE_EDIT && !modalBlocking;
        if (profileDisplayBox != null) profileDisplayBox.setVisible(isProfile);
        if (profileStatusBox != null) profileStatusBox.setVisible(isProfile);
        if (profilePronounsBox != null) profilePronounsBox.setVisible(isProfile);
        if (profileBioBox != null) profileBioBox.setVisible(isProfile);
        if (profileAvatarValBox != null) {
            profileAvatarValBox.setVisible(isProfile && module != null && module.profileAvatarMode.get() != AvatarMode.MC_SKIN);
        }
    }

    private List<StoredChat> getGroupChats() {
        if (!chatsCacheReady) {
            refreshData();
        }
        return cachedGroupChats;
    }

    private List<StoredChat> getDirectChats() {
        if (!chatsCacheReady) {
            refreshData();
        }
        return cachedDirectChats;
    }

    private static MapSharePayload getSharePayloadCached(StoredMessage msg) {
        if (msg == null || msg.mapShareJson == null || msg.mapShareJson.isBlank()) {
            return null;
        }
        if (!msg.sharePayloadChecked) {
            msg.cachedSharePayload = MapShareCodec.fromJson(msg.mapShareJson);
            msg.sharePayloadChecked = true;
        }
        return msg.cachedSharePayload;
    }

    private List<DirectoryUser> getFilteredDirectory() {
        String q = directorySearchBox != null ? directorySearchBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
        ChatStorage.LocalIdentity me = PlumbillerChatManager.getIdentity();
        String myLower = me != null ? me.usernameLower : "";

        List<DirectoryUser> out = new ArrayList<>();
        for (DirectoryUser u : PlumbillerChatManager.getDirectory()) {
            if (u.usernameLower == null || u.usernameLower.equals(myLower)) continue;
            if (q.isEmpty() || u.usernameLower.contains(q)
                    || (u.displayName != null && u.displayName.toLowerCase(Locale.ROOT).contains(q))
                    || (u.currentServer != null && u.currentServer.toLowerCase(Locale.ROOT).contains(q))) {
                out.add(u);
            }
        }
        out.sort((a, b) -> {
            int ra = PlumbillerChatManager.hasIncomingRequestFrom(a.usernameLower) ? 0
                    : (PlumbillerChatManager.isFriend(a.usernameLower) ? 1 : 2);
            int rb = PlumbillerChatManager.hasIncomingRequestFrom(b.usernameLower) ? 0
                    : (PlumbillerChatManager.isFriend(b.usernameLower) ? 1 : 2);
            if (ra != rb) return Integer.compare(ra, rb);
            if (a.online != b.online) return a.online ? -1 : 1;
            return a.usernameLower.compareTo(b.usernameLower);
        });
        return out;
    }

    private int getMessageHeight(StoredMessage msg, int maxTextW) {
        boolean compact = module != null && module.compactMode.get();
        String body = msg != null && msg.content != null ? msg.content : "";
        List<FormattedCharSequence> lines = this.font.split(Component.literal(body), Math.max(40, maxTextW));
        int lineH = compact ? 10 : 12;
        int replyExtra = (msg != null && msg.replyToPreview != null) ? 12 : 0;
        int mapCardExtra = getSharePayloadCached(msg) != null ? 116 : 0;
        int base = compact ? 16 : 20;
        return base + replyExtra + mapCardExtra + (Math.max(1, lines.size()) * lineH);
    }

    private int drawWrappedLines(CompatGraphics ctx, String text, int x, int y, int maxWidth, int lineHeight, int color) {
        if (text == null || text.isEmpty()) return 0;
        List<FormattedCharSequence> lines = this.font.split(Component.literal(text), Math.max(40, maxWidth));
        int curY = y;
        for (FormattedCharSequence line : lines) {
            ctx.drawString(this.font, line, x, curY, color, false);
            curY += lineHeight;
        }
        return lines.size() * lineHeight;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (verticalAmount == 0) return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        int pixels = (int) Math.copySign(Math.max(1, Math.round(Math.abs(verticalAmount) * 24)), verticalAmount);
        if (showMapPickerModal) {
            this.mapPickerScrollOffset = Math.max(0, this.mapPickerScrollOffset - pixels);
            return true;
        }
        if (showGroupMembersModal) {
            this.groupModalScrollOffset = Math.max(0, this.groupModalScrollOffset - pixels);
            return true;
        }
        if (inspectedMapShare != null) {
            return true;
        }
        int railW = railWidth();
        int sideW = sideWidth();
        int sideX2 = railW + sideW;
        int mainX = sideX2;
        int mainW = this.width - mainX;

        int btnSize = railW < 60 ? 38 : 46;
        int railListY1 = 42 + 3 * btnSize;
        int railListY2 = this.height - btnSize - 14;
        if (mouseX >= 0 && mouseX <= railW && mouseY >= railListY1 && mouseY <= railListY2) {
            this.railScrollOffset -= pixels;
            return true;
        }

        int dmListY1 = 68;
        int dmListY2 = this.height - 52;
        if (mouseX >= railW && mouseX <= sideX2 && mouseY >= dmListY1 && mouseY <= dmListY2) {
            this.sidebarScrollOffset -= pixels;
            return true;
        }

        int logY1 = 52;
        int extraBars = (replyingTo != null ? 20 : 0) + (pendingMapShare != null ? 22 : 0);
        int logY2 = this.height - 66 - extraBars;
        if (currentMode == Mode.CHAT_VIEW && mouseX >= mainX && mouseX <= mainX + mainW && mouseY >= logY1 && mouseY <= logY2) {
            if (activeChat != null && !PlumbillerChatManager.getMessagesSnapshot(activeChat.chatId).isEmpty()) {
                this.chatScrollOffset += pixels;
                return true;
            }
        }

        if (currentMode == Mode.DIRECTORY && mouseX >= mainX && mouseX <= mainX + mainW) {
            this.directoryScrollOffset -= pixels;
            return true;
        }

        if (currentMode == Mode.NEW_GROUP && mouseX >= mainX && mouseX <= mainX + mainW) {
            this.memberListScrollOffset -= pixels;
            return true;
        }

        if (currentMode == Mode.PROFILE_EDIT && mouseX >= mainX && mouseX <= mainX + mainW) {
            this.profileScrollOffset -= pixels;
            return true;
        }

        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    protected void renderCompat(CompatGraphics context, int mouseX, int mouseY, float delta) {
        MapShareCodec.flushPendingTextureReleases(mc);
        if (pickerCatalogFuture != null && pickerCatalogFuture.isDone()) {
            var done = pickerCatalogFuture;
            pickerCatalogFuture = null;
            try {
                pickerCatalog = done.get();
            } catch (Exception ignored) {
            }
        }
        syncTextFieldVisibility();
        handleMouseInput(mouseX, mouseY);
        handleKeyboardInput();

        chatCardHits.clear();
        modalHits.clear();

        Palette pal = PlumbillerChatTheme.resolve(module);
        boolean useSkin = module == null || module.showMinecraftAvatars.get();

        int screenW = this.width;
        int screenH = this.height;
        int railW = railWidth();
        int sideW = sideWidth();
        int sideX2 = railW + sideW;
        int mainX = sideX2;
        int mainW = screenW - mainX;

        if (sidebarSearchBox != null) {
            sidebarSearchBox.setX(railW + 14);
            sidebarSearchBox.setY(17);
            sidebarSearchBox.setWidth(Math.max(40, sideW - 28));
        }
        if (inputMsgBox != null) {
            inputMsgBox.setX(mainX + 48);
            inputMsgBox.setY(screenH - 41);
            inputMsgBox.setWidth(Math.max(60, mainW - 134));
        }
        int fieldY = 48 + 58;
        if (directorySearchBox != null) {
            directorySearchBox.setX(mainX + 22);
            directorySearchBox.setY(fieldY);
            directorySearchBox.setWidth(Math.max(80, Math.min(340, mainW - 44)));
        }
        if (groupNameBox != null) {
            groupNameBox.setX(mainX + 24);
            groupNameBox.setY(fieldY);
            groupNameBox.setWidth(Math.max(80, Math.min(340, mainW - 48)));
        }

        context.fill(0, 0, railW, screenH, pal.railBg);
        context.fill(railW, 0, sideX2, screenH, pal.sidebarBg);
        context.fill(sideX2 - 1, 0, sideX2, screenH, pal.divider);
        context.fill(mainX, 0, screenW, screenH, pal.mainBg);

        renderLeftRail(context, pal, railW, screenH, mouseX, mouseY);
        renderSidebar(context, pal, useSkin, railW, sideW, sideX2, screenH, mouseX, mouseY);
        renderMainPanel(context, pal, useSkin, mainX, mainW, screenW, screenH, mouseX, mouseY);

        if (showGroupMembersModal && activeChat != null && "GROUP".equalsIgnoreCase(activeChat.chatType)) {
            renderGroupMembersModal(context, pal, useSkin, mainX, 48, mainW, screenH, mouseX, mouseY);
        }
        if (showMapPickerModal && inspectedUser == null && inspectedMapShare == null) {
            renderMapPickerModal(context, pal, mainX, 48, mainW, screenH, mouseX, mouseY);
        }
        if (inspectedMapShare != null && inspectedUser == null) {
            renderInspectedShareModal(context, pal, mainX, 48, mainW, screenH, mouseX, mouseY);
        }
        if (inspectedUser != null) {
            renderUserProfileModal(context, pal, useSkin, inspectedUser, mainX, 48, mainW, screenH, mouseX, mouseY);
        }
        if (activeContextMenu != null) {
            renderContextMenuOverlay(context, pal, mouseX, mouseY);
        }
        if (bannerToast != null && System.currentTimeMillis() < bannerToastUntil) {
            String clipped = this.font.plainSubstrByWidth(bannerToast, Math.max(80, mainW - 32));
            int bw = this.font.width(clipped) + 20;
            int bx = mainX + (mainW - bw) / 2;
            int by = 54;
            context.fill(bx, by, bx + bw, by + 20, pal.accent);
            context.drawString(this.font, clipped, bx + 10, by + 6, 0xFFFFFFFF, false);
        }

        renderSuper(context, mouseX, mouseY, delta);
    }

    private void renderLeftRail(CompatGraphics ctx, Palette pal, int railW, int screenH, int mouseX, int mouseY) {
        int btnSize = railW < 60 ? 38 : 46;
        int btnX = (railW - btnSize) / 2;

        int logoY = 10;
        boolean hLogo = mouseX >= btnX && mouseX <= btnX + btnSize && mouseY >= logoY && mouseY <= logoY + btnSize;
        boolean netActive = currentMode == Mode.NETWORK_INFO;
        ctx.fill(btnX, logoY, btnX + btnSize, logoY + btnSize, netActive ? pal.accent : (hLogo ? pal.accentHover : pal.accent));
        String logoTxt = railW < 60 ? "PC" : "PCHAT";
        int ltw = this.font.width(logoTxt);
        ctx.drawString(this.font, logoTxt, btnX + (btnSize - ltw) / 2, logoY + (btnSize - 8) / 2, 0xFFFFFFFF, false);
        if (netActive) ctx.fill(0, logoY + 8, 3, logoY + btnSize - 8, 0xFFFFFFFF);

        ctx.fill(btnX + 4, logoY + btnSize + 5, btnX + btnSize - 4, logoY + btnSize + 6, pal.sidebarBg);

        int dmBtnY = logoY + btnSize + 12;
        boolean hDm = mouseX >= btnX && mouseX <= btnX + btnSize && mouseY >= dmBtnY && mouseY <= dmBtnY + btnSize;
        boolean dmActive = currentMode == Mode.CHAT_VIEW && activeChat != null && "DIRECT".equalsIgnoreCase(activeChat.chatType);
        ctx.fill(btnX, dmBtnY, btnX + btnSize, dmBtnY + btnSize, dmActive ? pal.accent : (hDm ? pal.cardHoverBg : pal.cardBg));
        int dmw = this.font.width("DM");
        ctx.drawString(this.font, "DM", btnX + (btnSize - dmw) / 2, dmBtnY + (btnSize - 8) / 2, pal.textPrimary, false);
        if (dmActive) ctx.fill(0, dmBtnY + 8, 3, dmBtnY + btnSize - 8, 0xFFFFFFFF);

        int totalDmUnread = 0;
        for (StoredChat d : getDirectChats()) totalDmUnread += d.unreadCount;
        drawBadge(ctx, pal, btnX + btnSize - 12, dmBtnY - 2, totalDmUnread);

        int dirBtnY = dmBtnY + btnSize + 8;
        boolean hDir = mouseX >= btnX && mouseX <= btnX + btnSize && mouseY >= dirBtnY && mouseY <= dirBtnY + btnSize;
        boolean dirActive = currentMode == Mode.DIRECTORY;
        ctx.fill(btnX, dirBtnY, btnX + btnSize, dirBtnY + btnSize, dirActive ? pal.accent : (hDir ? pal.cardHoverBg : pal.cardBg));
        String usrTxt = railW < 60 ? "USR" : "USERS";
        int usw = this.font.width(usrTxt);
        ctx.drawString(this.font, usrTxt, btnX + (btnSize - usw) / 2, dirBtnY + (btnSize - 8) / 2, pal.textPrimary, false);
        if (dirActive) ctx.fill(0, dirBtnY + 8, 3, dirBtnY + btnSize - 8, 0xFFFFFFFF);

        drawBadge(ctx, pal, btnX + btnSize - 12, dirBtnY - 2, PlumbillerChatManager.getPendingRequestCount());

        int divY = dirBtnY + btnSize + 6;
        ctx.fill(btnX + 4, divY, btnX + btnSize - 4, divY + 1, pal.sidebarBg);

        List<StoredChat> groupChats = getGroupChats();
        int railListY1 = divY + 6;
        int railListY2 = screenH - btnSize - 14;
        int visibleRailH = Math.max(0, railListY2 - railListY1);
        int itemPillH = btnSize + 6;
        int maxRailScroll = Math.max(0, groupChats.size() * itemPillH - visibleRailH);
        railScrollOffset = Mth.clamp(railScrollOffset, 0, maxRailScroll);

        ctx.enableScissor(0, railListY1, railW, railListY2);
        for (int i = 0; i < groupChats.size(); i++) {
            StoredChat grp = groupChats.get(i);
            int gy = railListY1 + i * itemPillH - railScrollOffset;
            int gy2 = gy + btnSize;
            if (gy2 >= railListY1 && gy <= railListY2) {
                boolean selected = activeChat != null && Objects.equals(activeChat.chatId, grp.chatId) && currentMode == Mode.CHAT_VIEW;
                boolean hover = mouseX >= btnX && mouseX <= btnX + btnSize && mouseY >= gy && mouseY <= gy2;
                ctx.fill(btnX, gy, btnX + btnSize, gy2, selected ? pal.accent : (hover ? pal.cardHoverBg : pal.cardBg));

                String gTitle = grp.title != null ? grp.title : "G";
                String gInitial = gTitle.isEmpty() ? "G" : gTitle.substring(0, Math.min(2, gTitle.length())).toUpperCase(Locale.ROOT);
                int tw = this.font.width(gInitial);
                ctx.drawString(this.font, gInitial, btnX + (btnSize - tw) / 2, gy + (btnSize - 8) / 2, pal.textPrimary, false);
                if (selected) ctx.fill(0, gy + 8, 3, gy2 - 8, 0xFFFFFFFF);
                drawBadge(ctx, pal, btnX + btnSize - 12, gy - 2, grp.unreadCount);
            }
        }
        ctx.disableScissor();

        int plusBtnY = screenH - btnSize - 8;
        boolean hPlus = mouseX >= btnX && mouseX <= btnX + btnSize && mouseY >= plusBtnY && mouseY <= plusBtnY + btnSize;
        boolean newGrp = currentMode == Mode.NEW_GROUP;
        ctx.fill(btnX, plusBtnY, btnX + btnSize, plusBtnY + btnSize, newGrp || hPlus ? pal.success : pal.cardBg);
        int pw = this.font.width("+");
        ctx.drawString(this.font, "+", btnX + (btnSize - pw) / 2, plusBtnY + (btnSize - 8) / 2, newGrp || hPlus ? 0xFFFFFFFF : pal.success, false);
    }

    private void drawBadge(CompatGraphics ctx, Palette pal, int x, int y, int count) {
        if (count <= 0) return;
        String badge = count > 99 ? "99+" : String.valueOf(count);
        int bw = this.font.width(badge) + 6;
        ctx.fill(x, y, x + bw, y + 13, pal.unreadBadge);
        ctx.drawString(this.font, badge, x + 3, y + 3, 0xFFFFFFFF, false);
    }

    private void renderSidebar(CompatGraphics ctx, Palette pal, boolean useSkin, int railW, int sideW, int sideX2, int screenH, int mouseX, int mouseY) {
        int sideSearchY = 11;
        int sideSearchH = 26;
        ctx.fill(railW + 10, sideSearchY, sideX2 - 10, sideSearchY + sideSearchH, pal.railBg);
        if (sidebarSearchBox != null && !sidebarSearchBox.isFocused() && sidebarSearchBox.getValue().isEmpty()) {
            ctx.drawString(this.font, this.font.plainSubstrByWidth("Filter DMs...", sideW - 30), railW + 16, sideSearchY + 9, pal.textMuted, false);
        }

        int dmSectionY = 48;
        ctx.drawString(this.font, "DIRECT MESSAGES", railW + 12, dmSectionY + 2, pal.textMuted, false);
        boolean hPlusDm = mouseX >= sideX2 - 26 && mouseX <= sideX2 - 10 && mouseY >= dmSectionY - 2 && mouseY <= dmSectionY + 14;
        ctx.drawString(this.font, "+", sideX2 - 22, dmSectionY, hPlusDm ? pal.textPrimary : pal.textMuted, false);

        String filterQ = sidebarSearchBox != null ? sidebarSearchBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
        List<StoredChat> filteredDms = new ArrayList<>();
        for (StoredChat c : getDirectChats()) {
            String t = c.title != null ? c.title.toLowerCase(Locale.ROOT) : "";
            DirectoryUser peer = PlumbillerChatManager.findUserByLower(c.otherUsernameLower);
            String disp = peer != null && peer.displayName != null ? peer.displayName.toLowerCase(Locale.ROOT) : "";
            if (filterQ.isEmpty() || t.contains(filterQ) || disp.contains(filterQ)) {
                filteredDms.add(c);
            }
        }

        int dmListY1 = 68;
        int profileBarH = 52;
        int dmListY2 = screenH - profileBarH;
        int visibleDmH = Math.max(0, dmListY2 - dmListY1);
        int chatItemH = 40;
        int totalDmH = filteredDms.size() * chatItemH;
        int maxSidebarScroll = Math.max(0, totalDmH - visibleDmH);
        sidebarScrollOffset = Mth.clamp(sidebarScrollOffset, 0, maxSidebarScroll);

        ctx.enableScissor(railW + 4, dmListY1, sideX2 - 4, dmListY2);
        for (int i = 0; i < filteredDms.size(); i++) {
            StoredChat chat = filteredDms.get(i);
            int cy1 = dmListY1 + i * chatItemH - sidebarScrollOffset;
            int cy2 = cy1 + chatItemH - 4;
            if (cy2 >= dmListY1 && cy1 <= dmListY2) {
                boolean selected = activeChat != null && Objects.equals(activeChat.chatId, chat.chatId) && currentMode == Mode.CHAT_VIEW;
                boolean hover = mouseX >= railW + 6 && mouseX <= sideX2 - 6 && mouseY >= cy1 && mouseY <= cy2;
                ctx.fill(railW + 6, cy1, sideX2 - 6, cy2, selected ? pal.cardSelectedBg : (hover ? pal.cardHoverBg : pal.sidebarBg));

                DirectoryUser peer = PlumbillerChatManager.findUserByLower(chat.otherUsernameLower);
                String displayTitle = peer != null ? peer.getDisplayLabel() : (chat.title != null ? chat.title : "Friend");

                int avX = railW + 12;
                int avY = cy1 + 3;
                AvatarCache.drawAvatar(ctx, this.font, peer != null ? peer.username : displayTitle,
                        peer != null ? peer.avatarMode : "MC_SKIN", peer != null ? peer.avatarValue : null,
                        avX, avY, 30, selected ? pal.accent : pal.cardHoverBg, useSkin);

                String pState = peer != null ? peer.presenceState : "OFFLINE";
                int dotCol = PlumbillerChatManager.getStatusColor(pState, pal);
                ctx.fill(avX + 22, avY + 22, avX + 30, avY + 30, pal.profileBarBg);
                ctx.fill(avX + 23, avY + 23, avX + 29, avY + 29, dotCol);

                int badgeW = chat.unreadCount > 0 ? (this.font.width(String.valueOf(chat.unreadCount)) + 14) : 0;
                int textAvail = Math.max(40, sideW - 56 - badgeW);
                ctx.drawString(this.font, this.font.plainSubstrByWidth(displayTitle, textAvail),
                        railW + 48, cy1 + 6, selected ? pal.textPrimary : pal.textSecondary, false);

                String sub;
                if (peer != null && peer.online) {
                    if (peer.customStatus != null && !peer.customStatus.isBlank()) {
                        sub = peer.customStatus;
                    } else if (peer.currentServer != null && !peer.currentServer.isEmpty()) {
                        sub = peer.currentServer;
                    } else {
                        sub = PlumbillerChatManager.getStatusLabel(pState);
                    }
                } else {
                    sub = "Offline";
                }
                ctx.drawString(this.font, this.font.plainSubstrByWidth(sub, textAvail),
                        railW + 48, cy1 + 20, peer != null && peer.online ? dotCol : pal.textMuted, false);

                if (chat.unreadCount > 0) {
                    String badge = String.valueOf(chat.unreadCount);
                    int bw = this.font.width(badge) + 8;
                    int bx = sideX2 - 12 - bw;
                    ctx.fill(bx, cy1 + 10, bx + bw, cy1 + 24, pal.unreadBadge);
                    ctx.drawString(this.font, badge, bx + 4, cy1 + 13, 0xFFFFFFFF, false);
                }
            }
        }
        ctx.disableScissor();

        if (maxSidebarScroll > 0) {
            int trackX = sideX2 - 5;
            int thumbH = Math.max(16, (visibleDmH * visibleDmH) / Math.max(1, totalDmH));
            int thumbY = dmListY1 + (int) (((double) sidebarScrollOffset / maxSidebarScroll) * (visibleDmH - thumbH));
            ctx.fill(trackX, dmListY1, trackX + 3, dmListY2, pal.railBg);
            ctx.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, pal.textMuted);
        }


        int profileY1 = screenH - profileBarH;
        boolean hProfile = mouseX >= railW && mouseX <= sideX2 && mouseY >= profileY1 && mouseY <= screenH;
        ctx.fill(railW, profileY1, sideX2, screenH, currentMode == Mode.PROFILE_EDIT ? pal.cardSelectedBg : (hProfile ? pal.cardHoverBg : pal.profileBarBg));
        ctx.fill(railW, profileY1, sideX2, profileY1 + 1, pal.divider);

        ChatStorage.LocalIdentity me = PlumbillerChatManager.getIdentity();
        String myUser = me != null ? me.username : "Unconfigured";
        String myLabel = (module != null && !module.profileDisplayName.get().isBlank()) ? module.profileDisplayName.get().trim() : myUser;
        String myAvatarMode = module != null ? module.profileAvatarMode.get().getApiValue() : "MC_SKIN";
        String myAvatarVal = module != null ? module.profileAvatarValue.get() : null;
        AvatarCache.drawAvatar(ctx, this.font, myUser, myAvatarMode, myAvatarVal, railW + 10, profileY1 + 11, 30, pal.accent, useSkin);

        String myPresence = module != null ? module.presenceState.get().getApiValue() : "ONLINE";
        int myDotCol = PlumbillerChatManager.getStatusColor(myPresence, pal);
        ctx.fill(railW + 32, profileY1 + 33, railW + 40, profileY1 + 41, pal.profileBarBg);
        ctx.fill(railW + 33, profileY1 + 34, railW + 39, profileY1 + 40, myDotCol);

        ctx.drawString(this.font, this.font.plainSubstrByWidth(myLabel, sideW - 72), railW + 46, profileY1 + 12, pal.textPrimary, false);
        String subLine = (module != null && !module.profileCustomStatus.get().isBlank())
                ? module.profileCustomStatus.get().trim()
                : PlumbillerChatManager.getStatusLabel(myPresence);
        ctx.drawString(this.font, this.font.plainSubstrByWidth(subLine, sideW - 72), railW + 46, profileY1 + 26, myDotCol, false);

        ctx.drawString(this.font, "✎", sideX2 - 18, profileY1 + 20, hProfile ? pal.textPrimary : pal.textMuted, false);
    }

    private void renderMainPanel(CompatGraphics ctx, Palette pal, boolean useSkin, int mainX, int mainW, int screenW, int screenH, int mouseX, int mouseY) {
        int headerH = 48;
        ctx.fill(mainX, 0, screenW, headerH, pal.headerBg);
        ctx.fill(mainX, headerH - 1, screenW, headerH, pal.divider);

        int headerBtnY = 12;
        int headerBtnH = 24;
        int closeBtnW = 28;
        int grpBtnW = 58;
        int usersBtnW = 48;
        int membersBtnW = 58;
        boolean showMembersBtn = currentMode == Mode.CHAT_VIEW && activeChat != null
                && "GROUP".equalsIgnoreCase(activeChat.chatType);
        int closeBtnX = screenW - 12 - closeBtnW;
        int grpBtnX = closeBtnX - 6 - grpBtnW;
        int usersBtnX = grpBtnX - 6 - usersBtnW;
        int membersBtnX = usersBtnX - 6 - membersBtnW;

        String prefix = "";
        String title = "PlumbillerChat";
        String headerSub = null;

        if (currentMode == Mode.CHAT_VIEW) {
            if (activeChat != null) {
                boolean isGroup = "GROUP".equalsIgnoreCase(activeChat.chatType);
                prefix = isGroup ? "# " : "@ ";
                if (!isGroup) {
                    DirectoryUser peer = PlumbillerChatManager.findUserByLower(activeChat.otherUsernameLower);
                    title = peer != null ? peer.getDisplayLabel() : (activeChat.title != null ? activeChat.title : "Chat");
                    if (peer != null) {
                        if (peer.keyChangedWarning) {
                            headerSub = "⚠ KEY CHANGED (click for profile)";
                        } else if (peer.customStatus != null && !peer.customStatus.isBlank()) {
                            headerSub = peer.customStatus + (peer.online && peer.currentServer != null ? (" • " + peer.currentServer) : "");
                        } else if (module == null || module.showKeyFingerprints.get()) {
                            headerSub = (peer.online && peer.currentServer != null)
                                    ? (peer.currentServer + " | Click for profile")
                                    : (PlumbillerChatManager.getStatusLabel(peer.presenceState) + " | Click for profile");
                        }
                    }
                } else {
                    title = activeChat.title != null ? activeChat.title : "Group";
                    GroupInfo grp = PlumbillerChatManager.getGroupById(activeChat.chatId);
                    int cnt = grp != null ? grp.members.size() : 0;
                    headerSub = cnt + " members (click title)";
                }
            } else {
                title = "Select or Add a Friend";
            }
        } else if (currentMode == Mode.DIRECTORY) {
            title = "Directory & Friends";
        } else if (currentMode == Mode.NEW_GROUP) {
            title = "New Encrypted Group";
        } else if (currentMode == Mode.PROFILE_EDIT) {
            title = "Customize My Profile";
        } else if (currentMode == Mode.NETWORK_INFO) {
            title = "Profile & Relay";
        }

        int maxTitleW = Math.max(40, (showMembersBtn ? membersBtnX : usersBtnX) - (mainX + 16) - 10);
        String clippedTitle = this.font.plainSubstrByWidth(prefix + title, maxTitleW);
        int titleY = headerSub != null ? 10 : 19;
        ctx.drawString(this.font, clippedTitle, mainX + 16, titleY, pal.textPrimary, false);
        if (headerSub != null) {
            int subCol = headerSub.startsWith("⚠") ? pal.warning : pal.textMuted;
            ctx.drawString(this.font, this.font.plainSubstrByWidth(headerSub, maxTitleW), mainX + 16, 26, subCol, false);
        }

        if (showMembersBtn) {
            boolean hMem = mouseX >= membersBtnX && mouseX <= membersBtnX + membersBtnW
                    && mouseY >= headerBtnY && mouseY <= headerBtnY + headerBtnH;
            ctx.fill(membersBtnX, headerBtnY, membersBtnX + membersBtnW, headerBtnY + headerBtnH,
                    (hMem || showGroupMembersModal) ? pal.accent : pal.cardBg);
            int mw = this.font.width("Members");
            ctx.drawString(this.font, "Members", membersBtnX + (membersBtnW - mw) / 2, headerBtnY + 8, 0xFFFFFFFF, false);
        }

        boolean hUsers = mouseX >= usersBtnX && mouseX <= usersBtnX + usersBtnW && mouseY >= headerBtnY && mouseY <= headerBtnY + headerBtnH;
        ctx.fill(usersBtnX, headerBtnY, usersBtnX + usersBtnW, headerBtnY + headerBtnH, (hUsers || currentMode == Mode.DIRECTORY) ? pal.accent : pal.cardBg);
        int uw = this.font.width("Users");
        ctx.drawString(this.font, "Users", usersBtnX + (usersBtnW - uw) / 2, headerBtnY + 8, 0xFFFFFFFF, false);

        boolean hGrp = mouseX >= grpBtnX && mouseX <= grpBtnX + grpBtnW && mouseY >= headerBtnY && mouseY <= headerBtnY + headerBtnH;
        ctx.fill(grpBtnX, headerBtnY, grpBtnX + grpBtnW, headerBtnY + headerBtnH, (hGrp || currentMode == Mode.NEW_GROUP) ? pal.accent : pal.cardBg);
        int gw = this.font.width("+ Group");
        ctx.drawString(this.font, "+ Group", grpBtnX + (grpBtnW - gw) / 2, headerBtnY + 8, 0xFFFFFFFF, false);

        boolean hClose = mouseX >= closeBtnX && mouseX <= closeBtnX + closeBtnW && mouseY >= headerBtnY && mouseY <= headerBtnY + headerBtnH;
        ctx.fill(closeBtnX, headerBtnY, closeBtnX + closeBtnW, headerBtnY + headerBtnH, hClose ? pal.danger : pal.cardBg);
        int cw = this.font.width("✕");
        ctx.drawString(this.font, "✕", closeBtnX + (closeBtnW - cw) / 2, headerBtnY + 8, 0xFFFFFFFF, false);

        if (currentMode == Mode.CHAT_VIEW) {
            renderChatView(ctx, pal, useSkin, mainX, headerH, mainW, screenH, mouseX, mouseY);
        } else if (currentMode == Mode.DIRECTORY) {
            renderDirectoryView(ctx, pal, useSkin, mainX, headerH, mainW, screenH, mouseX, mouseY);
        } else if (currentMode == Mode.NEW_GROUP) {
            renderNewGroupView(ctx, pal, mainX, headerH, mainW, screenH, mouseX, mouseY);
        } else if (currentMode == Mode.PROFILE_EDIT) {
            renderProfileEditorView(ctx, pal, useSkin, mainX, headerH, mainW, screenH, mouseX, mouseY);
        } else {
            renderNetworkInfoView(ctx, pal, mainX, headerH, mainW, screenH, mouseX, mouseY);
        }
    }

    private void renderChatView(CompatGraphics ctx, Palette pal, boolean useSkin, int mainX, int mainY, int mainW, int screenH, int mouseX, int mouseY) {
        if (activeChat == null) {
            int padX = mainX + 20;
            int maxW = Math.max(80, mainW - 40);
            int y = mainY + 28;
            y += drawWrappedLines(ctx, "No conversation selected.", padX, y, maxW, 13, pal.textPrimary) + 6;
            y += drawWrappedLines(ctx, "Click 'Users' in the top bar (or USERS on the left) to see everyone on PlumbillerChat and send a friend request.", padX, y, maxW, 13, pal.textSecondary) + 10;

            int btnW = Math.min(180, maxW);
            boolean hOpenUsers = mouseX >= padX && mouseX <= padX + btnW && mouseY >= y && mouseY <= y + 26;
            ctx.fill(padX, y, padX + btnW, y + 26, hOpenUsers ? pal.accentHover : pal.accent);
            String label = "Open Users Directory";
            int lw = this.font.width(label);
            ctx.drawString(this.font, label, padX + (btnW - lw) / 2, y + 9, 0xFFFFFFFF, false);
            return;
        }

        int topOffset = 4;
        if ("DIRECT".equalsIgnoreCase(activeChat.chatType)) {
            DirectoryUser peer = PlumbillerChatManager.findUserByLower(activeChat.otherUsernameLower);
            if (PlumbillerChatManager.isBlocked(activeChat.otherUsernameLower)) {
                ctx.fill(mainX + 16, mainY + 6, mainX + mainW - 16, mainY + 28, pal.danger);
                ctx.drawString(this.font,
                        this.font.plainSubstrByWidth("You have blocked this user.", mainW - 120),
                        mainX + 24, mainY + 13, 0xFFFFFFFF, false);
                int unblkX = mainX + mainW - 92;
                ctx.fill(unblkX, mainY + 9, unblkX + 68, mainY + 25, pal.railBg);
                ctx.drawString(this.font, "Unblock", unblkX + 14, mainY + 13, 0xFFFFFFFF, false);
                topOffset = 34;
            } else if (peer != null && peer.keyChangedWarning) {
                ctx.fill(mainX + 16, mainY + 6, mainX + mainW - 16, mainY + 28, pal.warning);
                ctx.drawString(this.font, this.font.plainSubstrByWidth("⚠ " + peer.username + "'s RSA key changed!", mainW - 120),
                        mainX + 24, mainY + 13, 0xFF111111, false);
                int trustX = mainX + mainW - 92;
                ctx.fill(trustX, mainY + 9, trustX + 68, mainY + 25, pal.railBg);
                ctx.drawString(this.font, "Trust Key", trustX + 9, mainY + 13, 0xFFFFFFFF, false);
                topOffset = 34;
            }
        }

        List<String> typers = (module == null || module.showTypingIndicator.get())
                ? PlumbillerChatManager.getTypingUsers(activeChat.chatId)
                : Collections.emptyList();

        int replyBarH = replyingTo != null ? 20 : 0;
        int attachBarH = pendingMapShare != null ? 22 : 0;
        int typingBarH = !typers.isEmpty() ? 14 : 0;
        int inputContainerH = 56 + replyBarH + attachBarH + typingBarH;
        int logY1 = mainY + topOffset;
        int logY2 = screenH - inputContainerH - 10;
        int visibleH = Math.max(0, logY2 - logY1);

        List<StoredMessage> messages = PlumbillerChatManager.getMessagesSnapshot(activeChat.chatId);
        if (!messages.isEmpty()) {
            int maxTextW = Math.max(80, mainW - 80);
            int totalMsgH = 0;
            List<Integer> heights = new ArrayList<>(messages.size());
            for (StoredMessage m : messages) {
                int h = getMessageHeight(m, maxTextW);
                heights.add(h);
                totalMsgH += h;
            }

            int maxScroll = Math.max(0, totalMsgH - visibleH);
            chatScrollOffset = Mth.clamp(chatScrollOffset, 0, maxScroll);

            ctx.enableScissor(mainX, logY1, mainX + mainW, logY2);
            int currentY = logY2 - totalMsgH + chatScrollOffset;
            boolean showTs = module == null || module.showTimestamps.get();
            boolean compact = module != null && module.compactMode.get();

            int count = Math.min(messages.size(), heights.size());
            for (int i = 0; i < count; i++) {
                StoredMessage msg = messages.get(i);
                int msgH = heights.get(i);
                if (currentY + msgH >= logY1 && currentY <= logY2) {
                    boolean hMsg = mouseX >= mainX && mouseX <= mainX + mainW && mouseY >= currentY && mouseY <= currentY + msgH;
                    if (hMsg) {
                        ctx.fill(mainX, currentY, mainX + mainW, currentY + msgH, pal.msgHoverBg);
                    }

                    DirectoryUser senderUser = PlumbillerChatManager.findUserByLower(msg.senderLower);
                    String rawName = msg.sender != null ? msg.sender : "User";
                    String senderDisplay = msg.fromMe
                            ? ((module != null && !module.profileDisplayName.get().isBlank()) ? module.profileDisplayName.get().trim() : rawName)
                            : (senderUser != null ? senderUser.getDisplayLabel() : rawName);

                    String avMode = msg.fromMe
                            ? (module != null ? module.profileAvatarMode.get().getApiValue() : "MC_SKIN")
                            : (senderUser != null ? senderUser.avatarMode : "MC_SKIN");
                    String avVal = msg.fromMe
                            ? (module != null ? module.profileAvatarValue.get() : null)
                            : (senderUser != null ? senderUser.avatarValue : null);

                    int avX = mainX + 14;
                    int avY = currentY + 3;
                    AvatarCache.drawAvatar(ctx, this.font, rawName, avMode, avVal, avX, avY, compact ? 22 : 28, msg.fromMe ? pal.accent : pal.cardHoverBg, useSkin);

                    int textColX = mainX + (compact ? 42 : 50);
                    int nameCol = msg.fromMe ? pal.myName : pal.otherName;
                    ctx.drawString(this.font, senderDisplay, textColX, currentY + 4, nameCol, false);

                    int afterNameX = textColX + this.font.width(senderDisplay);
                    if (showTs) {
                        String tsStr = "  " + PlumbillerChatManager.formatTimestamp(msg.timestamp, module);
                        ctx.drawString(this.font, tsStr, afterNameX, currentY + 4, pal.textMuted, false);
                        afterNameX += this.font.width(tsStr);
                    }
                    if (!msg.signatureVerified) {
                        ctx.drawString(this.font, "  [Unverified]", afterNameX, currentY + 4, pal.warning, false);
                    }

                    int bodyY = currentY + (compact ? 15 : 18);
                    if (msg.replyToPreview != null) {
                        String quote = "↳ " + (msg.replyToSender != null ? msg.replyToSender : "User") + ": " + msg.replyToPreview;
                        ctx.drawString(this.font, this.font.plainSubstrByWidth(quote, maxTextW), textColX, bodyY, pal.textMuted, false);
                        bodyY += 12;
                    }

                    List<FormattedCharSequence> wrapped = this.font.split(Component.literal(msg.content != null ? msg.content : ""), maxTextW);
                    for (FormattedCharSequence line : wrapped) {
                        ctx.drawString(this.font, line, textColX, bodyY, pal.textSecondary, false);
                        bodyY += compact ? 10 : 12;
                    }
                    MapSharePayload sharePayload = getSharePayloadCached(msg);
                    if (sharePayload != null) {
                        renderMapShareCard(ctx, pal, sharePayload, textColX, bodyY + 2, maxTextW, logY1, logY2, mouseX, mouseY);
                    }
                }
                currentY += msgH;
            }
            ctx.disableScissor();

            if (maxScroll > 0) {
                int trackX = mainX + mainW - 6;
                int thumbH = Math.max(20, (visibleH * visibleH) / Math.max(1, totalMsgH));
                int scrollableTrackH = visibleH - thumbH;
                int thumbY = logY2 - thumbH - (int) (((double) chatScrollOffset / maxScroll) * scrollableTrackH);
                ctx.fill(trackX, logY1, trackX + 4, logY2, pal.railBg);
                boolean hThumb = mouseX >= trackX - 2 && mouseX <= trackX + 6 && mouseY >= thumbY && mouseY <= thumbY + thumbH;
                ctx.fill(trackX, thumbY, trackX + 4, thumbY + thumbH, hThumb || isDraggingScrollbar ? pal.accent : pal.textMuted);
            }
        } else {
            String sym = "DIRECT".equalsIgnoreCase(activeChat.chatType) ? "@" : "#";
            int padX = mainX + 20;
            int maxW = Math.max(80, mainW - 40);
            int y = logY1 + 24;
            y += drawWrappedLines(ctx, "Start of your E2E-encrypted chat with " + sym + activeChat.title, padX, y, maxW, 13, pal.textPrimary) + 4;
            drawWrappedLines(ctx, "Messages are encrypted with RSA + AES-256-GCM before leaving your client.", padX, y, maxW, 13, pal.textMuted);
        }

        int inputContainerX = mainX + 14;
        int inputContainerY = screenH - 52;
        int inputContainerW = mainW - 28;


        if (!typers.isEmpty()) {
            int dots = (int) ((System.currentTimeMillis() / 380L) % 3L) + 1;
            String dotStr = ".".repeat(dots);
            String who = typers.size() == 1
                    ? typers.get(0) + " is typing" + dotStr
                    : (typers.size() == 2
                        ? typers.get(0) + " and " + typers.get(1) + " are typing" + dotStr
                        : typers.size() + " people are typing" + dotStr);
            int tyY = inputContainerY - replyBarH - attachBarH - 15;
            ctx.drawString(this.font, this.font.plainSubstrByWidth("● " + who, inputContainerW), inputContainerX + 4, tyY, pal.textMuted, false);
        }

        if (pendingMapShare != null) {
            int abY = inputContainerY - replyBarH - 22;
            ctx.fill(inputContainerX, abY, inputContainerX + inputContainerW, abY + 20, pal.cardSelectedBg);
            MapShareCodec.drawPayloadPreview(mc, ctx, pendingMapShare, inputContainerX + 4, abY + 2, 16, 16);
            String dimInfo = pendingMapShare.isGroup()
                    ? (" (" + pendingMapShare.width + "x" + pendingMapShare.height + ", " + pendingMapShare.tiles.size() + " maps)")
                    : " (1x1)";
            String aText = "Attached MapArt: " + pendingMapShare.title + dimInfo;
            ctx.drawString(this.font, this.font.plainSubstrByWidth(aText, inputContainerW - 48), inputContainerX + 24, abY + 6, pal.textPrimary, false);
            ctx.drawString(this.font, "✕", inputContainerX + inputContainerW - 18, abY + 6, pal.danger, false);
        }

        if (replyingTo != null) {
            int rbY = inputContainerY - 22;
            ctx.fill(inputContainerX, rbY, inputContainerX + inputContainerW, rbY + 20, pal.cardBg);
            String rText = "Replying to " + replyingTo.sender + ": " + (replyingTo.content != null ? replyingTo.content : "");
            ctx.drawString(this.font, this.font.plainSubstrByWidth(rText, inputContainerW - 36), inputContainerX + 10, rbY + 6, pal.textMuted, false);
            ctx.drawString(this.font, "✕", inputContainerX + inputContainerW - 18, rbY + 6, pal.danger, false);
        }

        ctx.fill(inputContainerX, inputContainerY, inputContainerX + inputContainerW, inputContainerY + 38, pal.inputBg);


        int plusAttachX = inputContainerX + 6;
        int plusAttachY = inputContainerY + 6;
        boolean hAttach = mouseX >= plusAttachX && mouseX <= plusAttachX + 24 && mouseY >= plusAttachY && mouseY <= plusAttachY + 26;
        ctx.fill(plusAttachX, plusAttachY, plusAttachX + 24, plusAttachY + 26,
                (showMapPickerModal || hAttach) ? pal.accentHover : pal.cardHoverBg);
        int pw = this.font.width("+");
        ctx.drawString(this.font, "+", plusAttachX + (24 - pw) / 2, plusAttachY + 9, 0xFFFFFFFF, false);

        String sym = "DIRECT".equalsIgnoreCase(activeChat.chatType) ? "@" : "#";
        String placeholder = pendingMapShare != null
                ? ("Add caption for " + pendingMapShare.title + "...")
                : ("Message " + sym + activeChat.title);
        if (inputMsgBox != null && !inputMsgBox.isFocused() && inputMsgBox.getValue().isEmpty()) {
            ctx.drawString(this.font, this.font.plainSubstrByWidth(placeholder, Math.max(40, inputContainerW - 108)), inputContainerX + 36, inputContainerY + 14, pal.textMuted, false);
        }

        int sendX = inputContainerX + inputContainerW - 62;
        int sendY = inputContainerY + 6;
        boolean hSend = mouseX >= sendX && mouseX <= sendX + 54 && mouseY >= sendY && mouseY <= sendY + 26;
        ctx.fill(sendX, sendY, sendX + 54, sendY + 26, hSend ? pal.accentHover : pal.accent);
        ctx.drawString(this.font, "SEND", sendX + 13, sendY + 9, 0xFFFFFFFF, false);
    }

    private void renderDirectoryView(CompatGraphics ctx, Palette pal, boolean useSkin, int mainX, int mainY, int mainW, int screenH, int mouseX, int mouseY) {
        int padX = mainX + 16;
        int contentW = Math.max(100, mainW - 32);

        ctx.drawString(this.font, this.font.plainSubstrByWidth("DIRECTORY & FRIEND REQUESTS", contentW), padX, mainY + 14, pal.textPrimary, false);
        ctx.drawString(this.font, "Search users or servers (click avatar/name for profile):", padX, mainY + 38, pal.textMuted, false);

        int searchBgY = mainY + 52;
        int searchW = Math.min(350, contentW);
        ctx.fill(padX, searchBgY, padX + searchW, searchBgY + 26, pal.railBg);

        List<DirectoryUser> users = getFilteredDirectory();
        int listHeaderY = searchBgY + 36;
        int reqCount = PlumbillerChatManager.getPendingRequestCount();
        String headerLabel = "USERS (" + users.size() + ")" + (reqCount > 0 ? "  •  " + reqCount + " PENDING" : "");
        ctx.drawString(this.font, this.font.plainSubstrByWidth(headerLabel, contentW), padX, listHeaderY, reqCount > 0 ? pal.warning : pal.textSecondary, false);

        int itemY1 = listHeaderY + 16;
        int itemY2 = screenH - 14;
        int visibleH = Math.max(0, itemY2 - itemY1);
        int itemH = 46;
        int totalH = users.size() * itemH;
        int maxScroll = Math.max(0, totalH - visibleH);
        directoryScrollOffset = Mth.clamp(directoryScrollOffset, 0, maxScroll);

        ctx.enableScissor(padX - 4, itemY1, mainX + mainW - 8, itemY2);
        if (users.isEmpty()) {
            ctx.drawString(this.font, "No other registered users found yet.", padX, itemY1 + 10, pal.textMuted, false);
        }
        for (int i = 0; i < users.size(); i++) {
            DirectoryUser u = users.get(i);
            int y = itemY1 + i * itemH - directoryScrollOffset;
            int y2 = y + itemH - 4;
            if (y2 >= itemY1 && y <= itemY2) {
                boolean hover = mouseX >= padX && mouseX <= padX + contentW && mouseY >= y && mouseY <= y2;
                ctx.fill(padX, y, padX + contentW, y2, hover ? pal.cardHoverBg : pal.cardBg);

                AvatarCache.drawAvatar(ctx, this.font, u.username, u.avatarMode, u.avatarValue, padX + 8, y + 6, 28, pal.accent, useSkin);
                int dotCol = PlumbillerChatManager.getStatusColor(u.presenceState, pal);
                ctx.fill(padX + 29, y + 27, padX + 37, y + 35, pal.profileBarBg);
                ctx.fill(padX + 30, y + 28, padX + 36, y + 34, dotCol);

                int rightEdge = padX + contentW - 8;
                boolean isBlocked = PlumbillerChatManager.isBlocked(u.usernameLower);
                boolean isFriend = PlumbillerChatManager.isFriend(u.usernameLower);
                boolean incoming = PlumbillerChatManager.hasIncomingRequestFrom(u.usernameLower);
                boolean outgoing = PlumbillerChatManager.hasOutgoingRequestTo(u.usernameLower);

                int reservedBtnW = isBlocked ? 80 : (incoming ? 124 : (isFriend ? 124 : (outgoing || u.acceptFriendRequests ? 86 : 74)));
                int textMaxW = Math.max(50, contentW - 56 - reservedBtnW);

                String titleTxt = u.displayName != null ? (u.displayName + " (@" + u.username + ")") : u.username;
                ctx.drawString(this.font, this.font.plainSubstrByWidth(titleTxt, textMaxW), padX + 44, y + 7, pal.textPrimary, false);

                String statusStr = isBlocked ? "Blocked"
                        : (u.online
                        ? ((u.currentServer != null && !u.currentServer.isEmpty()) ? (PlumbillerChatManager.getStatusLabel(u.presenceState) + " @ " + u.currentServer) : PlumbillerChatManager.getStatusLabel(u.presenceState))
                        : "Offline");
                if (!isBlocked && u.customStatus != null && !u.customStatus.isBlank()) {
                    statusStr += " • " + u.customStatus;
                }
                ctx.drawString(this.font, this.font.plainSubstrByWidth(statusStr, textMaxW), padX + 44, y + 21,
                        isBlocked ? pal.danger : (u.online ? dotCol : pal.textMuted), false);

                if (isBlocked) {
                    int blkX = rightEdge - 74;
                    ctx.fill(blkX, y + 8, blkX + 74, y + 32, pal.cardSelectedBg);
                    ctx.drawString(this.font, "Unblock", blkX + 14, y + 16, pal.danger, false);
                } else if (incoming) {
                    int accX = rightEdge - 118;
                    int decX = rightEdge - 56;
                    ctx.fill(accX, y + 8, accX + 56, y + 32, pal.success);
                    ctx.drawString(this.font, "Accept", accX + 9, y + 16, 0xFFFFFFFF, false);
                    ctx.fill(decX, y + 8, decX + 56, y + 32, pal.danger);
                    ctx.drawString(this.font, "Decline", decX + 8, y + 16, 0xFFFFFFFF, false);
                } else if (isFriend) {
                    int msgX = rightEdge - 118;
                    int remX = rightEdge - 58;
                    ctx.fill(msgX, y + 8, msgX + 54, y + 32, pal.accent);
                    ctx.drawString(this.font, "Chat", msgX + 14, y + 16, 0xFFFFFFFF, false);
                    ctx.fill(remX, y + 8, remX + 58, y + 32, pal.cardSelectedBg);
                    ctx.drawString(this.font, "Remove", remX + 9, y + 16, pal.danger, false);
                } else if (outgoing) {
                    int canX = rightEdge - 80;
                    ctx.fill(canX, y + 8, canX + 80, y + 32, pal.cardSelectedBg);
                    ctx.drawString(this.font, "Cancel ✕", canX + 14, y + 16, pal.warning, false);
                } else if (u.acceptFriendRequests) {
                    int addX = rightEdge - 80;
                    ctx.fill(addX, y + 8, addX + 80, y + 32, pal.accent);
                    ctx.drawString(this.font, "+ Friend", addX + 14, y + 16, 0xFFFFFFFF, false);
                } else if (u.allowNonFriendDms) {
                    int msgX = rightEdge - 66;
                    ctx.fill(msgX, y + 8, msgX + 66, y + 32, pal.accent);
                    ctx.drawString(this.font, "Message", msgX + 10, y + 16, 0xFFFFFFFF, false);
                } else {
                    ctx.drawString(this.font, "Closed", rightEdge - 44, y + 16, pal.textMuted, false);
                }
            }
        }
        ctx.disableScissor();

        if (maxScroll > 0) {
            int trackX = mainX + mainW - 8;
            int thumbH = Math.max(16, (visibleH * visibleH) / Math.max(1, totalH));
            int thumbY = itemY1 + (int) (((double) directoryScrollOffset / maxScroll) * (visibleH - thumbH));
            ctx.fill(trackX, itemY1, trackX + 3, itemY2, pal.railBg);
            ctx.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, pal.textMuted);
        }
    }

    private void renderNewGroupView(CompatGraphics ctx, Palette pal, int mainX, int mainY, int mainW, int screenH, int mouseX, int mouseY) {
        int padX = mainX + 16;
        int contentW = Math.max(100, mainW - 32);

        ctx.drawString(this.font, this.font.plainSubstrByWidth("CREATE ENCRYPTED GROUP CHAT", contentW), padX, mainY + 14, pal.textPrimary, false);
        ctx.drawString(this.font, "Group Name:", padX, mainY + 38, pal.textMuted, false);

        int nameBgY = mainY + 52;
        int boxW = Math.min(350, contentW);
        ctx.fill(padX, nameBgY, padX + boxW, nameBgY + 26, pal.railBg);
        if (groupNameBox != null && !groupNameBox.isFocused() && groupNameBox.getValue().isEmpty()) {
            ctx.drawString(this.font, "e.g. Base Squad", padX + 8, nameBgY + 9, pal.textMuted, false);
        }

        List<DirectoryUser> friendList = PlumbillerChatManager.getFriends();
        int memberHeaderY = nameBgY + 36;
        ctx.drawString(this.font, this.font.plainSubstrByWidth("Select Friends to Include:", contentW), padX, memberHeaderY, pal.textMuted, false);

        int memberY1 = memberHeaderY + 16;
        int memberY2 = screenH - 56;
        int visibleH = Math.max(0, memberY2 - memberY1);
        int itemH = 30;
        int maxScroll = Math.max(0, friendList.size() * itemH - visibleH);
        memberListScrollOffset = Mth.clamp(memberListScrollOffset, 0, maxScroll);

        ctx.enableScissor(padX - 4, memberY1, padX + contentW + 4, memberY2);
        if (friendList.isEmpty()) {
            ctx.drawString(this.font, "Add friends in the Users tab first!", padX, memberY1 + 10, pal.textMuted, false);
        }
        for (int i = 0; i < friendList.size(); i++) {
            DirectoryUser f = friendList.get(i);
            int y = memberY1 + i * itemH - memberListScrollOffset;
            int y2 = y + itemH - 4;
            if (y2 >= memberY1 && y <= memberY2) {
                boolean checked = selectedGroupMembers.contains(f.usernameLower);
                boolean hover = mouseX >= padX && mouseX <= padX + contentW && mouseY >= y && mouseY <= y2;
                ctx.fill(padX, y, padX + contentW, y2, checked ? pal.cardSelectedBg : (hover ? pal.cardHoverBg : pal.cardBg));
                String mark = checked ? "[✓] " : "[  ] ";
                ctx.drawString(this.font, this.font.plainSubstrByWidth(mark + f.getDisplayLabel(), contentW - 16), padX + 8, y + 8, checked ? pal.textPrimary : pal.textSecondary, false);
            }
        }
        ctx.disableScissor();

        int createW = Math.min(220, contentW);
        int createY = screenH - 46;
        boolean hCreate = mouseX >= padX && mouseX <= padX + createW && mouseY >= createY && mouseY <= createY + 30;
        ctx.fill(padX, createY, padX + createW, createY + 30, hCreate ? pal.accentHover : pal.accent);
        String cLabel = "CREATE GROUP (" + selectedGroupMembers.size() + ")";
        int cw = this.font.width(cLabel);
        ctx.drawString(this.font, cLabel, padX + (createW - cw) / 2, createY + 11, 0xFFFFFFFF, false);
    }


    private void renderProfileEditorView(CompatGraphics ctx, Palette pal, boolean useSkin, int mainX, int mainY, int mainW, int screenH, int mouseX, int mouseY) {
        if (module == null) return;

        int padX = mainX + 16;
        int contentW = Math.max(140, mainW - 32);
        int yTop = mainY + 10 - profileScrollOffset;
        int viewY1 = mainY + 2;
        int viewY2 = screenH - 44;

        AvatarMode avMode = module.profileAvatarMode.get();

        int totalH = avMode != AvatarMode.MC_SKIN ? 445 : 405;
        int visibleH = Math.max(1, viewY2 - viewY1);
        int maxScroll = Math.max(0, totalH - visibleH);
        profileScrollOffset = Mth.clamp(profileScrollOffset, 0, maxScroll);

        ChatStorage.LocalIdentity me = PlumbillerChatManager.getIdentity();
        String myUser = me != null ? me.username : "Player";
        String dispName = profileDisplayBox != null && !profileDisplayBox.getValue().isBlank() ? profileDisplayBox.getValue().trim() : myUser;
        String custStat = profileStatusBox != null ? profileStatusBox.getValue().trim() : "";
        String pronouns = profilePronounsBox != null ? profilePronounsBox.getValue().trim() : "";
        String bio = profileBioBox != null ? profileBioBox.getValue().trim() : "";
        String avVal = profileAvatarValBox != null ? profileAvatarValBox.getValue().trim() : "";
        AvatarMode avModePrev = avMode;
        PresenceState curPresence = module.presenceState.get();
        int bannerCol = AvatarCache.parseHexColor(module.profileBannerColor.get(), pal.accent);

        ctx.enableScissor(mainX, viewY1, mainX + mainW, viewY2);


        int y = yTop;
        int prevH = 88;
        ctx.fill(padX - 1, y - 1, padX + contentW + 1, y + prevH + 1, pal.divider);
        ctx.fill(padX, y, padX + contentW, y + prevH, pal.cardBg);
        ctx.fill(padX, y, padX + contentW, y + 26, bannerCol);

        int avX = padX + 12;
        int avY = y + 12;
        ctx.fill(avX - 2, avY - 2, avX + 42, avY + 42, pal.cardBg);
        AvatarCache.drawAvatar(ctx, this.font, myUser, avMode.getApiValue(), avVal, avX, avY, 40, pal.accent, useSkin);
        int dotCol = PlumbillerChatManager.getStatusColor(curPresence.getApiValue(), pal);
        ctx.fill(avX + 30, avY + 30, avX + 42, avY + 42, pal.cardBg);
        ctx.fill(avX + 32, avY + 32, avX + 40, avY + 40, dotCol);

        int infoX = avX + 50;
        int infoW = Math.max(60, contentW - 70);
        String nameLine = dispName + (pronouns.isEmpty() ? "" : ("  •  " + pronouns));
        ctx.drawString(this.font, this.font.plainSubstrByWidth(nameLine, infoW), infoX, y + 32, pal.textPrimary, false);
        ctx.drawString(this.font, this.font.plainSubstrByWidth("@" + myUser + "  •  " + curPresence, infoW), infoX, y + 45, dotCol, false);
        String subPrev = !custStat.isEmpty() ? custStat : (bio.isEmpty() ? "Preview of how others see your profile" : bio);
        ctx.drawString(this.font, this.font.plainSubstrByWidth(subPrev, infoW), infoX, y + 59, pal.textMuted, false);

        y += prevH + 12;


        ctx.drawString(this.font, "Presence Status:", padX, y, pal.textSecondary, false);
        y += 13;
        PresenceState[] states = PresenceState.values();
        int gap = 6;
        int pillW = Math.max(40, (contentW - gap * 3) / 4);
        for (int i = 0; i < states.length; i++) {
            PresenceState st = states[i];
            int px = padX + i * (pillW + gap);
            boolean active = curPresence == st;
            boolean hov = mouseX >= px && mouseX <= px + pillW && mouseY >= y && mouseY <= y + 22;
            ctx.fill(px, y, px + pillW, y + 22, active ? pal.cardSelectedBg : (hov ? pal.cardHoverBg : pal.cardBg));
            if (active) {
                ctx.fill(px, y + 20, px + pillW, y + 22, PlumbillerChatManager.getStatusColor(st.getApiValue(), pal));
            }
            int sCol = PlumbillerChatManager.getStatusColor(st.getApiValue(), pal);
            ctx.fill(px + 6, y + 8, px + 12, y + 14, sCol);
            String shortLbl = st == PresenceState.DND ? "DND" : st.toString();
            ctx.drawString(this.font, this.font.plainSubstrByWidth(shortLbl, pillW - 18), px + 16, y + 7, active ? pal.textPrimary : pal.textSecondary, false);
        }
        y += 30;


        ctx.drawString(this.font, "Profile Banner Color:", padX, y, pal.textSecondary, false);
        y += 13;
        int swSize = 18;
        for (int i = 0; i < BANNER_SWATCHES.length; i++) {
            int sx = padX + i * (swSize + 6);
            if (sx + swSize > padX + contentW) break;
            int col = AvatarCache.parseHexColor(BANNER_SWATCHES[i], pal.accent);
            boolean sel = BANNER_SWATCHES[i].equalsIgnoreCase(module.profileBannerColor.get().trim());
            if (sel) ctx.fill(sx - 2, y - 2, sx + swSize + 2, y + swSize + 2, 0xFFFFFFFF);
            ctx.fill(sx, y, sx + swSize, y + swSize, col);
        }
        y += 26;


        ctx.drawString(this.font, "Avatar Style:", padX, y, pal.textSecondary, false);
        int avBtnX = padX + 86;
        int avBtnW = Math.min(180, contentW - 86);
        boolean hAv = mouseX >= avBtnX && mouseX <= avBtnX + avBtnW && mouseY >= y - 3 && mouseY <= y + 15;
        ctx.fill(avBtnX, y - 3, avBtnX + avBtnW, y + 15, hAv ? pal.cardSelectedBg : pal.cardHoverBg);
        ctx.drawString(this.font, this.font.plainSubstrByWidth(avMode.toString() + " ↻", avBtnW - 10), avBtnX + 6, y + 2, pal.textPrimary, false);
        y += 22;


        int halfW = Math.max(80, (contentW - 10) / 2);
        ctx.drawString(this.font, "Display Name:", padX, y, pal.textMuted, false);
        ctx.drawString(this.font, "Pronouns / Tag:", padX + halfW + 10, y, pal.textMuted, false);
        y += 11;
        ctx.fill(padX, y, padX + halfW, y + 22, pal.inputBg);
        ctx.fill(padX + halfW + 10, y, padX + contentW, y + 22, pal.inputBg);
        if (profileDisplayBox != null) {
            profileDisplayBox.setX(padX + 5);
            profileDisplayBox.setY(y + 6);
            profileDisplayBox.setWidth(halfW - 10);
        }
        if (profilePronounsBox != null) {
            profilePronounsBox.setX(padX + halfW + 15);
            profilePronounsBox.setY(y + 6);
            profilePronounsBox.setWidth(halfW - 10);
        }
        y += 28;

        ctx.drawString(this.font, "Custom Status:", padX, y, pal.textMuted, false);
        y += 11;
        ctx.fill(padX, y, padX + contentW, y + 22, pal.inputBg);
        if (profileStatusBox != null) {
            profileStatusBox.setX(padX + 5);
            profileStatusBox.setY(y + 6);
            profileStatusBox.setWidth(contentW - 10);
        }
        y += 28;

        ctx.drawString(this.font, "About Me / Bio:", padX, y, pal.textMuted, false);
        y += 11;
        ctx.fill(padX, y, padX + contentW, y + 22, pal.inputBg);
        if (profileBioBox != null) {
            profileBioBox.setX(padX + 5);
            profileBioBox.setY(y + 6);
            profileBioBox.setWidth(contentW - 10);
        }
        y += 28;

        if (avMode != AvatarMode.MC_SKIN) {
            String lbl = avMode == AvatarMode.CUSTOM_IGN ? "Custom Skin IGN:" : "Monogram Hex Color (e.g. #23A55A):";
            ctx.drawString(this.font, lbl, padX, y, pal.textMuted, false);
            y += 11;
            ctx.fill(padX, y, padX + contentW, y + 22, pal.inputBg);
            if (profileAvatarValBox != null) {
                profileAvatarValBox.setX(padX + 5);
                profileAvatarValBox.setY(y + 6);
                profileAvatarValBox.setWidth(contentW - 10);
            }
            y += 28;
        }


        ctx.drawString(this.font, "Quick Privacy Toggles:", padX, y, pal.textSecondary, false);
        y += 13;
        int togW = Math.max(60, (contentW - 6) / 2);
        drawTogglePill(ctx, pal, padX, y, togW, "Show Server", module.showCurrentServer.get(), mouseX, mouseY);
        drawTogglePill(ctx, pal, padX + togW + 6, y, togW, "Friend Requests", module.acceptFriendRequests.get(), mouseX, mouseY);
        y += 24;
        drawTogglePill(ctx, pal, padX, y, togW, "Non-Friend DMs", module.allowNonFriendDms.get(), mouseX, mouseY);
        drawTogglePill(ctx, pal, padX + togW + 6, y, togW, "Typing Indicator", module.sendTypingIndicator.get(), mouseX, mouseY);

        ctx.disableScissor();


        int saveY = screenH - 36;
        drawActionButton(ctx, pal, padX, saveY, contentW, 26, "Save & Sync Profile", true, mouseX, mouseY);
    }

    private void drawTogglePill(CompatGraphics ctx, Palette pal, int x, int y, int w, String label, boolean on, int mouseX, int mouseY) {
        boolean hov = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + 20;
        ctx.fill(x, y, x + w, y + 20, hov ? pal.cardHoverBg : pal.cardBg);
        ctx.fill(x + 6, y + 6, x + 14, y + 14, on ? pal.onlineDot : pal.offlineDot);
        ctx.drawString(this.font, this.font.plainSubstrByWidth(label + ": " + (on ? "ON" : "OFF"), w - 22), x + 18, y + 6, on ? pal.textPrimary : pal.textMuted, false);
    }


    private void renderUserProfileModal(CompatGraphics ctx, Palette pal, boolean useSkin, DirectoryUser u, int mainX, int mainY, int mainW, int screenH, int mouseX, int mouseY) {
        int modalW = Math.min(340, Math.max(200, mainW - 24));
        int modalX = mainX + (mainW - modalW) / 2;
        int modalY = mainY + 14;
        int innerW = modalW - 24;

        String bioText = (u.bio != null && !u.bio.isBlank()) ? u.bio : "No bio set.";
        int bioLines = this.font.split(Component.literal(bioText), innerW - 12).size();
        int modalH = Math.min(screenH - 64, 245 + bioLines * 11);


        ctx.fill(mainX, mainY, mainX + mainW, screenH, 0x88000000);

        ctx.fill(modalX - 1, modalY - 1, modalX + modalW + 1, modalY + modalH + 1, pal.divider);
        ctx.fill(modalX, modalY, modalX + modalW, modalY + modalH, pal.sidebarBg);


        int bannerCol = AvatarCache.parseHexColor(u.bannerColor, pal.accent);
        ctx.fill(modalX, modalY, modalX + modalW, modalY + 42, bannerCol);


        int cx = modalX + modalW - 24;
        int cy = modalY + 6;
        boolean hClose = mouseX >= cx && mouseX <= cx + 18 && mouseY >= cy && mouseY <= cy + 18;
        ctx.fill(cx, cy, cx + 18, cy + 18, hClose ? pal.danger : 0xAA111214);
        ctx.drawString(this.font, "✕", cx + 6, cy + 5, 0xFFFFFFFF, false);


        int avX = modalX + 14;
        int avY = modalY + 18;
        ctx.fill(avX - 3, avY - 3, avX + 47, avY + 47, pal.sidebarBg);
        AvatarCache.drawAvatar(ctx, this.font, u.username, u.avatarMode, u.avatarValue, avX, avY, 44, pal.accent, useSkin);
        int dotCol = PlumbillerChatManager.getStatusColor(u.presenceState, pal);
        ctx.fill(avX + 33, avY + 33, avX + 47, avY + 47, pal.sidebarBg);
        ctx.fill(avX + 35, avY + 35, avX + 45, avY + 45, dotCol);


        int y = modalY + 70;
        String nameLine = u.getDisplayLabel() + (u.pronouns != null && !u.pronouns.isBlank() ? ("  •  " + u.pronouns) : "");
        ctx.drawString(this.font, this.font.plainSubstrByWidth(nameLine, innerW), modalX + 12, y, pal.textPrimary, false);
        y += 12;
        ctx.drawString(this.font, "@" + u.username + "  •  " + PlumbillerChatManager.getStatusLabel(u.presenceState), modalX + 12, y, dotCol, false);
        y += 13;

        if (u.customStatus != null && !u.customStatus.isBlank()) {
            ctx.drawString(this.font, this.font.plainSubstrByWidth("\"" + u.customStatus + "\"", innerW), modalX + 12, y, pal.textSecondary, false);
            y += 13;
        }
        if (u.online && u.currentServer != null && !u.currentServer.isBlank()) {
            ctx.drawString(this.font, this.font.plainSubstrByWidth("Playing on: " + u.currentServer, innerW), modalX + 12, y, pal.onlineDot, false);
            y += 13;
        }


        y += 4;
        int bioBoxH = 22 + bioLines * 11;
        ctx.fill(modalX + 12, y, modalX + modalW - 12, y + bioBoxH, pal.cardBg);
        ctx.drawString(this.font, "ABOUT ME", modalX + 18, y + 6, pal.textMuted, false);
        drawWrappedLines(ctx, bioText, modalX + 18, y + 18, innerW - 12, 11, pal.textSecondary);
        y += bioBoxH + 8;


        String fpText = "E2E Key: " + ChatCrypto.formatSafetyNumber(u.fingerprint);
        ctx.drawString(this.font, this.font.plainSubstrByWidth(fpText, innerW - 60), modalX + 12, y + 4, u.keyChangedWarning ? pal.warning : pal.success, false);
        drawActionButton(ctx, pal, modalX + modalW - 68, y, 56, 16, u.keyChangedWarning ? "Trust" : "Copy", false, mouseX, mouseY);


        int blkBtnY = modalY + modalH - 32;
        int btnY = blkBtnY - 28;
        boolean isBlocked = PlumbillerChatManager.isBlocked(u.usernameLower);
        boolean isFriend = PlumbillerChatManager.isFriend(u.usernameLower);
        boolean incoming = PlumbillerChatManager.hasIncomingRequestFrom(u.usernameLower);
        boolean outgoing = PlumbillerChatManager.hasOutgoingRequestTo(u.usernameLower);

        if (incoming && !isBlocked) {
            int hw = (innerW - 8) / 2;
            drawActionButton(ctx, pal, modalX + 12, btnY, hw, 24, "Accept Friend", true, mouseX, mouseY);
            drawActionButton(ctx, pal, modalX + 12 + hw + 8, btnY, hw, 24, "Decline", false, mouseX, mouseY);
        } else if (isFriend && !isBlocked) {
            int hw = (innerW - 8) / 2;
            drawActionButton(ctx, pal, modalX + 12, btnY, hw, 24, "Send Message", true, mouseX, mouseY);
            drawActionButton(ctx, pal, modalX + 12 + hw + 8, btnY, hw, 24, "Remove Friend", false, mouseX, mouseY);
        } else if (outgoing && !isBlocked) {
            drawActionButton(ctx, pal, modalX + 12, btnY, innerW, 24, "Cancel Friend Request", false, mouseX, mouseY);
        } else if (!isBlocked && u.acceptFriendRequests) {
            drawActionButton(ctx, pal, modalX + 12, btnY, innerW, 24, "+ Send Friend Request", true, mouseX, mouseY);
        } else if (!isBlocked && u.allowNonFriendDms) {
            drawActionButton(ctx, pal, modalX + 12, btnY, innerW, 24, "Send Message", true, mouseX, mouseY);
        }

        boolean hBlk = mouseX >= modalX + 12 && mouseX <= modalX + 12 + innerW
                && mouseY >= blkBtnY && mouseY <= blkBtnY + 22;
        ctx.fill(modalX + 12, blkBtnY, modalX + 12 + innerW, blkBtnY + 22,
                isBlocked ? (hBlk ? pal.accentHover : pal.accent) : (hBlk ? pal.danger : pal.cardBg));
        String blkLabel = isBlocked ? "Unblock User" : "Block User";
        int bkw = this.font.width(blkLabel);
        ctx.drawString(this.font, blkLabel, modalX + 12 + (innerW - bkw) / 2, blkBtnY + 7,
                isBlocked || hBlk ? 0xFFFFFFFF : pal.danger, false);
    }

    private void renderNetworkInfoView(CompatGraphics ctx, Palette pal, int mainX, int mainY, int mainW, int screenH, int mouseX, int mouseY) {
        ChatStorage.LocalIdentity me = PlumbillerChatManager.getIdentity();
        boolean connected = PlumbillerChatManager.isRelayConnected();
        String relay = PlumbillerChatManager.getRelayBaseUrl();

        int padX = mainX + 16;
        int cardW = Math.max(120, mainW - 32);
        int innerPad = 10;
        int innerW = cardW - innerPad * 2;
        int labelColW = Math.min(92, innerW / 3);
        int valX = padX + innerPad + labelColW;
        int valW = Math.max(60, innerW - labelColW);

        int curY = mainY + 12;
        ctx.drawString(this.font, this.font.plainSubstrByWidth("✦ PROFILE & E2E SECURITY", cardW), padX, curY, pal.textPrimary, false);
        curY += 16;

        int card1Top = curY;
        String statusText = connected ? "● CONNECTED & SYNCED" : ("● " + (PlumbillerChatManager.getLastRelayError() != null ? PlumbillerChatManager.getLastRelayError() : "CONNECTING"));
        String encStr = me != null ? (me.keyBits + "-bit RSA-OAEP + AES-256-GCM") : "N/A";
        String safetyStr = me != null ? ChatCrypto.formatSafetyNumber(me.fingerprint) : "N/A";

        int mY = card1Top + 10;
        mY += Math.max(14, this.font.split(Component.literal(statusText), valW).size() * 11 + 4);
        mY += Math.max(14, this.font.split(Component.literal(relay.isEmpty() ? "(Not Set)" : relay), valW).size() * 11 + 4);
        mY += 14;
        mY += Math.max(14, this.font.split(Component.literal(encStr), valW).size() * 11 + 4);
        mY += Math.max(14, this.font.split(Component.literal(safetyStr), valW).size() * 11 + 6);
        int card1Bot = mY + 4;

        ctx.fill(padX - 1, card1Top - 1, padX + cardW + 1, card1Bot + 1, pal.divider);
        ctx.fill(padX, card1Top, padX + cardW, card1Bot, pal.cardBg);

        int y = card1Top + 10;
        ctx.drawString(this.font, "Relay Status:", padX + innerPad, y, pal.textMuted, false);
        y += Math.max(14, drawWrappedLines(ctx, statusText, valX, y, valW, 11, connected ? pal.onlineDot : pal.warning) + 4);
        ctx.drawString(this.font, "Relay URL:", padX + innerPad, y, pal.textMuted, false);
        y += Math.max(14, drawWrappedLines(ctx, relay.isEmpty() ? "(Not Set)" : relay, valX, y, valW, 11, pal.textPrimary) + 4);
        ctx.drawString(this.font, "Username:", padX + innerPad, y, pal.textMuted, false);
        ctx.drawString(this.font, this.font.plainSubstrByWidth(me != null ? me.username : "N/A", valW), valX, y, pal.textPrimary, false);
        y += 14;
        ctx.drawString(this.font, "Encryption:", padX + innerPad, y, pal.textMuted, false);
        y += Math.max(14, drawWrappedLines(ctx, encStr, valX, y, valW, 11, pal.textSecondary) + 4);
        ctx.drawString(this.font, "Safety Key:", padX + innerPad, y, pal.textMuted, false);
        drawWrappedLines(ctx, safetyStr, valX, y, valW, 11, pal.success);

        int card2Top = card1Bot + 10;
        String themeName = module != null ? module.themePreset.get().toString() : "Discord Dark";
        String pLine1 = "Click your avatar at the bottom-left to customize status, bio, banner & skin!";
        String pLine2 = "Theme: " + themeName + " (switch here or in Meteor -> PlumbillerChat)";
        String pLine3 = "Friends: " + PlumbillerChatManager.getFriends().size()
                + "  •  Groups: " + PlumbillerChatManager.getGroups().size()
                + "  •  Users: " + PlumbillerChatManager.getDirectory().size();

        int c2H = 10
                + this.font.split(Component.literal(pLine1), innerW).size() * 11 + 4
                + this.font.split(Component.literal(pLine2), innerW).size() * 11 + 4
                + this.font.split(Component.literal(pLine3), innerW).size() * 11 + 8;
        int card2Bot = card2Top + c2H;

        ctx.fill(padX - 1, card2Top - 1, padX + cardW + 1, card2Bot + 1, pal.divider);
        ctx.fill(padX, card2Top, padX + cardW, card2Bot, pal.cardBg);

        int y2 = card2Top + 10;
        y2 += drawWrappedLines(ctx, pLine1, padX + innerPad, y2, innerW, 11, pal.textPrimary) + 4;
        y2 += drawWrappedLines(ctx, pLine2, padX + innerPad, y2, innerW, 11, pal.textMuted) + 4;
        drawWrappedLines(ctx, pLine3, padX + innerPad, y2, innerW, 11, pal.textSecondary);

        int btnY = Math.max(card2Bot + 12, screenH - 42);
        if (btnY + 28 > screenH - 6) btnY = card2Bot + 8;
        int gap = 8;
        int btnW = Math.max(64, (cardW - gap * 2) / 3);

        drawActionButton(ctx, pal, padX, btnY, btnW, 26, "Sync Now", true, mouseX, mouseY);
        drawActionButton(ctx, pal, padX + btnW + gap, btnY, btnW, 26, "Next Theme", false, mouseX, mouseY);
        drawActionButton(ctx, pal, padX + (btnW + gap) * 2, btnY, btnW, 26, "Backup Key", false, mouseX, mouseY);
    }

    private void drawActionButton(CompatGraphics ctx, Palette pal, int x, int y, int w, int h, String label, boolean primary, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
        int bg = primary ? (hover ? pal.accentHover : pal.accent) : (hover ? pal.cardSelectedBg : pal.cardHoverBg);
        ctx.fill(x, y, x + w, y + h, bg);
        String clipped = this.font.plainSubstrByWidth(label, Math.max(12, w - 8));
        int lw = this.font.width(clipped);
        ctx.drawString(this.font, clipped, x + (w - lw) / 2, y + (h - 8) / 2, 0xFFFFFFFF, false);
    }

    private void renderGroupMembersModal(CompatGraphics ctx, Palette pal, boolean useSkin, int mainX, int mainY, int mainW, int screenH, int mouseX, int mouseY) {
        GroupInfo grp = PlumbillerChatManager.getGroupById(activeChat.chatId);
        if (grp == null) return;

        boolean isOwner = PlumbillerChatManager.isGroupOwner(grp);
        if (!isOwner) {
            groupModalAddMode = false;
        }
        ChatStorage.LocalIdentity me = PlumbillerChatManager.getIdentity();

        int modalW = Math.min(350, mainW - 24);
        int modalH = Math.min(310, screenH - 80);
        int modalX = mainX + (mainW - modalW) / 2;
        int modalY = mainY + 20;

        ctx.fill(mainX, mainY, mainX + mainW, screenH, 0x88000000);
        ctx.fill(modalX - 1, modalY - 1, modalX + modalW + 1, modalY + modalH + 1, pal.accent);
        ctx.fill(modalX, modalY, modalX + modalW, modalY + modalH, pal.railBg);
        ctx.fill(modalX, modalY, modalX + modalW, modalY + 30, pal.sidebarBg);

        int headerRightUsed = 32;
        if (isOwner) {
            String modeLabel = groupModalAddMode ? "Members" : "+ Add";
            int modeW = Math.max(54, this.font.width(modeLabel) + 14);
            int modeX = modalX + modalW - 32 - modeW;
            drawActionButton(ctx, pal, modeX, modalY + 5, modeW, 20, modeLabel, !groupModalAddMode, mouseX, mouseY);
            modalHits.add(new CardHit(modeX, modalY + 5, modeW, 20, () -> {
                groupModalAddMode = !groupModalAddMode;
                groupModalScrollOffset = 0;
            }));
            headerRightUsed += modeW + 6;
        }

        String hdrText = groupModalAddMode ? ("ADD MEMBER - #" + grp.name) : ("MEMBERS (" + grp.members.size() + ") - #" + grp.name);
        ctx.drawString(this.font, this.font.plainSubstrByWidth(hdrText, modalW - 18 - headerRightUsed),
                modalX + 10, modalY + 11, pal.textPrimary, false);

        int closeX = modalX + modalW - 26;
        int closeY = modalY + 5;
        boolean hClose = mouseX >= closeX && mouseX <= closeX + 20 && mouseY >= closeY && mouseY <= closeY + 20;
        ctx.fill(closeX, closeY, closeX + 20, closeY + 20, hClose ? pal.danger : pal.cardBg);
        ctx.drawString(this.font, "✕", closeX + 7, closeY + 6, 0xFFFFFFFF, false);
        modalHits.add(new CardHit(closeX, closeY, 20, 20, () -> {
            showGroupMembersModal = false;
            groupModalAddMode = false;
        }));

        int listTop = modalY + 36;
        int listBottom = modalY + modalH - 8;
        int viewH = Math.max(20, listBottom - listTop);
        int rowH = 30;

        ctx.enableScissor(modalX + 4, listTop, modalX + modalW - 4, listBottom);
        if (!groupModalAddMode) {
            int maxScroll = Math.max(0, grp.members.size() * rowH - viewH);
            groupModalScrollOffset = Mth.clamp(groupModalScrollOffset, 0, maxScroll);
            int itemY = listTop - groupModalScrollOffset;
            for (DirectoryUser m : grp.members) {
                if (itemY + rowH >= listTop && itemY <= listBottom) {
                    boolean isSelf = me != null && me.usernameLower.equalsIgnoreCase(m.usernameLower);
                    boolean mOwner = grp.createdBy != null && grp.createdBy.equalsIgnoreCase(m.usernameLower);
                    boolean showKick = isOwner && !isSelf;

                    int hitTop = Math.max(listTop, itemY);
                    int hitBot = Math.min(listBottom, itemY + 26);
                    boolean hov = mouseX >= modalX + 8 && mouseX <= modalX + modalW - 8 && mouseY >= hitTop && mouseY <= hitBot;
                    ctx.fill(modalX + 8, itemY, modalX + modalW - 8, itemY + 26, hov ? pal.cardHoverBg : pal.sidebarBg);
                    AvatarCache.drawAvatar(ctx, this.font, m.username, m.avatarMode, m.avatarValue, modalX + 14, itemY + 3, 20, pal.accent, useSkin);

                    int rightReserve = showKick ? 124 : 84;
                    String label = m.getDisplayLabel() + (mOwner ? " [Owner]" : "");
                    ctx.drawString(this.font, this.font.plainSubstrByWidth(label, modalW - 48 - rightReserve),
                            modalX + 40, itemY + 9, mOwner ? pal.warning : pal.textPrimary, false);

                    int kickBtnW = 40;
                    int statusRight = showKick ? (modalX + modalW - 14 - kickBtnW - 6) : (modalX + modalW - 14);
                    String status = m.online ? (m.currentServer != null ? m.currentServer : PlumbillerChatManager.getStatusLabel(m.presenceState)) : "Offline";
                    String clippedStatus = this.font.plainSubstrByWidth(status, 68);
                    int sw = this.font.width(clippedStatus);
                    ctx.drawString(this.font, clippedStatus, statusRight - sw, itemY + 9,
                            m.online ? PlumbillerChatManager.getStatusColor(m.presenceState, pal) : pal.textMuted, false);

                    if (hitBot > hitTop) {
                        int profileHitW = showKick ? (modalW - 16 - kickBtnW - 6) : (modalW - 16);
                        modalHits.add(new CardHit(modalX + 8, hitTop, profileHitW, hitBot - hitTop, () -> {
                            showGroupMembersModal = false;
                            groupModalAddMode = false;
                            if (isSelf) {
                                switchMode(Mode.PROFILE_EDIT);
                            } else {
                                inspectedUser = m;
                            }
                        }));
                    }

                    if (showKick) {
                        int kx = modalX + modalW - 12 - kickBtnW;
                        boolean hKick = mouseX >= kx && mouseX <= kx + kickBtnW && mouseY >= hitTop && mouseY <= hitBot;
                        ctx.fill(kx, itemY + 4, kx + kickBtnW, itemY + 22, hKick ? pal.danger : pal.cardBg);
                        int kw = this.font.width("Kick");
                        ctx.drawString(this.font, "Kick", kx + (kickBtnW - kw) / 2, itemY + 9,
                                hKick ? 0xFFFFFFFF : pal.danger, false);
                        if (hitBot > hitTop) {
                            modalHits.add(new CardHit(kx, hitTop, kickBtnW, hitBot - hitTop, () -> {
                                PlumbillerChatManager.kickGroupMember(grp.id, m.username)
                                        .thenAccept(r -> {
                                            if (mc != null) mc.execute(() -> showBanner(r.message));
                                        });
                            }));
                        }
                    }
                }
                itemY += rowH;
            }
        } else {
            Set<String> memberSet = new HashSet<>();
            for (DirectoryUser m : grp.members) {
                if (m.usernameLower != null) memberSet.add(m.usernameLower);
            }
            List<DirectoryUser> candidates = new ArrayList<>();
            for (DirectoryUser f : PlumbillerChatManager.getFriends()) {
                if (f.usernameLower != null && !memberSet.contains(f.usernameLower) && !PlumbillerChatManager.isBlocked(f.usernameLower)) {
                    candidates.add(f);
                }
            }
            if (candidates.isEmpty()) {
                ctx.drawString(this.font, "All your friends are already in this group.", modalX + 14, listTop + 10, pal.textMuted, false);
            }
            int maxScroll = Math.max(0, candidates.size() * rowH - viewH);
            groupModalScrollOffset = Mth.clamp(groupModalScrollOffset, 0, maxScroll);
            int itemY = listTop - groupModalScrollOffset;
            for (DirectoryUser f : candidates) {
                if (itemY + rowH >= listTop && itemY <= listBottom) {
                    int hitTop = Math.max(listTop, itemY);
                    int hitBot = Math.min(listBottom, itemY + 26);
                    boolean hov = mouseX >= modalX + 8 && mouseX <= modalX + modalW - 8 && mouseY >= hitTop && mouseY <= hitBot;
                    ctx.fill(modalX + 8, itemY, modalX + modalW - 8, itemY + 26, hov ? pal.cardHoverBg : pal.sidebarBg);
                    AvatarCache.drawAvatar(ctx, this.font, f.username, f.avatarMode, f.avatarValue, modalX + 14, itemY + 3, 20, pal.accent, useSkin);
                    ctx.drawString(this.font, this.font.plainSubstrByWidth(f.getDisplayLabel(), modalW - 115),
                            modalX + 40, itemY + 9, pal.textPrimary, false);

                    int addBtnW = 54;
                    int ax = modalX + modalW - 12 - addBtnW;
                    drawActionButton(ctx, pal, ax, itemY + 4, addBtnW, 18, "+ Add", true, mouseX, mouseY);
                    if (hitBot > hitTop) {
                        modalHits.add(new CardHit(ax, hitTop, addBtnW, hitBot - hitTop, () -> {
                            PlumbillerChatManager.addGroupMember(grp.id, f.username)
                                    .thenAccept(r -> {
                                        if (mc != null) mc.execute(() -> showBanner(r.message));
                                    });
                        }));
                    }
                }
                itemY += rowH;
            }
        }
        ctx.disableScissor();
    }

    private void renderContextMenuOverlay(CompatGraphics ctx, Palette pal, int mouseX, int mouseY) {
        if (activeContextMenu == null) return;
        int mw = 156;
        boolean hasFourthItem = (activeContextMenu.targetChat != null && !"GROUP".equalsIgnoreCase(activeContextMenu.targetChat.chatType) && activeContextMenu.targetChat.otherUsernameLower != null)
                || (activeContextMenu.targetMessage != null && !activeContextMenu.targetMessage.fromMe);
        int mh = hasFourthItem ? 100 : 76;
        int mx = Math.min(activeContextMenu.x, this.width - mw - 4);
        int my = Math.min(activeContextMenu.y, this.height - mh - 4);

        ctx.fill(mx - 1, my - 1, mx + mw + 1, my + mh + 1, pal.divider);
        ctx.fill(mx, my, mx + mw, my + mh, pal.railBg);

        if (activeContextMenu.targetChat != null) {
            boolean isGroup = "GROUP".equalsIgnoreCase(activeContextMenu.targetChat.chatType);
            drawMenuItem(ctx, pal, mx, my + 4, mw, "Mark as Read", pal.textPrimary, pal.accent, mouseX, mouseY);
            drawMenuItem(ctx, pal, mx, my + 28, mw, "Clear Local History", pal.textPrimary, pal.accent, mouseX, mouseY);
            drawMenuItem(ctx, pal, mx, my + 52, mw, isGroup ? "Leave Group" : "Remove Friend", pal.danger, pal.danger, mouseX, mouseY);
            if (!isGroup && activeContextMenu.targetChat.otherUsernameLower != null) {
                boolean blocked = PlumbillerChatManager.isBlocked(activeContextMenu.targetChat.otherUsernameLower);
                drawMenuItem(ctx, pal, mx, my + 76, mw, blocked ? "Unblock User" : "Block User",
                        blocked ? pal.warning : pal.danger, pal.danger, mouseX, mouseY);
            }
        } else if (activeContextMenu.targetMessage != null) {
            drawMenuItem(ctx, pal, mx, my + 4, mw, "Reply", pal.textPrimary, pal.accent, mouseX, mouseY);
            drawMenuItem(ctx, pal, mx, my + 28, mw, "Copy Text", pal.textPrimary, pal.accent, mouseX, mouseY);
            drawMenuItem(ctx, pal, mx, my + 52, mw, "Delete Locally", pal.danger, pal.danger, mouseX, mouseY);
            if (!activeContextMenu.targetMessage.fromMe) {
                boolean blocked = PlumbillerChatManager.isBlocked(activeContextMenu.targetMessage.senderLower);
                drawMenuItem(ctx, pal, mx, my + 76, mw, blocked ? "Unblock Sender" : "Block Sender",
                        blocked ? pal.warning : pal.danger, pal.danger, mouseX, mouseY);
            }
        }
    }

    private void drawMenuItem(CompatGraphics ctx, Palette pal, int mx, int itemY, int mw, String label, int textCol, int hoverBg, int mouseX, int mouseY) {
        boolean h = mouseX >= mx && mouseX <= mx + mw && mouseY >= itemY && mouseY <= itemY + 22;
        ctx.fill(mx + 4, itemY, mx + mw - 4, itemY + 22, h ? hoverBg : pal.railBg);
        ctx.drawString(this.font, label, mx + 10, itemY + 6, h ? 0xFFFFFFFF : textCol, false);
    }

    private void handleKeyboardInput() {
        if (this.minecraft == null) return;
        boolean enterDown = MultiVersionCompat.isKeyDown(InputConstants.KEY_RETURN)
                || MultiVersionCompat.isKeyDown(InputConstants.KEY_NUMPADENTER);
        if (enterDown && !lastEnterState) {
            if (currentMode == Mode.CHAT_VIEW && inspectedUser == null && inputMsgBox != null && inputMsgBox.isFocused()) {
                sendCurrentMessage();
            }
        }
        lastEnterState = enterDown;
    }

    private void sendCurrentMessage() {
        if (activeChat == null || inputMsgBox == null) return;
        String text = inputMsgBox.getValue();
        String trimmed = text != null ? text.trim() : "";
        MapSharePayload attached = pendingMapShare;
        if (attached == null && trimmed.isEmpty()) return;

        StoredMessage reply = replyingTo;
        replyingTo = null;
        pendingMapShare = null;
        suppressInputTypingSignal = true;
        inputMsgBox.setValue("");
        suppressInputTypingSignal = false;
        chatScrollOffset = 0;

        PlumbillerChatManager.clearLocalTyping(activeChat.chatId);
        var future = attached != null
                ? PlumbillerChatManager.sendMapShare(activeChat, trimmed, attached, reply,
                        status -> {
                            if (mc != null) mc.execute(() -> showBanner(status));
                        })
                : PlumbillerChatManager.sendMessage(activeChat, trimmed, reply);
        future.thenAccept(res -> {
            if (mc != null) {
                mc.execute(() -> {
                    if (!res.ok) {
                        showBanner("Send failed: " + res.message);
                    } else if (attached != null) {
                        showBanner("Sent '" + attached.title + "'!");
                    }
                    refreshData();
                });
            }
        });
    }

    @Override
    protected boolean onMouseClickedCompat(double mouseX, double mouseY, int button, boolean doubled) {
        if (this.minecraft == null) return false;
        int mx = (int) Math.floor(mouseX);
        int my = (int) Math.floor(mouseY);
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            onLeftClick(mx, my);
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            onRightClick(mx, my);
            return true;
        }
        return false;
    }

    @Override
    protected boolean onMouseReleasedCompat(double mouseX, double mouseY, int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT && isDraggingScrollbar) {
            isDraggingScrollbar = false;
            return true;
        }
        return false;
    }

    private void handleMouseInput(int mouseX, int mouseY) {
        if (this.minecraft == null || !isDraggingScrollbar) return;
        boolean leftDown = MultiVersionCompat.isLeftMouseDown();
        if (!leftDown) {
            isDraggingScrollbar = false;
            return;
        }

        if (activeChat != null) {
            List<StoredMessage> dragMsgs = PlumbillerChatManager.getMessagesSnapshot(activeChat.chatId);
            double dy = mouseY - scrollDragStartY;
            int logY1 = 52;
            int extraBars = (replyingTo != null ? 20 : 0) + (pendingMapShare != null ? 22 : 0);
            int logY2 = this.height - 66 - extraBars;
            int visibleH = Math.max(1, logY2 - logY1);
            int maxTextW = Math.max(80, mainWidth() - 80);
            int totalMsgH = 0;
            for (StoredMessage m : dragMsgs) totalMsgH += getMessageHeight(m, maxTextW);
            int maxScroll = Math.max(0, totalMsgH - visibleH);
            if (maxScroll > 0) {
                int thumbH = Math.max(20, (visibleH * visibleH) / totalMsgH);
                int scrollableTrackH = Math.max(1, visibleH - thumbH);
                double scrollChange = -(dy / (double) scrollableTrackH) * maxScroll;
                this.chatScrollOffset = (int) Mth.clamp(scrollDragStartOffset + scrollChange, 0, maxScroll);
            }
        }
    }

    private void onRightClick(int mouseX, int mouseY) {
        if (inspectedUser != null || showGroupMembersModal || showMapPickerModal || inspectedMapShare != null) return;

        int railW = railWidth();
        int sideW = sideWidth();
        int sideX2 = railW + sideW;
        int btnSize = railW < 60 ? 38 : 46;
        int btnX = (railW - btnSize) / 2;

        int logoY = 10;
        int dmBtnY = logoY + btnSize + 12;
        int dirBtnY = dmBtnY + btnSize + 8;
        int railListY1 = dirBtnY + btnSize + 12;
        int railListY2 = this.height - btnSize - 14;

        if (mouseX >= btnX && mouseX <= btnX + btnSize && mouseY >= railListY1 && mouseY <= railListY2) {
            List<StoredChat> groups = getGroupChats();
            int idx = (mouseY - railListY1 + railScrollOffset) / (btnSize + 6);
            if (idx >= 0 && idx < groups.size()) {
                ContextMenu menu = new ContextMenu();
                menu.x = mouseX;
                menu.y = mouseY;
                menu.targetChat = groups.get(idx);
                activeContextMenu = menu;
                playClickSound();
                return;
            }
        }

        if (mouseX >= railW + 6 && mouseX <= sideX2 - 6 && mouseY >= 68 && mouseY <= this.height - 52) {
            String filterQ = sidebarSearchBox != null ? sidebarSearchBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
            List<StoredChat> filteredDms = new ArrayList<>();
            for (StoredChat c : getDirectChats()) {
                String t = c.title != null ? c.title.toLowerCase(Locale.ROOT) : "";
                if (filterQ.isEmpty() || t.contains(filterQ)) filteredDms.add(c);
            }
            int idx = (mouseY - 68 + sidebarScrollOffset) / 40;
            if (idx >= 0 && idx < filteredDms.size()) {
                ContextMenu menu = new ContextMenu();
                menu.x = mouseX;
                menu.y = mouseY;
                menu.targetChat = filteredDms.get(idx);
                activeContextMenu = menu;
                playClickSound();
                return;
            }
        }

        int mainX = sideX2;
        int mainW = this.width - mainX;
        int logY1 = 52;
        int extraBars = (replyingTo != null ? 20 : 0) + (pendingMapShare != null ? 22 : 0);
        int logY2 = this.height - 66 - extraBars;
        if (currentMode == Mode.CHAT_VIEW && activeChat != null
                && mouseX >= mainX && mouseX <= mainX + mainW && mouseY >= logY1 && mouseY <= logY2) {
            List<StoredMessage> msgs = PlumbillerChatManager.getMessagesSnapshot(activeChat.chatId);
            int maxTextW = Math.max(80, mainW - 80);
            int totalMsgH = 0;
            List<Integer> heights = new ArrayList<>(msgs.size());
            for (StoredMessage m : msgs) {
                int h = getMessageHeight(m, maxTextW);
                heights.add(h);
                totalMsgH += h;
            }
            int visibleH = logY2 - logY1;
            int maxScroll = Math.max(0, totalMsgH - visibleH);
            int curOffset = Mth.clamp(chatScrollOffset, 0, maxScroll);
            int curY = logY2 - totalMsgH + curOffset;
            int count = Math.min(msgs.size(), heights.size());
            for (int i = 0; i < count; i++) {
                int mh = heights.get(i);
                if (mouseY >= curY && mouseY <= curY + mh) {
                    ContextMenu menu = new ContextMenu();
                    menu.x = mouseX;
                    menu.y = mouseY;
                    menu.targetMessage = msgs.get(i);
                    activeContextMenu = menu;
                    playClickSound();
                    return;
                }
                curY += mh;
            }
        }
        activeContextMenu = null;
    }

    private void onLeftClick(int mouseX, int mouseY) {
        int screenW = this.width;
        int screenH = this.height;
        int railW = railWidth();
        int sideW = sideWidth();
        int sideX2 = railW + sideW;
        int mainX = sideX2;
        int mainW = screenW - mainX;


        if (inspectedMapShare != null) {
            for (int i = modalHits.size() - 1; i >= 0; --i) {
                CardHit hit = modalHits.get(i);
                if (hit.contains(mouseX, mouseY)) {
                    hit.action().run();
                    playClickSound();
                    return;
                }
            }
            int modalW = Math.min(440, Math.max(260, mainW - 24));
            int modalH = Math.min(340, screenH - 72);
            int modalX = mainX + (mainW - modalW) / 2;
            int modalY = 48 + Math.max(8, (screenH - 56 - modalH) / 2);
            if (mouseX < modalX || mouseX > modalX + modalW || mouseY < modalY || mouseY > modalY + modalH) {
                inspectedMapShare = null;
                playClickSound();
            }
            return;
        }


        if (showMapPickerModal) {
            if (mapPickerSearchBox != null && mapPickerSearchBox.isMouseOver(mouseX, mouseY)) {
                this.setFocused(mapPickerSearchBox);
                return;
            }
            for (int i = modalHits.size() - 1; i >= 0; --i) {
                CardHit hit = modalHits.get(i);
                if (hit.contains(mouseX, mouseY)) {
                    hit.action().run();
                    playClickSound();
                    return;
                }
            }
            int modalW = Math.min(420, Math.max(250, mainW - 24));
            int modalH = Math.min(340, screenH - 72);
            int modalX = mainX + (mainW - modalW) / 2;
            int modalY = 48 + Math.max(8, (screenH - 56 - modalH) / 2);
            if (mouseX < modalX || mouseX > modalX + modalW || mouseY < modalY || mouseY > modalY + modalH) {
                showMapPickerModal = false;
                playClickSound();
            }
            return;
        }


        if (inspectedUser != null) {
            DirectoryUser u = inspectedUser;
            int modalW = Math.min(340, Math.max(200, mainW - 24));
            int modalX = mainX + (mainW - modalW) / 2;
            int modalY = 48 + 14;
            int innerW = modalW - 24;
            String bioText = (u.bio != null && !u.bio.isBlank()) ? u.bio : "No bio set.";
            int bioLines = this.font.split(Component.literal(bioText), innerW - 12).size();
            int modalH = Math.min(screenH - 64, 245 + bioLines * 11);


            int cx = modalX + modalW - 24;
            int cy = modalY + 6;
            if ((mouseX >= cx && mouseX <= cx + 18 && mouseY >= cy && mouseY <= cy + 18)
                    || mouseX < modalX || mouseX > modalX + modalW || mouseY < modalY || mouseY > modalY + modalH) {
                inspectedUser = null;
                playClickSound();
                return;
            }


            int keyRowY = modalY + 70 + 25
                    + (u.customStatus != null && !u.customStatus.isBlank() ? 13 : 0)
                    + (u.online && u.currentServer != null && !u.currentServer.isBlank() ? 13 : 0)
                    + 4 + (22 + bioLines * 11) + 8;
            if (mouseX >= modalX + modalW - 68 && mouseX <= modalX + modalW - 12 && mouseY >= keyRowY && mouseY <= keyRowY + 16) {
                if (u.keyChangedWarning) {
                    PlumbillerChatManager.acknowledgeKeyChange(u.usernameLower);
                    showBanner("Trusted new RSA key for " + u.username);
                } else if (this.minecraft != null) {
                    this.minecraft.keyboardHandler.setClipboard(ChatCrypto.formatSafetyNumber(u.fingerprint));
                    showBanner("Copied Safety Number!");
                }
                playClickSound();
                return;
            }

            int blkBtnY = modalY + modalH - 32;
            int btnY = blkBtnY - 28;
            boolean isBlocked = PlumbillerChatManager.isBlocked(u.usernameLower);

            if (mouseX >= modalX + 12 && mouseX <= modalX + 12 + innerW && mouseY >= blkBtnY && mouseY <= blkBtnY + 22) {
                if (isBlocked) {
                    PlumbillerChatManager.unblockUser(u.username)
                            .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                } else {
                    PlumbillerChatManager.blockUser(u.username)
                            .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                }
                playClickSound();
                return;
            }

            if (!isBlocked && mouseY >= btnY && mouseY <= btnY + 24) {
                boolean isFriend = PlumbillerChatManager.isFriend(u.usernameLower);
                boolean incoming = PlumbillerChatManager.hasIncomingRequestFrom(u.usernameLower);
                boolean outgoing = PlumbillerChatManager.hasOutgoingRequestTo(u.usernameLower);
                if (incoming) {
                    int hw = (innerW - 8) / 2;
                    if (mouseX >= modalX + 12 && mouseX <= modalX + 12 + hw) {
                        PlumbillerChatManager.respondFriendRequest(u.username, true)
                                .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                        playClickSound();
                    } else if (mouseX >= modalX + 12 + hw + 8 && mouseX <= modalX + 12 + innerW) {
                        PlumbillerChatManager.respondFriendRequest(u.username, false)
                                .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                        inspectedUser = null;
                        playClickSound();
                    }
                } else if (isFriend) {
                    int hw = (innerW - 8) / 2;
                    if (mouseX >= modalX + 12 && mouseX <= modalX + 12 + hw) {
                        activeChat = PlumbillerChatManager.openOrCreateLocalDirectChat(u);
                        inspectedUser = null;
                        switchMode(Mode.CHAT_VIEW);
                        playClickSound();
                    } else if (mouseX >= modalX + 12 + hw + 8 && mouseX <= modalX + 12 + innerW) {
                        PlumbillerChatManager.removeFriend(u.username)
                                .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                        inspectedUser = null;
                        playClickSound();
                    }
                } else if (outgoing) {
                    PlumbillerChatManager.removeFriend(u.username)
                            .thenAccept(r -> mc.execute(() -> showBanner("Cancelled friend request.")));
                    playClickSound();
                } else if (u.acceptFriendRequests) {
                    PlumbillerChatManager.sendFriendRequest(u.username)
                            .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                    playClickSound();
                } else if (u.allowNonFriendDms) {
                    activeChat = PlumbillerChatManager.openOrCreateLocalDirectChat(u);
                    inspectedUser = null;
                    switchMode(Mode.CHAT_VIEW);
                    playClickSound();
                }
            }
            return;
        }

        if (showGroupMembersModal && activeChat != null && "GROUP".equalsIgnoreCase(activeChat.chatType)) {
            for (int i = modalHits.size() - 1; i >= 0; --i) {
                CardHit hit = modalHits.get(i);
                if (hit.contains(mouseX, mouseY)) {
                    hit.action().run();
                    playClickSound();
                    return;
                }
            }
            int modalW = Math.min(350, mainW - 24);
            int modalH = Math.min(310, screenH - 80);
            int modalX = mainX + (mainW - modalW) / 2;
            int modalY = 48 + 20;
            if (mouseX < modalX || mouseX > modalX + modalW || mouseY < modalY || mouseY > modalY + modalH) {
                showGroupMembersModal = false;
                groupModalAddMode = false;
                playClickSound();
            }
            return;
        }

        if (activeContextMenu != null) {
            int mw = 156;
            boolean hasFourthItem = (activeContextMenu.targetChat != null && !"GROUP".equalsIgnoreCase(activeContextMenu.targetChat.chatType) && activeContextMenu.targetChat.otherUsernameLower != null)
                    || (activeContextMenu.targetMessage != null && !activeContextMenu.targetMessage.fromMe);
            int mh = hasFourthItem ? 100 : 76;
            int mx = Math.min(activeContextMenu.x, this.width - mw - 4);
            int my = Math.min(activeContextMenu.y, this.height - mh - 4);
            if (activeContextMenu.targetChat != null) {
                StoredChat target = activeContextMenu.targetChat;
                if (mouseX >= mx && mouseX <= mx + mw && mouseY >= my + 4 && mouseY <= my + 26) {
                    PlumbillerChatManager.markChatRead(target.chatId);
                    activeContextMenu = null;
                    playClickSound();
                    return;
                }
                if (mouseX >= mx && mouseX <= mx + mw && mouseY >= my + 28 && mouseY <= my + 50) {
                    PlumbillerChatManager.clearChatLocally(target.chatId);
                    activeContextMenu = null;
                    playClickSound();
                    return;
                }
                if (mouseX >= mx && mouseX <= mx + mw && mouseY >= my + 52 && mouseY <= my + 74) {
                    activeContextMenu = null;
                    if ("GROUP".equalsIgnoreCase(target.chatType)) {
                        PlumbillerChatManager.leaveGroup(target.chatId);
                    } else if (target.otherUsernameLower != null) {
                        PlumbillerChatManager.removeFriend(target.otherUsernameLower);
                    }
                    playClickSound();
                    return;
                }
                if (hasFourthItem && mouseX >= mx && mouseX <= mx + mw && mouseY >= my + 76 && mouseY <= my + 98) {
                    String other = target.otherUsernameLower;
                    activeContextMenu = null;
                    if (PlumbillerChatManager.isBlocked(other)) {
                        PlumbillerChatManager.unblockUser(other)
                                .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                    } else {
                        PlumbillerChatManager.blockUser(other)
                                .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                    }
                    playClickSound();
                    return;
                }
            } else if (activeContextMenu.targetMessage != null) {
                StoredMessage msg = activeContextMenu.targetMessage;
                if (mouseX >= mx && mouseX <= mx + mw && mouseY >= my + 4 && mouseY <= my + 26) {
                    replyingTo = msg;
                    activeContextMenu = null;
                    if (inputMsgBox != null) this.setFocused(inputMsgBox);
                    playClickSound();
                    return;
                }
                if (mouseX >= mx && mouseX <= mx + mw && mouseY >= my + 28 && mouseY <= my + 50) {
                    if (this.minecraft != null && msg.content != null) {
                        this.minecraft.keyboardHandler.setClipboard(msg.content);
                    }
                    activeContextMenu = null;
                    playClickSound();
                    return;
                }
                if (mouseX >= mx && mouseX <= mx + mw && mouseY >= my + 52 && mouseY <= my + 74) {
                    if (activeChat != null) {
                        PlumbillerChatManager.deleteMessageLocally(activeChat.chatId, msg.id);
                    }
                    activeContextMenu = null;
                    playClickSound();
                    return;
                }
                if (hasFourthItem && mouseX >= mx && mouseX <= mx + mw && mouseY >= my + 76 && mouseY <= my + 98) {
                    String sender = msg.sender != null ? msg.sender : msg.senderLower;
                    activeContextMenu = null;
                    if (PlumbillerChatManager.isBlocked(sender)) {
                        PlumbillerChatManager.unblockUser(sender)
                                .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                    } else {
                        PlumbillerChatManager.blockUser(sender)
                                .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                    }
                    playClickSound();
                    return;
                }
            }
            activeContextMenu = null;
            return;
        }


        if (mouseX >= railW && mouseX <= sideX2 && mouseY >= screenH - 52 && mouseY <= screenH) {
            switchMode(Mode.PROFILE_EDIT);
            playClickSound();
            return;
        }

        int btnSize = railW < 60 ? 38 : 46;
        int btnX = (railW - btnSize) / 2;
        int logoY = 10;
        int dmBtnY = logoY + btnSize + 12;
        int dirBtnY = dmBtnY + btnSize + 8;

        if (mouseX >= btnX && mouseX <= btnX + btnSize && mouseY >= logoY && mouseY <= logoY + btnSize) {
            switchMode(Mode.NETWORK_INFO);
            playClickSound();
            return;
        }
        if (mouseX >= btnX && mouseX <= btnX + btnSize && mouseY >= dmBtnY && mouseY <= dmBtnY + btnSize) {
            List<StoredChat> dms = getDirectChats();
            if (!dms.isEmpty()) {
                activeChat = dms.get(0);
            }
            switchMode(Mode.CHAT_VIEW);
            playClickSound();
            return;
        }
        if (mouseX >= btnX && mouseX <= btnX + btnSize && mouseY >= dirBtnY && mouseY <= dirBtnY + btnSize) {
            switchMode(Mode.DIRECTORY);
            playClickSound();
            return;
        }

        int railListY1 = dirBtnY + btnSize + 12;
        int railListY2 = screenH - btnSize - 14;
        if (mouseX >= btnX && mouseX <= btnX + btnSize && mouseY >= railListY1 && mouseY <= railListY2) {
            List<StoredChat> grpChats = getGroupChats();
            int idx = (mouseY - railListY1 + railScrollOffset) / (btnSize + 6);
            if (idx >= 0 && idx < grpChats.size()) {
                activeChat = grpChats.get(idx);
                switchMode(Mode.CHAT_VIEW);
                playClickSound();
                return;
            }
        }

        int plusBtnY = screenH - btnSize - 8;
        if (mouseX >= btnX && mouseX <= btnX + btnSize && mouseY >= plusBtnY && mouseY <= plusBtnY + btnSize) {
            switchMode(Mode.NEW_GROUP);
            playClickSound();
            return;
        }

        if (mouseX >= sideX2 - 26 && mouseX <= sideX2 - 10 && mouseY >= 46 && mouseY <= 62) {
            switchMode(Mode.DIRECTORY);
            playClickSound();
            return;
        }

        int headerBtnY = 12;
        int headerBtnH = 24;
        int closeBtnW = 28;
        int grpBtnW = 58;
        int usersBtnW = 48;
        int membersBtnW = 58;
        boolean showMembersBtn = currentMode == Mode.CHAT_VIEW && activeChat != null
                && "GROUP".equalsIgnoreCase(activeChat.chatType);
        int closeBtnX = screenW - 12 - closeBtnW;
        int grpBtnX = closeBtnX - 6 - grpBtnW;
        int usersBtnX = grpBtnX - 6 - usersBtnW;
        int membersBtnX = usersBtnX - 6 - membersBtnW;

        if (showMembersBtn && mouseX >= membersBtnX && mouseX <= membersBtnX + membersBtnW
                && mouseY >= headerBtnY && mouseY <= headerBtnY + headerBtnH) {
            showGroupMembersModal = !showGroupMembersModal;
            groupModalAddMode = false;
            groupModalScrollOffset = 0;
            playClickSound();
            return;
        }
        if (currentMode == Mode.CHAT_VIEW && activeChat != null && mouseX >= mainX + 16
                && mouseX <= (showMembersBtn ? membersBtnX : usersBtnX) - 8 && mouseY >= 8 && mouseY <= 38) {
            if ("GROUP".equalsIgnoreCase(activeChat.chatType)) {
                showGroupMembersModal = !showGroupMembersModal;
                groupModalAddMode = false;
                groupModalScrollOffset = 0;
                playClickSound();
                return;
            } else {
                DirectoryUser peer = PlumbillerChatManager.findUserByLower(activeChat.otherUsernameLower);
                if (peer != null) {
                    inspectedUser = peer;
                    playClickSound();
                    return;
                }
            }
        }
        if (mouseX >= usersBtnX && mouseX <= usersBtnX + usersBtnW && mouseY >= headerBtnY && mouseY <= headerBtnY + headerBtnH) {
            switchMode(Mode.DIRECTORY);
            playClickSound();
            return;
        }
        if (mouseX >= grpBtnX && mouseX <= grpBtnX + grpBtnW && mouseY >= headerBtnY && mouseY <= headerBtnY + headerBtnH) {
            switchMode(Mode.NEW_GROUP);
            playClickSound();
            return;
        }
        if (mouseX >= closeBtnX && mouseX <= closeBtnX + closeBtnW && mouseY >= headerBtnY && mouseY <= headerBtnY + headerBtnH) {
            playClickSound();
            this.onClose();
            return;
        }


        if (mouseX >= railW + 6 && mouseX <= sideX2 - 6 && mouseY >= 68 && mouseY <= screenH - 52) {
            String filterQ = sidebarSearchBox != null ? sidebarSearchBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
            List<StoredChat> filteredDms = new ArrayList<>();
            for (StoredChat c : getDirectChats()) {
                String t = c.title != null ? c.title.toLowerCase(Locale.ROOT) : "";
                DirectoryUser peer = PlumbillerChatManager.findUserByLower(c.otherUsernameLower);
                String disp = peer != null && peer.displayName != null ? peer.displayName.toLowerCase(Locale.ROOT) : "";
                if (filterQ.isEmpty() || t.contains(filterQ) || disp.contains(filterQ)) filteredDms.add(c);
            }
            int idx = (mouseY - 68 + sidebarScrollOffset) / 40;
            if (idx >= 0 && idx < filteredDms.size()) {
                activeChat = filteredDms.get(idx);
                switchMode(Mode.CHAT_VIEW);
                playClickSound();
                return;
            }
        }

        if (currentMode == Mode.CHAT_VIEW) {
            if (activeChat == null) {
                int padX = mainX + 20;
                int maxW = Math.max(80, mainW - 40);
                int y = 48 + 28
                        + this.font.split(Component.literal("No conversation selected."), maxW).size() * 13 + 6
                        + this.font.split(Component.literal("Click 'Users' in the top bar (or USERS on the left) to see everyone on PlumbillerChat and send a friend request."), maxW).size() * 13 + 10;
                int btnW = Math.min(180, maxW);
                if (mouseX >= padX && mouseX <= padX + btnW && mouseY >= y && mouseY <= y + 26) {
                    switchMode(Mode.DIRECTORY);
                    playClickSound();
                }
                return;
            }

            if ("DIRECT".equalsIgnoreCase(activeChat.chatType)) {
                DirectoryUser peer = PlumbillerChatManager.findUserByLower(activeChat.otherUsernameLower);
                if (PlumbillerChatManager.isBlocked(activeChat.otherUsernameLower)) {
                    int unblkX = mainX + mainW - 92;
                    if (mouseX >= unblkX && mouseX <= unblkX + 68 && mouseY >= 48 + 9 && mouseY <= 48 + 25) {
                        PlumbillerChatManager.unblockUser(activeChat.otherUsernameLower)
                                .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                        playClickSound();
                        return;
                    }
                } else if (peer != null && peer.keyChangedWarning) {
                    int trustX = mainX + mainW - 92;
                    if (mouseX >= trustX && mouseX <= trustX + 68 && mouseY >= 48 + 9 && mouseY <= 48 + 25) {
                        PlumbillerChatManager.acknowledgeKeyChange(peer.usernameLower);
                        showBanner("Trusted new RSA key for " + peer.username);
                        playClickSound();
                        return;
                    }
                }
            }

            int replyBarH = replyingTo != null ? 20 : 0;
            int attachBarH = pendingMapShare != null ? 22 : 0;
            int typingBarH = !PlumbillerChatManager.getTypingUsers(activeChat.chatId).isEmpty() ? 14 : 0;
            int logY1 = 52;
            int logY2 = screenH - (56 + replyBarH + attachBarH + typingBarH) - 10;
            int scrollTrackX = mainX + mainW - 6;
            if (mouseX >= scrollTrackX - 4 && mouseX <= scrollTrackX + 6 && mouseY >= logY1 && mouseY <= logY2) {
                isDraggingScrollbar = true;
                scrollDragStartY = mouseY;
                scrollDragStartOffset = chatScrollOffset;
                return;
            }

            if (mouseY >= logY1 && mouseY <= logY2) {
                for (int i = chatCardHits.size() - 1; i >= 0; --i) {
                    CardHit hit = chatCardHits.get(i);
                    if (hit.contains(mouseX, mouseY)) {
                        hit.action().run();
                        playClickSound();
                        return;
                    }
                }
            }


            if (mouseX >= mainX + 12 && mouseX <= mainX + 46 && mouseY >= logY1 && mouseY <= logY2) {
                List<StoredMessage> msgs = PlumbillerChatManager.getMessagesSnapshot(activeChat.chatId);
                int maxTextW = Math.max(80, mainW - 80);
                int totalMsgH = 0;
                List<Integer> heights = new ArrayList<>(msgs.size());
                for (StoredMessage m : msgs) {
                    int h = getMessageHeight(m, maxTextW);
                    heights.add(h);
                    totalMsgH += h;
                }
                int visibleH = Math.max(0, logY2 - logY1);
                int maxScroll = Math.max(0, totalMsgH - visibleH);
                int curOffset = Mth.clamp(chatScrollOffset, 0, maxScroll);
                int curY = logY2 - totalMsgH + curOffset;
                int count = Math.min(msgs.size(), heights.size());
                for (int i = 0; i < count; i++) {
                    int mh = heights.get(i);
                    if (mouseY >= curY && mouseY <= curY + mh) {
                        StoredMessage clickedMsg = msgs.get(i);
                        if (clickedMsg.fromMe) {
                            switchMode(Mode.PROFILE_EDIT);
                        } else {
                            DirectoryUser u = PlumbillerChatManager.findUserByLower(clickedMsg.senderLower);
                            if (u != null) inspectedUser = u;
                        }
                        playClickSound();
                        return;
                    }
                    curY += mh;
                }
            }

            int inputContainerX = mainX + 14;
            int inputContainerY = screenH - 52;
            int inputContainerW = mainW - 28;
            if (pendingMapShare != null) {
                int abY = inputContainerY - replyBarH - 22;
                if (mouseX >= inputContainerX + inputContainerW - 24 && mouseX <= inputContainerX + inputContainerW
                        && mouseY >= abY && mouseY <= abY + 20) {
                    pendingMapShare = null;
                    playClickSound();
                    return;
                }
            }
            if (replyingTo != null) {
                int rbY = inputContainerY - 22;
                if (mouseX >= inputContainerX + inputContainerW - 24 && mouseX <= inputContainerX + inputContainerW
                        && mouseY >= rbY && mouseY <= rbY + 20) {
                    replyingTo = null;
                    playClickSound();
                    return;
                }
            }

            int plusAttachX = inputContainerX + 6;
            int plusAttachY = inputContainerY + 6;
            if (mouseX >= plusAttachX && mouseX <= plusAttachX + 24 && mouseY >= plusAttachY && mouseY <= plusAttachY + 26) {
                openMapPicker();
                playClickSound();
                return;
            }

            int sendX = inputContainerX + inputContainerW - 62;
            int sendY = inputContainerY + 6;
            if (mouseX >= sendX && mouseX <= sendX + 54 && mouseY >= sendY && mouseY <= sendY + 26) {
                sendCurrentMessage();
                playClickSound();
                return;
            }
        }

        if (currentMode == Mode.DIRECTORY) {
            int padX = mainX + 16;
            int contentW = Math.max(100, mainW - 32);
            int itemY1 = 48 + 52 + 36 + 16;
            int itemH = 46;
            List<DirectoryUser> users = getFilteredDirectory();
            if (mouseX >= padX && mouseX <= padX + contentW && mouseY >= itemY1 && mouseY <= screenH - 14) {
                int idx = (mouseY - itemY1 + directoryScrollOffset) / itemH;
                if (idx >= 0 && idx < users.size()) {
                    DirectoryUser u = users.get(idx);
                    int rightEdge = padX + contentW - 8;
                    boolean isBlocked = PlumbillerChatManager.isBlocked(u.usernameLower);
                    boolean isFriend = PlumbillerChatManager.isFriend(u.usernameLower);
                    boolean incoming = PlumbillerChatManager.hasIncomingRequestFrom(u.usernameLower);
                    boolean outgoing = PlumbillerChatManager.hasOutgoingRequestTo(u.usernameLower);


                    int btnZoneStart = isBlocked ? (rightEdge - 74)
                            : (incoming ? (rightEdge - 118) : (isFriend ? (rightEdge - 118) : (rightEdge - 80)));
                    if (mouseX < btnZoneStart) {
                        inspectedUser = u;
                        playClickSound();
                        return;
                    }

                    if (isBlocked) {
                        int blkX = rightEdge - 74;
                        if (mouseX >= blkX && mouseX <= blkX + 74) {
                            PlumbillerChatManager.unblockUser(u.username)
                                    .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                            playClickSound();
                        }
                    } else if (incoming) {
                        int accX = rightEdge - 118;
                        int decX = rightEdge - 56;
                        if (mouseX >= accX && mouseX <= accX + 56) {
                            PlumbillerChatManager.respondFriendRequest(u.username, true)
                                    .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                            playClickSound();
                        } else if (mouseX >= decX && mouseX <= decX + 56) {
                            PlumbillerChatManager.respondFriendRequest(u.username, false)
                                    .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                            playClickSound();
                        }
                    } else if (isFriend) {
                        int msgX = rightEdge - 118;
                        int remX = rightEdge - 58;
                        if (mouseX >= remX && mouseX <= remX + 58) {
                            PlumbillerChatManager.removeFriend(u.username)
                                    .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                            playClickSound();
                        } else if (mouseX >= msgX) {
                            activeChat = PlumbillerChatManager.openOrCreateLocalDirectChat(u);
                            switchMode(Mode.CHAT_VIEW);
                            playClickSound();
                        }
                    } else if (outgoing) {
                        int canX = rightEdge - 80;
                        if (mouseX >= canX && mouseX <= canX + 80) {
                            PlumbillerChatManager.removeFriend(u.username)
                                    .thenAccept(r -> mc.execute(() -> showBanner("Cancelled friend request.")));
                            playClickSound();
                        }
                    } else if (u.acceptFriendRequests) {
                        int addX = rightEdge - 80;
                        if (mouseX >= addX && mouseX <= addX + 80) {
                            PlumbillerChatManager.sendFriendRequest(u.username)
                                    .thenAccept(r -> mc.execute(() -> showBanner(r.message)));
                            playClickSound();
                        }
                    } else if (u.allowNonFriendDms) {
                        int msgX = rightEdge - 66;
                        if (mouseX >= msgX && mouseX <= msgX + 66) {
                            activeChat = PlumbillerChatManager.openOrCreateLocalDirectChat(u);
                            switchMode(Mode.CHAT_VIEW);
                            playClickSound();
                        }
                    }
                    return;
                }
            }
        }

        if (currentMode == Mode.PROFILE_EDIT && module != null) {
            int padX = mainX + 16;
            int contentW = Math.max(140, mainW - 32);


            int saveY = screenH - 36;
            if (mouseX >= padX && mouseX <= padX + contentW && mouseY >= saveY && mouseY <= saveY + 26) {
                if (profileDisplayBox != null) module.profileDisplayName.set(profileDisplayBox.getValue().trim());
                if (profileStatusBox != null) module.profileCustomStatus.set(profileStatusBox.getValue().trim());
                if (profilePronounsBox != null) module.profilePronouns.set(profilePronounsBox.getValue().trim());
                if (profileBioBox != null) module.profileBio.set(profileBioBox.getValue().trim());
                if (profileAvatarValBox != null) module.profileAvatarValue.set(profileAvatarValBox.getValue().trim());
                PlumbillerChatManager.saveAndSyncProfile(module).thenAccept(r -> {
                    if (mc != null) mc.execute(() -> showBanner(r.message));
                });
                playClickSound();
                return;
            }

            int y = 48 + 10 - profileScrollOffset + 88 + 12 + 13;
            PresenceState[] states = PresenceState.values();
            int gap = 6;
            int pillW = Math.max(40, (contentW - gap * 3) / 4);
            if (mouseY >= y && mouseY <= y + 22) {
                for (int i = 0; i < states.length; i++) {
                    int px = padX + i * (pillW + gap);
                    if (mouseX >= px && mouseX <= px + pillW) {
                        module.presenceState.set(states[i]);
                        PlumbillerChatManager.syncNowAsync();
                        showBanner("Status: " + states[i]);
                        playClickSound();
                        return;
                    }
                }
            }

            int swatchY = y + 30 + 13;
            int swSize = 18;
            if (mouseY >= swatchY && mouseY <= swatchY + swSize) {
                for (int i = 0; i < BANNER_SWATCHES.length; i++) {
                    int sx = padX + i * (swSize + 6);
                    if (mouseX >= sx && mouseX <= sx + swSize) {
                        module.profileBannerColor.set(BANNER_SWATCHES[i]);
                        playClickSound();
                        return;
                    }
                }
            }

            int avModeY = swatchY + 26;
            int avBtnX = padX + 86;
            int avBtnW = Math.min(180, contentW - 86);
            if (mouseX >= avBtnX && mouseX <= avBtnX + avBtnW && mouseY >= avModeY - 3 && mouseY <= avModeY + 15) {
                AvatarMode[] all = AvatarMode.values();
                AvatarMode next = all[(module.profileAvatarMode.get().ordinal() + 1) % all.length];
                module.profileAvatarMode.set(next);
                playClickSound();
                return;
            }

            int togglesY = avModeY + 22 + (11 + 28) * (module.profileAvatarMode.get() != AvatarMode.MC_SKIN ? 4 : 3) + 13;
            int togW = Math.max(60, (contentW - 6) / 2);
            if (mouseY >= togglesY && mouseY <= togglesY + 20) {
                if (mouseX >= padX && mouseX <= padX + togW) {
                    module.showCurrentServer.set(!module.showCurrentServer.get());
                    playClickSound();
                    return;
                } else if (mouseX >= padX + togW + 6 && mouseX <= padX + contentW) {
                    module.acceptFriendRequests.set(!module.acceptFriendRequests.get());
                    playClickSound();
                    return;
                }
            } else if (mouseY >= togglesY + 24 && mouseY <= togglesY + 44) {
                if (mouseX >= padX && mouseX <= padX + togW) {
                    module.allowNonFriendDms.set(!module.allowNonFriendDms.get());
                    playClickSound();
                    return;
                } else if (mouseX >= padX + togW + 6 && mouseX <= padX + contentW) {
                    module.sendTypingIndicator.set(!module.sendTypingIndicator.get());
                    playClickSound();
                    return;
                }
            }
        }

        if (currentMode == Mode.NEW_GROUP) {
            int padX = mainX + 16;
            int contentW = Math.max(100, mainW - 32);
            List<DirectoryUser> friends = PlumbillerChatManager.getFriends();
            int memberY1 = 48 + 52 + 36 + 16;
            int itemH = 30;
            if (mouseX >= padX && mouseX <= padX + contentW && mouseY >= memberY1 && mouseY < screenH - 56) {
                int idx = (mouseY - memberY1 + memberListScrollOffset) / itemH;
                if (idx >= 0 && idx < friends.size()) {
                    String lower = friends.get(idx).usernameLower;
                    if (selectedGroupMembers.contains(lower)) selectedGroupMembers.remove(lower);
                    else selectedGroupMembers.add(lower);
                    playClickSound();
                    return;
                }
            }
            int createW = Math.min(220, contentW);
            int createY = screenH - 46;
            if (mouseX >= padX && mouseX <= padX + createW && mouseY >= createY && mouseY <= createY + 30) {
                String gName = groupNameBox != null && !groupNameBox.getValue().trim().isEmpty()
                        ? groupNameBox.getValue().trim()
                        : "Encrypted Group";
                PlumbillerChatManager.createGroup(gName, new ArrayList<>(selectedGroupMembers))
                        .thenAccept(res -> {
                            if (mc != null) {
                                mc.execute(() -> {
                                    if (res.ok) {
                                        refreshData();
                                        for (StoredChat c : getGroupChats()) {
                                            if (Objects.equals(c.chatId, res.message)) {
                                                activeChat = c;
                                                break;
                                            }
                                        }
                                        switchMode(Mode.CHAT_VIEW);
                                    } else {
                                        showBanner("Group error: " + res.message);
                                    }
                                });
                            }
                        });
                playClickSound();
                return;
            }
        }

        if (currentMode == Mode.NETWORK_INFO) {
            ChatStorage.LocalIdentity me = PlumbillerChatManager.getIdentity();
            boolean connected = PlumbillerChatManager.isRelayConnected();
            String relay = PlumbillerChatManager.getRelayBaseUrl();
            int padX = mainX + 16;
            int cardW = Math.max(120, mainW - 32);
            int innerPad = 10;
            int innerW = cardW - innerPad * 2;
            int labelColW = Math.min(92, innerW / 3);
            int valW = Math.max(60, innerW - labelColW);

            String statusText = connected ? "● CONNECTED & SYNCED" : ("● " + (PlumbillerChatManager.getLastRelayError() != null ? PlumbillerChatManager.getLastRelayError() : "CONNECTING"));
            String encStr = me != null ? (me.keyBits + "-bit RSA-OAEP + AES-256-GCM") : "N/A";
            String safetyStr = me != null ? ChatCrypto.formatSafetyNumber(me.fingerprint) : "N/A";

            int card1Bot = 48 + 12 + 16 + 10
                    + Math.max(14, this.font.split(Component.literal(statusText), valW).size() * 11 + 4)
                    + Math.max(14, this.font.split(Component.literal(relay.isEmpty() ? "(Not Set)" : relay), valW).size() * 11 + 4)
                    + 14
                    + Math.max(14, this.font.split(Component.literal(encStr), valW).size() * 11 + 4)
                    + Math.max(14, this.font.split(Component.literal(safetyStr), valW).size() * 11 + 6)
                    + 4;

            String themeName = module != null ? module.themePreset.get().toString() : "Discord Dark";
            String pLine1 = "Click your avatar at the bottom-left to customize status, bio, banner & skin!";
            String pLine2 = "Theme: " + themeName + " (switch here or in Meteor -> PlumbillerChat)";
            String pLine3 = "Friends: " + PlumbillerChatManager.getFriends().size()
                    + "  •  Groups: " + PlumbillerChatManager.getGroups().size()
                    + "  •  Users: " + PlumbillerChatManager.getDirectory().size();

            int card2Bot = card1Bot + 10 + 10
                    + this.font.split(Component.literal(pLine1), innerW).size() * 11 + 4
                    + this.font.split(Component.literal(pLine2), innerW).size() * 11 + 4
                    + this.font.split(Component.literal(pLine3), innerW).size() * 11 + 8;

            int btnY = Math.max(card2Bot + 12, screenH - 42);
            if (btnY + 28 > screenH - 6) btnY = card2Bot + 8;
            int gap = 8;
            int btnW = Math.max(64, (cardW - gap * 2) / 3);
            int syncX = padX;
            int themeX = padX + btnW + gap;
            int bkpX = padX + (btnW + gap) * 2;

            if (mouseY >= btnY && mouseY <= btnY + 26) {
                if (mouseX >= syncX && mouseX <= syncX + btnW) {
                    PlumbillerChatManager.syncNowAsync();
                    showBanner("Syncing with relay...");
                    playClickSound();
                } else if (mouseX >= themeX && mouseX <= themeX + btnW && module != null) {
                    PlumbillerChatTheme.Preset[] all = PlumbillerChatTheme.Preset.values();
                    int next = (module.themePreset.get().ordinal() + 1) % all.length;
                    module.themePreset.set(all[next]);
                    showBanner("Theme: " + all[next]);
                    playClickSound();
                } else if (mouseX >= bkpX && mouseX <= bkpX + btnW) {
                    if (me != null) {
                        Path out = ChatStorage.exportIdentityBackup(me);
                        showBanner(out != null ? "Saved backup: " + out.getFileName() : "Backup failed");
                    }
                    playClickSound();
                }
            }
        }
    }

    private void openMapPicker() {
        showMapPickerModal = true;
        mapPickerScrollOffset = 0;
        if (mapPickerSearchBox != null) {
            mapPickerSearchBox.setValue("");
            this.setFocused(mapPickerSearchBox);
        }
        if (pickerCatalogFuture == null) {
            pickerCatalogFuture = MapStudioCatalog.buildSnapshotAsync(mc, InvUtils.getServerKey());
        }
    }

    private void renderMapShareCard(CompatGraphics ctx, Palette pal, MapSharePayload payload, int cx, int cy,
            int maxW, int clipTop, int clipBot, int mouseX, int mouseY) {
        int cardW = Math.min(340, maxW);
        int cardH = 110;
        if (cy + cardH < clipTop || cy > clipBot)
            return;

        ctx.fill(cx - 1, cy - 1, cx + cardW + 1, cy + cardH + 1, pal.divider);
        ctx.fill(cx, cy, cx + cardW, cy + cardH, pal.cardBg);
        ctx.fill(cx, cy, cx + 3, cy + cardH, payload.isGroup() ? 0xFFA855F7 : pal.accent);

        int prevBox = 88;
        int px = cx + 8;
        int py = cy + 10;
        MapShareCodec.drawPayloadPreview(mc, ctx, payload, px, py, prevBox, prevBox);
        boolean isBlurred = MapShareCodec.isNsfw(payload) && MapartHelper.isBlurNsfwActive();
        if (isBlurred) {
            int bw = this.font.width("NSFW BLURRED") + 6;
            int bx = px + (prevBox - bw) / 2;
            int by = py + prevBox - 14;
            ctx.fill(bx, by, bx + bw, by + 12, 0xCC7F1D1D);
            ctx.drawString(this.font, "NSFW BLURRED", bx + 3, by + 2, 0xFFFCA5A5, false);
        }
        int prevClipTop = Math.max(clipTop, py);
        int prevClipBot = Math.min(clipBot, py + prevBox);
        if (prevClipBot > prevClipTop) {
            chatCardHits.add(new CardHit(px, prevClipTop, prevBox, prevClipBot - prevClipTop, () -> {
                inspectedMapShare = payload;
                inspectedShareCol = 0;
                inspectedShareRow = 0;
                if (!payload.cells.isEmpty()) {
                    inspectedShareCol = payload.cells.getFirst().col;
                    inspectedShareRow = payload.cells.getFirst().row;
                }
            }));
        }

        int infoX = px + prevBox + 10;
        int infoW = Math.max(60, cardW - prevBox - 24);
        String badge = payload.isGroup() ? (" [" + payload.width + "x" + payload.height + "]") : " [1x1]";
        ctx.drawString(this.font, this.font.plainSubstrByWidth(payload.title + badge, infoW),
                infoX, cy + 7, pal.textPrimary, false);

        int iy = cy + 19;
        List<String> tags = MapShareCodec.collectAllTags(payload);
        if (!tags.isEmpty()) {
            int tx = infoX;
            for (String tagName : tags) {
                MapTag mt = MapTag.fromName(tagName);
                int tc = mt != null ? mt.accentColor : 0xFF38BDF8;
                int tbg = mt != null ? mt.bgColor : 0xFF1E293B;
                int tw = this.font.width(tagName) + 6;
                if (tx + tw > infoX + infoW)
                    break;
                ctx.fill(tx, iy, tx + tw, iy + 11, tbg);
                ctx.drawString(this.font, tagName, tx + 3, iy + 2, tc, false);
                tx += tw + 3;
            }
            iy += 14;
        }

        SharedMapTile firstTile = payload.tiles.getFirst();
        if (firstTile.meta != null) {
            if (firstTile.meta.stateText != null) {
                ctx.drawString(this.font, this.font.plainSubstrByWidth(firstTile.meta.stateText, infoW),
                        infoX, iy, 0xFF22C55E, false);
                iy += 11;
            }
            if (firstTile.meta.palette != null) {
                ctx.drawString(this.font,
                        this.font.plainSubstrByWidth("Palette: " + firstTile.meta.palette, infoW),
                        infoX, iy, pal.textSecondary, false);
                iy += 11;
            }
            if (firstTile.meta.geometry != null) {
                ctx.drawString(this.font,
                        this.font.plainSubstrByWidth("Geom: " + firstTile.meta.geometry, infoW),
                        infoX, iy, pal.textMuted, false);
                iy += 11;
            }
            if (firstTile.meta.colors != null) {
                ctx.drawString(this.font,
                        this.font.plainSubstrByWidth("Colors: " + firstTile.meta.colors, infoW),
                        infoX, iy, pal.textMuted, false);
            }
        }

        int btnY = cy + cardH - 22;
        int inspW = Math.min(72, Math.max(48, (infoW - 6) / 2));
        int saveW = Math.min(82, Math.max(52, infoW - inspW - 6));
        boolean hInsp = mouseX >= infoX && mouseX <= infoX + inspW && mouseY >= btnY && mouseY <= btnY + 16;
        ctx.fill(infoX, btnY, infoX + inspW, btnY + 16, hInsp ? pal.accentHover : pal.accent);
        String il = "Inspect";
        ctx.drawString(this.font, il, infoX + (inspW - this.font.width(il)) / 2, btnY + 4, 0xFFFFFFFF, false);

        int saveX = infoX + inspW + 6;
        boolean hSave = mouseX >= saveX && mouseX <= saveX + saveW && mouseY >= btnY && mouseY <= btnY + 16;
        ctx.fill(saveX, btnY, saveX + saveW, btnY + 16, hSave ? pal.cardSelectedBg : pal.railBg);
        String sl = "Save";
        ctx.drawString(this.font, sl, saveX + (saveW - this.font.width(sl)) / 2, btnY + 4, 0xFFFFFFFF, false);

        int btnClipTop = Math.max(clipTop, btnY);
        int btnClipBot = Math.min(clipBot, btnY + 16);
        if (btnClipBot > btnClipTop) {
            chatCardHits.add(new CardHit(infoX, btnClipTop, inspW, btnClipBot - btnClipTop, () -> {
                inspectedMapShare = payload;
                inspectedShareCol = 0;
                inspectedShareRow = 0;
                if (!payload.cells.isEmpty()) {
                    inspectedShareCol = payload.cells.getFirst().col;
                    inspectedShareRow = payload.cells.getFirst().row;
                }
            }));
            chatCardHits.add(new CardHit(saveX, btnClipTop, saveW, btnClipBot - btnClipTop,
                    () -> showBanner(MapShareCodec.saveToLocalCollection(payload))));
        }
    }

    private void renderMapPickerModal(CompatGraphics ctx, Palette pal, int mainX, int mainY, int mainW, int screenH,
            int mouseX, int mouseY) {
        int modalW = Math.min(420, Math.max(250, mainW - 24));
        int modalH = Math.min(340, screenH - 72);
        int modalX = mainX + (mainW - modalW) / 2;
        int modalY = mainY + Math.max(8, (screenH - 56 - modalH) / 2);

        ctx.fill(mainX, mainY, mainX + mainW, screenH, 0x88000000);
        ctx.fill(modalX - 1, modalY - 1, modalX + modalW + 1, modalY + modalH + 1, pal.accent);
        ctx.fill(modalX, modalY, modalX + modalW, modalY + modalH, pal.sidebarBg);
        ctx.fill(modalX, modalY, modalX + modalW, modalY + 26, pal.railBg);
        ctx.drawString(this.font, "Attach MapArt / Group (E2E Encrypted)", modalX + 10, modalY + 9, pal.textPrimary, false);

        int closeX = modalX + modalW - 24;
        int closeY = modalY + 4;
        boolean hClose = mouseX >= closeX && mouseX <= closeX + 18 && mouseY >= closeY && mouseY <= closeY + 18;
        ctx.fill(closeX, closeY, closeX + 18, closeY + 18, hClose ? pal.danger : pal.cardBg);
        ctx.drawString(this.font, "✕", closeX + 6, closeY + 5, 0xFFFFFFFF, false);
        modalHits.add(new CardHit(closeX, closeY, 18, 18, () -> showMapPickerModal = false));

        int padX = modalX + 10;
        int innerW = modalW - 20;
        int tabY = modalY + 32;
        int tabW = (innerW - 4) / 2;
        drawActionButton(ctx, pal, padX, tabY, tabW, 18, "Single Maps", !pickerGroupTab, mouseX, mouseY);
        modalHits.add(new CardHit(padX, tabY, tabW, 18, () -> {
            pickerGroupTab = false;
            mapPickerScrollOffset = 0;
        }));
        drawActionButton(ctx, pal, padX + tabW + 4, tabY, innerW - tabW - 4, 18, "Groups", pickerGroupTab, mouseX, mouseY);
        modalHits.add(new CardHit(padX + tabW + 4, tabY, innerW - tabW - 4, 18, () -> {
            pickerGroupTab = true;
            mapPickerScrollOffset = 0;
        }));

        int searchY = tabY + 24;
        ctx.fill(padX, searchY, padX + innerW - 60, searchY + 20, pal.railBg);
        if (mapPickerSearchBox != null) {
            mapPickerSearchBox.setX(padX + 5);
            mapPickerSearchBox.setY(searchY + 6);
            mapPickerSearchBox.setWidth(Math.max(60, innerW - 70));
            if (!mapPickerSearchBox.isFocused() && mapPickerSearchBox.getValue().isEmpty()) {
                ctx.drawString(this.font, "Filter by name...", padX + 5, searchY + 6, pal.textMuted, false);
            }
        }
        drawActionButton(ctx, pal, padX + innerW - 56, searchY, 56, 20, "Refresh", false, mouseX, mouseY);
        modalHits.add(new CardHit(padX + innerW - 56, searchY, 56, 20, () -> {
            pickerCatalogFuture = MapStudioCatalog.buildSnapshotAsync(mc, InvUtils.getServerKey());
            showBanner("Scanning map collection...");
        }));

        int listTop = searchY + 26;
        int listBottom = modalY + modalH - 10;
        int viewH = Math.max(20, listBottom - listTop);
        String q = mapPickerSearchBox != null ? mapPickerSearchBox.getValue().trim().toLowerCase(Locale.ROOT) : "";

        ctx.enableScissor(modalX + 2, listTop, modalX + modalW - 2, listBottom);
        if (pickerCatalog == null) {
            ctx.drawString(this.font, "Loading map collection...", padX, listTop + 10, pal.textMuted, false);
            ctx.disableScissor();
            return;
        }

        if (!pickerGroupTab) {
            List<StudioMapEntry> entries = new ArrayList<>();
            for (StudioMapEntry e : pickerCatalog.allEntries) {
                if (q.isEmpty() || e.getPrimaryName().toLowerCase(Locale.ROOT).contains(q)) {
                    entries.add(e);
                }
            }
            if (entries.isEmpty()) {
                ctx.drawString(this.font, "No cached maps found. Press Refresh or scan in Studio.",
                        padX, listTop + 10, pal.textMuted, false);
            }
            int rowH = 40;
            int maxScroll = Math.max(0, entries.size() * rowH - viewH);
            mapPickerScrollOffset = Mth.clamp(mapPickerScrollOffset, 0, maxScroll);
            int curY = listTop - mapPickerScrollOffset;
            for (StudioMapEntry e : entries) {
                if (curY + rowH >= listTop && curY <= listBottom) {
                    boolean hov = mouseX >= padX && mouseX <= padX + innerW && mouseY >= Math.max(listTop, curY)
                            && mouseY <= Math.min(listBottom, curY + rowH - 4);
                    ctx.fill(padX, curY, padX + innerW, curY + rowH - 4, hov ? pal.cardHoverBg : pal.cardBg);
                    if (e.state != null && e.state.colors != null && mc != null) {
                        boolean blur = MapTagManager.hasTag(e.colorsId, MapTag.NSFW) && MapartHelper.isBlurNsfwActive();
                        var tex = MapShareCodec.getOrCreatePreviewTexture(mc, e.colorsId, e.state.colors, 0, blur);
                        if (tex != null) {
                            com.Plumbiller.publicaddon.util.MultiVersionCompat.drawTexture(ctx, tex, padX + 4, curY + 3, 30, 30, false);
                        }
                    }
                    String tStr = String.join(", ", MapTagManager.getTagLabels(e.colorsId));
                    ctx.drawString(this.font, this.font.plainSubstrByWidth(e.getPrimaryName(), innerW - 108),
                            padX + 40, curY + 6, pal.textPrimary, false);
                    ctx.drawString(this.font, this.font.plainSubstrByWidth(tStr.isEmpty() ? "No tags" : tStr, innerW - 108),
                            padX + 40, curY + 19, pal.textMuted, false);
                    int attX = padX + innerW - 60;
                    drawActionButton(ctx, pal, attX, curY + 7, 54, 22, "Attach", true, mouseX, mouseY);
                    int hitTop = Math.max(listTop, curY);
                    int hitBot = Math.min(listBottom, curY + rowH - 4);
                    if (hitBot > hitTop) {
                        modalHits.add(new CardHit(padX, hitTop, innerW, hitBot - hitTop, () -> {
                            pendingMapShare = MapShareCodec.buildSingle(e);
                            showMapPickerModal = false;
                            if (inputMsgBox != null) this.setFocused(inputMsgBox);
                        }));
                    }
                }
                curY += rowH;
            }
        } else {
            List<com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GroupInfo> grps = new ArrayList<>();
            for (com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GroupInfo g : pickerCatalog.groups) {
                if (!g.resolved().isEmpty() && (q.isEmpty() || g.name().toLowerCase(Locale.ROOT).contains(q))) {
                    grps.add(g);
                }
            }
            if (grps.isEmpty()) {
                ctx.drawString(this.font, "No saved groups found. Create or import a group in MapArt Studio.",
                        padX, listTop + 10, pal.textMuted, false);
            }
            int rowH = 44;
            int maxScroll = Math.max(0, grps.size() * rowH - viewH);
            mapPickerScrollOffset = Mth.clamp(mapPickerScrollOffset, 0, maxScroll);
            int curY = listTop - mapPickerScrollOffset;
            for (com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GroupInfo g : grps) {
                if (curY + rowH >= listTop && curY <= listBottom) {
                    boolean hov = mouseX >= padX && mouseX <= padX + innerW && mouseY >= Math.max(listTop, curY)
                            && mouseY <= Math.min(listBottom, curY + rowH - 4);
                    ctx.fill(padX, curY, padX + innerW, curY + rowH - 4, hov ? pal.cardHoverBg : pal.cardBg);
                    ctx.drawString(this.font, this.font.plainSubstrByWidth(g.name(), innerW - 82),
                            padX + 8, curY + 6, pal.textPrimary, false);
                    ctx.drawString(this.font, g.resolved().size() + " maps in group",
                            padX + 8, curY + 20, pal.textMuted, false);
                    drawActionButton(ctx, pal, padX + innerW - 68, curY + 9, 62, 22, "Attach", true, mouseX, mouseY);
                    int hitTop = Math.max(listTop, curY);
                    int hitBot = Math.min(listBottom, curY + rowH - 4);
                    if (hitBot > hitTop) {
                        modalHits.add(new CardHit(padX, hitTop, innerW, hitBot - hitTop, () -> {
                            MapSharePayload built = MapShareCodec.buildFromGroup(g, pickerCatalog);
                            if (built == null) {
                                showBanner("Failed to package group '" + g.name() + "'.");
                                return;
                            }
                            pendingMapShare = built;
                            showMapPickerModal = false;
                            if (inputMsgBox != null) this.setFocused(inputMsgBox);
                        }));
                    }
                }
                curY += rowH;
            }
        }
        ctx.disableScissor();
    }

    private void renderInspectedShareModal(CompatGraphics ctx, Palette pal, int mainX, int mainY, int mainW, int screenH,
            int mouseX, int mouseY) {
        MapSharePayload p = inspectedMapShare;
        if (p == null)
            return;

        int modalW = Math.min(440, Math.max(260, mainW - 24));
        int modalH = Math.min(340, screenH - 72);
        int modalX = mainX + (mainW - modalW) / 2;
        int modalY = mainY + Math.max(8, (screenH - 56 - modalH) / 2);

        ctx.fill(mainX, mainY, mainX + mainW, screenH, 0x88000000);
        ctx.fill(modalX - 1, modalY - 1, modalX + modalW + 1, modalY + modalH + 1, pal.accent);
        ctx.fill(modalX, modalY, modalX + modalW, modalY + modalH, pal.sidebarBg);
        ctx.fill(modalX, modalY, modalX + modalW, modalY + 26, pal.railBg);
        String headerTitle = p.title + (p.isGroup() ? (" (" + p.width + "x" + p.height + " Group)") : " (1x1)");
        ctx.drawString(this.font, this.font.plainSubstrByWidth(headerTitle, modalW - 40),
                modalX + 10, modalY + 9, pal.textPrimary, false);

        int closeX = modalX + modalW - 24;
        int closeY = modalY + 4;
        boolean hClose = mouseX >= closeX && mouseX <= closeX + 18 && mouseY >= closeY && mouseY <= closeY + 18;
        ctx.fill(closeX, closeY, closeX + 18, closeY + 18, hClose ? pal.danger : pal.cardBg);
        ctx.drawString(this.font, "✕", closeX + 6, closeY + 5, 0xFFFFFFFF, false);
        modalHits.add(new CardHit(closeX, closeY, 18, 18, () -> inspectedMapShare = null));


        int leftBoxSize = Math.min(180, (modalW - 30) / 2);
        int gx = modalX + 12;
        int gy = modalY + 34;
        boolean blur = MapShareCodec.isNsfw(p) && MapartHelper.isBlurNsfwActive();

        int cols = Math.max(1, p.width);
        int rows = Math.max(1, p.height);
        int tilePx = Math.max(1, Math.min(leftBoxSize / cols, leftBoxSize / rows));
        int ox = gx + (leftBoxSize - tilePx * cols) / 2;
        int oy = gy + (leftBoxSize - tilePx * rows) / 2;
        ctx.fill(gx, gy, gx + leftBoxSize, gy + leftBoxSize, pal.railBg);
        for (SharedGridCell cell : p.cells) {
            SharedMapTile t = p.findTile(cell.uuid);
            if (t == null)
                continue;
            int tx = ox + cell.col * tilePx;
            int ty = oy + cell.row * tilePx;
            var tex = MapShareCodec.getOrCreateTileTexture(mc, t, cell.rotSteps, blur);
            if (tex != null) {
                com.Plumbiller.publicaddon.util.MultiVersionCompat.drawTexture(ctx, tex, tx, ty, tilePx, tilePx, false);
            }
            boolean sel = cell.col == inspectedShareCol && cell.row == inspectedShareRow;
            MapStudioRenderUtils.drawBorder(ctx, tx, ty, tx + tilePx, ty + tilePx, sel ? 0xFFFFFFFF : 0x55334155, sel ? 2 : 1);
            modalHits.add(new CardHit(tx, ty, tilePx, tilePx, () -> {
                inspectedShareCol = cell.col;
                inspectedShareRow = cell.row;
            }));
        }
        if (blur) {
            int bw = this.font.width("NSFW BLURRED") + 8;
            int bx = gx + (leftBoxSize - bw) / 2;
            ctx.fill(bx, gy + leftBoxSize - 16, bx + bw, gy + leftBoxSize - 3, 0xCC7F1D1D);
            ctx.drawString(this.font, "NSFW BLURRED", bx + 4, gy + leftBoxSize - 13, 0xFFFCA5A5, false);
        }


        int ix = gx + leftBoxSize + 12;
        int iw = modalX + modalW - ix - 12;
        int iy = modalY + 34;

        SharedGridCell selCell = p.findCell(inspectedShareCol, inspectedShareRow);
        if (selCell == null && !p.cells.isEmpty())
            selCell = p.cells.getFirst();
        SharedMapTile selTile = selCell != null ? p.findTile(selCell.uuid) : p.tiles.getFirst();

        if (selTile != null) {
            ctx.drawString(this.font, this.font.plainSubstrByWidth("Name: " + (selTile.name != null ? selTile.name : p.title), iw), ix, iy, pal.textPrimary, false);
            iy += 12;
            if (p.isGroup() && selCell != null) {
                ctx.drawString(this.font, "Grid Pos: (" + selCell.col + ", " + selCell.row + ")  Rot: " + (selCell.rotSteps * 90) + "°",
                        ix, iy, 0xFF38BDF8, false);
                iy += 12;
            }
            String idLine = "ID: " + (selTile.mapId != null ? "#" + selTile.mapId : "Cached")
                    + (selTile.dimension != null ? "  |  " + selTile.dimension.replace("minecraft:", "") : "");
            ctx.drawString(this.font, this.font.plainSubstrByWidth(idLine, iw), ix, iy, pal.textMuted, false);
            iy += 12;
            if (selTile.uuid != null) {
                ctx.drawString(this.font, this.font.plainSubstrByWidth("UUID: " + selTile.uuid.substring(0, Math.min(18, selTile.uuid.length())) + "...", iw),
                        ix, iy, pal.textSecondary, false);
                iy += 12;
            }

            List<String> tList = selTile.tags != null ? selTile.tags : List.of();
            String tagLine = tList.isEmpty() ? "Tags: None" : ("Tags: " + String.join(", ", tList));
            ctx.drawString(this.font, this.font.plainSubstrByWidth(tagLine, iw), ix, iy,
                    tList.contains("NSFW") ? 0xFFF87171 : 0xFF38BDF8, false);
            iy += 14;

            if (selTile.meta != null) {
                if (selTile.meta.stateText != null) {
                    ctx.drawString(this.font, this.font.plainSubstrByWidth(selTile.meta.stateText, iw), ix, iy, 0xFF22C55E, false);
                    iy += 11;
                }
                if (selTile.meta.palette != null) {
                    ctx.drawString(this.font, this.font.plainSubstrByWidth("Palette: " + selTile.meta.palette, iw), ix, iy, pal.textPrimary, false);
                    iy += 11;
                }
                if (selTile.meta.geometry != null) {
                    ctx.drawString(this.font, this.font.plainSubstrByWidth("Geometry: " + selTile.meta.geometry, iw), ix, iy, pal.textSecondary, false);
                    iy += 11;
                }
                if (selTile.meta.colors != null) {
                    ctx.drawString(this.font, this.font.plainSubstrByWidth("Colors: " + selTile.meta.colors, iw), ix, iy, 0xFF4ADE80, false);
                    iy += 11;
                }
                if (selTile.meta.water != null) {
                    ctx.drawString(this.font, this.font.plainSubstrByWidth("Water: " + selTile.meta.water, iw), ix, iy, 0xFF60A5FA, false);
                    iy += 11;
                }
                if (selTile.meta.transparent != null) {
                    ctx.drawString(this.font, this.font.plainSubstrByWidth("Transp: " + selTile.meta.transparent, iw), ix, iy, 0xFF22D3EE, false);
                    iy += 11;
                }
                if (selTile.meta.voidShadow != null) {
                    ctx.drawString(this.font, this.font.plainSubstrByWidth("Void Shadow: " + selTile.meta.voidShadow, iw), ix, iy, 0xFFC084FC, false);
                    iy += 11;
                }
                if (selTile.meta.flags != null) {
                    ctx.drawString(this.font, this.font.plainSubstrByWidth("Flags: " + selTile.meta.flags, iw), ix, iy, 0xFFF87171, false);
                }
            }
        }

        int btnY = modalY + modalH - 32;
        int halfW = (modalW - 32) / 2;
        drawActionButton(ctx, pal, modalX + 12, btnY, halfW, 22, "Save to Studio", true, mouseX, mouseY);
        modalHits.add(new CardHit(modalX + 12, btnY, halfW, 22, () -> showBanner(MapShareCodec.saveToLocalCollection(p))));

        drawActionButton(ctx, pal, modalX + 20 + halfW, btnY, halfW, 22, "Close", false, mouseX, mouseY);
        modalHits.add(new CardHit(modalX + 20 + halfW, btnY, halfW, 22, () -> inspectedMapShare = null));
    }

    private void playClickSound() {
        if (this.minecraft != null) {
            this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }
}
