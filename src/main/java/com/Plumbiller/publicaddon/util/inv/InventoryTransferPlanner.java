package com.Plumbiller.publicaddon.util.inv;

import com.Plumbiller.publicaddon.util.inv.ClickUtils.ActionType;
import com.Plumbiller.publicaddon.util.inv.ClickUtils.InvAction;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;

public final class InventoryTransferPlanner {
    public record HotbarSlot(int menuSlot, int button, int count) {
    }

    private InventoryTransferPlanner() {
    }

    public static void swapStacks(Queue<InvAction> plan, int sourceSlot, int destinationSlot,
            int sourceHotbarButton, int destinationHotbarButton, int temporaryButton, boolean restoreTemporary) {
        if (sourceSlot == destinationSlot)
            return;
        if (destinationHotbarButton >= 0) {
            plan.add(new InvAction(sourceSlot, destinationHotbarButton, ActionType.HOTBAR_SWAP));
        } else if (sourceHotbarButton >= 0) {
            plan.add(new InvAction(destinationSlot, sourceHotbarButton, ActionType.HOTBAR_SWAP));
        } else {
            plan.add(new InvAction(sourceSlot, temporaryButton, ActionType.HOTBAR_SWAP));
            plan.add(new InvAction(destinationSlot, temporaryButton, ActionType.HOTBAR_SWAP));
            if (restoreTemporary)
                plan.add(new InvAction(sourceSlot, temporaryButton, ActionType.HOTBAR_SWAP));
        }
    }

    public static final class WholeStackSwaps {
        private final int[] stackAt;
        private final int[] cycle;
        private final int hotbarStart;
        private final int offhandSlot;

        public WholeStackSwaps(int slotCount, int hotbarStart, int offhandSlot) {
            stackAt = new int[slotCount];
            cycle = new int[slotCount];
            for (int i = 0; i < slotCount; ++i)
                stackAt[i] = i;
            this.hotbarStart = hotbarStart;
            this.offhandSlot = offhandSlot;
        }

        public void swap(int slotA, int slotB) {
            int stack = stackAt[slotA];
            stackAt[slotA] = stackAt[slotB];
            stackAt[slotB] = stack;
        }

        public void flush(Queue<InvAction> plan, int temporaryButton) {
            for (int i = 0; i < stackAt.length; ++i) {
                int length = 0;
                int anchor = -1;
                for (int slot = i; stackAt[slot] != slot;) {
                    if ((slot >= hotbarStart && slot < hotbarStart + 9) || slot == offhandSlot)
                        anchor = length;
                    cycle[length++] = slot;
                    int next = stackAt[slot];
                    stackAt[slot] = slot;
                    slot = next;
                }
                if (length == 0)
                    continue;
                if (anchor >= 0) {
                    int button = cycle[anchor] == offhandSlot ? 40 : cycle[anchor] - hotbarStart;
                    for (int step = 1; step < length; ++step) {
                        plan.add(new InvAction(cycle[(anchor + length - step) % length], button, ActionType.HOTBAR_SWAP));
                    }
                } else {
                    if (temporaryButton < 0)
                        throw new IllegalStateException("Swap cycle needs a temporary hotbar/offhand slot");
                    plan.add(new InvAction(cycle[0], temporaryButton, ActionType.HOTBAR_SWAP));
                    for (int step = length - 1; step > 0; --step) {
                        plan.add(new InvAction(cycle[step], temporaryButton, ActionType.HOTBAR_SWAP));
                    }
                    plan.add(new InvAction(cycle[0], temporaryButton, ActionType.HOTBAR_SWAP));
                }
            }
        }
    }

    private static int pickupCost(int count, int amount) {
        int half = Math.ceilDiv(count, 2);
        return 1 + (amount <= half ? Math.min(half - amount, count - amount) : count - amount);
    }

