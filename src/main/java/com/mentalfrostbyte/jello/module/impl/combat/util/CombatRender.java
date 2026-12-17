package com.mentalfrostbyte.jello.module.impl.combat.util;

import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The crystal set's world drawing, as on the crystal mockup boards (10 for Jello 6, 11 for Jello 5): blocks still to
 * place as dashed light-blue boxes (thin white ones in Jello 5), a filled blue box for what was just placed and for
 * the target, a pink outline for a crystal spot, and small dark labels ("AutoTrap · 4 to place", the damage tag):
 * round pills in Jello 6, square tags in Jello 5.
 */
public final class CombatRender {
    public static final int BLUE = 0xFF3D9BFF;
    public static final int LIGHT_BLUE = 0xFFB8DCFF;
    public static final int PINK = 0xFFFF8CC8;
    public static final int ORANGE = 0xFFFFA733;
    public static final int WHITE = 0xFFFFFFFF;
    private static final int PILL = 0xD91B2129;
    private static final double DASH = 0.16;
    private static final double GAP = 0.10;

    private CombatRender() {
    }

    /** Camera-relative box of the block at {@code pos}. */
    public static AABB block(BlockPos pos) {
        Vec3 cam = WorldRender.cameraPos();
        return new AABB(pos.getX() - cam.x, pos.getY() - cam.y, pos.getZ() - cam.z,
                pos.getX() + 1 - cam.x, pos.getY() + 1 - cam.y, pos.getZ() + 1 - cam.z);
    }

    /** Camera-relative, interpolated hitbox of {@code entity}. */
    public static AABB entity(Entity entity) {
        Vec3 cam = WorldRender.cameraPos();
        double x = WorldRender.lerpX(entity) - cam.x;
        double y = WorldRender.lerpY(entity) - cam.y;
        double z = WorldRender.lerpZ(entity) - cam.z;
        double w = entity.getBbWidth() / 2.0;
        return new AABB(x - w, y, z - w, x + w, y + entity.getBbHeight(), z + w);
    }

    /** A block still to place: a dashed light-blue outline in Jello 6, a thin white one in Jello 5. */
    public static void pending(Ui6World world, AABB box) {
        if (JelloUi.isUi6()) {
            dashed(world, box, LIGHT_BLUE);
        } else {
            world.wireBox(box, RenderUtil.applyAlpha(WHITE, 0.85F));
        }
    }

    /** A dashed outline. */
    public static void dashed(Ui6World world, AABB box, int color) {
        double[] xs = {box.minX, box.maxX};
        double[] ys = {box.minY, box.maxY};
        double[] zs = {box.minZ, box.maxZ};
        for (double y : ys) {
            for (double z : zs) {
                dashLine(world, box.minX, y, z, box.maxX, y, z, color);
            }
            for (double x : xs) {
                dashLine(world, x, y, box.minZ, x, y, box.maxZ, color);
            }
        }
        for (double x : xs) {
            for (double z : zs) {
                dashLine(world, x, box.minY, z, x, box.maxY, z, color);
            }
        }
    }

