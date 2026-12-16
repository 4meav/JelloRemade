package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * World to screen (board pixels) for this frame's camera, view bobbing included. Built while the HUD is extracted:
 * the camera has been updated by then and the world is drawn with it later in the same frame.
 */
final class HudProjection {
    private final Matrix4f matrix;
    private final Vector4f clip = new Vector4f();
    private final float width;
    private final float height;
    /** Board pixels a length of one block covers at one block's depth. */
    private final float focal;
    final Vec3 camera;

    private HudProjection(Matrix4f matrix, Vec3 camera, float width, float height, float focal) {
        this.matrix = matrix;
        this.camera = camera;
        this.width = width;
        this.height = height;
        this.focal = focal;
    }

    static HudProjection current(float partial) {
        Minecraft mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.mainCamera();
        Matrix4f viewProjection = camera.getViewRotationProjectionMatrix(new Matrix4f());
        Matrix4f view = camera.getViewRotationMatrix(new Matrix4f());
        Matrix4f projection = new Matrix4f(viewProjection).mul(new Matrix4f(view).invert());
        float focalY = Math.abs(projection.m11());

        LocalPlayer player = mc.player;
        if (mc.options.bobView().get() && mc.getCameraEntity() == player && player != null) {
            float walk = player.avatarState().getBackwardsInterpolatedWalkDistance(partial);
            float bob = player.avatarState().getInterpolatedBob(partial);
            projection.translate(Mth.sin(walk * Mth.PI) * bob * 0.5F, -Math.abs(Mth.cos(walk * Mth.PI) * bob), 0.0F);
            projection.rotateZ(Mth.sin(walk * Mth.PI) * bob * 3.0F * Mth.DEG_TO_RAD);
            projection.rotateX(Math.abs(Mth.cos(walk * Mth.PI - 0.2F) * bob) * 5.0F * Mth.DEG_TO_RAD);
        }
        float unit = Ui6Scale.get() * HudPainter.boardScale();
        float width = mc.getWindow().getWidth() / unit;
        float height = mc.getWindow().getHeight() / unit;
        return new HudProjection(projection.mul(view), camera.position(), width, height, focalY * height / 2.0F);
    }

    float width() {
        return this.width;
    }

    float height() {
        return this.height;
    }

    /** Board pixels one block covers at {@code distance} blocks. */
    float unitsPerBlock(double distance) {
        return (float) (this.focal / Math.max(0.25, distance));
    }

    /** Projects a world point into {@code out} (x, y); false when it is behind the camera. */
    boolean project(double x, double y, double z, float[] out) {
        this.clip.set((float) (x - this.camera.x), (float) (y - this.camera.y), (float) (z - this.camera.z), 1.0F);
        this.matrix.transform(this.clip);
        if (this.clip.w < 0.1F) {
            return false;
        }
        out[0] = (this.clip.x / this.clip.w * 0.5F + 0.5F) * this.width;
        out[1] = (0.5F - this.clip.y / this.clip.w * 0.5F) * this.height;
        return true;
    }

    /**
     * The screen direction (unit vector, y down) from the centre toward a world point, also for points behind the
     * camera.
     */
    void direction(double x, double y, double z, float[] out) {
        this.clip.set((float) (x - this.camera.x), (float) (y - this.camera.y), (float) (z - this.camera.z), 1.0F);
        this.matrix.transform(this.clip);
        float dx = this.clip.x * this.width;
        float dy = -this.clip.y * this.height;
        float length = (float) Math.hypot(dx, dy);
        if (length < 1.0E-4F) {
            out[0] = 0.0F;
            out[1] = 1.0F;
            return;
        }
        out[0] = dx / length;
        out[1] = dy / length;
    }
}
