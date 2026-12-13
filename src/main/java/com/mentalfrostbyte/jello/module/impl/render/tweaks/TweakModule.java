package com.mentalfrostbyte.jello.module.impl.render.tweaks;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Base of the PvP-client style tweak modules. The mixins in {@code mixin.pvptweaks} read the module through
 * {@link TweakHooks}; {@link #publish} sets or clears that reference when the module is turned on or off, and after a
 * config load (which sets the enabled flag without calling onEnable/onDisable).
 */
abstract class TweakModule extends Module {
    protected TweakModule(ModuleCategory category, String name, String description) {
        super(category, name, description);
    }

    /** Sets (on) or clears (off) this module's slot in {@link TweakHooks}. */
    protected abstract void publish(boolean on);

    @Override
    public void onEnable() {
        this.publish(true);
    }

    @Override
    public void onDisable() {
        this.publish(false);
    }

    @Override
    public void initialize() {
        super.initialize();
        this.publish(this.isEnabled());
    }
}