    private static void dashLine(Ui6World world, double x0, double y0, double z0, double x1, double y1, double z1, int color) {
        double length = Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0));
        if (length <= 0.0) {
            return;
        }
        for (double t = 0.0; t < length; t += DASH + GAP) {
            double a = t / length;
            double b = Math.min(t + DASH, length) / length;
            world.line(x0 + (x1 - x0) * a, y0 + (y1 - y0) * a, z0 + (z1 - z0) * a,
                    x0 + (x1 - x0) * b, y0 + (y1 - y0) * b, z0 + (z1 - z0) * b, color);
        }
    }

    /** A placed block or the target: a light fill and a solid outline. */
    public static void solid(Ui6World world, AABB box, int color, float fill) {
        world.box(box.inflate(0.002), RenderUtil.applyAlpha(color, 0.22F * fill));
        world.wireBox(box, RenderUtil.applyAlpha(color, Math.min(1.0F, 0.9F * fill + 0.1F)));
    }

    /** The top face of a block, outlined (a hole to fill, or the obsidian under a crystal). */
    public static void topFace(Ui6World world, BlockPos pos, int color, boolean fill) {
        AABB box = block(pos);
        double y = box.maxY + 0.01;
        if (fill) {
            world.box(new AABB(box.minX, y - 0.001, box.minZ, box.maxX, y, box.maxZ), RenderUtil.applyAlpha(color, 0.25F));
        }
        world.line(box.minX, y, box.minZ, box.maxX, y, box.minZ, color);
        world.line(box.maxX, y, box.minZ, box.maxX, y, box.maxZ, color);
        world.line(box.maxX, y, box.maxZ, box.minX, y, box.maxZ, color);
        world.line(box.minX, y, box.maxZ, box.minX, y, box.minZ, color);
    }

    /** A crystal spot: a wire octahedron standing on the block at {@code base}. */
    public static void crystal(Ui6World world, BlockPos base, int color) {
        Vec3 cam = WorldRender.cameraPos();
        double cx = base.getX() + 0.5 - cam.x;
        double cy = base.getY() + 1.0 + 0.85 - cam.y;
        double cz = base.getZ() + 0.5 - cam.z;
        double r = 0.42;
        double h = 0.62;
        double[][] ring = {{cx + r, cz}, {cx, cz + r}, {cx - r, cz}, {cx, cz - r}};
        for (int i = 0; i < 4; i++) {
            double[] a = ring[i];
            double[] b = ring[(i + 1) % 4];
            world.line(a[0], cy, a[1], b[0], cy, b[1], color);
            world.line(a[0], cy, a[1], cx, cy + h, cz, color);
            world.line(a[0], cy, a[1], cx, cy - h, cz, color);
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Labels

    /** A coloured run of label text. */
    public record Part(String text, int color) {
    }

    private record Label(List<Part> parts, float x, float y) {
    }

    /** Labels projected in the world pass and drawn as pills in the HUD pass. One per module. */
    public static final class Labels {
        private final List<Label> labels = new ArrayList<>();

        public void clear() {
            this.labels.clear();
        }

        /** Projects {@code at} (world position) now; call from the world pass. */
        public void add(Vec3 at, Part... parts) {
            Vec3 cam = WorldRender.cameraPos();
            double[] screen = RenderUtil.worldToScreen(at.x - cam.x, at.y - cam.y, at.z - cam.z);
            if (screen != null && screen[2] >= 0.0 && screen[2] < 1.0) {
                this.labels.add(new Label(List.of(parts), (float) screen[0], (float) screen[1]));
            }
        }

        /** Draws the pills; call from the HUD pass. */
        public void draw() {
            if (this.labels.isEmpty()) {
                return;
            }
            HudUx.frame(() -> {
                for (Label label : this.labels) {
                    float width = 0.0F;
                    for (Part part : label.parts()) {
                        width += HudUx.width(HudUx.LIGHT14, part.text());
                    }
                    float height = HudUx.height(HudUx.LIGHT14);
                    float padX = 7.0F;
                    float padY = 3.0F;
                    float x = label.x() - width / 2.0F - padX;
                    float y = label.y() - height / 2.0F - padY;
                    float h = height + padY * 2.0F;
                    if (JelloUi.isUi6()) {
                        HudUx.round(x, y, width + padX * 2.0F, h, h / 2.0F, PILL);
                    } else {
                        HudUx.rect(x, y, width + padX * 2.0F, h, PILL);
                    }
                    float cursor = x + padX;
                    for (Part part : label.parts()) {
                        HudUx.text(HudUx.LIGHT14, cursor, y + padY, part.text(), part.color());
                        cursor += HudUx.width(HudUx.LIGHT14, part.text());
                    }
                }
            });
        }
    }
}
