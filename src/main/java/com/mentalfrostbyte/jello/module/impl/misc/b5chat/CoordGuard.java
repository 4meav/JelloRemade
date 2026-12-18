package com.mentalfrostbyte.jello.module.impl.misc.b5chat;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.Streaming;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Coord Guard (beta 5, board 05): a chat message that names a place near you or near one of your waypoints in this
 * dimension is held back once with a warning over the chat box (Enter sends it anyway, Tab sends it to party chat, Esc
 * goes back to editing). Commands are never held. With "Hide coordinates" on, or while Streaming is on, coordinates in
 * incoming chat are shown as dots.
 */
public class CoordGuard extends Module {
    /** "Near" is this many blocks in x and z. */
    static final int NEAR_YOU = 128;
    static final int NEAR_WAYPOINT = 32;

    private final BooleanSetting hide;
    private final InputSetting party;

    public CoordGuard() {
        super(ModuleCategory.MISC, "CoordGuard", "Warns before your coordinates go to public chat");
        this.registerSetting(this.hide = new BooleanSetting("Hide coordinates", "Show coordinates in chat as dots (Streaming turns this on)", false));
        this.registerSetting(this.party = new InputSetting("Party command", "What Tab sends the message with, like /pc; empty: no Tab", "/pc"));
        ChatScreenUi.install();
    }

    public static @Nullable CoordGuard on() {
        CoordGuard module = Client.getInstance().getModule(CoordGuard.class);
        return module != null && module.isEnabled() ? module : null;
    }

    /** Coordinates in chat are hidden: this module's setting, or Streaming on. */
    public static boolean hiding() {
        CoordGuard module = on();
        if (module != null && module.hide.getCurrentValue()) {
            return true;
        }
        Streaming streaming = Client.getInstance().getModule(Streaming.class);
        return streaming != null && streaming.isEnabled();
    }

    /** The party chat command without its slash, or null when Tab should not offer it. */
    @Nullable String partyCommand() {
        String command = this.party.getCurrentValue().trim();
        while (command.startsWith("/")) {
            command = command.substring(1);
        }
        return command.isEmpty() ? null : command;
    }

    /** Whether this message should be held back: public chat naming a place near you or one of your waypoints. */
    static boolean holds(String message) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !ChatRules.isPublic(message)) {
            return false;
        }
        List<int[]> you = List.of(new int[]{player.getBlockX(), player.getBlockZ()});
        if (ChatRules.namesPlace(message, you, NEAR_YOU)) {
            return true;
        }
        List<int[]> waypoints = new ArrayList<>();
        for (Waypoint waypoint : WaypointStore.current().inDimension(mc.level.dimension())) {
            waypoints.add(new int[]{waypoint.pos().getX(), waypoint.pos().getZ()});
        }
        return ChatRules.namesPlace(message, waypoints, NEAR_WAYPOINT);
    }
}
