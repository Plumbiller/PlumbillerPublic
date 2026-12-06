package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.mapart.MapColorUtils;
import com.Plumbiller.publicaddon.mapart.MapColorUtils.MapColorData;
import com.Plumbiller.publicaddon.mapart.MapColorUtils.Palette;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils.UnlockedMapHandling;
import com.Plumbiller.publicaddon.mapart.MapGuiActions;
import com.Plumbiller.publicaddon.mapart.MapFrameSelector;
import com.Plumbiller.publicaddon.mapart.MapGuiActions.BundleSelectPrio;
import com.Plumbiller.publicaddon.mapart.MapGuiOverlay;
import com.Plumbiller.publicaddon.mapart.MapPlacementManager;
import com.Plumbiller.publicaddon.mapart.MapPreviewTooltip;
import com.Plumbiller.publicaddon.mapart.MapStateCacher;
import com.Plumbiller.publicaddon.mapart.MapStateCacher.CacheMode;
import com.Plumbiller.publicaddon.mapart.MapStateTracker;
import com.Plumbiller.publicaddon.mapart.MapStateTracker.FrameHighlight;
import com.Plumbiller.publicaddon.mapart.MapTagManager;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioSession;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.inv.ClickUtils;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import meteordevelopment.meteorclient.events.entity.EntityRemovedEvent;
import meteordevelopment.meteorclient.events.entity.player.AttackEntityEvent;
import meteordevelopment.meteorclient.events.entity.player.InteractBlockEvent;
import meteordevelopment.meteorclient.events.entity.player.InteractEntityEvent;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.ItemStackTooltipEvent;
import meteordevelopment.meteorclient.events.game.OpenScreenEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.render.TooltipDataEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;


public class MapartHelper extends Module {
    public enum InvisibleIframeMode {
        OFF("Off"),
        SEMI_TRANSPARENT("Semi-Transparent Only"),
        ALL("All Maps");

        private final String title;

