package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudCanvas;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.compat.gl.TextureQuads;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.system.math.SmoothInterpolator;
import com.mentalfrostbyte.jello.visuals.RearViewRenderer;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;

/**
 * Port of upstream {@code module/impl/gui/jello/RearView}: what is behind you, in a frame at the bottom right that
 * slides up (230 ms) and down (200 ms) on 1.16's curves. As in 1.16 it is "Size" Sigma units wide with the window's
 * aspect ratio, 10 units from the right and bottom edges, over the soft Jello shadow, and drawn every frame from a
 * window-sized render (FOV 114, no hand, no entity outlines, no Sigma 3D drawing), sampled nearest like a 1.16
 * {@code Framebuffer}. The render itself is {@link RearViewRenderer}.
 * <p>
 * Differences: the rear camera is always at the player's eyes (1.16 turned the player round and so, in third person,
 * looked at the player from in front); "Smart Visibility" works (1.16 shipped its check commented out, so the view
 * never appeared with it on) and uses 1.16's own rule: a player within 12 blocks, more than 90 degrees off where you
 * look, not a bot, keeps the view up for 5 more ticks.
 * <p>
 * New camera settings after 1.16's three, with defaults that keep 1.16's look: "FOV" (114), "Mirror" (flip left to
 * right like a car mirror, off) and "Position" (a corner, Bottom Right; the frame slides in from the nearest top or
 * bottom edge and keeps the 10-unit margin).
 */
public class RearView extends Module {
    private static final int OFFSET = 10;

    private final Animation animation = new Animation(230, 200, Animation.Direction.BACKWARDS);
    private int visibilityTimer;

    public RearView() {
        super(ModuleCategory.GUI, "RearView", "See behind you");
        this.registerSetting(new BooleanSetting("Show in GUI", "Makes the Rear View visible in guis", false));
        this.registerSetting(new BooleanSetting("Smart Visibility", "Only pops up when a player is behind you", false));
        this.registerSetting(new NumberSetting<Integer>("Size", "The rear view width", 400.0F, 120.0F, 1000.0F, 1.0F));
        this.registerSetting(new NumberSetting<Integer>("FOV", "The rear camera's field of view", 114.0F, 30.0F, 140.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Mirror", "Flips the view left to right, like a car mirror", false));
        this.registerSetting(new ModeSetting("Position", "Which corner the rear view sits in", 0,
                "Bottom Right", "Bottom Left", "Top Right", "Top Left"));
        this.setAvailableOnClassic(false);
    }

    @Override
    public void onEnable() {
        this.visibilityTimer = 0;
    }

    @Override
    public void onDisable() {
        this.animation.changeDirection(Animation.Direction.BACKWARDS);
        RearViewRenderer.release();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null || mc.level == null) {
            return;
        }

        RearViewRenderer.tickCamera();
        if (!this.getBooleanValueFromSettingName("Smart Visibility")) {
            return;
        }

        List<Player> behind = mc.level.getEntitiesOfClass(Player.class, mc.player.getBoundingBox().inflate(14.0),
                player -> player != mc.player
                        && player.distanceTo(mc.player) < 12.0F
                        && !this.isEntityWithinViewAngle(player)
                        && !Client.getInstance().botManager.isBot(player));
        if (behind.isEmpty()) {
            if (this.visibilityTimer > 0) {
                this.visibilityTimer--;
            }
        } else {
            this.visibilityTimer = 5;
        }
    }

    /** 1.16: within 90 degrees of the player's yaw. */
    public boolean isEntityWithinViewAngle(LivingEntity target) {
        double dx = target.getX() - mc.player.getX();
        double dz = target.getZ() - mc.player.getZ();
        float yawTo = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        return this.calculateAngleDifference(mc.player.getYRot(), yawTo) <= 90.0F;
    }

    public float calculateAngleDifference(float angle1, float angle2) {
        float difference = Math.abs(angle2 - angle1) % 360.0F;
        return difference <= 180.0F ? difference : 360.0F - difference;
    }

    @EventTarget
    public void onRender(EventRender2DOffset event) {
        if (mc.player == null || mc.level == null || HudState.isHudHidden()) {
            return;
        }

        boolean show = this.getBooleanValueFromSettingName("Smart Visibility")
                ? this.visibilityTimer > 0
                : mc.gui.screen() == null || this.getBooleanValueFromSettingName("Show in GUI");
        this.animation.changeDirection(show ? Animation.Direction.FORWARDS : Animation.Direction.BACKWARDS);
        float percent = this.animation.calcPercent();
        if (percent == 0.0F && !show) {
            return;
        }

        RearViewRenderer.fov = this.getNumberValueBySettingName("FOV");
        GpuTextureView view = RearViewRenderer.prepare();
        if (view == null) {
            return;
        }

        if (show) {
            // 1.16 rendered the world only while the view should show; sliding away it keeps the last frame.
            RearViewRenderer.request();
        }

        int windowWidth = SigmaFrame.getWindowWidth();
        int windowHeight = SigmaFrame.getWindowHeight();
        float aspectRatio = (float) mc.getWindow().getWidth() / (float) Math.max(1, mc.getWindow().getHeight());
        int width = (int) this.getNumberValueBySettingName("Size");
        int height = (int) ((float) width / aspectRatio);
        int positionY = -OFFSET - height;
        if (this.animation.getDirection() != Animation.Direction.FORWARDS) {
            positionY = (int) ((float) positionY * SmoothInterpolator.interpolate(percent, 0.49, 0.59, 0.16, 1.04));
        } else {
            positionY = (int) ((float) positionY * SmoothInterpolator.interpolate(percent, 0.3, 0.88, 0.47, 1.0));
        }

        String position = this.getStringSettingValueByName("Position");
        boolean left = position.endsWith("Left");
        boolean top = position.startsWith("Top");
        float x = (float) (left ? OFFSET : windowWidth - OFFSET - width);
        // positionY runs from 0 (hidden past the edge) to -(margin + height) (fully in).
        float y = (float) (top ? -height - positionY : windowHeight + positionY);
        HudCanvas.draw(canvas -> HudLook.softShadow(canvas, x, y, width, height - 1, 14.0F, percent));
        TextureQuads.drawRenderTarget(view, x, y, (float) width, (float) height, false,
                this.getBooleanValueFromSettingName("Mirror"));
        if (HudLook.six()) {
            // Jello 6 rims the picture with a faint light edge
            HudCanvas.draw(canvas -> canvas.roundRect(x, y, width, height, 0.0F, 0, 1.0F, HudLook.alpha(0xFFFFFF, 0.35F * percent)));
        }
    }
}
