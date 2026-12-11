package com.mentalfrostbyte.jello.module.impl.render.worldrender;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * M4 shared helpers for the 1.16 names the old world-render modules used, mapped to 26.3.
 * <ul>
 *     <li>{@code mc.gameRenderer.getActiveRenderInfo()} → {@link #camera()}</li>
 *     <li>{@code mc.timer.renderPartialTicks} → {@link #partialTicks()}</li>
 *     <li>{@code entity.lastTickPosX + (getPosX() - lastTickPosX) * pt} → {@link #lerpX(Entity)} etc.</li>
 * </ul>
 * Everything here runs on the render thread inside {@code EventRender3D} or on the client thread.
 */
public final class WorldRender {
    private static final Minecraft mc = Minecraft.getInstance();

    private WorldRender() {
    }

    public static Camera camera() {
        return mc.gameRenderer.mainCamera();
    }

    public static Vec3 cameraPos() {
        return camera().position();
    }

    /** 1.16 {@code ActiveRenderInfo.getYaw()}. */
    public static float cameraYaw() {
        return camera().yRot();
    }

    /** 1.16 {@code ActiveRenderInfo.getPitch()}. */
    public static float cameraPitch() {
        return camera().xRot();
    }

    public static float partialTicks() {
        return mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
    }

    /** Interpolated like 1.16 {@code lastTickPos} → pos ({@code xOld} is MCP {@code lastTickPosX}). */
    public static double lerpX(Entity entity) {
        return entity.xOld + (entity.getX() - entity.xOld) * partialTicks();
    }

    public static double lerpY(Entity entity) {
        return entity.yOld + (entity.getY() - entity.yOld) * partialTicks();
    }

    public static double lerpZ(Entity entity) {
        return entity.zOld + (entity.getZ() - entity.zOld) * partialTicks();
    }
}
