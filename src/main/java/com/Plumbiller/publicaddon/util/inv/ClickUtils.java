package com.Plumbiller.publicaddon.util.inv;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import meteordevelopment.meteorclient.utils.world.TickRate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSelectBundleItemPacket;
import net.minecraft.world.inventory.AbstractContainerMenu;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

public final class ClickUtils {
    public enum ActionType {
        CLICK,
        SHIFT_CLICK,
        HOTBAR_SWAP,
        THROW,
        QUICK_CRAFT,
        BUNDLE_SELECT,
        WAIT
    }

    public record InvAction(int slot, int button, ActionType action) {
        public InvAction copy() {
            return new InvAction(slot, button, action);
        }
    }

    private static volatile int maxClicks = 77;
    private static volatile int[] tickDurationArr = new int[111];
    private static final Object CLICK_LOCK = new Object();
    private static int tickDurIndex;
    private static int sumClicksInDuration;
    private static long lastTick;
    public static volatile long tickDurationNanos = 50_100_000L;

    private static volatile boolean clickOpOngoing;
    private static volatile boolean thisClickIsBotted;
    private static volatile boolean adjustForTps;
    private static volatile boolean limitUserInputs = true;
    private static volatile boolean blockUserInputsDuringOp = true;
    private static Runnable cancelClicks;

    private ClickUtils() {
    }

    public static int getMaxClicks() {
        return maxClicks;
    }

    public static boolean isThisClickBotted() {
        return thisClickIsBotted;
    }

    public static boolean hasOngoingClicks() {
        return clickOpOngoing;
    }

    public static boolean shouldLimitUserInputs() {
        return limitUserInputs;
    }

    public static boolean shouldBlockUserInputsDuringOp() {
        return blockUserInputsDuringOp && clickOpOngoing;
    }

    public static void configure(int count, int windowTicks, boolean tpsAdjust, boolean limitUser, boolean blockUser) {
        adjustForTps = tpsAdjust;
        limitUserInputs = limitUser;
        blockUserInputsDuringOp = blockUser;
        refreshLimits(count, windowTicks);
    }

    public static void refreshLimits(int maxClicksLimit, int windowTicks) {
        synchronized (CLICK_LOCK) {
            if (maxClicksLimit == maxClicks && ((maxClicksLimit <= 0 || maxClicksLimit >= 100_000) && tickDurationArr == null
                    || tickDurationArr != null && tickDurationArr.length == Math.max(1, Math.min(72_000, windowTicks)))) {
                return;
            }
            lastTick = tickDurIndex = sumClicksInDuration = 0;
            if (maxClicksLimit >= 100_000 || maxClicksLimit <= 0) {
                maxClicks = Integer.MAX_VALUE;
                tickDurationArr = null;
                return;
            }
            int clampedTicks = Math.max(1, Math.min(72_000, windowTicks));
            maxClicks = maxClicksLimit;
            tickDurationArr = new int[clampedTicks];
        }
    }

    public static void cancelOngoing() {
        Runnable r = cancelClicks;
        if (r != null) {
            r.run();
        }
    }

    private static void updateAvailableClicks() {
        long curTick = System.nanoTime() / tickDurationNanos;
        if (curTick != lastTick) {
            if (curTick - lastTick >= tickDurationArr.length) {
                lastTick = curTick;
                Arrays.fill(tickDurationArr, 0);
                sumClicksInDuration = 0;
            }
            while (lastTick != curTick) {
                if (++tickDurIndex == tickDurationArr.length)
                    tickDurIndex = 0;
                sumClicksInDuration -= tickDurationArr[tickDurIndex];
                tickDurationArr[tickDurIndex] = 0;
                ++lastTick;
            }
        }
    }

    public static int calcAvailableClicks() {
        if (tickDurationArr == null)
            return Integer.MAX_VALUE;
        synchronized (CLICK_LOCK) {
            updateAvailableClicks();
            return maxClicks - sumClicksInDuration;
        }
    }

    public static boolean recordClick(boolean allowOverLimit) {
        if (tickDurationArr == null)
            return true;
        synchronized (CLICK_LOCK) {
            updateAvailableClicks();
            boolean withinLimit = sumClicksInDuration < maxClicks;
            if (withinLimit || allowOverLimit) {
                ++tickDurationArr[tickDurIndex];
                ++sumClicksInDuration;
            }
            return withinLimit;
        }
    }

    private static void adjustTickRate(long msPerTick) {
        synchronized (CLICK_LOCK) {
            if (msPerTick > tickDurationNanos / 1_000_000L)
                lastTick = System.nanoTime() / tickDurationNanos;
            else
                updateAvailableClicks();
            tickDurationNanos = msPerTick * 1_000_000L;
            lastTick = System.nanoTime() / tickDurationNanos;
        }
    }

    private static int calcRemainingTicks(int clicksToExecute) {
        if (clicksToExecute <= 0 || tickDurationArr == null)
            return 0;
        synchronized (CLICK_LOCK) {
            updateAvailableClicks();
            int availableNow = maxClicks - sumClicksInDuration;
            if (availableNow >= clicksToExecute)
                return 0;
            clicksToExecute -= Math.max(0, availableNow);
            int fullWindows = (clicksToExecute - 1) / maxClicks;
            int expirationsNeeded = (clicksToExecute - 1) % maxClicks + 1 + Math.max(0, -availableNow);
            for (int ticks = 1; ticks < tickDurationArr.length; ++ticks) {
                expirationsNeeded -= tickDurationArr[(tickDurIndex + ticks) % tickDurationArr.length];
                if (expirationsNeeded <= 0)
                    return fullWindows * tickDurationArr.length + ticks;
            }
            return (fullWindows + 1) * tickDurationArr.length;
        }
    }

