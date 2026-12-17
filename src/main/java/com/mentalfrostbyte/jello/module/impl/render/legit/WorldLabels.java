package com.mentalfrostbyte.jello.module.impl.render.legit;

import com.mentalfrostbyte.jello.hud.combat.CombatDraw;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The small labels over things in the world that UHC Overlay and Loot Beams draw: a dark pill (blurred glass in Jello 6,
 * flat in Jello 5) with an optional colour mark, a dot in Jello 6 and an underline in Jello 5. The nearest label keeps
 * its place; one that would cover it moves up until it is clear.
 */
final class WorldLabels {
    /**
     * @param x      where it points, in window pixels
     * @param y      the bottom of the label
     * @param accent the colour mark, or 0 for none
     * @param depth  blocks from the camera
     */
    record Label(float x, float y, String text, int accent, double depth, float alpha) {
    }

    private WorldLabels() {
    }

    /**
     * Where {@code world} is on screen (window pixels), or null when it is behind you or, unless {@code throughWalls},
     * behind a block. Call while the world matrices are active ({@code EventRender3D}).
     */
    static float @Nullable [] project(Vec3 world, boolean throughWalls) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 camera = WorldRender.cameraPos();
        if (!throughWalls && mc.level.clip(new ClipContext(camera, world, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player))
                .getType() != HitResult.Type.MISS) {
            return null;
        }
        double[] screen = RenderUtil.worldToScreen(world.x - camera.x, world.y - camera.y, world.z - camera.z);
        if (screen == null || screen[2] < 0.0 || screen[2] >= 1.0) {
            return null;
        }
        return new float[]{(float) screen[0], (float) screen[1]};
    }

    /** Draws the labels, nearest on top, moving the others up so none covers another. */
    static void draw(List<Label> labels) {
        if (labels.isEmpty()) {
            return;
        }
        boolean six = HudLook.six();
        HudUx.frame(() -> {
            Ui6Canvas c = HudUx.canvas();
            float size = six ? 14.0F : 15.0F;
            float h = six ? 24.0F : 22.0F;
            List<Label> nearestFirst = new ArrayList<>(labels);
            nearestFirst.sort(Comparator.comparingDouble(Label::depth));
            List<float[]> placed = new ArrayList<>();
            List<float[]> boxes = new ArrayList<>();
            for (Label label : nearestFirst) {
                float textW = c.textWidth(CombatDraw.plain(), label.text(), size);
                boolean dot = six && label.accent() != 0;
                float w = textW + (six ? (dot ? 7.0F + 8.0F + 6.0F + 9.0F : 18.0F) : 14.0F);
                float x = label.x() - w / 2.0F;
                float y = label.y() - h;
                boolean moved = true;
                for (int guard = 0; moved && guard < 12; guard++) {
                    moved = false;
                    for (float[] other : placed) {
                        if (x < other[0] + other[2] + 6.0F && other[0] < x + w + 6.0F && y < other[1] + other[3] + 6.0F
                                && other[1] < y + h + 6.0F) {
                            y = other[1] - h - 8.0F;
                            moved = true;
                        }
                    }
                }
                placed.add(new float[]{x, y, w, h});
                boxes.add(new float[]{x, y, w, textW});
            }
            // farthest first, so the nearest is drawn on top
            for (int i = nearestFirst.size() - 1; i >= 0; i--) {
                Label label = nearestFirst.get(i);
                float[] box = boxes.get(i);
                drawOne(c, label, box[0], box[1], box[2], h, size, six);
            }
        });
    }

    private static void drawOne(Ui6Canvas c, Label label, float x, float y, float w, float h, float size, boolean six) {
        c.push();
        c.opacity(label.alpha());
        HudUx.glass(x, y, w, h, six ? h / 2.0F : 0.0F, 1.0F);
        float mid = y + h / 2.0F;
        float tx = x + (six ? 9.0F : 7.0F);
        if (label.accent() != 0) {
            if (six) {
                c.circle(x + 7.0F + 4.0F, mid, 4.0F, label.accent() | 0xFF000000);
                tx = x + 7.0F + 8.0F + 6.0F;
            } else {
                c.rect(x, y + h - 2.0F, w, 2.0F, label.accent() | 0xFF000000);
            }
        }
        CombatDraw.centredOn(c, CombatDraw.plain(), label.text(), tx, mid, size, 0xFFFFFFFF, Ui6Canvas.Align.LEFT);
        c.pop();
    }
}
