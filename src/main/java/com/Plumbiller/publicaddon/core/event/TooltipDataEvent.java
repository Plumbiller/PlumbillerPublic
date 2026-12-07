package com.Plumbiller.publicaddon.core.event;

import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;

public final class TooltipDataEvent {
    public final ItemStack itemStack;
    public TooltipComponent tooltipData;

    public TooltipDataEvent(ItemStack itemStack, TooltipComponent tooltipData) {
        this.itemStack = itemStack;
        this.tooltipData = tooltipData;
    }
}