    public static void executeClicks(Function<InvAction, Boolean> canProceed, Runnable onComplete,
            Queue<InvAction> clicks) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) {
            mc.execute(() -> executeClicks(canProceed, onComplete, clicks));
            return;
        }
        if (clicks == null || clicks.isEmpty()) {
            if (onComplete != null)
                onComplete.run();
            return;
        }
        if (mc.player == null || mc.gameMode == null || mc.getConnection() == null) {
            if (onComplete != null)
                onComplete.run();
            return;
        }
        if (clickOpOngoing) {
            MultiVersionCompat.displayClientMessage(mc.player, Component.literal("Click operation already in progress"), true);
            if (onComplete != null)
                onComplete.run();
            return;
        }
        clickOpOngoing = true;
        if (adjustForTps && tickDurationArr != null) {
            float tps = TickRate.INSTANCE.getTickRate();
            if (tps > 1f && tps < 20f) {
                long msPerTick = Math.max(50L, (long) Math.ceil(1000.0 / tps));
                if (msPerTick != tickDurationNanos / 1_000_000L)
                    adjustTickRate(msPerTick);
            }
        }

        AbstractContainerMenu menu = mc.player.containerMenu;
        int syncId = menu.containerId;

        class ClickTask extends TimerTask {
            private Timer timer;
            private AtomicBoolean scheduled;
            private int estimatedMsLeft = Integer.MAX_VALUE;
            private long pauseUntilMs = 0L;
            private boolean stopped;

            private void stopTask() {
                if (stopped)
                    return;
                stopped = true;
                if (timer != null)
                    timer.cancel();
                cancelClicks = null;
                clickOpOngoing = false;
                if (onComplete != null)
                    onComplete.run();
            }

            private void executeBatch() {
                if (stopped)
                    return;
                if (mc.player == null || mc.gameMode == null || mc.getConnection() == null) {
                    stopTask();
                    return;
                }
                if (mc.player.containerMenu != menu) {
                    MultiVersionCompat.displayClientMessage(mc.player, Component.literal("Clicks cancelled: screen changed").withColor(0xFF5555), true);
                    stopTask();
                    return;
                }
                if (clicks.isEmpty()) {
                    stopTask();
                    return;
                }
                long now = System.currentTimeMillis();
                if (now < pauseUntilMs) {
                    if (timer == null) {
                        scheduled = new AtomicBoolean();
                        timer = new Timer("Plumbiller-clicks", true);
                        timer.schedule(this, 23L, 23L);
                    }
                    return;
                }
                while (!clicks.isEmpty() && canProceed.apply(clicks.peek())) {
                    InvAction next = clicks.peek();
                    if (next.action() == ActionType.WAIT) {
                        clicks.remove();
                        int delayMs = Math.max(0, next.slot());
                        if (delayMs > 0) {
                            pauseUntilMs = System.currentTimeMillis() + delayMs;
                            break;
                        }
                        continue;
                    }
                    if (calcAvailableClicks() <= 0)
                        break;
                    InvAction click = clicks.remove();
                    try {
                        thisClickIsBotted = true;
                        if (click.action() == ActionType.BUNDLE_SELECT) {
                            recordClick(true);
                            menu.setSelectedBundleItemIndex(click.slot(), click.button());
                            mc.getConnection()
                                    .send(new ServerboundSelectBundleItemPacket(click.slot(), click.button()));
                        } else {
                            MultiVersionCompat.clickSlot(mc, syncId, click.slot(), click.button(),
                                    click.action(), mc.player);
                        }
                    } catch (Exception e) {
                        Main.LOG.error("ClickUtils failed", e);
                        clicks.clear();
                    } finally {
                        thisClickIsBotted = false;
                    }
                }
                if (clicks.isEmpty()) {
                    if (estimatedMsLeft != Integer.MAX_VALUE) {
                        MultiVersionCompat.displayClientMessage(mc.player, Component.literal("Clicks done!").withColor(0x55FF55), true);
                    }
                    stopTask();
                    return;
                }
                if (System.currentTimeMillis() >= pauseUntilMs && tickDurationArr != null) {
                    int limitedClicks = 0;
                    long waitMs = 0L;
                    for (InvAction c : clicks) {
                        if (c.action() == ActionType.WAIT)
                            waitMs += Math.max(0, c.slot());
                        else
                            ++limitedClicks;
                    }
                    estimatedMsLeft = (int) Math.min(Integer.MAX_VALUE,
                            1000L + waitMs + (long) calcRemainingTicks(limitedClicks) * (tickDurationNanos / 1_000_000L));
                    MultiVersionCompat.displayClientMessage(mc.player,
                            Component.literal("Waiting for clicks (" + limitedClicks + ", ~"
                                    + InvUtils.formatDuration(estimatedMsLeft) + ")").withColor(0xF0C314),
                            true);
                }
                if (timer == null) {
                    scheduled = new AtomicBoolean();
                    timer = new Timer("Plumbiller-clicks", true);
                    timer.schedule(this, 23L, 23L);
                }
            }

            private void executeNow() {
                try {
                    executeBatch();
                } catch (RuntimeException e) {
                    stopTask();
                    throw e;
                }
            }

            @Override
            public void run() {
                if (!scheduled.compareAndSet(false, true))
                    return;
                mc.execute(() -> {
                    try {
                        executeNow();
                    } finally {
                        scheduled.set(false);
                    }
                });
            }
        }

        ClickTask task = new ClickTask();
        cancelClicks = task::stopTask;
        task.executeNow();
    }

    public static void executeClicks(Function<InvAction, Boolean> canProceed, Runnable onComplete,
            InvAction... clicks) {
        executeClicks(canProceed, onComplete, new ArrayDeque<>(List.of(clicks)));
    }
}
