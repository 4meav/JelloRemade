package com.mentalfrostbyte.jello.gui.impl.others;

import net.minecraft.SharedConstants;

/**
 * The game-version part of the main menus' version line.
 *
 * <p>The old menus showed the ViaMCP protocol range ("1.8 to 1.21.4"). ViaMCP is dropped (plan D11), so the
 * range is this game's version. Both menus format it as before: Jello "Jello for Sigma 5.1.0b16  -  26.3",
 * Classic "Sigma 5.1.0b16 for Minecraft 26.3".
 */
public final class VersionText {
    private VersionText() {
    }

    public static String range() {
        return SharedConstants.getCurrentVersion().name();
    }
}
