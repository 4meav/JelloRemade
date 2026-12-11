package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Upstream render.NoHurtCam (1.16 name, row and default state kept): no camera shake when you get hurt. Upstream zeroed {@code hurtTime} every frame; this uses NoRender's
 * "Hurt camera" hook.
 * {@link NoRender#syncHooks} combines it with NoRender's options.
 */
public class NoHurtCam extends Module {
    public NoHurtCam() {
        super(ModuleCategory.RENDER, "NoHurtCam", "Disables the hurt animation");
    }

    @Override
    public void onEnable() {
        NoRender.syncHooks(null);
    }

    @Override
    public void onDisable() {
        NoRender.syncHooks(this);
    }

    /** After a config load, which sets the enabled flag without onEnable/onDisable. */
    @Override
    public void initialize() {
        super.initialize();
        NoRender.syncHooks(null);
    }
}
