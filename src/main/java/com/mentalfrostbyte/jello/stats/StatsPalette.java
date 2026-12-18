package com.mentalfrostbyte.jello.stats;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;

/** The ways into the Stats dashboard that live outside it: the Spotlight result and the screen name binds use. */
public final class StatsPalette {
    /** Keybind and GuiManager name of the dashboard. */
    public static final String SCREEN = "Stats";

    private StatsPalette() {
    }

    static void register() {
        PaletteIndex.registerAction(() -> PaletteIndex.action("open:stats", JelloText.t("stats.palette.open", "Stats"),
                JelloText.t("stats.palette.openDetail", "Playtime, distance, blocks and combat"), UxIcons.CLOCK,
                StatsPalette::openDashboard));
    }

    public static void openDashboard() {
        UxScreens.openByName(SCREEN);
    }
}
