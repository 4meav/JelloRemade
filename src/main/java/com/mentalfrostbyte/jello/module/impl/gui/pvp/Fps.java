package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import com.mentalfrostbyte.jello.module.settings.impl.*;
import net.minecraft.client.Minecraft;

import java.util.List;

/** Frames per second. */
public class Fps extends PvpHudModule {
    public Fps() {
        super("FPS", "Shows your frame rate", "pvp.fps", LEFT_COLUMN, 0, 0);
    }

    @Override
    protected List<Row> rows() {
        return List.of(Row.text(Minecraft.getInstance().getFps() + " FPS"));
    }

    @Override
    protected List<Row> sampleRows() {
        return List.of(Row.text("144 FPS"));
    }
}
