package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** Pieces the side panels share. */
final class SideParts {
    private SideParts() {
    }

    /** The panel's title with an optional count chip; returns the x after them. */
    static float title(Paint p, float x, float y, String title, @Nullable String chip, int chipFill, int chipText) {
        float at = x + 20 + p.mid(title, x + 20, y + 39, 24, Style.ink(), Paint.Weight.LIGHT) + 10;
        if (chip != null) {
            float w = p.textWidth(chip, 12, Paint.Weight.MEDIUM) + 18;
            p.round(at, y + 27, w, 22, 11, chipFill);
            p.mid(chip, at + w / 2, y + 38, 12, chipText, Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
            at += w;
        }
        return at;
    }

    static float title(Paint p, float x, float y, String title, @Nullable String chip) {
        return title(p, x, y, title, chip, Style.wash(0.07F), Style.ink2());
    }

    /** Overworld / Nether / End with how many waypoints each has; choosing one shows that map. */
    static void dimensionChips(AtlasScreen screen, Paint p, float x, float y) {
        float at = x + 20;
        String[] names = {"Overworld", "Nether", "End"};
        String[] labels = {JelloText.t("atlas.dimension.overworld", "Overworld"), JelloText.t("atlas.dimension.nether", "Nether"),
                JelloText.t("atlas.dimension.end", "End")};
        var dims = java.util.List.of(Level.OVERWORLD, Level.NETHER, Level.END);
        for (int i = 0; i < names.length; i++) {
            var dimension = dims.get(i);
            int count = screen.waypoints(dimension).size();
            at += screen.widgets.chip(p, "dim:" + names[i], at, y, 26, labels[i], Integer.toString(count),
                    screen.dim.equals(dimension), Style.accent(), Style.card(), () -> screen.showDimension(dimension)) + 8;
        }
    }

    /** The line icon of a waypoint in the list. */
    static String listIcon(Waypoint waypoint) {
        return switch (waypoint.type()) {
            case DEATH -> "skull";
            case PORTAL -> "portal";
            case LOGOUT -> "power";
            case STASH -> "folder";
            case MANUAL -> switch (waypoint.icon()) {
                case "home" -> "home";
                case "star" -> "star";
                case "flag" -> "flag";
                case "death" -> "skull";
                case "portal" -> "portal";
                case "stash" -> "folder";
                default -> "pin";
            };
        };
    }

    static void disc(Paint p, float cx, float cy, float r, int color, String icon, float iconSize) {
        p.circle(cx, cy, r, color | 0xFF000000);
        p.icon(icon, cx - iconSize / 2, cy - iconSize / 2, iconSize, Style.onAccent(), 2);
    }

    /** "Saved for this server" with what the Atlas holds, at the bottom of a panel; opens Storage. */
    static void footer(AtlasScreen screen, Paint p, float x, float y, float w, float h) {
        footer(screen, p, x, y, w, h, false, () -> screen.show(AtlasScreen.Board.STORAGE));
    }

    /** The footer, lit while Storage is open ({@code on}), doing {@code click}. */
    static void footer(AtlasScreen screen, Paint p, float x, float y, float w, float h, boolean on, Runnable click) {
        float top = y + h - 55;
        boolean hover = screen.hits.hover("footer");
        if (on || hover) {
            p.rect(x, top, w, 55, on ? Style.accent(0.1F) : Style.wash(0.04F));
        }
        p.rect(x, top, w, 1, Style.divider());
        p.round(x + 20, top + 13, 30, 30, 9, Style.success(0.14F));
        p.icon("disk", x + 27, top + 20, 16, Style.success());
        TerrainStore store = screen.store();
        boolean server = net.minecraft.client.Minecraft.getInstance().getSingleplayerServer() == null;
        p.mid(server ? JelloText.t("atlas.footer.server", "Saved for this server") : JelloText.t("atlas.footer.world", "Saved for this world"),
                x + 61, top + 20, 13, Style.ink(), Paint.Weight.MEDIUM);
        p.mid(p.fit(stats(store), 11, Paint.Weight.LIGHT, w - 61 - 34), x + 61, top + 36, 11, Style.ink3(), Paint.Weight.LIGHT);
        p.icon("chev", x + w - 30, top + 21, 13, hover ? Style.ink() : Style.ink3(), 2);
        screen.hits.add("footer", x, top, w, 55).click(click);
    }

    static String stats(@Nullable TerrainStore store) {
        if (store == null) {
            return JelloText.t("atlas.footer.nothing", "Nothing explored yet");
        }
        return JelloText.t("atlas.footer.stats", "{0} explored · {1} on this computer", area(store.exploredKm2()),
                StorageView.size(store.diskBytes()));
    }

    static String area(double km2) {
        return JelloNumbers.decimal(km2, km2 < 1 ? 2 : 1) + " km²";
    }

    /** A hover-highlighted list row. */
    static void rowBackground(AtlasScreen screen, Paint p, Object id, float x, float y, float w, float h, boolean selected) {
        if (selected) {
            p.rect(x, y, w, h, Style.accent(0.12F));
        } else if (screen.hits.hover(id)) {
            p.rect(x, y, w, h, Ui6Color.argb(10, 0, 0, 0));
        }
    }

    static int waypointCount() {
        return WaypointStore.current().all().size();
    }
}
