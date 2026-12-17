package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * No swim pose: sprinting under water keeps you upright instead of lying flat ({@code NoPoseMixin} on
 * {@code Player#getDesiredPose}). You still swim at swimming speed. Crawling where there is no room to stand still
 * happens, since the standing box would not fit; other players see the pose the server works out.
 */
public class NoPose extends Module {
    public NoPose() {
        super(ModuleCategory.MOVEMENT, "NoPose", "No swimming pose");
    }
}
