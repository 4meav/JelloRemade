package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.visuals.CameraController;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.CameraType;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * New P0 parity module. The mouse turns the camera instead of the player (MouseHandlerMixin routes
 * {@code LocalPlayer.turn} to the controller; CameraMixin feeds its yaw/pitch to {@code Camera.alignWithEntity}).
 * The player keeps walking in the direction it faced when FreeLook was switched on. Bind it to a key and toggle.
 */
public class FreeLook extends Module {
    private CameraController controller;
    private CameraType previousCameraType;

    public FreeLook() {
        super(ModuleCategory.RENDER, "FreeLook", "Look around without turning your character");
        this.registerSetting(new BooleanSetting("Third person", "Switch to third person while looking around", true));
    }

    @Override
    public void onEnable() {
        if (mc.player != null) {
            this.install();
        }
    }

    @Override
    public void onDisable() {
        if (VisualsHooks.camera == this.controller) {
            VisualsHooks.camera = null;
        }
        this.controller = null;
        if (this.previousCameraType != null) {
            mc.options.setCameraType(this.previousCameraType);
            this.previousCameraType = null;
        }
    }

    /** After a config load, which sets the enabled flag and values without onEnable/onDisable or observers. */
    @Override
    public void initialize() {
        super.initialize();
        if (this.isEnabled()) {
            this.onEnable();
        } else {
            this.onDisable();
        }
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (mc.player == null) {
            return;
        }

        if (this.controller == null || VisualsHooks.camera == null) {
            this.install();
        } else if (VisualsHooks.camera != this.controller) {
            // Freecam took the camera.
            this.setState(false);
        }
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.setState(false);
    }

    private void install() {
        this.controller = CameraController.freeLook(mc.player.getYRot(), mc.player.getXRot());
        VisualsHooks.camera = this.controller;
        if (this.getBooleanValueFromSettingName("Third person") && this.previousCameraType == null) {
            this.previousCameraType = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
    }
}
