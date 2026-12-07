package com.Plumbiller.publicaddon.core.event;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public final class ItemStackTooltipEvent {
    private final ItemStack itemStack;
    private final List<Component> list;

    public ItemStackTooltipEvent(ItemStack itemStack, List<Component> list) {
        this.itemStack = itemStack;
        this.list = list;
    }

    public ItemStack itemStack() {
        return itemStack;
    }

    public List<Component> list() {
        return list;
    }

    public void appendEnd(Component text) {
        if (text != null)
            list.add(text);
    }

    public void appendStart(Component text) {
        if (text != null) {
            int idx = list.isEmpty() ? 0 : 1;
            list.add(idx, text);
        }
    }

    public void set(int index, Component text) {
        if (text != null && index >= 0 && index < list.size()) {
            list.set(index, text);
        }
    }
}
