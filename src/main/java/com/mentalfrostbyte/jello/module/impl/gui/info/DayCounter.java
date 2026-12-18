package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.world.timeline.Timeline;
import net.minecraft.world.timeline.Timelines;

import java.util.Optional;

/**
 * The world's day, "Day 142": the same count as the F3 screen's "Day #" line (the overworld day timeline, which
 * starts at day 0). Where the server has stopped the day cycle (many lobbies and minigames keep it noon), the day
 * cannot move on, so the line says "time stopped" after it. Off by default; legit-safe.
 */
public class DayCounter extends Module {
    public DayCounter() {
        super(ModuleCategory.GUI, "Day Counter", "Shows which day it is in the world");
        HudRegistry.register(new InfoText(this, "sigma.daycounter", null, () -> 0, () -> 0, 20, 20, false, DayCounter::line,
                () -> InfoText.Line.of(JelloText.t("modtext.daycounter.day", "Day {0}", 142), null)));
    }

    private static InfoText.Line line() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return null;
        }
        Optional<Holder.Reference<Timeline>> day = level.registryAccess().get(Timelines.OVERWORLD_DAY);
        if (day.isEmpty()) {
            return null;
        }
        Timeline timeline = day.get().value();
        boolean stopped = level.clockManager().getInstance(timeline.clock()).isPaused();
        return InfoText.Line.of(JelloText.t("modtext.daycounter.day", "Day {0}", timeline.getPeriodCount(level.clockManager())), stopped ? JelloText.t("modtext.daycounter.stopped", "· time stopped") : null);
    }
}
