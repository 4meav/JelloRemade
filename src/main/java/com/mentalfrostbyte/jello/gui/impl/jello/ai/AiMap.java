package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The small top-down map in the Hub and on Go to: the route from above, the player and the goal, framed to fit. The
 * ground is a plain map sheet with the chunk grid.
 */
public final class AiMap {
    private static final int MAX_POINTS = 240;

    private AiMap() {
    }

    /** What to draw; any part may be empty. */
    public record Layers(List<BlockPos> path, List<BlockPos> rough, List<BlockPos> blocked, @Nullable BlockPos player,
                         @Nullable BlockPos goal, int goalColor, List<Label> labels) {
        public Layers(List<BlockPos> path, List<BlockPos> rough, List<BlockPos> blocked, @Nullable BlockPos player,
                      @Nullable BlockPos goal, int goalColor) {
            this(path, rough, blocked, player, goal, goalColor, List.of());
        }
    }

    /** A white time pill on the route, such as "1:02". */
    public record Label(BlockPos at, String text) {
    }

    public static void draw(Ui6Context ui, float x, float y, float w, float h, Layers layers) {
        Ui6Canvas c = ui.canvas();
        float r = AiLook.rTile();
        c.roundRect(x, y, w, h, r, AiLook.six() ? 0xFFE4EBE6 : 0xFFE6E8E4);

        // Frame every point of interest with a margin; at least 48 blocks across.
        float minX = Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxZ = -Float.MAX_VALUE;
        List<List<BlockPos>> all = List.of(layers.path(), layers.rough(), layers.blocked());
        for (List<BlockPos> list : all) {
            for (BlockPos p : list) {
                minX = Math.min(minX, p.getX());
                maxX = Math.max(maxX, p.getX());
                minZ = Math.min(minZ, p.getZ());
                maxZ = Math.max(maxZ, p.getZ());
            }
        }

        for (BlockPos p : new BlockPos[]{layers.player(), layers.goal()}) {
            if (p != null) {
                minX = Math.min(minX, p.getX());
                maxX = Math.max(maxX, p.getX());
                minZ = Math.min(minZ, p.getZ());
                maxZ = Math.max(maxZ, p.getZ());
            }
        }

        if (minX > maxX) {
            minX = -24.0F;
            maxX = 24.0F;
            minZ = -24.0F;
            maxZ = 24.0F;
        }

        float cxw = (minX + maxX) * 0.5F;
        float czw = (minZ + maxZ) * 0.5F;
        float spanX = Math.max(48.0F, maxX - minX);
        float spanZ = Math.max(48.0F, maxZ - minZ);
        float scale = Math.min((w - 56.0F) / spanX, (h - 56.0F) / spanZ);
        scale = Math.max(0.02F, Math.min(6.0F, scale));
        float s = scale;
        float mx = x + w * 0.5F;
        float my = y + h * 0.5F;

        c.push();
        c.clip(x, y, w, h);
        // Chunk grid (or region grid when chunks get too small).
        float cell = 16.0F;
        while (cell * s < 10.0F) {
            cell *= 4.0F;
        }

        int grid = Ui6Color.withAlpha(0xFF000000, 0.06F);
        float startX = (float) Math.floor((cxw - (w * 0.5F) / s) / cell) * cell;
        for (float wx = startX; (wx - cxw) * s + mx < x + w; wx += cell) {
            float px = (wx - cxw) * s + mx;
            c.rect(px, y, 1.0F, h, grid);
        }

        float startZ = (float) Math.floor((czw - (h * 0.5F) / s) / cell) * cell;
        for (float wz = startZ; (wz - czw) * s + my < y + h; wz += cell) {
            float pz = (wz - czw) * s + my;
            c.rect(x, pz, w, 1.0F, grid);
        }

        float[] path = points(layers.path(), cxw, czw, s, mx, my);
        float[] rough = points(layers.rough(), cxw, czw, s, mx, my);
        float[] blocked = points(layers.blocked(), cxw, czw, s, mx, my);
        if (rough.length >= 4) {
            c.polyline(rough, 4.0F, 6.0F, 6.0F, AiLook.accent(0.6F));
        }

        if (path.length >= 4) {
            c.polyline(path, 7.0F, 0.0F, 0.0F, 0xE6FFFFFF);
            c.polyline(path, 4.0F, 0.0F, 0.0F, AiLook.accent());
        }

        if (blocked.length >= 4) {
            c.polyline(blocked, 3.0F, 6.0F, 6.0F, AiLook.danger());
        }

        for (Label label : layers.labels()) {
            float lx = (label.at().getX() + 0.5F - cxw) * s + mx;
            float ly = (label.at().getZ() + 0.5F - czw) * s + my;
            float lw = Math.max(54.0F, c.textWidth(AiLook.medium(), label.text(), 13.0F) + 20.0F);
            c.roundRect(lx - lw * 0.5F, ly - 12.0F, lw, 24.0F, 12.0F, 0xFFFFFFFF);
            ui.textMiddle(AiLook.medium(), label.text(), lx, ly, 13.0F, 0xFF1B1E23, Ui6Canvas.Align.CENTER);
        }

        if (layers.goal() != null) {
            pin(c, (layers.goal().getX() - cxw) * s + mx, (layers.goal().getZ() - czw) * s + my, layers.goalColor());
        }

        if (layers.player() != null) {
            float px = (layers.player().getX() - cxw) * s + mx;
            float pz = (layers.player().getZ() - czw) * s + my;
            c.circle(px, pz, 9.0F, 0xFFFFFFFF);
            c.circle(px, pz, 6.0F, AiLook.accent());
        }

        c.pop();
    }

    /** The boards' goal pin: a drop with its tip on the spot. */
    public static void pin(Ui6Canvas c, float tipX, float tipY, int color) {
        c.circle(tipX, tipY - 20.0F, 14.0F, 0xFFFFFFFF);
        c.triangle(tipX - 11.5F, tipY - 14.0F, tipX + 11.5F, tipY - 14.0F, tipX, tipY + 2.0F, 1.5F, 0xFFFFFFFF);
        c.circle(tipX, tipY - 20.0F, 12.0F, color);
        c.triangle(tipX - 9.5F, tipY - 15.0F, tipX + 9.5F, tipY - 15.0F, tipX, tipY - 0.5F, 1.0F, color);
        c.circle(tipX, tipY - 20.0F, 4.5F, 0xFFFFFFFF);
    }

    private static float[] points(List<BlockPos> list, float cxw, float czw, float s, float mx, float my) {
        if (list.isEmpty()) {
            return new float[0];
        }

        int step = Math.max(1, (list.size() + MAX_POINTS - 1) / MAX_POINTS);
        List<Float> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i += step) {
            BlockPos p = list.get(i);
            out.add((p.getX() + 0.5F - cxw) * s + mx);
            out.add((p.getZ() + 0.5F - czw) * s + my);
        }

        BlockPos last = list.getLast();
        out.add((last.getX() + 0.5F - cxw) * s + mx);
        out.add((last.getZ() + 0.5F - czw) * s + my);
        float[] arr = new float[out.size()];
        for (int i = 0; i < arr.length; i++) {
            arr[i] = out.get(i);
        }

        return arr;
    }
}
