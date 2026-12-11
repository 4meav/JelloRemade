package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Upstream render.LowFire (1.16 name, row and default state kept): the first-person fire overlay at alpha 0.14 (upstream's "fire height", which it used as the
 * overlay's alpha), like NoRender's "Fire overlay: Low".
 * {@link NoRender#syncHooks} combines it with NoRender's options.
 */
public class LowFire extends Module {
    public LowFire() {
        super(ModuleCategory.RENDER, "LowFire", "Makes the fire transparent when you're burning");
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
