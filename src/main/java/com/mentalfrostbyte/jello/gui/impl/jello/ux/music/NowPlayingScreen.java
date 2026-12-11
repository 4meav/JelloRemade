package com.mentalfrostbyte.jello.gui.impl.jello.ux.music;

import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;

/** Now Playing (feature 4); placeholder until the screen lands. */
public class NowPlayingScreen extends Screen {
    public NowPlayingScreen() {
        super("Now Playing");
    }

    public static void open() {
        UxScreens.open(NowPlayingScreen::new);
    }
}
