package com.Plumbiller.publicaddon.core.util;

import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

public interface CoreTooltipData extends TooltipComponent {
    ClientTooltipComponent getComponent();
}
