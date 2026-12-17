package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveButton;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * The last key pressed wins: while both keys of an opposite pair are held (left and right, or forward and back), only
 * the one pressed most recently moves you, instead of the two cancelling out. Letting go of it hands back to the
 * other.
 */
public class SnapTap extends Module {
    private boolean left;
    private boolean right;
    private boolean forward;
    private boolean back;
    private boolean preferRight;
    private boolean preferBack;

    public SnapTap() {
        super(ModuleCategory.MOVEMENT, "SnapTap", "The last movement key pressed wins");
        this.registerSetting(new BooleanSetting("Strafe", "Left and right", true));
        this.registerSetting(new BooleanSetting("Forward", "Forward and back", false));
    }

    @Override
    public void onEnable() {
        this.left = this.right = this.forward = this.back = false;
    }

    @EventTarget
    public void onMoveButton(EventMoveButton event) {
        if (event.left && !this.left) {
            this.preferRight = false;
        }
        if (event.right && !this.right) {
            this.preferRight = true;
        }
        if (event.forward && !this.forward) {
            this.preferBack = false;
        }
        if (event.back && !this.back) {
            this.preferBack = true;
        }

        this.left = event.left;
        this.right = event.right;
        this.forward = event.forward;
        this.back = event.back;

        if (event.left && event.right && this.getBooleanValueFromSettingName("Strafe")) {
            event.left = !this.preferRight;
            event.right = this.preferRight;
        }

        if (event.forward && event.back && this.getBooleanValueFromSettingName("Forward")) {
            event.forward = !this.preferBack;
            event.back = this.preferBack;
        }
    }
}
