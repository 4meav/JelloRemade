package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

/**
 * Upstream render.NoServerInfo (1.16 name, row and default state kept): no boss bars or sidebar scoreboard. Upstream dropped their packets; this hides them in the HUD
 * like NoRender's "Boss bar" and "Scoreboard".
 * {@link NoRender#syncHooks} combines it with NoRender's options.
 */
public class NoServerInfo extends Module {
    public NoServerInfo() {
        super(ModuleCategory.RENDER, "NoServerInfo", "Hides the server scoreboard and boss bar at top");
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
