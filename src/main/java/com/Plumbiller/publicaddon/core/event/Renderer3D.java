package com.Plumbiller.publicaddon.core.event;

import com.Plumbiller.publicaddon.core.util.Color;
import com.Plumbiller.publicaddon.core.util.ShapeMode;
import net.minecraft.core.BlockPos;

public class Renderer3D {
    protected Renderer3D() {
    }

    public void box(BlockPos pos, Color sideColor, Color lineColor, ShapeMode shapeMode, int excludeDir) {
        box(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1,
                sideColor, lineColor, shapeMode, excludeDir);
    }

    public void box(double x1, double y1, double z1, double x2, double y2, double z2,
            Color sideColor, Color lineColor, ShapeMode shapeMode, int excludeDir) {
    }

    public void line(double x1, double y1, double z1, double x2, double y2, double z2, Color color) {
    }

    public void quadVertical(double x1, double y1, double z1, double x2, double y2, double z2, Color color) {
    }

    public void quadHorizontal(double x1, double y, double z1, double x2, double z2, Color color) {
    }
}
