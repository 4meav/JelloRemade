package com.mentalfrostbyte.jello.atlas;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.ui.AtlasScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** The way into Jello Atlas, the map of the client: the map key and the menu button both come here. */
public final class AtlasEntry {
    private AtlasEntry() {
    }

    /** True when the map key's holder screen becomes the Atlas: there is a world to show. */
    public static boolean replacesMaps() {
        return Minecraft.getInstance().level != null;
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
