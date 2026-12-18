package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.network.NetModels.Friend;
import com.mentalfrostbyte.jello.network.NetModels.ServerRef;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The saved server list, with the status the Multiplayer screen last got from each (the Spotlight never pings) and the
 * friends on it. A favourite is a pinned server.
 */
final class ServerItems {
    private static final int TILE = 0xFF5B6B82;

    private ServerItems() {
    }

    static void add(List<PaletteItem> items) {
        ServerList list = new ServerList(Minecraft.getInstance());
        list.load();
        for (int i = 0; i < list.size(); i++) {
            ServerData data = list.get(i);
            if (data.ip != null && !data.ip.isBlank()) {
                items.add(server(data));
            }
        }
    }

    private static PaletteItem server(ServerData data) {
        String address = data.ip.trim();
        String key = "server:" + address.toLowerCase(Locale.ROOT);
        boolean favourite = UxStore.isPinned(key);
        UxStore.ServerPing ping = UxStore.serverPing(address);
        String status = address;
        if (ping != null && ping.ms() >= 0) {
            status = (ping.version().isEmpty() ? "" : ping.version() + "  ·  ") + (ping.online() == 1 ? JelloText.t("spotlight.server.player.one", "{0} player", ping.online()) : JelloText.t("spotlight.server.player.many", "{0} players", ping.online()));
        }

        PaletteItem item = new PaletteItem(PaletteItem.Kind.SERVER, key, data.name,
                favourite ? JelloText.t("spotlight.server.favouriteDetail", "Favourite  ·  {0}", status) : status, UxIcons.LIST);
        byte[] icon = data.getIconBytes();
        item.art = icon == null ? new PaletteItem.Art.Tile(TILE, UxIcons.LIST)
                : new PaletteItem.Art.Picture(key + ":" + Arrays.hashCode(icon), () -> decode(icon));
        item.alt = "server " + address;
        if (ping != null) {
            item.right = () -> ping.ms() < 0 ? JelloText.t("spotlight.server.noReply", "No reply") : ping.ms() + " ms";
            item.rightTabular = ping.ms() >= 0;
        }

        friends(item, address);
        item.run = host -> join(host, data);
        item.confirm = () -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || isHere(address)) {
                return null;
            }

            return mc.getSingleplayerServer() != null ? JelloText.t("spotlight.server.leaveWorld", "Press Return again to leave this world and join") : JelloText.t("spotlight.server.leaveServer", "Press Return again to leave this server and join");
        };
        item.tab = () -> UxStore.togglePin(key);
        item.more.add(new PaletteItem.Action(JelloText.t("spotlight.server.join", "Join"), UxIcons.GO, JelloText.t("spotlight.key.return", "Return"), item.run));
        item.more.add(new PaletteItem.Action(JelloText.t("spotlight.server.copyAddress", "Copy address"), UxIcons.COPY, address, host -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(address);
            StatusPill.post(UxIcons.COPY, JelloText.t("spotlight.copied", "Copied"), address);
            host.closeQuietly();
        }));
        item.more.add(new PaletteItem.Action(favourite ? JelloText.t("spotlight.server.unfavourite", "Unfavourite") : JelloText.t("spotlight.server.favourite", "Favourite"), UxIcons.PIN, JelloText.t("spotlight.key.tab", "Tab"), host -> {
            UxStore.togglePin(key);
            host.rebuild();
        }));
        item.more.add(new PaletteItem.Action(JelloText.t("spotlight.server.edit", "Edit"), UxIcons.EDIT, host -> {
            host.closeQuietly();
            Minecraft mc = Minecraft.getInstance();
            mc.gui.setScreen(new JoinMultiplayerScreen(new TitleScreen()));
        }));
        if (UxStore.recents().contains(key)) {
            item.more.add(new PaletteItem.Action(JelloText.t("spotlight.server.removeRecent", "Remove from recent"), UxIcons.CROSS, host -> {
                UxStore.removeRecent(key);
                host.rebuild();
            }));
        }

        return item;
    }

    private static void friends(PaletteItem item, String address) {
        if (!NetworkEntry.active() || !NetworkClient.get().joined() || NetworkClient.get().status() != NetworkClient.Status.ONLINE) {
            return;
        }

        String wanted = hostAndPort(address);
        for (Friend friend : NetworkClient.get().friends()) {
            ServerRef server = friend.presence().server();
            if (server != null && !server.address().isEmpty() && hostAndPort(server.address()).equals(wanted) && item.faces.size() < 3) {
                item.faces.add(friend.uuid());
            }
        }
    }

    private static String hostAndPort(String address) {
        ServerAddress parsed = ServerAddress.parseString(address);
        String host = parsed.getHost().toLowerCase(Locale.ROOT);
        return (host.endsWith(".") ? host.substring(0, host.length() - 1) : host) + ":" + parsed.getPort();
    }

    private static boolean isHere(String address) {
        ServerRef here = NetworkClient.currentServer();
        return here != null && !here.address().isEmpty() && hostAndPort(here.address()).equals(hostAndPort(address));
    }

    private static void join(SpotlightHost host, ServerData data) {
        host.closeQuietly();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && isHere(data.ip)) {
            StatusPill.post(UxIcons.INFO, JelloText.t("spotlight.server.alreadyOn", "You are already on {0}", data.name), null);
            return;
        }

        if (!ServerAddress.isValidAddress(data.ip.trim())) {
            StatusPill.post(UxIcons.ALERT, JelloText.t("spotlight.server.cantJoin", "Can't join {0}", data.name), JelloText.t("spotlight.server.badAddress", "That address is not valid"));
            return;
        }

        if (mc.level != null) {
            mc.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
        }

        Client.logger.info("Spotlight: joining {}", data.ip);
        ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(data.ip.trim()), data, false, null);
    }

    private static BufferedImage decode(byte[] png) {
        try {
            return ImageIO.read(new ByteArrayInputStream(png));
        } catch (IOException e) {
            return null;
        }
    }
}
