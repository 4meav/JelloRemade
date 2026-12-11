package com.mentalfrostbyte.jello.visuals;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

import java.util.function.BooleanSupplier;

/**
 * OldHitting's first-person sword animations, ported from the old module. The transforms are kept exactly, including
 * the non-unit rotation axes of Tap2 and Leaked: 1.16 built the rotation from an unnormalised quaternion, which skews
 * the item slightly, and {@link #rotate} reproduces that matrix.
 */
public final class HandAnimations {
    /** Mode names, in the old order (the "Animation" mode setting). */
    public static final String[] MODES = {"Vanilla", "Tap", "Tap2", "Slide", "Slide2", "Scale", "Leaked", "Ninja", "Down", "Tomy"};

    private HandAnimations() {
    }

    /**
     * What the hand hook needs each frame. {@code blocking} is the old {@code OldHitting.field23408} (use key held with a
     * sword, not aiming at an interactable block, or KillAura active); the hook evaluates it each frame, on the render
     * thread, so the module needs no tick event.
     */
    public static final class Settings {
        public volatile String mode = "Vanilla";
        public volatile float x;
        public volatile float y;
        public volatile float z;
        public volatile BooleanSupplier blocking = () -> false;
    }

    /** Applies {@code mode} for the given swing progress (0..1). Unknown modes do nothing, like the old switch. */
    public static void apply(String mode, float swingProgress, PoseStack pose) {
        switch (mode) {
            case "Vanilla", "Slide2", "Tomy" -> vanilla(0.0F, swingProgress, pose);
            case "Tap" -> tap(swingProgress, pose);
            case "Tap2" -> tap2(0.0F, swingProgress, pose);
            case "Slide" -> slide(0.0F, swingProgress, pose);
            case "Scale" -> scale(0.0F, swingProgress, pose);
            case "Leaked" -> leaked(swingProgress, pose);
            case "Ninja" -> ninja(0.0F, swingProgress, pose);
            case "Down" -> down(swingProgress, pose);
            default -> {
            }
        }
    }

