package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import org.jspecify.annotations.Nullable;

/**
 * New P1 parity module (no upstream code): a better player list, through {@code mixin.visuals.PlayerTabOverlayMixin}
 * reading {@link #active}. "Tab size" players at most (vanilla 80), "Column height" rows per column (vanilla 20),
 * your own name and your friends' names in colour, and the ping as a number of milliseconds, coloured like the bars,
 * in place of the bars. Tab Editor options (Lunar/Badlion style, all off by default, read by
 * {@code mixin.pvptweaks.PlayerTabOverlayTweaksMixin}): a custom row background colour and opacity, yourself first in
 * the list, no player heads, no header and footer.
 */
public class BetterTab extends Module {
    /** The module while it is on, for the player list. */
    public static volatile @Nullable BetterTab active;

    public BetterTab() {
        super(ModuleCategory.RENDER, "BetterTab", "Improves the player list");
        this.registerSetting(new NumberSetting<Integer>("Tab size", "How many players the list shows", 100.0F, 1.0F, 500.0F, 1.0F));
        this.registerSetting(new NumberSetting<Integer>("Column height", "How many players each column holds", 20.0F, 5.0F, 80.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Highlight self", "Shows your own name in colour", true));
        this.registerSetting(new BooleanSetting("Highlight friends", "Shows your friends' names in colour", true));
        this.registerSetting(new BooleanSetting("Accurate latency", "Shows the ping in milliseconds instead of bars", true));
        this.registerSetting(new BooleanSetting("Custom row color", "Colours the background of each row", false));
        this.registerSetting(new ColorSetting("Row color", "Background colour of each row", 0xFFFFFF));
        this.registerSetting(new NumberSetting<Integer>("Row opacity", "Opacity of the row background, in percent", 13.0F, 0.0F, 100.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Self first", "Lists yourself at the top", false));
        this.registerSetting(new BooleanSetting("Hide heads", "Hides the player heads", false));
        this.registerSetting(new BooleanSetting("Hide header and footer", "Hides the server's header and footer text", false));
    }

    @Override
    public void onEnable() {
        active = this;
    }

    @Override
    public void onDisable() {
        active = null;
    }

    /** After a config load, which sets the enabled flag without onEnable/onDisable. */
    @Override
    public void initialize() {
        super.initialize();
        active = this.isEnabled() ? this : null;
    }
}
