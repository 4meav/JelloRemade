package com.mentalfrostbyte.jello.module.impl.misc.protect;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.StringListSetting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * New (Meteor parity): ignores server resource packs, required ones included. The pack is never downloaded or
 * prompted for; the server is told it was accepted (accepted, downloaded, loaded) or declined. A server that
 * requires its pack may kick on "Declined".
 * <p>"Servers" applies it per server: everywhere, only on the listed addresses, or everywhere but them (where packs
 * load as usual). A list entry matches the server's host with or without port, and its subdomains
 * ({@code hypixel.net} matches {@code mc.hypixel.net}); singleplayer is {@code singleplayer}.
 * <p>Hooked in {@code ClientCommonPacketListenerImpl.handleResourcePackPush} on the client thread, in the
 * configuration and play phases alike.
 */
public class NoResourcePack extends Module {
    private final ModeSetting response;
    private final ModeSetting servers;
    private final StringListSetting serverList;
    private final BooleanSetting notify;

    public NoResourcePack() {
        super(ModuleCategory.MISC, "NoResourcePack", "Ignores server resource packs");
        this.registerSetting(this.response = new ModeSetting("Response", "What the server is told", 0, "Accepted", "Declined"));
        this.registerSetting(this.servers = new ModeSetting("Servers", "Where packs are ignored", 0, "All servers", "Only listed", "All but listed"));
        this.registerSetting(this.serverList = new StringListSetting("Server list", "Addresses for \"Only listed\" and \"All but listed\""));
        this.registerSetting(this.notify = new BooleanSetting("Notify", "Show a notification when a pack is ignored", true));
    }

    /** From the mixin, on the client thread. Returns true when the pack was answered here and vanilla must skip it. */
    public static boolean onPush(ClientboundResourcePackPushPacket packet, Connection connection, @Nullable ServerData serverData) {
        NoResourcePack module = Client.getInstance().getModule(NoResourcePack.class);
        if (module == null || !module.isEnabled()) {
            return false;
        }

        String address = serverData != null && serverData.ip != null ? serverData.ip : "singleplayer";
        if (!module.appliesTo(address)) {
            return false;
        }

        if (module.response.getCurrentValue().equals("Declined")) {
            connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.DECLINED));
        } else {
            connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.ACCEPTED));
            connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.DOWNLOADED));
            connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
        }
        if (module.notify.getCurrentValue()) {
            String what = packet.required() ? JelloText.t("modtext.noresourcepack.required", "required resource pack") : JelloText.t("modtext.noresourcepack.pack", "resource pack");
            ProtectNotify.send("pack:" + packet.id(), "NoResourcePack",
                    JelloText.t("modtext.noresourcepack.ignored", "Ignored {0} (told {1})", what, module.response.getCurrentValue().toLowerCase(Locale.ROOT)));
        }
        return true;
    }

    private boolean appliesTo(String address) {
        String mode = this.servers.getCurrentValue();
        if (mode.equals("All servers")) {
            return true;
        }
        boolean listed = this.serverList.getCurrentValue().stream().anyMatch(entry -> matches(entry, address));
        return mode.equals("Only listed") == listed;
    }

    static boolean matches(String entry, String address) {
        String wanted = normalize(entry);
        String actual = normalize(address);
        if (wanted.isEmpty()) {
            return false;
        }
        if (actual.equals(wanted)) {
            return true;
        }
        String host = stripPort(actual);
        String wantedHost = stripPort(wanted);
        return wanted.equals(wantedHost) && (host.equals(wantedHost) || host.endsWith("." + wantedHost));
    }

    private static String normalize(String address) {
        String text = address.trim().toLowerCase(Locale.ROOT);
        if (text.endsWith(".")) {
            text = text.substring(0, text.length() - 1);
        }
        return text.endsWith(":25565") ? text.substring(0, text.length() - ":25565".length()) : text;
    }

    private static String stripPort(String address) {
        int colon = address.lastIndexOf(':');
        return colon > 0 && address.indexOf(':') == colon ? address.substring(0, colon) : address;
    }
}
