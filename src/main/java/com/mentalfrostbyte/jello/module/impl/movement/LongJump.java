package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.longjump.CubecraftLongJump;
import com.mentalfrostbyte.jello.module.impl.movement.longjump.NCPLongJump;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;

/**
 * Port of upstream {@code movement/LongJump}: shared settings and the NCP glide curves (vertical motion per air tick).
 * NCP is ported; Cubecraft (P2) stays F3's stub.
 */
@InDevelopment
public class LongJump extends ModuleWithModuleSettings {
    private static final double[] BASIC_Y = {0.345, 0.2699, 0.183, 0.103, 0.024, -0.008, -0.04, -0.072, -0.104, -0.13, -0.019, -0.097};
    private static final double[] BASIC_Y_COLLIDED = {0.345, 0.2699, 0.183, 0.103, 0.024, -0.008, -0.04, -0.072, -0.14, -0.17, -0.019, -0.13};
    private static final double[] HIGH_Y = {
            0.423, 0.35, 0.28, 0.217, 0.15, 0.025, -0.00625, -0.038, -0.0693, -0.102, -0.13, -0.018, -0.1, -0.117, -0.14532,
            -0.1334, -0.1581, -0.183141, -0.170695, -0.195653, -0.221, -0.209, -0.233, -0.25767, -0.314917, -0.371019, -0.426
    };

    public LongJump() {
        super(ModuleCategory.MOVEMENT, "LongJump", "Makes you jump far away", new NCPLongJump(), new CubecraftLongJump());
        this.registerSetting(new BooleanSetting("Auto Disable", "Disable Longjump when landing", true));
        this.registerSetting(new BooleanSetting("BorderJump", "Jumps when you are close to a border", true));
        this.registerSetting(new BooleanSetting("Auto Jump", "Automatically jumps when you can", true));
    }

    /** "Basic" glide: Y motion for air tick {@code airTicks} (1-based), steeper when blocked or standing still. */
    public double getNCPBasicY(int airTicks) {
        int i = airTicks - 1;
        if (i < 0 || i >= BASIC_Y.length) {
            return mc.player.getDeltaMovement().y;
        }

        return MovementUtil.isMoving() && !mc.player.horizontalCollision ? BASIC_Y[i] : BASIC_Y_COLLIDED[i];
    }

    /** "High" glide: Y motion for air tick {@code airTicks} (1-based). */
    public double getNCPHighY(int airTicks) {
        int i = airTicks - 1;
        return i >= 0 && i < HIGH_Y.length ? HIGH_Y[i] : mc.player.getDeltaMovement().y;
    }
}
