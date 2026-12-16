package com.mentalfrostbyte.jello.module.impl.render.j6;

import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.visuals.CameraController;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * DeathCam (render wave, no upstream code): when you die the death screen waits, and the camera flies free from where
 * you fell, as Freecam (movement keys, mouse look). The "Death screen key" brings the screen back, to respawn or quit.
 * <p>Hooks ({@code mixin.j6render.GuiDeathCamMixin}): {@code Gui.setScreen} keeps the death screen back, and while the
 * camera is out {@code Gui} does not see the player as dead, so it does not open a fresh death screen every tick.
 * The camera is Freecam's {@link CameraController}; when another camera is already out (Freecam on) that one stays.
 */
public class DeathCam extends Module {
    public static final String SCREEN_KEY = "Death screen key";

    /** The module while it is on, for the mixin. */
    public static volatile @Nullable DeathCam active;

    private final NumberSetting<Float> speed;
    private final KeybindSetting screenKey;

    /** The death screen the game opened, shown again on the key. */
    private @Nullable DeathScreen held;
    /** The player who died; respawning makes a new one. */
    private @Nullable LocalPlayer deadPlayer;
    private @Nullable CameraController controller;
    /** True from the key press on: the death screen is the player's again. */
    private boolean showing;

    public DeathCam() {
        super(ModuleCategory.RENDER, "DeathCam", "Look around after you die");
        this.registerSetting(this.speed = new NumberSetting<>("Speed", "How fast the camera flies", 4.0F, 1.0F, 10.0F, 0.1F));
        this.registerSetting(this.screenKey = new KeybindSetting(SCREEN_KEY, "Opens the death screen, to respawn", "key.keyboard.r"));
    }

    @Override
    public void onEnable() {
        active = this;
    }

    @Override
    public void onDisable() {
        DeathScreen screen = this.held;
        boolean dead = screen != null && !this.showing && mc.player != null && mc.player == this.deadPlayer;
        this.stop();
        active = null;
        if (dead) {
            // Turned off while looking around: hand the death screen back.
            mc.gui.setScreen(screen);
        }
    }

    /** After a config load, which sets the enabled flag without onEnable/onDisable. */
    @Override
    public void initialize() {
        super.initialize();
        active = this.isEnabled() ? this : null;
    }

    /** {@code Gui.setScreen}: true keeps {@code screen} back (a death screen while DeathCam is on). */
    public static boolean holdBack(@Nullable Screen screen) {
        DeathCam module = active;
        if (module == null || !module.isEnabled() || module.showing || !(screen instanceof DeathScreen death)) {
            return false;
        }

        // Not isDeadOrDying(): the server's kill packet, which opens the screen, comes before the health update.
        LocalPlayer player = mc.player;
        if (player == null) {
            return false;
        }

        module.held = death;
        module.deadPlayer = player;
        if (module.controller == null && VisualsHooks.camera == null) {
            module.controller = CameraController.freecam(player.getEyePosition(), player.getYRot(), player.getXRot(), module.speed());
            module.controller.setSmooth(true);
            VisualsHooks.camera = module.controller;
        }

        return true;
    }

    /** True while you look around dead: {@code Gui} must not treat the player as dead and reopen the death screen. */
    public static boolean looking() {
        DeathCam module = active;
        return module != null && module.isEnabled() && module.held != null && !module.showing;
    }

    @EventTarget
    public void onKey(EventKeyPress event) {
        if (event.isPressed() || !looking() || !this.screenKey.isBound() || this.screenKey.getKey().getValue() != event.getKey()) {
            return;
        }

        DeathScreen screen = this.held;
        this.showing = true;
        this.releaseCamera();
        mc.gui.setScreen(screen);
        event.cancelled = true;
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (this.held != null && mc.player != this.deadPlayer) {
            // Respawned: the game made a new player.
            this.stop();
        } else if (this.controller != null) {
            this.controller.setSpeed(this.speed());
        }
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.stop();
    }

    private void stop() {
        this.releaseCamera();
        this.held = null;
        this.deadPlayer = null;
        this.showing = false;
    }

    private void releaseCamera() {
        if (this.controller != null && VisualsHooks.camera == this.controller) {
            VisualsHooks.camera = null;
        }

        this.controller = null;
    }

    private float speed() {
        return this.speed.getCurrentValue() / 2.0F;
    }
}
