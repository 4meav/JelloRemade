package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Upstream render.AntiBlind (1.16 name, row and default state kept): no blindness, darkness or nausea visuals. Upstream removed blindness and nausea from the player
 * client-side; this uses NoRender's render hooks and leaves the effects alone (darkness is the 1.19+ effect of the
 * same kind).
 * {@link NoRender#syncHooks} combines it with NoRender's options.
 */
public class AntiBlind extends Module {
    public AntiBlind() {
        super(ModuleCategory.RENDER, "AntiBlind", "Disables bad visual potion effects");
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
