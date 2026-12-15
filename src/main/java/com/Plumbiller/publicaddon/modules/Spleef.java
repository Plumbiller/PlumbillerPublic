package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.core.event.Render3DEvent;
import com.Plumbiller.publicaddon.core.event.TickEvent;
import com.Plumbiller.publicaddon.core.util.ChatUtils;
import com.Plumbiller.publicaddon.core.util.ShapeMode;
import com.Plumbiller.publicaddon.core.settings.*;
import com.Plumbiller.publicaddon.core.util.Friends;
import com.Plumbiller.publicaddon.core.systems.Module;
import com.Plumbiller.publicaddon.core.util.CoreInvUtils;
import com.Plumbiller.publicaddon.core.util.CoreRotations;
import com.Plumbiller.publicaddon.core.util.SettingColor;
import com.Plumbiller.publicaddon.core.util.CoreBlockUtils;
import com.Plumbiller.publicaddon.core.event.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class Spleef extends Module {
    public enum TargetPriority {
        Closest("Closest"),
        LowestHealth("Lowest Health"),
        First("First Found");

        private final String title;

        TargetPriority(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public enum DelayUnit {
        Ticks("Ticks"),
        Milliseconds("Milliseconds");

        private final String title;

        DelayUnit(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public enum BreakOrder {
        UnderEnemyFirst("Under Enemy First"),
        ClosestToEnemy("Closest to Enemy"),
        ClosestToSelf("Closest to Self"),
        Random("Random");

        private final String title;

        BreakOrder(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public enum SwapMode {
        Silent("Silent"),
        Normal("Normal"),
        None("None");

        private final String title;

        SwapMode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public enum FilterMode {
        None("None"),
        Whitelist("Whitelist"),
        Blacklist("Blacklist");

        private final String title;

        FilterMode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public enum RenderScope {
        Targeted("Targeted Area"),
        NextToBreak("Next to Break");

        private final String title;

        RenderScope(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    private final SettingGroup sgTargeting = settings.createGroup("Targeting");
    private final SettingGroup sgBreaking = settings.createGroup("Breaking");
    private final SettingGroup sgDelay = settings.createGroup("Delay");
    private final SettingGroup sgPrediction = settings.createGroup("Prediction");
    private final SettingGroup sgSafety = settings.createGroup("Safety");
    private final SettingGroup sgRender = settings.createGroup("Render");


    private final Setting<Double> range = sgTargeting.add(new DoubleSetting.Builder()
            .name("range")
            .description("The maximum range to search for enemy players.")
            .defaultValue(6.0)
            .min(0.5)
            .max(20.0)
            .sliderRange(1.0, 12.0)
            .build());

    private final Setting<String> targetPlayer = sgTargeting.add(new StringSetting.Builder()
            .name("target-player")
            .description("Who to target. Type one name or several with commas or spaces between, like: Steve, Alex. "
                    + "Every named player in range gets targeted at once. Capital letters do not matter. "
                    + "Empty = any player.")
            .defaultValue("")
            .placeholder("any player, or: Steve, Alex")
            .build());

    private final Setting<TargetPriority> targetPriority = sgTargeting.add(new EnumSetting.Builder<TargetPriority>()
            .name("target-priority")
            .description("How to pick the target when multiple players are in range.")
            .defaultValue(TargetPriority.Closest)
            .visible(() -> targetNames().isEmpty())
            .build());

    private final Setting<Boolean> multiTarget = sgTargeting.add(new BoolSetting.Builder()
            .name("multi-target")
            .description("Target all valid players within range instead of only one.")
            .defaultValue(false)
            .visible(() -> targetNames().isEmpty())
            .build());

    private final Setting<Boolean> ignoreFriends = sgTargeting.add(new BoolSetting.Builder()
            .name("ignore-friends")
            .description("Do not target Meteor Client friends.")
            .defaultValue(false)
            .build());

    private final Setting<Boolean> ignoreCreative = sgTargeting.add(new BoolSetting.Builder()
            .name("ignore-creative")
            .description("Do not target players in Creative mode.")
            .defaultValue(false)
            .build());


    private final Setting<Integer> breakRadius = sgBreaking.add(new IntSetting.Builder()
            .name("break-radius")
            .description("Radius of blocks to break around the target player (1 = 1x1, 2 = 3x3, 3 = 5x5).")
            .defaultValue(3)
            .min(1)
            .max(5)
            .sliderRange(1, 5)
            .build());

    private final Setting<Integer> underDepth = sgBreaking.add(new IntSetting.Builder()
            .name("under-depth")
            .description("How many Y layers below the enemy's feet to break.")
            .defaultValue(1)
            .min(1)
            .max(5)
            .sliderRange(1, 5)
            .build());

    private final Setting<BreakOrder> breakOrder = sgBreaking.add(new EnumSetting.Builder<BreakOrder>()
            .name("break-order")
            .description("Order in which candidate blocks are broken.")
            .defaultValue(BreakOrder.UnderEnemyFirst)
            .build());

    private final Setting<Integer> blocksPerCycle = sgBreaking.add(new IntSetting.Builder()
            .name("blocks-per-cycle")
            .description("Maximum number of blocks to break per action cycle (0 = unlimited).")
            .defaultValue(0)
            .min(0)
            .max(64)
            .sliderRange(0, 16)
            .build());

    private final Setting<Boolean> limitBlockReach = sgBreaking.add(new BoolSetting.Builder()
            .name("limit-block-reach")
            .description("Only break blocks within a maximum distance from your player.")
            .defaultValue(false)
            .build());

    private final Setting<Double> maxBlockReach = sgBreaking.add(new DoubleSetting.Builder()
            .name("max-block-reach")
            .description("Maximum distance from your player to break blocks.")
            .defaultValue(5.5)
            .min(1.0)
            .max(10.0)
            .sliderRange(1.0, 8.0)
            .visible(limitBlockReach::get)
            .build());

    private final Setting<SwapMode> swapMode = sgBreaking.add(new EnumSetting.Builder<SwapMode>()
            .name("swap-mode")
            .description("How to swap to the fastest tool in your hotbar.")
            .defaultValue(SwapMode.Silent)
            .build());

    private final Setting<Boolean> onlyEffectiveTool = sgBreaking.add(new BoolSetting.Builder()
            .name("only-effective-tool")
            .description("Only break blocks if an effective tool (speed > 1x) is found in your hotbar.")
            .defaultValue(false)
            .build());

    private final Setting<Boolean> rotate = sgBreaking.add(new BoolSetting.Builder()
            .name("rotate")
            .description("Rotate toward blocks before breaking them.")
            .defaultValue(false)
            .build());

    private final Setting<Boolean> swingHand = sgBreaking.add(new BoolSetting.Builder()
            .name("swing-hand")
            .description("Swing your hand when breaking blocks.")
            .defaultValue(true)
            .build());

    private final Setting<FilterMode> filterMode = sgBreaking.add(new EnumSetting.Builder<FilterMode>()
            .name("block-filter")
            .description("Filter which blocks Spleef is allowed to break.")
            .defaultValue(FilterMode.None)
            .build());

    private final Setting<List<Block>> filteredBlocks = sgBreaking.add(new BlockListSetting.Builder()
            .name("blocks")
            .description("Blocks to whitelist or blacklist.")
            .defaultValue(List.of(Blocks.SNOW_BLOCK, Blocks.SNOW))
            .visible(() -> filterMode.get() != FilterMode.None)
            .build());


    private final Setting<DelayUnit> delayUnit = sgDelay.add(new EnumSetting.Builder<DelayUnit>()
            .name("delay-unit")
            .description("Whether the break delay is measured in game ticks or milliseconds.")
            .defaultValue(DelayUnit.Ticks)
            .onChanged(v -> resetDelayState())
            .build());

    private final Setting<Boolean> randomizeDelay = sgDelay.add(new BoolSetting.Builder()
            .name("randomize-delay")
            .description("Randomize the delay between break cycles.")
            .defaultValue(false)
            .onChanged(v -> resetDelayState())
            .build());

    private final Setting<Integer> delayTicks = sgDelay.add(new IntSetting.Builder()
            .name("delay-ticks")
            .description("Ticks to wait between break cycles (0 = every tick).")
            .defaultValue(2)
            .min(0)
            .max(100)
            .sliderRange(0, 20)
            .visible(() -> delayUnit.get() == DelayUnit.Ticks && !randomizeDelay.get())
            .build());

    private final Setting<Integer> minDelayTicks = sgDelay.add(new IntSetting.Builder()
            .name("min-delay-ticks")
            .description("Minimum ticks between break cycles.")
            .defaultValue(1)
            .min(0)
            .max(100)
            .sliderRange(0, 20)
            .visible(() -> delayUnit.get() == DelayUnit.Ticks && randomizeDelay.get())
            .build());

    private final Setting<Integer> maxDelayTicks = sgDelay.add(new IntSetting.Builder()
            .name("max-delay-ticks")
            .description("Maximum ticks between break cycles.")
            .defaultValue(3)
            .min(0)
            .max(100)
            .sliderRange(0, 20)
            .visible(() -> delayUnit.get() == DelayUnit.Ticks && randomizeDelay.get())
            .build());

    private final Setting<Integer> delayMs = sgDelay.add(new IntSetting.Builder()
            .name("delay-ms")
            .description("Milliseconds to wait between break cycles (0 = no delay).")
            .defaultValue(50)
            .min(0)
            .max(5000)
            .sliderRange(0, 1000)
            .visible(() -> delayUnit.get() == DelayUnit.Milliseconds && !randomizeDelay.get())
            .build());

    private final Setting<Integer> minDelayMs = sgDelay.add(new IntSetting.Builder()
            .name("min-delay-ms")
            .description("Minimum milliseconds between break cycles.")
            .defaultValue(25)
            .min(0)
            .max(5000)
            .sliderRange(0, 1000)
            .visible(() -> delayUnit.get() == DelayUnit.Milliseconds && randomizeDelay.get())
            .build());

    private final Setting<Integer> maxDelayMs = sgDelay.add(new IntSetting.Builder()
            .name("max-delay-ms")
            .description("Maximum milliseconds between break cycles.")
            .defaultValue(120)
            .min(0)
            .max(5000)
            .sliderRange(0, 1000)
            .visible(() -> delayUnit.get() == DelayUnit.Milliseconds && randomizeDelay.get())
            .build());


    private final Setting<Boolean> enemyPredict = sgPrediction.add(new BoolSetting.Builder()
            .name("enemy-predict")
            .description("Predicts the enemy's movement and breaks blocks ahead of them.")
            .defaultValue(true)
            .build());

    private final Setting<Double> predictAggression = sgPrediction.add(new DoubleSetting.Builder()
            .name("predict-aggression")
            .description("Multiplier for how far ahead to predict enemy movement.")
            .defaultValue(3.0)
            .min(0.5)
            .max(10.0)
            .sliderRange(0.5, 10.0)
            .visible(enemyPredict::get)
            .build());

    private final Setting<Integer> predictRadius = sgPrediction.add(new IntSetting.Builder()
            .name("predict-radius")
            .description("Radius of blocks to break around the predicted enemy position.")
            .defaultValue(3)
            .min(1)
            .max(5)
            .sliderRange(1, 5)
            .visible(enemyPredict::get)
            .build());

    private final Setting<Integer> predictYDepth = sgPrediction.add(new IntSetting.Builder()
            .name("predict-y-depth")
            .description("How many Y layers below the predicted position to break.")
            .defaultValue(3)
            .min(1)
            .max(5)
            .sliderRange(1, 5)
            .visible(enemyPredict::get)
            .build());

    private final Setting<Double> predictMinSpeed = sgPrediction.add(new DoubleSetting.Builder()
            .name("predict-min-speed")
            .description("Minimum horizontal movement speed required before prediction activates.")
            .defaultValue(0.01)
            .min(0.0)
            .max(0.5)
            .sliderRange(0.0, 0.25)
            .visible(enemyPredict::get)
            .build());


    private final Setting<Double> selfSafeRadius = sgSafety.add(new DoubleSetting.Builder()
            .name("self-safe-radius")
            .description("Do not break blocks within this distance of yourself (0 = disabled).")
            .defaultValue(3.0)
            .min(0.0)
            .max(6.0)
            .sliderRange(0.0, 6.0)
            .build());

    private final Setting<Boolean> voidProtection = sgSafety.add(new BoolSetting.Builder()
            .name("void-protection")
            .description("Stops your horizontal momentum if you are about to fall into the void.")
            .defaultValue(true)
            .build());

    private final Setting<Integer> voidCheckDepth = sgSafety.add(new IntSetting.Builder()
            .name("void-check-depth")
            .description("How many blocks down to check for safe ground.")
            .defaultValue(4)
            .min(1)
            .max(16)
            .sliderRange(1, 12)
            .visible(voidProtection::get)
            .build());

    private final Setting<Integer> voidLookahead = sgSafety.add(new IntSetting.Builder()
            .name("void-lookahead")
            .description("How many steps ahead along your velocity to check for ground (0 = current tile only).")
            .defaultValue(3)
            .min(0)
            .max(6)
            .sliderRange(0, 6)
            .visible(voidProtection::get)
            .build());

    private final Setting<Double> voidFallThreshold = sgSafety.add(new DoubleSetting.Builder()
            .name("void-fall-threshold")
            .description("Downward vertical velocity threshold to trigger emergency stop when no ground is below.")
            .defaultValue(-0.1)
            .min(-1.0)
            .max(0.0)
            .sliderRange(-0.5, 0.0)
            .visible(voidProtection::get)
            .build());


    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
            .name("render")
            .description("Render targeted blocks in 3D.")
            .defaultValue(true)
            .build());

    private final Setting<RenderScope> renderScope = sgRender.add(new EnumSetting.Builder<RenderScope>()
            .name("render-scope")
            .description("Whether to highlight all valid target blocks or only the next batch to break.")
            .defaultValue(RenderScope.Targeted)
            .visible(render::get)
            .build());

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
            .name("shape-mode")
            .description("How the shapes are rendered.")
            .defaultValue(ShapeMode.Both)
            .visible(render::get)
            .build());

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
            .name("side-color")
            .description("The color of the sides of the blocks being rendered.")
            .defaultValue(new SettingColor(255, 0, 0, 75))
            .visible(render::get)
            .build());

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
            .name("line-color")
            .description("The color of the lines of the blocks being rendered.")
            .defaultValue(new SettingColor(255, 0, 0, 255))
            .visible(render::get)
            .build());

    private final Setting<Boolean> distinctPredictColor = sgRender.add(new BoolSetting.Builder()
            .name("distinct-predict-color")
            .description("Use a separate color for predicted blocks.")
            .defaultValue(false)
            .visible(render::get)
            .build());

    private final Setting<SettingColor> predictSideColor = sgRender.add(new ColorSetting.Builder()
            .name("predict-side-color")
            .description("Side color for predicted blocks.")
            .defaultValue(new SettingColor(255, 165, 0, 75))
            .visible(() -> render.get() && distinctPredictColor.get())
            .build());

    private final Setting<SettingColor> predictLineColor = sgRender.add(new ColorSetting.Builder()
            .name("predict-line-color")
            .description("Line color for predicted blocks.")
            .defaultValue(new SettingColor(255, 165, 0, 255))
            .visible(() -> render.get() && distinctPredictColor.get())
            .build());

    private record BlockCandidate(BlockPos pos, boolean predicted, Player owner) {
    }

    private final List<Player> targets = new ArrayList<>();
    private final List<BlockPos> renderUnderBlocks = new ArrayList<>();
    private final List<BlockPos> renderPredictBlocks = new ArrayList<>();

    private int tickCooldown = 0;
    private long nextBreakTimeMs = 0L;

    public Spleef() {
        super(Main.CATEGORY, "spleef", "Cheat on Spleef bc ur life is so sad lol.");
    }

    @Override
    public void onActivate() {
        targets.clear();
        renderUnderBlocks.clear();
        renderPredictBlocks.clear();
        resetDelayState();
        showTargetHint();
    }

    @Override
    public void onDeactivate() {
        targets.clear();
        renderUnderBlocks.clear();
        renderPredictBlocks.clear();
    }

    private void resetDelayState() {
        tickCooldown = 0;
        nextBreakTimeMs = 0L;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.level == null) {
            return;
        }

        if (voidProtection.get()) {
            checkVoidProtection();
        }

        renderUnderBlocks.clear();
        renderPredictBlocks.clear();
        findTargets();

        if (targets.isEmpty()) {
            return;
        }

        List<BlockCandidate> candidates = collectCandidates();
        if (candidates.isEmpty()) {
            return;
        }

        sortCandidates(candidates);

        int limit = blocksPerCycle.get();
        int displayCount = (renderScope.get() == RenderScope.NextToBreak && limit > 0)
                ? Math.min(limit, candidates.size())
                : candidates.size();

        for (int i = 0; i < displayCount; i++) {
            BlockCandidate c = candidates.get(i);
            if (c.predicted()) {
                renderPredictBlocks.add(c.pos());
            } else {
                renderUnderBlocks.add(c.pos());
            }
        }

        if (!canBreakThisTick()) {
            return;
        }

        int breakLimit = limit <= 0 ? candidates.size() : Math.min(limit, candidates.size());
        boolean brokeAny = false;
        for (int i = 0; i < breakLimit; i++) {
            if (breakBlock(candidates.get(i).pos())) {
                brokeAny = true;
            }
        }

        if (brokeAny) {
            scheduleNextBreak();
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!render.get()) {
            return;
        }

        for (BlockPos pos : renderUnderBlocks) {
            event.renderer.box(pos, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
        }

        SettingColor pSide = distinctPredictColor.get() ? predictSideColor.get() : sideColor.get();
        SettingColor pLine = distinctPredictColor.get() ? predictLineColor.get() : lineColor.get();
        for (BlockPos pos : renderPredictBlocks) {
            event.renderer.box(pos, pSide, pLine, shapeMode.get(), 0);
        }
    }

    private boolean canBreakThisTick() {
        if (delayUnit.get() == DelayUnit.Ticks) {
            if (tickCooldown > 0) {
                tickCooldown--;
                return false;
            }
            return true;
        }
        return System.currentTimeMillis() >= nextBreakTimeMs;
    }

    private void scheduleNextBreak() {
        if (delayUnit.get() == DelayUnit.Ticks) {
            if (randomizeDelay.get()) {
                int min = Math.min(minDelayTicks.get(), maxDelayTicks.get());
                int max = Math.max(minDelayTicks.get(), maxDelayTicks.get());
                tickCooldown = min == max ? min : ThreadLocalRandom.current().nextInt(min, max + 1);
            } else {
                tickCooldown = delayTicks.get();
            }
        } else {
            long delay;
            if (randomizeDelay.get()) {
                int min = Math.min(minDelayMs.get(), maxDelayMs.get());
                int max = Math.max(minDelayMs.get(), maxDelayMs.get());
                delay = min == max ? min : ThreadLocalRandom.current().nextInt(min, max + 1);
            } else {
                delay = delayMs.get();
            }
            nextBreakTimeMs = delay <= 0 ? 0L : System.currentTimeMillis() + delay;
        }
    }

    private void checkVoidProtection() {
        if (mc.player == null || mc.level == null) {
            return;
        }

        Vec3 playerPosVec = mc.player.position();
        Vec3 velocity = mc.player.getDeltaMovement();

        int currentX = (int) Math.floor(playerPosVec.x);
        int currentY = (int) Math.floor(playerPosVec.y);
        int currentZ = (int) Math.floor(playerPosVec.z);
        int depth = voidCheckDepth.get();

        boolean hasGroundNow = hasGroundBelow(currentX, currentY, currentZ, depth);
        if (!hasGroundNow && velocity.y < voidFallThreshold.get()) {
            mc.player.setDeltaMovement(0, velocity.y, 0);
            return;
        }

        int lookahead = voidLookahead.get();
        if (lookahead <= 0) {
            return;
        }

        if ((mc.player.onGround() || velocity.y < 0)
                && (Math.abs(velocity.x) > 0.05 || Math.abs(velocity.z) > 0.05)) {
            int maxSteps = velocity.y > 0.2 ? Math.min(2, lookahead) : lookahead;

            for (int step = 1; step <= maxSteps; step++) {
                double checkX = playerPosVec.x + velocity.x * step * 2;
                double checkZ = playerPosVec.z + velocity.z * step * 2;
                int checkBlockX = (int) Math.floor(checkX);
                int checkBlockZ = (int) Math.floor(checkZ);

                if (!hasGroundBelow(checkBlockX, currentY, checkBlockZ, depth) && velocity.y < 0.15) {
                    mc.player.setDeltaMovement(0, velocity.y, 0);
                    return;
                }
            }
        }
    }

    private boolean hasGroundBelow(int x, int startY, int z, int depth) {
        for (int y = startY - 1; y >= startY - depth; y--) {
            BlockPos checkPos = new BlockPos(x, y, z);
            if (!mc.level.getBlockState(checkPos).isAir()) {
                return true;
            }
        }
        return false;
    }

    /** The names typed into target-player, lower case, with the spelling the user typed. */
    private Map<String, String> targetNames() {
        Map<String, String> names = new LinkedHashMap<>();
        String typed = targetPlayer.get();
        if (typed != null) {
            for (String name : typed.split("[,;\\s]+")) {
                if (!name.isEmpty()) {
                    names.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
                }
            }
        }
        return names;
    }

    /** Says in chat who Spleef goes for and which of the typed names are not on the server. */
    private void showTargetHint() {
        if (!isActive() || mc.player == null || mc.getConnection() == null) {
            return;
        }
        Map<String, String> names = targetNames();
        if (names.isEmpty()) {
            return;
        }
        Set<String> missing = new LinkedHashSet<>(names.keySet());
        mc.getConnection().getOnlinePlayers()
                .forEach(p -> missing.remove(p.getProfile().name().toLowerCase(Locale.ROOT)));
        String text = "Targeting only: (highlight)" + String.join(", ", names.values()) + "(default).";
        if (!missing.isEmpty()) {
            text += " Not online: (highlight)" + String.join(", ", missing.stream().map(names::get).toList())
                    + "(default).";
        }
        ChatUtils.info("Spleef", "%s", text);
    }

    private void findTargets() {
        targets.clear();
        if (mc.level == null || mc.player == null) {
            return;
        }

        double maxDistSq = range.get() * range.get();
        Map<String, String> wanted = targetNames();
        List<Player> valid = new ArrayList<>();

        for (Player player : mc.level.players()) {
            if (player == mc.player || !player.isAlive() || player.isSpectator()) {
                continue;
            }
            if (!wanted.isEmpty()
                    && !wanted.containsKey(player.getGameProfile().name().toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (ignoreCreative.get() && player.isCreative()) {
                continue;
            }
            if (ignoreFriends.get() && Friends.get().isFriend(player)) {
                continue;
            }
            if (mc.player.distanceToSqr(player) < maxDistSq) {
                valid.add(player);
            }
        }

        if (valid.isEmpty()) {
            return;
        }

        switch (targetPriority.get()) {
            case Closest -> valid.sort(Comparator.comparingDouble(p -> mc.player.distanceToSqr(p)));
            case LowestHealth -> valid.sort(Comparator
                    .comparingDouble((Player p) -> p.getHealth() + p.getAbsorptionAmount())
                    .thenComparingDouble(p -> mc.player.distanceToSqr(p)));
            case First -> {

            }
        }

        if (multiTarget.get() || !wanted.isEmpty()) {
            targets.addAll(valid);
        } else {
            targets.add(valid.get(0));
        }
    }

    private List<BlockCandidate> collectCandidates() {
        List<BlockCandidate> result = new ArrayList<>();
        Set<BlockPos> seen = new LinkedHashSet<>();

        for (Player target : targets) {
            collectUnderPlayer(target, seen, result);
            if (enemyPredict.get()) {
                collectPredicted(target, seen, result);
            }
        }
        return result;
    }

    private void collectUnderPlayer(Player player, Set<BlockPos> seen, List<BlockCandidate> out) {
        int radius = breakRadius.get() - 1;
        int playerY = (int) Math.floor(player.getY());
        int centerX = (int) Math.floor(player.getX());
        int centerZ = (int) Math.floor(player.getZ());
        int depth = underDepth.get();

        for (int dy = 1; dy <= depth; dy++) {
            int y = playerY - dy;
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    BlockPos pos = new BlockPos(centerX + x, y, centerZ + z);
                    if (isValidTargetBlock(pos) && seen.add(pos)) {
                        out.add(new BlockCandidate(pos, false, player));
                    }
                }
            }
        }
    }

    private void collectPredicted(Player player, Set<BlockPos> seen, List<BlockCandidate> out) {
        Vec3 velocity = player.getDeltaMovement();
        double minSpeed = predictMinSpeed.get();
        if (velocity.x * velocity.x + velocity.z * velocity.z <= minSpeed * minSpeed) {
            return;
        }

        double predictionFactor = predictAggression.get();
        int predictedX = (int) Math.floor(player.getX() + velocity.x * predictionFactor);
        int predictedZ = (int) Math.floor(player.getZ() + velocity.z * predictionFactor);

        int playerBlockY = (int) Math.floor(player.getY());
        int minY = playerBlockY - predictYDepth.get();
        int maxY = playerBlockY - 1;
        int radius = predictRadius.get() - 1;

        for (int y = maxY; y >= minY; y--) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    BlockPos pos = new BlockPos(predictedX + x, y, predictedZ + z);
                    if (isValidTargetBlock(pos) && seen.add(pos)) {
                        out.add(new BlockCandidate(pos, true, player));
                    }
                }
            }
        }
    }

    private void sortCandidates(List<BlockCandidate> candidates) {
        switch (breakOrder.get()) {
            case UnderEnemyFirst -> candidates.sort(Comparator
                    .comparing((BlockCandidate c) -> c.predicted())
                    .thenComparingDouble(c -> distanceSqToPlayerFoot(c.pos(), c.owner())));
            case ClosestToEnemy -> candidates.sort(
                    Comparator.comparingDouble(c -> distanceSqToPlayerFoot(c.pos(), c.owner())));
            case ClosestToSelf -> candidates.sort(
                    Comparator.comparingDouble(c -> c.pos().distSqr(mc.player.blockPosition())));
            case Random -> Collections.shuffle(candidates);
        }
    }

    private double distanceSqToPlayerFoot(BlockPos pos, Player player) {
        double dx = (pos.getX() + 0.5) - player.getX();
        double dy = (pos.getY() + 0.5) - (player.getY() - 0.5);
        double dz = (pos.getZ() + 0.5) - player.getZ();
        return dx * dx + dy * dy + dz * dz;
    }

    private boolean isValidTargetBlock(BlockPos pos) {
        if (mc.level == null || mc.player == null) {
            return false;
        }

        double safeRadius = selfSafeRadius.get();
        if (safeRadius > 0.0 && pos.distSqr(mc.player.blockPosition()) <= safeRadius * safeRadius) {
            return false;
        }

        if (limitBlockReach.get()) {
            double reach = maxBlockReach.get();
            double dx = (pos.getX() + 0.5) - mc.player.getX();
            double dy = (pos.getY() + 0.5) - mc.player.getEyeY();
            double dz = (pos.getZ() + 0.5) - mc.player.getZ();
            if (dx * dx + dy * dy + dz * dz > reach * reach) {
                return false;
            }
        }

        BlockState state = mc.level.getBlockState(pos);
        if (state.isAir() || state.getDestroySpeed(mc.level, pos) < 0.0f) {
            return false;
        }

        FilterMode mode = filterMode.get();
        if (mode != FilterMode.None) {
            boolean inList = filteredBlocks.get().contains(state.getBlock());
            if (mode == FilterMode.Whitelist && !inList) {
                return false;
            }
            if (mode == FilterMode.Blacklist && inList) {
                return false;
            }
        }

        if (onlyEffectiveTool.get() && findBestToolSlot(state) == -1) {
            return false;
        }

        return true;
    }

    private boolean breakBlock(BlockPos pos) {
        if (mc.level == null || mc.player == null) {
            return false;
        }

        BlockState state = mc.level.getBlockState(pos);
        SwapMode swap = swapMode.get();
        int bestSlot = findBestToolSlot(state);

        if (onlyEffectiveTool.get() && bestSlot == -1) {
            return false;
        }

        Runnable action = () -> {
            boolean swapped = false;
            if (swap != SwapMode.None && bestSlot != -1) {
                swapped = CoreInvUtils.swap(bestSlot, swap == SwapMode.Silent);
            }

            CoreBlockUtils.breakBlock(pos, swingHand.get());

            if (swapped && swap == SwapMode.Silent) {
                CoreInvUtils.swapBack();
            }
        };

        if (rotate.get()) {
            CoreRotations.rotate(CoreRotations.getYaw(pos), CoreRotations.getPitch(pos), action);
        } else {
            action.run();
        }
        return true;
    }

    private int findBestToolSlot(BlockState state) {
        if (mc.player == null) {
            return -1;
        }

        int bestSlot = -1;
        float bestSpeed = 1.0f;

        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            float speed = stack.getDestroySpeed(state);
            if (speed > bestSpeed) {
                bestSpeed = speed;
                bestSlot = i;
            }
        }

        return bestSlot;
    }
}
