package com.mentalfrostbyte.jello.pathing.hud;

import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * {@code pathing.arrow}: in guide mode (no Baritone), an arrow turned toward the goal relative to where the camera
 * faces, with the distance under it.
 */
final class GuideArrowElement implements SigmaHudElement {
    private static final int WIDTH = 64;
    private static final int HEIGHT = 62;

    @Override
    public String id() {
        return "pathing.arrow";
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.CENTER;
    }

    @Override
    public Size size() {
        return new Size(WIDTH, HEIGHT);
    }

    @Override
    public boolean isVisible() {
        PathStatus status = PathingService.get().status();
        return status.state() == PathStatus.State.GUIDING || status.isActive() && "Guide".equals(status.process());
    }

    @Override
    public void render(float partialTicks) {
        PathStatus status = PathingService.get().status();
        Minecraft mc = Minecraft.getInstance();
        float relative = 0.0F;
        if (status.goalPos() != null && mc.player != null) {
            relative = relativeYaw(mc.gameRenderer.mainCamera().position(), status.goalPos(), mc.gameRenderer.mainCamera().yRot());
        }
        float cx = WIDTH / 2.0F;
        float cy = 22.0F;
        float turn = relative;
        String distance = PathingHud.distance(status.distance());
        HudUx.frame(() -> {
            // soft shadow, then the arrow
            drawArrow(cx, cy, turn, 1.2F, HudLook.alpha(0x000000, 0.25F));
            drawArrow(cx, cy, turn, 1.0F, HudLook.alpha(0xFFFFFF, 0.95F));
            HudUx.text(HudUx.LIGHT14, cx - HudUx.width(HudUx.LIGHT14, distance) / 2.0F, HEIGHT - HudUx.height(HudUx.LIGHT14) - 2,
                    distance, HudLook.alpha(0xFFFFFF, 0.8F));
        });
    }

    /** The arrow head as two triangles around (cx, cy), turned {@code degrees} clockwise. */
    private static void drawArrow(float cx, float cy, float degrees, float scale, int color) {
        float cos = (float) Math.cos(Math.toRadians(degrees));
        float sin = (float) Math.sin(Math.toRadians(degrees));
        float[] shape = {0.0F, -16.0F, 11.0F, 12.0F, 0.0F, 5.0F, -11.0F, 12.0F};
        float[] at = new float[shape.length];
        for (int i = 0; i < shape.length; i += 2) {
            float x = shape[i] * scale;
            float y = shape[i + 1] * scale;
            at[i] = cx + x * cos - y * sin;
            at[i + 1] = cy + x * sin + y * cos;
        }
        HudUx.canvas().triangle(at[0], at[1], at[2], at[3], at[4], at[5], 0.3F, color);
        HudUx.canvas().triangle(at[0], at[1], at[4], at[5], at[6], at[7], 0.3F, color);
    }

    /** Degrees to turn clockwise from the view direction to face {@code goal}; 0 = straight ahead. */
    static float relativeYaw(Vec3 eye, BlockPos goal, float viewYaw) {
        double dx = goal.getX() + 0.5 - eye.x;
        double dz = goal.getZ() + 0.5 - eye.z;
        float goalYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        return Mth.wrapDegrees(goalYaw - viewYaw);
    }
}
