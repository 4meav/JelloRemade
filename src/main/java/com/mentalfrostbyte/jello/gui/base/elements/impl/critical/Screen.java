package com.mentalfrostbyte.jello.gui.base.elements.impl.critical;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import net.minecraft.client.Minecraft;

public abstract class Screen
        extends CustomGuiScreen {

    public Screen(String var1) {
        super(null, var1, 0, 0, Minecraft.getInstance().getWindow().getScreenWidth(), Minecraft.getInstance().getWindow().getScreenHeight());
    }

    public int getFPS() {
        return 30;
    }

    @Override
    public void loadConfig(JsonObject config) {
        super.loadConfig(config);
        this.setWidthA(Minecraft.getInstance().getWindow().getScreenWidth());
        this.setHeightA(Minecraft.getInstance().getWindow().getScreenHeight());
    }

    @Override
    public void keyPressed(int keyCode) {
        // PORT: the old fullscreen-key toggle is gone. 26.3 handles keyFullscreen in
        // Minecraft.handleGlobalKeyPress before any screen sees the key, so toggling here too
        // would undo it.
        super.keyPressed(keyCode);
    }
}