    // The old doVanilla, doSlide2 and doTomy are identical; they share one method.
    private static void vanilla(float equip, float swing, PoseStack pose) {
        pose.translate(0.48F, -0.55F, -0.71999997F);
        pose.translate(0.0, equip * -0.6F, 0.0);
        rotate(77.0F, 0.0F, 1.0F, 0.0F, pose);
        rotate(-10.0F, 0.0F, 0.0F, 1.0F, pose);
        float swingSq = Mth.sin(swing * swing * (float) Math.PI);
        float swingRoot = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);
        rotate(swingSq * -20.0F, 0.0F, 1.0F, 0.0F, pose);
        rotate(swingRoot * -20.0F, 0.0F, 0.0F, 1.0F, pose);
        rotate(swingRoot * -69.0F, 1.0F, 0.0F, 0.0F, pose);
        rotate(-80.0F, 1.0F, 0.0F, 0.0F, pose);
        pose.scale(1.2F, 1.2F, 1.2F);
    }

    private static void ninja(float equip, float swing, PoseStack pose) {
        pose.translate(0.48F, -0.39F, -0.71999997F);
        pose.translate(0.0, equip * -0.6F, 0.0);
        rotate(100.0F, 0.0F, 1.0F, 0.0F, pose);
        rotate(-50.0F, 0.0F, 0.0F, 1.0F, pose);
        float swingSin = Mth.sin(swing * (float) Math.PI);
        rotate(swingSin * -10.0F, 0.0F, 1.0F, 0.0F, pose);
        rotate(swingSin * -30.0F, 0.0F, 0.0F, 1.0F, pose);
        rotate(swingSin * 109.0F, 1.0F, 0.0F, 0.0F, pose);
        rotate(-90.0F, 1.0F, 0.0F, 0.0F, pose);
        pose.scale(1.2F, 1.2F, 1.2F);
    }

    private static void tap(float swing, PoseStack pose) {
        pose.translate(0.0, -3.5, 0.0);
        pose.translate(0.56F, -0.52F, -0.72F);
        pose.translate(0.56F, -0.22F, -0.71999997F);
        rotate(45.0F, 0.0F, 1.0F, 0.0F, pose);
        float swingRoot = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);
        rotate(0.0F, 0.0F, 0.0F, 1.0F, pose);
        rotate(swingRoot * -9.0F, 1.0F, 0.0F, 0.0F, pose);
        rotate(-9.0F, 0.0F, 0.0F, 1.0F, pose);
        pose.translate(0.0, 3.2F, 0.0);
        rotate(-80.0F, 1.0F, 0.0F, 0.0F, pose);
        pose.scale(2.7F, 2.7F, 2.7F);
    }

    private static void tap2(float equip, float swing, PoseStack pose) {
        pose.translate(0.648F, -0.55F, -0.71999997F);
        pose.translate(0.0, equip * -0.6F, 0.0);
        rotate(77.0F, 0.0F, 1.0F, 0.0F, pose);
        rotate(-10.0F, 0.0F, 0.0F, 1.0F, pose);
        float swingRoot = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);
        rotate(-80.0F, 1.0F, 0.0F, 0.0F, pose);
        rotate(-swingRoot * 10.0F, 1.0F, -2.0F, 3.0F, pose);
        pose.scale(1.2F, 1.2F, 1.2F);
    }

    private static void slide(float equip, float swing, PoseStack pose) {
        pose.translate(0.648F, -0.55F, -0.71999997F);
        pose.translate(0.0, equip * -0.6F, 0.0);
        rotate(77.0F, 0.0F, 1.0F, 0.0F, pose);
        rotate(-10.0F, 0.0F, 0.0F, 1.0F, pose);
        float swingRoot = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);
        rotate(-80.0F, 1.0F, 0.0F, 0.0F, pose);
        rotate(-swingRoot * 20.0F, 1.0F, 0.0F, 0.0F, pose);
        pose.scale(1.2F, 1.2F, 1.2F);
    }

    private static void scale(float equip, float swing, PoseStack pose) {
        pose.translate(0.48F, -0.55F, -0.71999997F);
        pose.translate(0.0, equip * -0.2F, 0.0);
        rotate(77.0F, 0.0F, 1.0F, 0.0F, pose);
        rotate(-10.0F, 0.0F, 0.0F, 1.0F, pose);
        float swingRoot = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);
        rotate(-80.0F, 1.0F, 0.0F, 0.0F, pose);
        float size = 1.2F - swingRoot * 0.3F;
        pose.scale(size, size, size);
    }

    private static void leaked(float swing, PoseStack pose) {
        pose.translate(0.56, -0.52, -0.72);
        float swingRoot = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);
        rotate(77.0F, 0.0F, 1.0F, 0.0F, pose);
        rotate(-10.0F, 0.0F, 0.0F, 1.0F, pose);
        rotate(-80.0F, 1.0F, 0.0F, 0.0F, pose);
        rotate(swingRoot * 10.0F, -4.0F, -2.0F, 5.0F, pose);
        rotate(swingRoot * 30.0F, 1.0F, -0.0F, -1.0F, pose);
    }

    private static void down(float swing, PoseStack pose) {
        float swingRoot = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);
        pose.translate(0.48F, -0.55F, -0.71999997F);
        pose.translate(0.0, swingRoot * -0.2F, 0.0);
        rotate(77.0F, 0.0F, 1.0F, 0.0F, pose);
        rotate(-10.0F, 0.0F, 0.0F, 1.0F, pose);
        rotate(-80.0F, 1.0F, 0.0F, 0.0F, pose);
        pose.scale(1.2F, 1.2F, 1.2F);
    }

    /**
     * 1.16 {@code MatrixStack.rotate(new Vector3f(x, y, z).rotationDegrees(degrees))}: the quaternion is built from the
     * axis without normalising it, then turned into a matrix with the unit-quaternion formula. For a unit axis this is
     * an ordinary rotation.
     */
    static void rotate(float degrees, float axisX, float axisY, float axisZ, PoseStack pose) {
        float half = degrees * (float) (Math.PI / 180.0) / 2.0F;
        float s = (float) Math.sin(half);
        float qx = axisX * s;
        float qy = axisY * s;
        float qz = axisZ * s;
        float qw = (float) Math.cos(half);
        float xx = 2.0F * qx * qx;
        float yy = 2.0F * qy * qy;
        float zz = 2.0F * qz * qz;
        float xy = qx * qy;
        float yz = qy * qz;
        float zx = qz * qx;
        float xw = qx * qw;
        float yw = qy * qw;
        float zw = qz * qw;
        // Columns of the 1.16 matrix (MCP mRC = row R, column C).
        Matrix4f matrix = new Matrix4f(
            1.0F - yy - zz, 2.0F * (xy + zw), 2.0F * (zx - yw), 0.0F,
            2.0F * (xy - zw), 1.0F - zz - xx, 2.0F * (yz + xw), 0.0F,
            2.0F * (zx + yw), 2.0F * (yz - xw), 1.0F - xx - yy, 0.0F,
            0.0F, 0.0F, 0.0F, 1.0F
        );
        pose.mulPose(matrix);
    }
}
