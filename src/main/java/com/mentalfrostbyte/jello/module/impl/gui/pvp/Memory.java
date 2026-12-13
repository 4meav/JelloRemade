package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import com.mentalfrostbyte.jello.module.settings.impl.*;
import net.minecraft.client.Minecraft;

import java.util.List;

/** Java heap use of the game. */
public class Memory extends PvpHudModule {
    public static final String DISPLAY = "Display";
    public static final String USED_MAX = "Used / Max";
    public static final String PERCENT = "Percent";

    public Memory() {
        super("Memory", "Shows the game's RAM usage", "pvp.memory", LEFT_COLUMN, 0, 0);
        this.registerSetting(new ModeSetting(DISPLAY, "How the usage is shown", 0, USED_MAX, PERCENT));
    }

    @Override
    protected List<Row> rows() {
        Runtime runtime = Runtime.getRuntime();
        long max = runtime.maxMemory();
        long used = runtime.totalMemory() - runtime.freeMemory();
        if (PERCENT.equals(this.getStringSettingValueByName(DISPLAY))) {
            return List.of(Row.text("RAM " + used * 100L / Math.max(1L, max) + "%"));
        }
        return List.of(Row.text("RAM " + used / 1048576L + " / " + max / 1048576L + " MB"));
    }

    @Override
    protected List<Row> sampleRows() {
        return List.of(Row.text("RAM 1024 / 4096 MB"));
    }
}
