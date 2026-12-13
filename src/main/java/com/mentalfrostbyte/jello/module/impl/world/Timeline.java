package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.waypoint.timeline.TimelineRecorder;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Timeline: records where you were and what happened (deaths, containers, waypoints, Baritone jobs and chains, chat
 * that mentions you or has coordinates, players met, dimension changes, joins) for Jello Maps' timeline scrubber. Saved
 * on this computer only, per world, for the last "Keep hours". Off by default; Maps offers it once. "Mini-map trail"
 * draws the last "Trail minutes" on the mini-map.
 */
public class Timeline extends Module {
    private static Timeline instance;

    public Timeline() {
        super(ModuleCategory.WORLD, "Timeline", "Records where you've been for the Jello Maps timeline");
        this.registerSetting(new NumberSetting<>("Keep hours", "How many hours of history to keep", 24.0F, 1.0F, 72.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Mini-map trail", "Draws your recent trail on the mini-map", false));
        this.registerSetting(new NumberSetting<>("Trail minutes", "How many minutes the mini-map trail shows", 10.0F, 1.0F, 60.0F, 1.0F));
        instance = this;
    }

    /** The module, or null before it is registered. */
    public static Timeline get() {
        return instance;
    }

    /** Minutes of trail for the mini-map, or 0 when that is off. */
    public static int miniMapMinutes() {
        Timeline module = instance;
        if (module == null || !module.isEnabled() || !module.getBooleanValueFromSettingName("Mini-map trail")) {
            return 0;
        }
        return Math.round(module.getNumberValueBySettingName("Trail minutes"));
    }

    @Override
    public void onEnable() {
        TimelineRecorder.setHours(Math.round(this.getNumberValueBySettingName("Keep hours")));
        TimelineRecorder.setEnabled(true);
    }

    @Override
    public void onDisable() {
        TimelineRecorder.setEnabled(false);
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        TimelineRecorder.setHours(Math.round(this.getNumberValueBySettingName("Keep hours")));
        TimelineRecorder.setEnabled(true);
        TimelineRecorder.tick();
    }

    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        if (event.packet instanceof ClientboundPlayerCombatKillPacket packet) {
            TimelineRecorder.onCombatKill(packet);
        }
    }
}
