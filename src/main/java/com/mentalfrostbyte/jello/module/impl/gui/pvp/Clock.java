package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import com.mentalfrostbyte.jello.module.settings.impl.*;
import net.minecraft.client.Minecraft;

import java.util.List;

/** Real time of day, 12 or 24 hour. */
public class Clock extends PvpHudModule {
    public static final String FORMAT = "Format";
    public static final String SECONDS = "Show seconds";

    public Clock() {
        super("Clock", "Shows the real time", "pvp.clock", LEFT_COLUMN, 0, 0);
        this.registerSetting(new ModeSetting(FORMAT, "12 or 24 hour clock", 1, "12h", "24h"));
        this.registerSetting(new BooleanSetting(SECONDS, "Include seconds", false));
    }

    private String now() {
        boolean twelve = "12h".equals(this.getStringSettingValueByName(FORMAT));
        boolean seconds = this.getBooleanValueFromSettingName(SECONDS);
        String pattern = (twelve ? "h:mm" : "HH:mm") + (seconds ? ":ss" : "") + (twelve ? " a" : "");
        return LocalTime.now().format(DateTimeFormatter.ofPattern(pattern, java.util.Locale.ENGLISH));
    }

    @Override
    protected List<Row> rows() {
        return List.of(Row.text(this.now()));
    }

    @Override
    protected List<Row> sampleRows() {
        return this.rows();
    }
}
