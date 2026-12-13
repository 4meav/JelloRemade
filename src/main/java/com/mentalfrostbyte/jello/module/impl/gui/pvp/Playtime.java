package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import net.minecraft.client.multiplayer.ClientLevel;
import com.mentalfrostbyte.jello.module.settings.impl.*;
import net.minecraft.client.Minecraft;

import java.util.List;

/** Time played this session. */
public class Playtime extends PvpHudModule {
    public static final String SINCE = "Count from";
    public static final String LAUNCH = "Game launch";
    public static final String JOIN = "World join";

    private ClientLevel level;
    private long joined = System.currentTimeMillis();
    private final long launched = java.lang.management.ManagementFactory.getRuntimeMXBean().getStartTime();

    public Playtime() {
        super("Playtime", "Shows how long you have been playing", "pvp.playtime", LEFT_COLUMN, 0, 0);
        this.registerSetting(new ModeSetting(SINCE, "Where the timer starts", 0, LAUNCH, JOIN));
    }

    static String format(long millis) {
        long seconds = Math.max(0L, millis / 1000L);
        long hours = seconds / 3600L;
        return hours > 0 ? String.format("%d:%02d:%02d", hours, seconds / 60 % 60, seconds % 60) : String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    @Override
    protected List<Row> rows() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != this.level) {
            this.level = mc.level;
            this.joined = System.currentTimeMillis();
        }
        long start = JOIN.equals(this.getStringSettingValueByName(SINCE)) ? this.joined : this.launched;
        return List.of(Row.text(format(System.currentTimeMillis() - start)));
    }

    @Override
    protected List<Row> sampleRows() {
        return List.of(Row.text("1:23:45"));
    }
}
