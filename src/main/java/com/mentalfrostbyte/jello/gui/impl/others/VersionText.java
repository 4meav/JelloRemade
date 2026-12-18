package com.mentalfrostbyte.jello.gui.impl.others;

import com.mentalfrostbyte.jello.compat.via.VersionRange;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.SharedConstants;

/**
 * The game-version part of the main menus' version line.
 *
 * <p>The old menus showed the ViaMCP protocol range ("1.8 to 1.21.4"). ViaMCP is dropped (plan D11), so the
 * range is this game's version. Both menus format it as before: Jello "Jello 6.0.0  -  26.3",
 * Classic "Jello 6.0.0 for Minecraft 26.3".
 */
public final class VersionText {
    private VersionText() {
    }

    public static String range() {
        return SharedConstants.getCurrentVersion().name();
    }

    /**
     * The versions this install joins, for the Jello main menu's line (lane b5-splash): "1.8 to 26.4" with the ViaFabric
     * add-on, the game's own version alone without one. The mode-select screen's live range, never written by hand.
     */
    public static String joinable() {
        VersionRange joins = VersionRange.current();
        return joins.multi() ? JelloText.t("menu.version.range", "{0} to {1}", joins.low(), joins.high()) : range();
    }
}
