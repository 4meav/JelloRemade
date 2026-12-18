package com.mentalfrostbyte.jello.module.impl.render.legit;

import com.mentalfrostbyte.jello.event.impl.game.action.EventClick;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.action.EventMouse;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventRunLoop;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.visuals.CameraController;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import team.sdhq.eventBus.annotations.EventTarget;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * AFK Camera (Jello Legit): after a while without input the camera swings out to third person and slowly circles
 * you; any key, click, scroll or mouse movement brings it straight back. Camera only: it uses the detached FreeLook
 * camera ({@link CameraController}), so your character never turns and nothing is sent to the server. It also starts
 * behind the pause menu (the usual way to be away is to switch windows); any other open screen counts as being there.
 * Freecam and FreeLook keep the camera while they are on.
 */
public class AfkCamera extends Module {
    /** Seconds the pitch takes to ease from where you looked to the orbit's pitch. */
    private static final float EASE_SECONDS = 2.0F;

    private final NumberSetting<Float> idleSeconds;
    private final NumberSetting<Float> speed;
    private final NumberSetting<Float> pitch;
    private final BooleanSetting stopWhenHurt;

    private long lastInputNanos;
    private float lastYaw;
    private float lastPitch;
    private Screen lastScreen;

    /** The orbit while it runs, else null. */
    private CameraController orbit;
    private CameraType previousCameraType;
    private long lastFrameNanos;
    private float orbitSeconds;
    private float startPitch;

    public AfkCamera() {
        super(ModuleCategory.RENDER, "AFK Camera", "Circles the camera around you while you are away");
        this.registerSetting(this.idleSeconds = new NumberSetting<Float>("Idle Seconds", "Seconds without input before the camera starts circling", 30.0F, 5.0F, 300.0F, 5.0F));
        this.registerSetting(this.speed = new NumberSetting<Float>("Speed", "Degrees the camera turns per second", 6.0F, 1.0F, 30.0F, 1.0F));
        this.registerSetting(this.pitch = new NumberSetting<Float>("Pitch", "How far down the camera looks while circling, in degrees", 20.0F, -30.0F, 60.0F, 5.0F));
        this.registerSetting(this.stopWhenHurt = new BooleanSetting("Stop When Hurt", "Return the camera when you take damage", true));
    }

    @Override
    public void onEnable() {
        this.input();
    }

    @Override
    public void onDisable() {
        this.stop();
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.stop();
        this.input();
    }

    @EventTarget
    public void onKey(EventKeyPress event) {
        this.input();
    }

    @EventTarget
    public void onClick(EventClick event) {
        this.input();
    }

    @EventTarget
    public void onScroll(EventMouse event) {
        this.input();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null) {
            return;
        }

        Screen screen = mc.gui.screen();
        if (screen != this.lastScreen) {
            this.lastScreen = screen;
            this.input();
            return;
        }
        if (screen != null && !(screen instanceof PauseScreen)) {
            this.input();
            return;
        }
        // Held movement keys mean you are there. Sneak and sprint are left out: Toggle Sneak and ToggleSprint hold them
        // for you, and pressing either key is already an input event.
        Input keys = mc.player.input.keyPresses;
        if (keys.forward() || keys.backward() || keys.left() || keys.right() || keys.jump()) {
            this.input();
            return;
        }
        if (this.stopWhenHurt.getCurrentValue() && mc.player.hurtTime > 0) {
            this.input();
            return;
        }

        if (this.orbit == null) {
            // With the orbit off the mouse turns the player.
            if (mc.player.getYRot() != this.lastYaw || mc.player.getXRot() != this.lastPitch) {
                this.input();
                return;
            }
            long idle = System.nanoTime() - this.lastInputNanos;
            if (idle >= (long) (this.idleSeconds.getCurrentValue() * 1.0E9) && VisualsHooks.camera == null) {
                this.start();
            }
        } else if (VisualsHooks.camera != this.orbit) {
            // Freecam or FreeLook took the camera.
            this.orbit = null;
            this.previousCameraType = null;
        }
    }

    /** Every frame: turn the orbit a little, unless the mouse moved it. */
    @EventTarget
    public void onFrame(EventRunLoop event) {
        CameraController orbit = this.orbit;
        if (orbit == null || VisualsHooks.camera != orbit) {
            return;
        }
        if (orbit.yaw() != this.lastYaw || orbit.pitch() != this.lastPitch) {
            // Mouse turns go to the detached camera while it circles.
            this.input();
            return;
        }

        long now = System.nanoTime();
        float seconds = Math.min(0.25F, (now - this.lastFrameNanos) / 1.0E9F);
        this.lastFrameNanos = now;
        this.orbitSeconds += seconds;

        float ease = MthCompat.clamp(this.orbitSeconds / EASE_SECONDS, 0.0F, 1.0F);
        ease = ease * ease * (3.0F - 2.0F * ease);
        float yaw = Mth.wrapDegrees(orbit.yaw() + this.speed.getCurrentValue() * seconds * ease);
        float pitch = Mth.lerp(ease, this.startPitch, this.pitch.getCurrentValue());
        orbit.setRotation(yaw, pitch);
        this.lastYaw = orbit.yaw();
        this.lastPitch = orbit.pitch();
    }

    private void start() {
        this.orbit = CameraController.freeLook(mc.player.getYRot(), mc.player.getXRot());
        VisualsHooks.camera = this.orbit;
        this.previousCameraType = mc.options.getCameraType();
        if (this.previousCameraType == CameraType.FIRST_PERSON) {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
        this.startPitch = this.orbit.pitch();
        this.orbitSeconds = 0.0F;
        this.lastFrameNanos = System.nanoTime();
        this.lastYaw = this.orbit.yaw();
        this.lastPitch = this.orbit.pitch();
    }

    /** Input arrived: the idle timer starts over and a running orbit returns the camera. */
    private void input() {
        this.lastInputNanos = System.nanoTime();
        this.stop();
        if (mc.player != null) {
            this.lastYaw = mc.player.getYRot();
            this.lastPitch = mc.player.getXRot();
        }
    }

    private void stop() {
        if (this.orbit != null && VisualsHooks.camera == this.orbit) {
            VisualsHooks.camera = null;
            if (this.previousCameraType == CameraType.FIRST_PERSON && mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK) {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
            }
        }
        this.orbit = null;
        this.previousCameraType = null;
    }
}
