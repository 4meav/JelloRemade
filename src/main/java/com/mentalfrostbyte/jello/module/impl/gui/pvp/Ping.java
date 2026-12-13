package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import net.minecraft.client.multiplayer.PlayerInfo;
import com.mentalfrostbyte.jello.module.settings.impl.*;
import net.minecraft.client.Minecraft;

import java.util.List;

/** Your latency as the tab list reports it. */
public class Ping extends PvpHudModule {
    public Ping() {
        super("Ping", "Shows your latency to the server", "pvp.ping", LEFT_COLUMN, 0, 0);
    }

    @Override
    protected List<Row> rows() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) {
            return List.of();
        }
        PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return List.of(Row.text(mc.isLocalServer() || info == null ? "- ms" : info.getLatency() + " ms"));
    }

    @Override
    protected List<Row> sampleRows() {
        return List.of(Row.text("42 ms"));
    }
}
