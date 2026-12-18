package com.mentalfrostbyte.jello.hud.elements;

import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The nearest other players in the level and their distance, nearest first. New in the port (P1). */
public final class PlayerRadarElement extends TextListElement {
    public static final String ID = "sigma.radar";
    private static final int MAX_PLAYERS = 8;

    private static final List<Line> PREVIEW = List.of(new Line("Notch", "12m"), new Line("jeb_", "37m"), new Line("Dinnerbone", "84m"));

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return JelloText.t("hud.element.playerRadar", "Player Radar");
    }

    /** Bottom left, between Coords and InfoHUD's default places. */
    @Override
    public Anchor defaultAnchor() {
        return Anchor.BOTTOM_LEFT;
    }

    @Override
    public int defaultOffsetY() {
        return 150;
    }

    @Override
    protected List<Line> lines() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return List.of();
        }

        List<AbstractClientPlayer> players = new ArrayList<>();
        for (AbstractClientPlayer player : mc.level.players()) {
            if (player != mc.player) {
                players.add(player);
            }
        }
        players.sort(Comparator.comparingDouble(player -> player.distanceToSqr(mc.player)));

        List<Line> lines = new ArrayList<>();
        for (AbstractClientPlayer player : players.subList(0, Math.min(MAX_PLAYERS, players.size()))) {
            lines.add(new Line(player.getName().getString(), Math.round(player.distanceTo(mc.player)) + "m"));
        }
        return lines;
    }

    @Override
    protected List<Line> previewLines() {
        return PREVIEW;
    }
}
