package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.visuals.CameraController;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.player.LocalPlayer;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream render.Freecam. Upstream froze the player by cancelling movement packets and moved a fake
 * camera entity; on 26.3 the camera is detached instead (mixin/visuals CameraMixin, KeyboardInputMixin,
 * MouseHandlerMixin), so the server sees a player standing still and nothing is spoofed.
 *
 * <p>Speed keeps the upstream setting (1..10) and scale: upstream moved {@code Speed / 2} blocks per tick.
 *
 * <p>P1 "Click to path": raycast from the camera on middle click and hand the block to
 * {@code Pathing.service().goTo(new GotoTarget.ToPos(pos, true, dim), GotoOptions.DEFAULT)} (C5).
 */
public class Freecam extends Module {
    private CameraController controller;

    public Freecam() {
        super(ModuleCategory.RENDER, "Freecam", "Move client side but not server side");
        this.registerSetting(new NumberSetting<Float>("Speed", "Speed value", 4.0F, 1.0F, 10.0F, 0.1F));
        this.getSettingMap().get("Speed").addObserver(setting -> {
            if (this.controller != null) {
                this.controller.setSpeed(this.speed());
            }
        });
    }

    @Override
    public void onEnable() {
        // A config load may enable this before a world exists: onUpdate installs the camera then.
        if (mc.player != null) {
            this.install(mc.player);
        }
    }

    @Override
    public void onDisable() {
        if (VisualsHooks.camera == this.controller) {
            VisualsHooks.camera = null;
        }
        this.controller = null;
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
            this.install(mc.player);
        } else if (VisualsHooks.camera != this.controller) {
            // FreeLook (or anything else) took the camera: one camera owner at a time.
            this.setState(false);
        } else {
            this.controller.setSpeed(this.speed());
        }
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        // Upstream disabled Freecam on world change; the camera would otherwise float in the old dimension.
        this.setState(false);
    }

    private void install(LocalPlayer player) {
        this.controller = CameraController.freecam(player.getEyePosition(), player.getYRot(), player.getXRot(), this.speed());
        VisualsHooks.camera = this.controller;
    }

    private float speed() {
        return this.getNumberValueBySettingName("Speed") / 2.0F;
    }
}