        InvisibleIframeMode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public enum TooltipDisplayMode {
        OFF("Off"),
        ADVANCED_TOOLTIPS("Advanced Tooltips (F3+H)"),
        ON("Always On");

        private final String title;

        TooltipDisplayMode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public enum SelectorDisplayMode {
        OFF("Off"),
        HIGHLIGHT_FRAMES("Highlight Item Frame"),
        SOLID_AREA("Solid Area");

        private final String title;

        SelectorDisplayMode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    private static final boolean EXTERNAL_MAP_IN_SLOT_LOADED = FabricLoader.getInstance().isModLoaded("map-in-slot");
    private static volatile MapartHelper instance;
    private static long lastOffhandNotifyMs;

    private final SettingGroup sgPreview = settings.createGroup("Preview & Slot");
    private final SettingGroup sgTooltips = settings.createGroup("Tooltips & Metadata");
    private final SettingGroup sgHighlights = settings.createGroup("Highlights & Colors");
    private final SettingGroup sgVisuals = settings.createGroup("Visuals & Groups");
    private final SettingGroup sgCache = settings.createGroup("Map Cache");
    private final SettingGroup sgGuiButtons = settings.createGroup("GUI Buttons & Bundles");
    private final SettingGroup sgPlacement = settings.createGroup("Placement & Hanging");
    private final SettingGroup sgSelector = settings.createGroup("Group Selector");
    private final SettingGroup sgFilters = settings.createGroup("Filters & Rate Limit");


    public final Setting<Boolean> mapPreview = sgPreview.add(new BoolSetting.Builder()
            .name("map-preview")
            .description("Display a hovered filled map's image preview inside GUI tooltips.")
            .defaultValue(true)
            .build());

    public final Setting<Boolean> previewOnlyInInventory = sgPreview.add(new BoolSetting.Builder()
            .name("preview-only-in-inventory")
            .description("Only display map preview inside the player Inventory GUI (disable to show in chests/shulkers too).")
            .defaultValue(true)
            .visible(mapPreview::get)
            .build());

    public final Setting<Double> previewScale = sgPreview.add(new DoubleSetting.Builder()
            .name("preview-scale")
            .description("Scale multiplier for the hovered map tooltip image.")
            .defaultValue(1.0)
            .min(0.25)
            .max(3.0)
            .sliderMin(0.5)
            .sliderMax(2.0)
            .visible(mapPreview::get)
            .build());

    public final Setting<Boolean> previewBackground = sgPreview.add(new BoolSetting.Builder()
            .name("preview-background")
            .description("Draw the vanilla parchment map background behind map previews.")
            .defaultValue(true)
            .visible(mapPreview::get)
            .build());

    public final Setting<Boolean> mapInSlot = sgPreview.add(new BoolSetting.Builder()
            .name("map-in-slot")
            .description("Render loaded map images directly inside inventory slots (off by default; auto-skipped if map-in-slot mod is installed).")
            .defaultValue(false)
            .build());

    public final Setting<Boolean> blurNsfwMaps = sgPreview.add(new BoolSetting.Builder()
            .name("blur-nsfw-maps")
            .description("Blur maps tagged as NSFW in MapArt Studio, tooltips/slots, held maps, and item frames.")
            .defaultValue(true)
            .build());

    public final Setting<Integer> blurNsfwStrength = sgPreview.add(new IntSetting.Builder()
            .name("blur-nsfw-strength")
            .description("Blur intensity for NSFW-tagged maps (1 = light blur, 10 = heavy blur).")
            .defaultValue(6)
            .min(1)
            .max(10)
            .sliderMin(1)
            .sliderMax(10)
            .visible(blurNsfwMaps::get)
            .onChanged(v -> MapTagManager.invalidateBlurCache())
            .build());

    public final Setting<Boolean> dragGhostItemFix = sgPreview.add(new BoolSetting.Builder()
            .name("drag-ghost-item-fix")
            .description("Prevent accidental drag-splitting on unstackable items, banners, and non-monocolor maps.")
            .defaultValue(true)
            .build());


    public final Setting<TooltipDisplayMode> showMapMetadata = sgTooltips.add(new EnumSetting.Builder<TooltipDisplayMode>()
            .name("map-metadata-tooltip")
            .description("Show palette, staircase/flat, color count, transparency, void shadow, and noobline metadata on filled maps.")
            .defaultValue(TooltipDisplayMode.ON)
            .build());

    public final Setting<Boolean> showMetadataUuid = sgTooltips.add(new BoolSetting.Builder()
            .name("metadata-uuid")
            .description("Show the map image hash UUID in map tooltips.")
            .defaultValue(false)
            .visible(() -> showMapMetadata.get() != TooltipDisplayMode.OFF)
            .build());

    public final Setting<Boolean> showMetadataStaircase = sgTooltips.add(new BoolSetting.Builder()
            .name("metadata-staircase")
            .description("Show flat vs 3D staircase indicator and staircase percentage.")
            .defaultValue(true)
            .visible(() -> showMapMetadata.get() != TooltipDisplayMode.OFF)
            .build());

    public final Setting<Boolean> showMetadataMaterial = sgTooltips.add(new BoolSetting.Builder()
            .name("metadata-palette")
            .description("Show carpet / piston-clear / fullblock palette and carpet percentage.")
            .defaultValue(true)
            .visible(() -> showMapMetadata.get() != TooltipDisplayMode.OFF)
            .build());

    public final Setting<Boolean> showMetadataColors = sgTooltips.add(new BoolSetting.Builder()
            .name("metadata-color-counts")
            .description("Show unique shade/block counts and water depth levels.")
            .defaultValue(true)
            .visible(() -> showMapMetadata.get() != TooltipDisplayMode.OFF)
            .build());

    public final Setting<Boolean> showMetadataTags = sgTooltips.add(new BoolSetting.Builder()
            .name("metadata-tags")
            .description("Show transparency, void shadow (VS), and noobline tags.")
            .defaultValue(true)
            .visible(() -> showMapMetadata.get() != TooltipDisplayMode.OFF)
            .build());


    public final Setting<Boolean> highlightTooltip = sgHighlights.add(new BoolSetting.Builder()
            .name("highlight-tooltip-names")
            .description("Color map names and append status asterisks in tooltips (including shulkers and bundles).")
            .defaultValue(true)
            .build());

    public final Setting<Boolean> highlightContainerTitle = sgHighlights.add(new BoolSetting.Builder()
            .name("highlight-container-title")
            .description("Append status asterisks to container screen titles when they contain highlighted maps.")
            .defaultValue(true)
            .build());

    public final Setting<Boolean> highlightHeldHud = sgHighlights.add(new BoolSetting.Builder()
            .name("highlight-held-hud")
            .description("Apply map highlight color to the held item name HUD above the hotbar.")
            .defaultValue(true)
            .build());

    public final Setting<Boolean> highlightIframes = sgHighlights.add(new BoolSetting.Builder()
            .name("highlight-item-frames")
            .description("Show status-colored highlights above hung item frames.")
            .defaultValue(true)
            .build());

    public final Setting<SettingColor> colorInInv = sgHighlights.add(new ColorSetting.Builder()
            .name("color-in-inventory")
            .description("Color for maps already present in your inventory.")
            .defaultValue(new SettingColor(85, 255, 85))
            .build());

    public final Setting<SettingColor> colorNotInGroup = sgHighlights.add(new ColorSetting.Builder()
            .name("color-not-in-group")
            .description("Color for maps not included in the currently selected .mapartgroup.")
            .defaultValue(new SettingColor(255, 170, 0))
            .build());

    public final Setting<SettingColor> colorCensored = sgHighlights.add(new ColorSetting.Builder()
            .name("color-censored")
            .description("Color for censored/blanked maps.")
            .defaultValue(new SettingColor(255, 85, 85))
            .build());

    public final Setting<SettingColor> colorFromCache = sgHighlights.add(new ColorSetting.Builder()
            .name("color-from-cache")
            .description("Color for maps currently displayed from client cache before the server sends state.")
            .defaultValue(new SettingColor(85, 255, 255))
            .build());

    public final Setting<SettingColor> colorUnlocked = sgHighlights.add(new ColorSetting.Builder()
            .name("color-unlocked")
            .description("Color for unlocked maps.")
            .defaultValue(new SettingColor(255, 255, 85))
            .build());

    public final Setting<SettingColor> colorUnloaded = sgHighlights.add(new ColorSetting.Builder()
            .name("color-unloaded")
            .description("Color for unloaded maps inside containers/shulkers/bundles.")
            .defaultValue(new SettingColor(170, 170, 170))
            .build());

    public final Setting<SettingColor> colorInIframe = sgHighlights.add(new ColorSetting.Builder()
            .name("color-in-item-frame")
            .description("Color for maps currently hung in nearby item frames.")
            .defaultValue(new SettingColor(170, 85, 255))
            .build());

    public final Setting<SettingColor> colorMultiContainer = sgHighlights.add(new ColorSetting.Builder()
            .name("color-duplicate-in-container")
            .description("Asterisk color for duplicate maps within the same container.")
            .defaultValue(new SettingColor(255, 85, 255))
            .build());

    public final Setting<SettingColor> colorUnnamed = sgHighlights.add(new ColorSetting.Builder()
            .name("color-unnamed")
            .description("Color for unnamed filled maps.")
            .defaultValue(new SettingColor(170, 170, 170))
            .build());


    public final Setting<InvisibleIframeMode> invisibleIframes = sgVisuals.add(new EnumSetting.Builder<InvisibleIframeMode>()
            .name("invisible-item-frames")
            .description("Hide item frames holding semi-transparent maps (or all maps).")
            .defaultValue(InvisibleIframeMode.SEMI_TRANSPARENT)
            .build());

    public final Setting<String> defaultGroupName = sgVisuals.add(new StringSetting.Builder()
            .name("default-group")
            .description("Default .mapartgroup file name to load on join (leave blank to disable).")
            .defaultValue("")
            .onChanged(v -> {
                if (isActive()) {
                    MapGroupUtils.loadAndSelectDefaultGroup(v);
                    MapStateTracker.invalidateHighlightCaches();
                }
            })
            .build());

    public final Setting<UnlockedMapHandling> unlockedHandling = sgVisuals.add(new EnumSetting.Builder<UnlockedMapHandling>()
            .name("unlocked-map-handling")
            .description("How unlocked maps are treated in groups and duplicate checks.")
            .defaultValue(UnlockedMapHandling.SKIP)
            .onChanged(v -> MapGroupUtils.setUnlockedHandling(v))
            .build());

    public final Setting<Boolean> notifyNewMaps = sgVisuals.add(new BoolSetting.Builder()
            .name("new-map-notifier")
            .description("Notify in chat/actionbar when nearby item frames show maps missing from the selected group.")
            .defaultValue(true)
            .build());

    public final Setting<Integer> frameTrackingDistance = sgVisuals.add(new IntSetting.Builder()
            .name("frame-tracking-distance")
            .description("Distance around player to track hung item frame maps (0 = all loaded).")
            .defaultValue(48)
            .min(0)
            .max(200)
            .sliderMax(128)
            .build());

    public final Setting<Boolean> countNestedInventory = sgVisuals.add(new BoolSetting.Builder()
            .name("track-nested-inventory-maps")
            .description("Count maps inside bundles/shulkers in your inventory for frame/container highlights.")
            .defaultValue(true)
            .build());


    public final Setting<CacheMode> cacheMode = sgCache.add(new EnumSetting.Builder<CacheMode>()
            .name("cache-mode")
            .description("Cache loaded MapStates in memory or persistently on disk.")
            .defaultValue(CacheMode.MEMORY_AND_DISK)
            .onChanged(v -> applyCacheConfig())
            .build());

    public final Setting<Boolean> cacheUnlocked = sgCache.add(new BoolSetting.Builder()
            .name("cache-unlocked")
            .description("Allow caching unlocked maps.")
            .defaultValue(false)
            .onChanged(v -> applyCacheConfig())
            .build());

    public final Setting<Boolean> cacheById = sgCache.add(new BoolSetting.Builder()
            .name("cache-by-map-id")
            .description("Cache map states by numeric map ID (per server).")
            .defaultValue(false)
            .onChanged(v -> applyCacheConfig())
            .build());

    public final Setting<Boolean> cacheByName = sgCache.add(new BoolSetting.Builder()
            .name("cache-by-item-name")
            .description("Cache map states by custom item name (per server).")
            .defaultValue(true)
            .onChanged(v -> applyCacheConfig())
            .build());

    public final Setting<Boolean> cacheByInvPos = sgCache.add(new BoolSetting.Builder()
            .name("cache-by-inventory-slot")
            .description("Cache map states by player inventory slot index.")
            .defaultValue(false)
            .onChanged(v -> applyCacheConfig())
            .build());

    public final Setting<Boolean> cacheByEcPos = sgCache.add(new BoolSetting.Builder()
            .name("cache-by-enderchest-slot")
            .description("Cache map states by player ender chest slot index.")
            .defaultValue(true)
            .onChanged(v -> applyCacheConfig())
            .build());

    public final Setting<Boolean> cacheByContainerPos = sgCache.add(new BoolSetting.Builder()
            .name("cache-by-container-slot")
            .description("Cache map states by container block position and slot index.")
            .defaultValue(false)
            .onChanged(v -> applyCacheConfig())
            .build());


    public final Setting<Boolean> showGuiButtons = sgGuiButtons.add(new BoolSetting.Builder()
            .name("show-gui-buttons")
            .description("Display interactive MapartHelper action buttons inside Inventory, Chest, Shulker, Crafting, and Cartography GUIs.")
            .defaultValue(true)
            .build());

    public final Setting<Integer> buttonOffsetX = sgGuiButtons.add(new IntSetting.Builder()
            .name("button-offset-x")
            .description("Horizontal offset from the GUI's right edge (also draggable in-GUI via Edit UI).")
            .defaultValue(4)
            .min(-400)
            .max(400)
            .sliderMin(-250)
            .sliderMax(250)
            .visible(showGuiButtons::get)
            .build());

    public final Setting<Integer> buttonOffsetY = sgGuiButtons.add(new IntSetting.Builder()
            .name("button-offset-y")
            .description("Vertical offset from the GUI's top edge (also draggable in-GUI via Edit UI).")
            .defaultValue(0)
            .min(-250)
            .max(250)
            .sliderMin(-150)
            .sliderMax(150)
            .visible(showGuiButtons::get)
            .build());

    public final Setting<Double> buttonScale = sgGuiButtons.add(new DoubleSetting.Builder()
            .name("button-scale")
            .description("Scale multiplier for the GUI action buttons (also adjustable via Edit UI).")
            .defaultValue(1.0)
            .min(0.6)
            .max(1.8)
            .sliderMin(0.6)
            .sliderMax(1.8)
            .visible(showGuiButtons::get)
            .build());

    public final Setting<Boolean> useBundlePacket = sgGuiButtons.add(new BoolSetting.Builder()
            .name("use-bundle-item-packet")
            .description("Use 1.21.4+ BundleItemSelectedC2SPacket when withdrawing specific maps from bundles.")
            .defaultValue(true)
            .build());

    public final Setting<Boolean> bundlesAreReversed = sgGuiButtons.add(new BoolSetting.Builder()
            .name("bundles-reversed-index")
            .description("Reverse bundle selection order for modified bundle behavior.")
            .defaultValue(false)
            .build());

    public final Setting<Boolean> bundlePreferStow = sgGuiButtons.add(new BoolSetting.Builder()
            .name("bundle-prefer-stow")
            .description("Prefer stowing maps into bundles when both stowable and withdrawable maps exist.")
            .defaultValue(false)
            .build());

    public final Setting<BundleSelectPrio> bundleSelectPrioStow = sgGuiButtons.add(new EnumSetting.Builder<BundleSelectPrio>()
            .name("bundle-priority-stow")
            .description("Which bundle slot to select first when stowing maps.")
            .defaultValue(BundleSelectPrio.FULLEST_NOT_FULL)
            .build());

    public final Setting<BundleSelectPrio> bundleSelectPrioTake = sgGuiButtons.add(new EnumSetting.Builder<BundleSelectPrio>()
            .name("bundle-priority-take")
            .description("Which bundle slot to select first when taking maps out.")
            .defaultValue(BundleSelectPrio.EMPTIEST_NOT_EMPTY)
            .build());

    public final Setting<Boolean> bundleStowNonSingleMaps = sgGuiButtons.add(new BoolSetting.Builder()
            .name("bundle-stow-grouped-maps")
            .description("Allow stowing map groups (more than 1 unique piece) into bundles.")
            .defaultValue(true)
            .build());

    public final Setting<Integer> bundleTakeMax = sgGuiButtons.add(new IntSetting.Builder()
            .name("bundle-take-max")
            .description("Maximum stack size to withdraw at once from a bundle.")
            .defaultValue(64)
            .min(1)
            .max(64)
            .sliderMax(64)
            .build());

    public final Setting<Double> bundleCopyDelay = sgGuiButtons.add(new DoubleSetting.Builder()
            .name("bundle-copy-delay")
            .description("Wait time in seconds between copying each bundle during B-Copy to prevent packet kicks.")
            .defaultValue(1.0)
            .min(0.0)
            .max(5.0)
            .sliderMin(0.0)
            .sliderMax(3.0)
            .build());


    public final Setting<Boolean> handRestock = sgPlacement.add(new BoolSetting.Builder()
            .name("hand-restock")
            .description("Predict and restock the next map piece into your hand after placing one into an item frame.")
            .defaultValue(true)
            .build());

    public final Setting<Boolean> restockUseNames = sgPlacement.add(new BoolSetting.Builder()
            .name("restock-match-names")
            .description("Use named NxM coordinates when predicting the next map to restock.")
            .defaultValue(true)
            .visible(handRestock::get)
            .build());

    public final Setting<Boolean> restockUseImage = sgPlacement.add(new BoolSetting.Builder()
            .name("restock-match-image-edges")
            .description("Match adjacent map image edges when item names don't identify neighbors.")
            .defaultValue(true)
            .visible(handRestock::get)
            .build());

    public final Setting<Boolean> restockFromBundle = sgPlacement.add(new BoolSetting.Builder()
            .name("restock-from-bundle")
            .description("Pull the next map piece from bundles in your inventory when needed.")
            .defaultValue(true)
            .visible(handRestock::get)
            .build());

    public final Setting<Boolean> disallowOffhandIframe = sgPlacement.add(new BoolSetting.Builder()
            .name("disallow-offhand-iframe")
            .description("Prevent accidentally placing offhand items into item frames while hanging maparts.")
            .defaultValue(true)
            .build());

    public final Setting<Boolean> autoHang = sgPlacement.add(new BoolSetting.Builder()
            .name("auto-hang")
            .description("Automatically hang named NxM maparts onto nearby item frames once layout is inferred.")
            .defaultValue(false)
            .build());

    public final Setting<Double> autoHangReach = sgPlacement.add(new DoubleSetting.Builder()
            .name("auto-hang-reach")
            .description("Reach distance for Auto-Hang.")
            .defaultValue(4.5)
            .min(2.0)
            .max(6.0)
            .sliderMax(5.5)
            .visible(autoHang::get)
            .build());

    public final Setting<Boolean> autoHangPlaceIframes = sgPlacement.add(new BoolSetting.Builder()
            .name("auto-hang-place-iframes")
            .description("Automatically place missing item frames when Auto-Hang reaches an empty wall spot.")
            .defaultValue(false)
            .visible(autoHang::get)
            .build());

    public final Setting<Boolean> autoHangAntiRotate = sgPlacement.add(new BoolSetting.Builder()
            .name("auto-hang-anti-rotate")
            .description("Ignore accidental clicks that would rotate already-placed map pieces during Auto-Hang.")
            .defaultValue(true)
            .visible(autoHang::get)
            .build());

    public final Setting<Integer> autoHangInvDelay = sgPlacement.add(new IntSetting.Builder()
            .name("auto-hang-inv-delay")
            .description("Delay ticks after restocking a map into your hand before placing it.")
            .defaultValue(1)
            .min(0)
            .max(10)
            .sliderMax(6)
            .visible(autoHang::get)
            .build());

    public final Setting<Integer> studioPlacerDelay = sgPlacement.add(new IntSetting.Builder()
            .name("arm-placer-delay")
            .description("Delay in ticks between MapArt Studio arm placer actions (placing, rotating, removing, and hotbar/bundle swaps) to prevent desync.")
            .defaultValue(3)
            .min(0)
            .max(20)
            .sliderMin(0)
            .sliderMax(20)
            .build());

    public final Setting<Boolean> autoUnHang = sgPlacement.add(new BoolSetting.Builder()
            .name("auto-unhang")
            .description("Automatically break neighboring hung pieces of the same mapart after breaking several.")
            .defaultValue(false)
            .build());

    public final Setting<Integer> autoUnHangAfter = sgPlacement.add(new IntSetting.Builder()
            .name("auto-unhang-after")
            .description("Consecutive pieces broken manually before Auto-UnHang takes over.")
            .defaultValue(2)
            .min(1)
            .max(8)
            .sliderMax(6)
            .visible(autoUnHang::get)
            .build());

    public final Setting<Double> autoUnHangReach = sgPlacement.add(new DoubleSetting.Builder()
            .name("auto-unhang-reach")
            .description("Reach distance for Auto-UnHang.")
            .defaultValue(4.5)
            .min(2.0)
            .max(6.0)
            .sliderMax(5.5)
            .visible(autoUnHang::get)
            .build());

    public final Setting<Boolean> iframeAutoPlace = sgPlacement.add(new BoolSetting.Builder()
            .name("iframe-auto-place")
            .description("Mass-place item frames onto a wall starting from the first wall block clicked.")
            .defaultValue(false)
            .build());

    public final Setting<Boolean> iframeMustMatchBlock = sgPlacement.add(new BoolSetting.Builder()
            .name("iframe-match-block")
            .description("Only auto-place item frames on the same backing block type as the starting block.")
            .defaultValue(true)
            .visible(iframeAutoPlace::get)
            .build());

    public final Setting<Boolean> iframeMustConnect = sgPlacement.add(new BoolSetting.Builder()
            .name("iframe-must-connect")
            .description("Only auto-place item frames adjacent to existing wall blocks.")
            .defaultValue(true)
            .visible(iframeAutoPlace::get)
            .build());

    public final Setting<Double> iframeReach = sgPlacement.add(new DoubleSetting.Builder()
            .name("iframe-reach")
            .description("Reach distance for iFrame Auto-Place.")
            .defaultValue(4.5)
            .min(2.0)
            .max(6.0)
            .sliderMax(5.5)
            .visible(iframeAutoPlace::get)
            .build());

    public final Setting<Boolean> iframeRaycast = sgPlacement.add(new BoolSetting.Builder()
            .name("iframe-raycast-check")
            .description("Check line of sight before auto-placing item frames.")
            .defaultValue(true)
            .visible(iframeAutoPlace::get)
            .build());

    public final Setting<Boolean> iframeRotatePlayer = sgPlacement.add(new BoolSetting.Builder()
            .name("iframe-rotate-player")
            .description("Look toward target blocks while auto-placing item frames.")
            .defaultValue(false)
            .visible(iframeAutoPlace::get)
            .build());


    public final Setting<Boolean> selectorEnabled = sgSelector.add(new BoolSetting.Builder()
            .name("world-selector")
            .description("Left-click an item frame for Corner 1 and Right-click an item frame for Corner 2 to select maps for .mapartgroup (cancels breaking/rotating/placing).")
            .defaultValue(false)
            .onChanged(v -> {
                if (!v) {
                    MapFrameSelector.setOneShot(false);
                }
                if (isActive() && mc != null && mc.player != null) {
                    String onMsg = MapFrameSelector.isOneShot()
                            ? "§b[Selector]§r World mapart selector ON (one-shot: auto-disables after selecting both corners)."
                            : "§b[Selector]§r World mapart selector ON (L-Click = Corner 1, R-Click = Corner 2, Shift+Click = add box).";
                    MultiVersionCompat.displayClientMessage(mc.player, Component.literal(v
                            ? onMsg
                            : "§b[Selector]§r World mapart selector OFF."), false);
                }
            })
            .build());

    public final Setting<SelectorDisplayMode> selectorDisplayMode = sgSelector.add(new EnumSetting.Builder<SelectorDisplayMode>()
            .name("selector-display")
            .description("How the selected corner area / item frames are rendered in the world.")
            .defaultValue(SelectorDisplayMode.HIGHLIGHT_FRAMES)
            .build());

    public final Setting<ShapeMode> selectorFrameShapeMode = sgSelector.add(new EnumSetting.Builder<ShapeMode>()
            .name("frame-shape-mode")
            .description("How highlighted item frames are rendered (ESP-style).")
            .defaultValue(ShapeMode.Both)
            .visible(() -> selectorDisplayMode.get() == SelectorDisplayMode.HIGHLIGHT_FRAMES)
            .build());

    public final Setting<SettingColor> selectorFrameSideColor = sgSelector.add(new ColorSetting.Builder()
            .name("frame-fill-color")
            .description("Fill color for highlighted item frames.")
            .defaultValue(new SettingColor(56, 189, 248, 55))
            .visible(() -> selectorDisplayMode.get() == SelectorDisplayMode.HIGHLIGHT_FRAMES
                    && selectorFrameShapeMode.get().sides())
            .build());

    public final Setting<SettingColor> selectorFrameLineColor = sgSelector.add(new ColorSetting.Builder()
            .name("frame-line-color")
            .description("Outline color for highlighted item frames.")
            .defaultValue(new SettingColor(56, 189, 248, 255))
            .visible(() -> selectorDisplayMode.get() == SelectorDisplayMode.HIGHLIGHT_FRAMES
                    && selectorFrameShapeMode.get().lines())
            .build());

    public final Setting<ShapeMode> selectorAreaShapeMode = sgSelector.add(new EnumSetting.Builder<ShapeMode>()
            .name("area-shape-mode")
            .description("How the solid selection area box is rendered (RestrictedAreas-style).")
            .defaultValue(ShapeMode.Both)
            .visible(() -> selectorDisplayMode.get() == SelectorDisplayMode.SOLID_AREA)
            .build());

    public final Setting<SettingColor> selectorAreaSideColor = sgSelector.add(new ColorSetting.Builder()
            .name("area-fill-color")
            .description("Fill color for the solid selection area.")
            .defaultValue(new SettingColor(255, 180, 0, 80))
            .visible(() -> selectorDisplayMode.get() == SelectorDisplayMode.SOLID_AREA
                    && selectorAreaShapeMode.get().sides())
            .build());

    public final Setting<SettingColor> selectorAreaLineColor = sgSelector.add(new ColorSetting.Builder()
            .name("area-line-color")
            .description("Boundary line color for the solid selection area.")
            .defaultValue(new SettingColor(218, 165, 32, 255))
            .visible(() -> selectorDisplayMode.get() == SelectorDisplayMode.SOLID_AREA
                    && selectorAreaShapeMode.get().lines())
            .build());

    public final Setting<Boolean> selectorAutoClearOnCreate = sgSelector.add(new BoolSetting.Builder()
            .name("auto-clear-after-create")
            .description("Automatically clear the corner selection after .mapartgroup create succeeds so you can immediately select the next mapart.")
            .defaultValue(true)
            .build());

    public final Setting<Keybind> selectorToggleKey = sgSelector.add(new KeybindSetting.Builder()
            .name("toggle-selector-key")
            .description("Hotkey to toggle World Mapart Selector mode on/off.")
            .defaultValue(Keybind.none())
            .action(() -> {
                if (!isActive())
                    toggle();
                selectorEnabled.set(!selectorEnabled.get());
            })
            .build());

    public final Setting<Keybind> selectorDeselectKey = sgSelector.add(new KeybindSetting.Builder()
            .name("deselect-key")
            .description("Hotkey to clear the current world mapart corner selection.")
            .defaultValue(Keybind.none())
            .action(() -> {
                MapFrameSelector.clearSelection();
                getPlacementManager().clearCanvasWarning();
                if (mc != null && mc.player != null) {
                    MultiVersionCompat.displayClientMessage(mc.player, Component.literal("§b[Selector]§r Cleared mapart selection."), false);
                }
            })
            .build());

    public final Setting<Boolean> highlightPlacerTargets = sgSelector.add(new BoolSetting.Builder()
            .name("highlight-hang-targets")
            .description("Highlight recipient item frames in green when a group/blueprint is armed to hang.")
            .defaultValue(true)
            .build());

    public final Setting<SettingColor> placerTargetSideColor = sgSelector.add(new ColorSetting.Builder()
            .name("hang-target-fill")
            .description("Fill color for recipient item frames while hanging a group.")
            .defaultValue(new SettingColor(34, 197, 94, 65))
            .visible(highlightPlacerTargets::get)
            .build());

    public final Setting<SettingColor> placerTargetLineColor = sgSelector.add(new ColorSetting.Builder()
            .name("hang-target-line")
            .description("Outline color for recipient item frames while hanging a group.")
            .defaultValue(new SettingColor(34, 197, 94, 255))
            .visible(highlightPlacerTargets::get)
            .build());

    public final Setting<Boolean> highlightUnhangTargets = sgSelector.add(new BoolSetting.Builder()
            .name("highlight-unhang-targets")
            .description("Highlight remaining item frames in red while unhanging a selection/group.")
            .defaultValue(true)
            .build());

    public final Setting<SettingColor> unhangTargetSideColor = sgSelector.add(new ColorSetting.Builder()
            .name("unhang-target-fill")
            .description("Fill color for item frames left to unhang.")
            .defaultValue(new SettingColor(239, 68, 68, 70))
            .visible(highlightUnhangTargets::get)
            .build());

    public final Setting<SettingColor> unhangTargetLineColor = sgSelector.add(new ColorSetting.Builder()
            .name("unhang-target-line")
            .description("Outline color for item frames left to unhang.")
            .defaultValue(new SettingColor(239, 68, 68, 255))
            .visible(highlightUnhangTargets::get)
            .build());


    public final Setting<Boolean> skipNullMaps = sgFilters.add(new BoolSetting.Builder()
            .name("skip-null-maps")
            .description("Ignore map items confirmed to have no server MapState.")
            .defaultValue(true)
            .build());

    public final Setting<Boolean> skipVoidMaps = sgFilters.add(new BoolSetting.Builder()
            .name("skip-void-maps")
            .description("Ignore fully transparent/void maps in move/copy/duplicate checks.")
            .defaultValue(true)
            .build());

    public final Setting<Boolean> skipMonoColorMaps = sgFilters.add(new BoolSetting.Builder()
            .name("skip-monocolor-maps")
            .description("Ignore solid single-color maps in duplicate highlights.")
            .defaultValue(false)
            .build());

    public final Setting<Boolean> ignoreAirPockets = sgFilters.add(new BoolSetting.Builder()
            .name("ignore-air-pockets")
            .description("Prefer placing full mapart blocks cleanly without splitting around pre-existing gaps.")
            .defaultValue(true)
            .build());

    public final Setting<Integer> clickLimitCount = sgFilters.add(new IntSetting.Builder()
            .name("click-limit-count")
            .description("Maximum automated GUI clicks allowed per window.")
            .defaultValue(40)
            .min(5)
            .max(200)
            .sliderMax(100)
            .onChanged(v -> applyClickConfig())
            .build());

    public final Setting<Integer> clickLimitWindowTicks = sgFilters.add(new IntSetting.Builder()
            .name("click-limit-window-ticks")
            .description("Sliding window length (ticks) for click rate limiting.")
            .defaultValue(20)
            .min(5)
            .max(100)
            .sliderMax(60)
            .onChanged(v -> applyClickConfig())
            .build());

    public final Setting<Boolean> clickLimitTpsAdjust = sgFilters.add(new BoolSetting.Builder()
            .name("click-limit-tps-adjust")
            .description("Slow down click pacing when client tick duration rises above 50ms.")
            .defaultValue(true)
            .onChanged(v -> applyClickConfig())
            .build());

    public final Setting<Boolean> clickLimitUserInputs = sgFilters.add(new BoolSetting.Builder()
            .name("limit-manual-clicks")
            .description("Apply click limit to manual slot clicks as well.")
            .defaultValue(false)
            .onChanged(v -> applyClickConfig())
            .build());

    public final Setting<Boolean> blockUserInputsDuringOp = sgFilters.add(new BoolSetting.Builder()
            .name("block-manual-clicks-during-op")
            .description("Temporarily block manual slot clicks while an automated load/move/copy operation is executing.")
            .defaultValue(true)
            .onChanged(v -> applyClickConfig())
            .build());

    private final List<Component> metadataCache = new ArrayList<>();
    private final List<ItemStack> lastContainerSnapshot = new ArrayList<>();
    private final MapPlacementManager placementManager = new MapPlacementManager();
    private Screen lastOpenScreen;
    private AbstractContainerMenu loadedPosContainerHandler;
    private boolean echestCacheLoaded;
    private boolean lastScreenWasEnderChest;
    private boolean lastScreenWasContainer;
    private int cacheSaveCounter;

    public MapartHelper() {
        super(Main.CATEGORY, "mapart-helper",
                "Map tooltip previews, persistent map caching, groups/highlights, customizable GUI Load/Move/Copy/Bundle buttons, and placement automation.");
        instance = this;
    }

    public MapPlacementManager getPlacementManager() {
        return placementManager;
    }

    public static MapartHelper get() {
        MapartHelper inst = instance;
        if (inst == null) {
            inst = Modules.get().get(MapartHelper.class);
            instance = inst;
        }
        return inst;
    }

    public static boolean isModuleActive() {
        MapartHelper inst = get();
        return inst != null && inst.isActive();
    }

    private void applyCacheConfig() {
        if (!isActive()) {
            MapStateCacher.disableCaching();
            return;
        }
        MapStateCacher.configure(
                cacheMode.get(),
                cacheUnlocked.get(),
                cacheById.get(),
                cacheByName.get(),
                cacheByInvPos.get(),
                cacheByEcPos.get(),
                cacheByContainerPos.get());
        MapStateTracker.invalidateHighlightCaches();
    }

    private void applyClickConfig() {
        ClickUtils.configure(
                clickLimitCount.get(),
                clickLimitWindowTicks.get(),
                clickLimitTpsAdjust.get(),
                clickLimitUserInputs.get(),
                blockUserInputsDuringOp.get());
    }

    @Override
    public void onActivate() {
        instance = this;
        applyCacheConfig();
        applyClickConfig();
        MapGroupUtils.setUnlockedHandling(unlockedHandling.get());
        if (!defaultGroupName.get().isBlank()) {
            MapGroupUtils.loadAndSelectDefaultGroup(defaultGroupName.get());
        }
        MapStateCacher.loadMapStatesById();
        MapStateTracker.invalidateHighlightCaches();
    }

    @Override
    public void onDeactivate() {
        ClickUtils.cancelOngoing();
        placementManager.resetAll();
        MapGuiOverlay.onScreenClosed();
        MapStateTracker.clearSessionState();
        MapStateCacher.flushAndDisableCaching();
        loadedPosContainerHandler = null;
        echestCacheLoaded = false;
    }

    private int rgb(Setting<SettingColor> setting) {
        SettingColor c = setting.get();
        return ((c.r & 0xFF) << 16) | ((c.g & 0xFF) << 8) | (c.b & 0xFF);
    }

    public boolean shouldDrawMapInSlot() {
        return isActive() && mapInSlot.get() && !EXTERNAL_MAP_IN_SLOT_LOADED
                && (!previewOnlyInInventory.get() || MultiVersionCompat.getScreen(mc) instanceof InventoryScreen);
    }

    public static boolean isBlurNsfwActive() {
        MapartHelper mod = instance;
        return mod != null && mod.isActive() && mod.blurNsfwMaps.get();
    }

    public static int getBlurNsfwStrength() {
        MapartHelper mod = instance;
        return mod != null ? mod.blurNsfwStrength.get() : 6;
    }

    public InvisibleIframeMode getInvisibleIframesMode() {
        return isActive() ? invisibleIframes.get() : InvisibleIframeMode.OFF;
    }

    public boolean isGhostItemFixEnabled() {
        return isActive() && dragGhostItemFix.get();
    }

    public Component getFrameHighlightDisplayName(ItemFrame ife, Component original) {
        if (!isActive() || !highlightIframes.get() || ife == null || mc.level == null)
            return null;
        FrameHighlight fh = MapStateTracker.getFrameHighlight(ife.getId());
        if (fh == null)
            return null;
        int color = switch (fh) {
            case INV_OR_NESTED_INV -> rgb(colorInInv);
            case NOT_IN_CURR_GROUP -> rgb(colorNotInGroup);
            case CENSORED -> rgb(colorCensored);
            case MULTI_HUNG -> rgb(colorInIframe);
            case UNLOCKED_OR_UNNAMED -> rgb(colorUnlocked);
        };
        if (original != null)
            return original.copy().withColor(color);
        ItemStack held = ife.getItem();
        if (held != null && !held.isEmpty())
            return held.getHoverName().copy().withColor(color);
        return Component.literal("*").withColor(color);
    }

    public Component getHeldItemTooltipText(Component original) {
        if (!isActive() || !highlightHeldHud.get() || original == null || mc.player == null || mc.level == null)
            return original;
        ItemStack stack = mc.player.getMainHandItem();
        if (stack == null || !stack.is(Items.FILLED_MAP))
            return original;
        MapId id = stack.get(DataComponents.MAP_ID);
        MapItemSavedData state = id == null ? null : MapItem.getSavedData(id, mc.level);
        if (state == null) {
            if (stack.get(DataComponents.CUSTOM_NAME) == null)
                return original.copy().withColor(rgb(colorUnnamed));
            return original;
        }
        int color = getPrimaryHighlightColor(stack, state);
        return color == -1 ? original : original.copy().withColor(color);
    }

    private int getPrimaryHighlightColor(ItemStack stack, MapItemSavedData state) {
        if (state == null)
            return -1;
        UUID colorsId = MapGroupUtils.getIdForMapState(state);
        if (colorsId != null && MapStateTracker.isInInvAndContainer(colorsId))
            return rgb(colorInInv);
        if (MapGroupUtils.shouldHighlightNotInCurrentGroup(state))
            return rgb(colorNotInGroup);
        if (MapStateCacher.hasCacheMarker(state))
            return MapStateTracker.isCensored(state) ? rgb(colorCensored) : rgb(colorFromCache);
        if (!state.locked)
            return rgb(colorUnlocked);
        if (colorsId != null && MapStateTracker.isInItemFrame(colorsId))
            return rgb(colorInIframe);
        if (stack.get(DataComponents.CUSTOM_NAME) == null)
            return rgb(colorUnnamed);
        return -1;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onTooltipData(TooltipDataEvent event) {
        if (!mapPreview.get() || event.itemStack == null || !event.itemStack.is(Items.FILLED_MAP))
            return;
        if (previewOnlyInInventory.get() && !(MultiVersionCompat.getScreen(mc) instanceof InventoryScreen))
            return;
        if (mc.level == null)
            return;
        MapId mapId = event.itemStack.get(DataComponents.MAP_ID);
        if (mapId == null)
            return;
        if (MapItem.getSavedData(mapId, mc.level) == null) {
            MapStateCacher.loadMapStateByName(event.itemStack, mc.level);
        }
        if (MapItem.getSavedData(mapId, mc.level) == null)
            return;
        event.tooltipData = new MapPreviewTooltip(mapId, previewScale.get(), previewBackground.get());
    }

    @EventHandler
    private void onItemStackTooltip(ItemStackTooltipEvent event) {
        if (mc.level == null || event.itemStack() == null || event.list().isEmpty())
            return;
        ItemStack stack = event.itemStack();
        if (highlightTooltip.get()) {
            applyTooltipNameHighlight(stack, event);
        }
        if (stack.is(Items.FILLED_MAP) && shouldShowMetadataTooltip()) {
            appendMapMetadataLines(stack, event);
        }
    }

    private boolean shouldShowMetadataTooltip() {
        return switch (showMapMetadata.get()) {
            case OFF -> false;
            case ON -> true;
            case ADVANCED_TOOLTIPS -> mc.options != null && mc.options.advancedItemTooltips;
        };
    }

    private void applyTooltipNameHighlight(ItemStack stack, ItemStackTooltipEvent event) {
        List<Component> lines = event.list();
        if (lines.isEmpty())
            return;

        if (!stack.is(Items.FILLED_MAP)) {
            List<ItemStack> mapItems = InvUtils.getAllNestedItems(stack)
                    .filter(s -> s.get(DataComponents.MAP_ID) != null)
                    .toList();
            if (mapItems.isEmpty())
                return;

            List<MapItemSavedData> states = mapItems.stream()
                    .map(i -> MapItem.getSavedData(i.get(DataComponents.MAP_ID), mc.level))
                    .filter(Objects::nonNull)
                    .toList();
            List<UUID> colorIds = states.stream().map(MapGroupUtils::getIdForMapState).filter(Objects::nonNull).toList();
            List<UUID> unskippedIds = (skipMonoColorMaps.get()
                    ? states.stream().filter(s -> !MapColorUtils.isMonoColor(s.colors))
                    : skipVoidMaps.get()
                            ? states.stream().filter(s -> !MapColorUtils.isFullyTransparent(s.colors))
                            : states.stream())
                    .map(MapGroupUtils::getIdForMapState)
                    .filter(Objects::nonNull)
                    .toList();

            List<Integer> asterisks = new ArrayList<>(4);
            if (colorIds.stream().anyMatch(MapStateTracker::isInInventory))
                asterisks.add(rgb(colorInInv));
            if (states.stream().anyMatch(MapGroupUtils::shouldHighlightNotInCurrentGroup))
                asterisks.add(rgb(colorNotInGroup));
            if (states.stream().anyMatch(MapStateTracker::isCensored))
                asterisks.add(rgb(colorCensored));
            if (states.stream().anyMatch(s -> MapStateCacher.hasCacheMarker(s) && !MapStateTracker.isCensored(s)))
                asterisks.add(rgb(colorFromCache));
            if (states.stream().anyMatch(s -> !s.locked))
                asterisks.add(rgb(colorUnlocked));

            long confirmedNulls = !skipNullMaps.get() ? 0
                    : mapItems.stream()
                            .filter(s -> MapGroupUtils.isConfirmedNull(s.get(DataComponents.MAP_ID).id()))
                            .count();
            if (mapItems.size() > states.size() + confirmedNulls) {
                asterisks.add(rgb(colorUnloaded));
            } else if (MapStateTracker.mixedOnDisplayAndNotOnDisplay(unskippedIds)) {
                asterisks.add(rgb(colorInIframe));
            }
            if (unskippedIds.stream().anyMatch(MapStateTracker::hasDuplicateInContainer))
                asterisks.add(rgb(colorMultiContainer));
            if (mapItems.stream().anyMatch(i -> i.get(DataComponents.CUSTOM_NAME) == null))
                asterisks.add(rgb(colorUnnamed));

            if (!asterisks.isEmpty()) {
                MutableComponent title = lines.get(0).copy();
                asterisks.stream().distinct().forEach(
                        c -> title.append(Component.literal("*").withColor(c).withStyle(ChatFormatting.BOLD)));
                event.set(0, title);
            }
            return;
        }

        MapId id = stack.get(DataComponents.MAP_ID);
        MapItemSavedData state = id == null ? null : MapItem.getSavedData(id, mc.level);
        if (state == null) {
            if (skipNullMaps.get() && id != null && MapGroupUtils.isConfirmedNull(id.id()))
                return;
            if (stack.get(DataComponents.CUSTOM_NAME) == null) {
                event.set(0, lines.get(0).copy().withColor(rgb(colorUnnamed)));
            }
            return;
        }

        UUID colorsId = MapGroupUtils.getIdForMapState(state);
        boolean isSkipped = skipMonoColorMaps.get()
                ? MapColorUtils.isMonoColor(state.colors)
                : skipVoidMaps.get() && MapColorUtils.FULLY_TRANSPARENT_COLORS_ID.equals(colorsId);

        List<Integer> asterisks = new ArrayList<>();
        if (colorsId != null && MapStateTracker.isInInvAndContainer(colorsId))
            asterisks.add(rgb(colorInInv));
        if (MapGroupUtils.shouldHighlightNotInCurrentGroup(state))
            asterisks.add(rgb(colorNotInGroup));
        if (MapStateCacher.hasCacheMarker(state)) {
            asterisks.add(MapStateTracker.isCensored(state) ? rgb(colorCensored) : rgb(colorFromCache));
        }
        if (!state.locked)
            asterisks.add(rgb(colorUnlocked));
        if (colorsId != null && MapStateTracker.isInItemFrame(colorsId))
            asterisks.add(rgb(colorInIframe));
        if (colorsId != null && MapStateTracker.hasDuplicateInContainer(colorsId) && !isSkipped)
            asterisks.add(rgb(colorMultiContainer));

        if (asterisks.isEmpty()) {
            if (stack.get(DataComponents.CUSTOM_NAME) == null) {
                event.set(0, lines.get(0).copy().withColor(rgb(colorUnnamed)));
            }
            return;
        }

        int multiColor = rgb(colorMultiContainer);
        boolean colorName = asterisks.get(0) != multiColor;
        List<Integer> unique = asterisks.stream().distinct().toList();
        MutableComponent text = lines.get(0).copy();
        if (colorName)
            text.withColor(unique.get(0));
        for (int i = colorName ? 1 : 0; i < unique.size(); ++i) {
            text.append(Component.literal("*").withColor(unique.get(i)));
        }
        event.set(0, text);
    }

    private void appendMapMetadataLines(ItemStack stack, ItemStackTooltipEvent event) {
        MapId id = stack.get(DataComponents.MAP_ID);
        if (id == null)
            return;
        MapItemSavedData state = MapItem.getSavedData(id, mc.level);
        if (state == null || state.colors == null)
            return;

        MapColorData data = MapColorUtils.getColorData(state.colors);
        metadataCache.clear();

        if (showMetadataUuid.get()) {
            UUID mapUuid = MapGroupUtils.getIdForMapState(state, true);
            if (mapUuid != null) {
                metadataCache.add(Component.literal(mapUuid.toString()).withStyle(ChatFormatting.WHITE));
            }
        }

        int nonTransparent = state.colors.length - data.numTransparent();
        if (showMetadataStaircase.get() && data.palette() != Palette.EMPTY) {
            String stairSymbol = data.height() == 0 ? "_"
                    : data.height() == 1 ? "=" : data.height() == 2 ? "\u2630" : data.height() + "\uD83D\uDCF6";
            MutableComponent line = Component.translatable("advMode.type").withStyle(ChatFormatting.GRAY)
                    .append(": ")
                    .append(Component.literal(stairSymbol).withStyle(ChatFormatting.GREEN));
            if (data.height() != 0 && data.numStaircase() < nonTransparent && nonTransparent > 0) {
                String pct = data.numStaircase() < 10 ? data.numStaircase() + "px"
                        : Math.ceilDiv(data.numStaircase() * 100, nonTransparent) + "%";
                line.append(" (" + pct + ")");
            }
            if (showMetadataMaterial.get()) {
                line.append(", " + formatPalette(data, nonTransparent));
            }
            metadataCache.add(line);
        } else if (showMetadataMaterial.get() && data.palette() != Palette.EMPTY) {
            metadataCache.add(Component.translatable("advMode.type").withStyle(ChatFormatting.GRAY)
                    .append(": " + formatPalette(data, nonTransparent)));
        }

        if (showMetadataColors.get() && data.palette() != Palette.EMPTY) {
            MutableComponent colorLine = Component.translatable("options.chat.color").withStyle(ChatFormatting.GRAY)
                    .append(": ")
                    .append(Component.literal(String.valueOf(data.uniqueColors())).withStyle(ChatFormatting.GREEN));
            if (data.uniqueColors() > data.uniqueColorIds()) {
                colorLine.append(" (")
                        .append(Component.translatable("soundCategory.block"))
                        .append(": " + data.uniqueColorIds() + ")");
            }
            metadataCache.add(colorLine);

            if (data.waterLevels() != 0) {
                String waterSym = data.waterLevels() == 1 ? "-" : data.waterLevels() == 2 ? "=" : "\u2630";
                MutableComponent waterLine = Component.translatable("block.minecraft.water").withStyle(ChatFormatting.BLUE)
                        .append(": " + waterSym);
                if (data.numWet() < nonTransparent && nonTransparent > 0) {
                    String pct = data.numWet() < 10 ? data.numWet() + "px"
                            : Math.ceilDiv(data.numWet() * 100, nonTransparent) + "%";
                    waterLine.append(Component.literal(" " + pct).withStyle(ChatFormatting.GRAY));
                }
                metadataCache.add(waterLine);
            }
        }

        if (showMetadataTags.get()) {
            if (data.numTransparent() != 0) {
                MutableComponent transLine = Component.literal("Transparent").withStyle(ChatFormatting.AQUA);
                if (nonTransparent != 0) {
                    String pct = data.numTransparent() < 10 ? data.numTransparent() + "px"
                            : Math.floorDiv(data.numTransparent() * 100, state.colors.length) + "%";
                    transLine.append(Component.literal(": " + pct).withStyle(ChatFormatting.GRAY));
                }
                if (data.numSuppressed() != 0) {
                    transLine.append(Component.literal(" VS").withStyle(ChatFormatting.LIGHT_PURPLE));
                    if (data.numSuppressed() < nonTransparent && nonTransparent > 0) {
                        String pct = data.numSuppressed() < 10 ? data.numSuppressed() + "px"
                                : Math.ceilDiv(data.numSuppressed() * 100, nonTransparent) + "%";
                        transLine.append(Component.literal(": " + pct).withStyle(ChatFormatting.GRAY));
                    }
                }
                metadataCache.add(transLine);
            }
            if (data.noobline()) {
                metadataCache.add(Component.literal("Noobline").withStyle(ChatFormatting.RED));
            }
        }

        for (Component line : metadataCache) {
            event.appendEnd(line);
        }
    }

    private String formatPalette(MapColorData data, int nonTransparent) {
        StringBuilder sb = new StringBuilder(data.palette().name().toLowerCase().replace('_', '-'));
        if (data.numCarpet() != 0 && nonTransparent > 0) {
            int percentCarpet = Math.ceilDiv(data.numCarpet() * 100, nonTransparent);
            if (percentCarpet < 100) {
                String pct = data.numCarpet() < 10 ? data.numCarpet() + "px" : percentCarpet + "%";
                sb.append(" (").append(pct).append(" carpet)");
            } else if (data.numCarpet() < nonTransparent) {
                sb.append(" (99%)");
            }
        }
        return sb.toString();
    }

    private static boolean isContainerScreen(Screen screen) {
        return screen instanceof ContainerScreen || screen instanceof ShulkerBoxScreen;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.level == null)
            return;

        MapStateTracker.tickInventory(mc, countNestedInventory.get());
        MapStateTracker.tickContainer(
                mc,
                highlightContainerTitle.get(),
                highlightTooltip.get(),
                skipNullMaps.get(),
                skipVoidMaps.get(),
                skipMonoColorMaps.get(),
                rgb(colorInInv),
                rgb(colorNotInGroup),
                rgb(colorCensored),
                rgb(colorFromCache),
                rgb(colorUnlocked),
                rgb(colorUnloaded),
                rgb(colorInIframe),
                rgb(colorMultiContainer),
                rgb(colorUnnamed));

        MapStateTracker.tickItemFrames(
                mc,
                frameTrackingDistance.get(),
                notifyNewMaps.get(),
                rgb(colorNotInGroup));

        handleContainerSlotCaching();
        placementManager.onTick(mc, this);

        if (++cacheSaveCounter >= 1200) {
            cacheSaveCounter = 0;
            MapStateCacher.saveAllDirty();
        }
    }

    private void handleContainerSlotCaching() {
        net.minecraft.client.gui.screens.Screen currentScreen = MultiVersionCompat.getScreen(mc);
        if (currentScreen != lastOpenScreen) {
            if (isContainerScreen(lastOpenScreen)) {
                saveClosingContainerCache();
            }
            lastOpenScreen = currentScreen;
            loadedPosContainerHandler = null;
            lastContainerSnapshot.clear();
            lastScreenWasEnderChest = false;
            lastScreenWasContainer = false;
        }

        if (isContainerScreen(currentScreen) && currentScreen instanceof AbstractContainerScreen<?> cs
                && MapStateCacher.getCacheMode() != CacheMode.OFF) {
            boolean isEchest = cs.getTitle().equals(Component.translatable("container.enderchest"));
            lastScreenWasEnderChest = isEchest;
            lastScreenWasContainer = !isEchest;

            AbstractContainerMenu sh = cs.getMenu();
            int containerSlots = Math.max(0, sh.slots.size() - 36);
            lastContainerSnapshot.clear();
            for (int i = 0; i < containerSlots; ++i) {
                lastContainerSnapshot.add(sh.slots.get(i).getItem());
            }

            if (loadedPosContainerHandler != sh && !lastContainerSnapshot.stream().allMatch(ItemStack::isEmpty)) {
                loadedPosContainerHandler = sh;
                if (isEchest && !echestCacheLoaded && MapStateCacher.isByEcPosEnabled()) {
                    if (MapStateCacher.loadMapStatesByPos(lastContainerSnapshot, MapStateCacher.BY_PLAYER_EC)) {
                        echestCacheLoaded = true;
                    }
                } else if (!isEchest && MapStateCacher.isByContainerPosEnabled()) {
                    MapStateCacher.loadMapStatesByPos(lastContainerSnapshot, MapStateCacher.BY_CONTAINER);
                }
            }
        }
    }

    private void saveClosingContainerCache() {
        if (lastContainerSnapshot.isEmpty())
            return;
        if (lastScreenWasEnderChest && MapStateCacher.isByEcPosEnabled()) {
            MapStateCacher.saveMapStatesByPos(lastContainerSnapshot.stream(), MapStateCacher.BY_PLAYER_EC);
        } else if (lastScreenWasContainer && MapStateCacher.isByContainerPosEnabled()) {
            MapStateCacher.saveMapStatesByPos(lastContainerSnapshot.stream(), MapStateCacher.BY_CONTAINER);
        }
    }

    @EventHandler
    private void onOpenScreen(OpenScreenEvent event) {
        if (event.screen == null) {
            MapGuiOverlay.onScreenClosed();
        }
        if (event.screen == null && isContainerScreen(lastOpenScreen)) {
            saveClosingContainerCache();
            lastOpenScreen = null;
            loadedPosContainerHandler = null;
            lastContainerSnapshot.clear();
        }
    }

    public static boolean handleClientInteractEntityHead(Player player, Entity entity, InteractionHand hand,
            boolean isInteractAt) {
        if (MapPlacementManager.isAutomatedInteraction())
            return false;
        MapartHelper module = get();
        if (module == null || !module.isActive() || !(entity instanceof ItemFrame ife))
            return false;

        if (module.selectorEnabled.get()) {
            if (isInteractAt && hand == InteractionHand.MAIN_HAND) {
                Minecraft mc = Minecraft.getInstance();
                MapFrameSelector.onCornerSelected(mc, ife, false, player != null && player.isShiftKeyDown());
            }
            return true;
        }

        if (isInteractAt && hand == InteractionHand.MAIN_HAND
                && module.placementManager.validateBlueprintBeforeInteract(player, hand, ife, module)) {
            return true;
        }

        if (module.disallowOffhandIframe.get() && hand != InteractionHand.MAIN_HAND) {
            if (player != null) {
                long now = System.currentTimeMillis();
                if (now - lastOffhandNotifyMs > 120L) {
                    lastOffhandNotifyMs = now;
                    MultiVersionCompat.displayClientMessage(player, Component.literal("Cancelled offhand item in item frame"), true);
                }
            }
            return true;
        }
        return false;
    }

    public static boolean handleClientAttackEntityHead(Player player, Entity target) {
        if (MapPlacementManager.isAutomatedInteraction())
            return false;
        MapartHelper module = get();
        if (module == null || !module.isActive() || !module.selectorEnabled.get()
                || !(target instanceof ItemFrame ife)) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        MapFrameSelector.onCornerSelected(mc, ife, true, player != null && player.isShiftKeyDown());
        return true;
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        MapFrameSelector.render(event, mc, this);
        placementManager.renderVisuals(event, mc, this);
    }

    @EventHandler
    private void onInteractEntity(InteractEntityEvent event) {
        if (mc.player == null)
            return;
        if (placementManager.onInteractEntity(mc.player, event.hand, event.entity, this) == InteractionResult.FAIL) {
            event.cancel();
        }
    }

    @EventHandler
    private void onAttackEntity(AttackEntityEvent event) {
        if (mc.player == null)
            return;
        placementManager.onAttackEntity(mc.player, event.entity, this);
    }

    @EventHandler
    private void onInteractBlock(InteractBlockEvent event) {
        if (mc.level == null || mc.player == null || event.result == null)
            return;
        MapStateCacher.recordClickedBlock(mc.level, event.result.getBlockPos());
        placementManager.onUseBlock(mc.player, mc.level, event.hand, event.result, this);
    }

    @EventHandler
    private void onEntityRemoved(EntityRemovedEvent event) {
        placementManager.onEntityRemoved(event.entity);
    }

    @EventHandler
    private void onGameJoined(GameJoinedEvent event) {
        applyCacheConfig();
        applyClickConfig();
        MapGroupUtils.setUnlockedHandling(unlockedHandling.get());
        if (!defaultGroupName.get().isBlank()) {
            MapGroupUtils.loadAndSelectDefaultGroup(defaultGroupName.get());
        }
        MapStateCacher.loadMapStatesById();
        if (mc.player != null && MapStateCacher.isByInvPosEnabled()) {
            MapStateCacher.loadMapStatesByPos(MultiVersionCompat.getMainStacks(mc.player.getInventory()),
                    MapStateCacher.BY_PLAYER_INV);
        }
        echestCacheLoaded = false;
        loadedPosContainerHandler = null;
        MapStateTracker.invalidateHighlightCaches();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        if (mc.player != null && MapStateCacher.isByInvPosEnabled()) {
            MapStateCacher.saveMapStatesByPos(MultiVersionCompat.getMainStacks(mc.player.getInventory()).stream(),
                    MapStateCacher.BY_PLAYER_INV);
        }
        MapGroupUtils.forgetSessionIds();
        MapFrameSelector.clearSelection();
        placementManager.resetAll();
        MapStateTracker.clearSessionState();
        MapStateCacher.saveAllDirty();
        MapStudioSession.get().invalidateCatalogCache();
        echestCacheLoaded = false;
        loadedPosContainerHandler = null;
    }
}
