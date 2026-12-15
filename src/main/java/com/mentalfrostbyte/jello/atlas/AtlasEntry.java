package com.mentalfrostbyte.jello.atlas;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.ui.AtlasScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** The way into Jello Atlas: every entry point asks {@link #ui6()} and then {@link #open()}. */
public final class AtlasEntry {
    private AtlasEntry() {
    }

    /** UI 6 shows the Atlas; UI 5 keeps the Jello Maps screen. */
    public static boolean ui6() {
        return !"5".equals(System.getProperty("jello.ui"));
    }

    /** True when the map key's holder screen should become the Atlas: UI 6, with a world to show. */
    public static boolean replacesMaps() {
        return ui6() && Minecraft.getInstance().level != null;
    }

    public static Screen screen() {
        return new AtlasScreen(null);
    }

    /** Opens the Atlas over the game (it needs a world). */
    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            mc.gui.setScreen(new AtlasScreen(mc.gui.screen()));
        }
    }
}
