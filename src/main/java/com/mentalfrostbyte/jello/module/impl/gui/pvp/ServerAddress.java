package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.multiplayer.ServerData;
import com.mentalfrostbyte.jello.module.settings.impl.*;
import net.minecraft.client.Minecraft;

import java.util.List;

/** The address of the server you are on. */
public class ServerAddress extends PvpHudModule {
    public ServerAddress() {
        super("Server Address", "Shows the address of the server you are on", "pvp.server", LEFT_COLUMN, 0, 0);
    }

    @Override
    protected List<Row> rows() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return List.of();
        }
        ServerData server = mc.getCurrentServer();
        return List.of(Row.text(mc.isLocalServer() ? JelloText.t("modtext.serveraddress.singleplayer", "Singleplayer") : server != null ? server.ip : JelloText.t("modtext.serveraddress.unknown", "Unknown")));
    }

    @Override
    protected List<Row> sampleRows() {
        return List.of(Row.text("play.example.net"));
    }
}
