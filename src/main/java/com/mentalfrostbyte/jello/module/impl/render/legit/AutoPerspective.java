package com.mentalfrostbyte.jello.module.impl.render.legit;

import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.CameraType;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * AutoPerspective (Jello Legit and Jello; also covers Jello's old "AutoF5" idea): switches to third person while you
 * glide with an elytra or ride something, and back to first person afterwards. It only switches from first person,
 * and only switches back if the view is still the one it picked, so pressing F5 yourself always wins. FreeLook and
 * Freecam own the camera while they are on; this waits until they are off.
 */
public class AutoPerspective extends Module {
    private final BooleanSetting gliding;
    private final BooleanSetting riding;
    private final ModeSetting view;
    private final NumberSetting<Float> returnDelay;

    /** The view this module switched to, or null while it has not switched. */
    private CameraType switchedTo;
    private int idleTicks;

    public AutoPerspective() {
        super(ModuleCategory.RENDER, "AutoPerspective", "Third person while gliding or riding");
        this.registerSetting(this.gliding = new BooleanSetting("Gliding", "Switch while flying with an elytra", true));
        this.registerSetting(this.riding = new BooleanSetting("Riding", "Switch while riding a horse, boat, minecart or other mount", true));
        this.registerSetting(this.view = new ModeSetting("View", "Which third-person view to use", "Behind", "Behind", "In Front"));
        this.registerSetting(this.returnDelay = new NumberSetting<Float>("Return Delay", "Seconds to wait before going back to first person", 0.5F, 0.0F, 3.0F, 0.25F));
    }

    @Override
    public void onDisable() {
        this.restore();
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.restore();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null || VisualsHooks.camera != null) {
            return;
        }

        boolean wanted = (this.gliding.getCurrentValue() && mc.player.isFallFlying())
                || (this.riding.getCurrentValue() && mc.player.isPassenger());
        if (wanted) {
            this.idleTicks = 0;
            if (this.switchedTo == null && mc.options.getCameraType() == CameraType.FIRST_PERSON) {
                this.switchedTo = this.view.getCurrentValue().equals("In Front") ? CameraType.THIRD_PERSON_FRONT : CameraType.THIRD_PERSON_BACK;
                mc.options.setCameraType(this.switchedTo);
            }
            return;
        }

        if (this.switchedTo != null && ++this.idleTicks > Math.round(this.returnDelay.getCurrentValue() * 20.0F)) {
            this.restore();
        }
    }

    private void restore() {
        if (this.switchedTo != null && mc.options.getCameraType() == this.switchedTo) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
        this.switchedTo = null;
        this.idleTicks = 0;
    }
}
