package com.mentalfrostbyte.jello.hud.elements;

import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.world.effect.MobEffectInstance;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Active status effects with their remaining time, e.g. "Speed II 1:23". New in the port (P1). */
public final class PotionTimersElement extends TextListElement {
    public static final String ID = "sigma.potions";

    private static List<Line> preview() {
        return List.of(new Line(JelloText.t("hud.potions.speed", "Speed II"), "1:23"), new Line(JelloText.t("hud.potions.fire", "Fire Resistance"), "4:50"),
                new Line(JelloText.t("hud.potions.strength", "Strength"), "0:31"));
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return JelloText.t("hud.element.potionTimers", "Potion Timers");
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.BOTTOM_RIGHT;
    }

    @Override
    protected List<Line> lines() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return List.of();
        }

        List<Line> lines = new ArrayList<>();
        for (MobEffectInstance effect : mc.player.getActiveEffects()) {
            lines.add(new Line(name(effect), effect.isInfiniteDuration() ? null : formatTicks(effect.getDuration())));
        }
        // Widest name first, like ActiveMods; names do not change while an effect lasts, so the order is stable.
        lines.sort(Comparator.comparingInt((Line line) -> -textWidth(line.text())).thenComparing(Line::text));
        return lines;
    }

    @Override
    protected List<Line> previewLines() {
        return preview();
    }

    private static String name(MobEffectInstance effect) {
        String name = effect.getEffect().value().getDisplayName().getString();
        int level = effect.getAmplifier() + 1;
        if (level <= 1) {
            return name;
        }
        return name + " " + Language.getInstance().getOrDefault("enchantment.level." + level, String.valueOf(level));
    }

    /** m:ss, or h:mm:ss from an hour. */
    static String formatTicks(int ticks) {
        int seconds = Math.max(0, ticks / 20);
        int hours = seconds / 3600;
        int minutes = seconds / 60 % 60;
        int secs = seconds % 60;
        return hours > 0 ? String.format("%d:%02d:%02d", hours, minutes, secs) : String.format("%d:%02d", minutes, secs);
    }
}