    private static ArrayDeque<InvAction> shorterPickupPlan(int sourceSlot, int destinationSlot,
            int source, int destination, int max, int amount, int bound) {
        int width = max + 1;
        int states = width * width;
        int total = source + destination;
        int start = source * width + destination;
        int goal = (source - amount) * width + destination + amount;
        int[] previous = new int[states];
        int[] queue = new int[states];
        byte[] action = new byte[states];
        Arrays.fill(previous, -1);
        previous[start] = start;
        queue[0] = start;
        int head = 0;
        int tail = 1;
        for (int depth = 1; depth < bound && head < tail; ++depth) {
            int end = tail;
            while (head < end) {
                int key = queue[head++];
                int s = key / width;
                int d = key % width;
                int cursor = total - s - d;
                for (int input = 0; input < 4; ++input) {
                    int count = input < 2 ? s : d;
                    int delta = cursor == 0
                            ? -((input & 1) == 0 ? count : Math.ceilDiv(count, 2))
                            : Math.min(max - count, (input & 1) == 0 ? cursor : 1);
                    int next = key + (input < 2 ? delta * width : delta);
                    if (previous[next] >= 0)
                        continue;
                    previous[next] = key;
                    action[next] = (byte) input;
                    if (next == goal) {
                        ArrayDeque<InvAction> result = new ArrayDeque<>();
                        for (int step = goal; step != start; step = previous[step]) {
                            int move = action[step];
                            result.addFirst(
                                    new InvAction(move < 2 ? sourceSlot : destinationSlot, move & 1, ActionType.CLICK));
                        }
                        return result;
                    }
                    queue[tail++] = next;
                }
            }
        }
        return null;
    }

    public static InvAction pickupAmount(Queue<InvAction> clicks, int sourceSlot, int sourceCount, int amount) {
        if (amount <= 0 || amount > sourceCount)
            throw new IllegalArgumentException("Invalid partial transfer amount");
        InvAction firstClick;
        if (amount == sourceCount) {
            clicks.add(firstClick = new InvAction(sourceSlot, 0, ActionType.CLICK));
            return firstClick;
        }
        int half = Math.ceilDiv(sourceCount, 2);
        int subtractFromHalf = amount <= half ? half - amount : Integer.MAX_VALUE;
        int subtractFromAll = sourceCount - amount;
        if (subtractFromHalf <= subtractFromAll) {
            clicks.add(firstClick = new InvAction(sourceSlot, 1, ActionType.CLICK));
            for (int i = 0; i < subtractFromHalf; ++i)
                clicks.add(new InvAction(sourceSlot, 1, ActionType.CLICK));
        } else {
            clicks.add(firstClick = new InvAction(sourceSlot, 0, ActionType.CLICK));
            for (int i = 0; i < subtractFromAll; ++i)
                clicks.add(new InvAction(sourceSlot, 1, ActionType.CLICK));
        }
        return firstClick;
    }

    public static InvAction quickMoveAmount(Queue<InvAction> clicks, int sourceSlot, int sourceCount, int amount) {
        if (amount <= 0 || amount > sourceCount)
            throw new IllegalArgumentException("Invalid quick-move amount");
        InvAction firstClick;
        if (amount == sourceCount) {
            clicks.add(firstClick = new InvAction(sourceSlot, 0, ActionType.SHIFT_CLICK));
            return firstClick;
        }
        int remainder = sourceCount - amount;
        if (pickupCost(sourceCount, remainder) <= amount + 1) {
            firstClick = pickupAmount(clicks, sourceSlot, sourceCount, remainder);
        } else {
            clicks.add(firstClick = new InvAction(sourceSlot, 0, ActionType.CLICK));
            for (int i = 0; i < amount; ++i)
                clicks.add(new InvAction(sourceSlot, 1, ActionType.CLICK));
        }
        clicks.add(new InvAction(sourceSlot, 0, ActionType.SHIFT_CLICK));
        clicks.add(new InvAction(sourceSlot, 0, ActionType.CLICK));
        return firstClick;
    }

    public static void transferAmount(Queue<InvAction> plan,
            int sourceSlot, int destinationSlot, int sourceCount, int destinationCount,
            int maxStackSize, int amount, int sourceHotbarButton,
            int destinationHotbarButton, List<HotbarSlot> hotbarSlots) {
        if (sourceSlot == destinationSlot || sourceCount > maxStackSize || amount <= 0 || amount > sourceCount
                || destinationCount < 0 || destinationCount + amount > maxStackSize) {
            throw new IllegalArgumentException("Invalid exact transfer");
        }
        int remainder = sourceCount - amount;
        if (destinationCount == remainder) {
            if (destinationHotbarButton >= 0) {
                plan.add(new InvAction(sourceSlot, destinationHotbarButton, ActionType.HOTBAR_SWAP));
                return;
            }
            if (sourceHotbarButton >= 0) {
                plan.add(new InvAction(destinationSlot, sourceHotbarButton, ActionType.HOTBAR_SWAP));
                return;
            }
        }
        if (sourceHotbarButton < 0 && destinationHotbarButton < 0 && destinationCount == remainder) {
            for (HotbarSlot hotbar : hotbarSlots) {
                if (hotbar.menuSlot() == sourceSlot || hotbar.menuSlot() == destinationSlot
                        || hotbar.count() != remainder)
                    continue;
                plan.add(new InvAction(sourceSlot, hotbar.button(), ActionType.HOTBAR_SWAP));
                plan.add(new InvAction(destinationSlot, hotbar.button(), ActionType.HOTBAR_SWAP));
                return;
            }
        }
        int half = Math.ceilDiv(sourceCount, 2);
        if (amount == sourceCount || amount == half) {
            plan.add(new InvAction(sourceSlot, amount == sourceCount ? 0 : 1, ActionType.CLICK));
            plan.add(new InvAction(destinationSlot, 0, ActionType.CLICK));
            return;
        }
        int bestCost = Integer.MAX_VALUE;
        int bestPrefix = 0;
        int bestStrategy = 0;
        for (int prefix = 0; prefix < 2; ++prefix) {
            int cursorCount = prefix == 0 ? sourceCount : half;
            if (cursorCount < amount)
                continue;
            int excess = cursorCount - amount;
            for (int strategy = 0; strategy < 4; ++strategy) {
                int cost = switch (strategy) {
                    case 0 -> 2 + excess;
                    case 1 -> 1 + amount + (excess > 0 ? 1 : 0);
                    case 2 -> destinationCount + cursorCount > maxStackSize ? Integer.MAX_VALUE
                            : 2 + (excess > 0 ? pickupCost(destinationCount + cursorCount, excess) + 1 : 0);
                    default -> destinationCount + amount == maxStackSize ? 2 + (excess > 0 ? 1 : 0) : Integer.MAX_VALUE;
                };
                if (cost < bestCost) {
                    bestCost = cost;
                    bestPrefix = prefix;
                    bestStrategy = strategy;
                }
            }
        }
        if (bestCost > 3 && maxStackSize <= 64) {
            ArrayDeque<InvAction> shorter = shorterPickupPlan(
                    sourceSlot, destinationSlot, sourceCount, destinationCount, maxStackSize, amount, bestCost);
            if (shorter != null) {
                plan.addAll(shorter);
                return;
            }
        }
        int cursorCount = bestPrefix == 0 ? sourceCount : half;
        int excess = cursorCount - amount;
        plan.add(new InvAction(sourceSlot, bestPrefix, ActionType.CLICK));
        switch (bestStrategy) {
            case 0 -> {
                for (int i = 0; i < excess; ++i)
                    plan.add(new InvAction(sourceSlot, 1, ActionType.CLICK));
                plan.add(new InvAction(destinationSlot, 0, ActionType.CLICK));
            }
            case 1 -> {
                for (int i = 0; i < amount; ++i)
                    plan.add(new InvAction(destinationSlot, 1, ActionType.CLICK));
                if (excess > 0)
                    plan.add(new InvAction(sourceSlot, 0, ActionType.CLICK));
            }
            case 2 -> {
                plan.add(new InvAction(destinationSlot, 0, ActionType.CLICK));
                if (excess > 0) {
                    pickupAmount(plan, destinationSlot, destinationCount + cursorCount, excess);
                    plan.add(new InvAction(sourceSlot, 0, ActionType.CLICK));
                }
            }
            case 3 -> {
                plan.add(new InvAction(destinationSlot, 0, ActionType.CLICK));
                if (excess > 0)
                    plan.add(new InvAction(sourceSlot, 0, ActionType.CLICK));
            }
        }
    }
}
