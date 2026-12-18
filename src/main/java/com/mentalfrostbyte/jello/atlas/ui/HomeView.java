package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mentalfrostbyte.jello.atlas.AtlasPartyFeed;
import com.mentalfrostbyte.jello.atlas.Atlas;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.party.AtlasParty;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The Atlas's home board: the waypoint list beside the map. */
final class HomeView extends View {
    private final TextInput search = new TextInput("atlas-search", () -> JelloText.t("atlas.home.search", "Search waypoints"), 40, Ui6Icon.SEARCH);
    private float scroll;
    private float content;

    HomeView(AtlasScreen screen) {
        super(screen);
        this.search.model.keyHint("/");
    }

    void focusSearch() {
        this.screen.focus(this.search);
    }

    @Override
    String subtitle() {
        return com.mentalfrostbyte.jello.waypoint.impl.DimensionMath.displayName(this.screen.dim);
    }

    @Override
    void side(Paint p, float x, float y, float w, float h) {
        SideParts.title(p, x, y, JelloText.t("atlas.home.waypoints", "Waypoints"), Integer.toString(SideParts.waypointCount()));
        float plus = x + w - 35;
        float press = this.screen.widgets.ease("add", "press", this.screen.hits.pressed("add") ? 0.9F : 1);
        p.push();
        p.scaleAbout(press, plus, y + 38);
        p.shadow(plus - 15, y + 23, 30, 30, 15, Style.Elevation.ACCENT);
        p.circle(plus, y + 38, 15, this.screen.hits.hover("add") ? Style.accentHover() : Style.accent());
        p.icon("plus", plus - 8, y + 30, 16, Style.onAccent(), 2.4F);
        p.pop();
        this.screen.hits.add("add", plus - 15, y + 23, 30, 30).click(this::addHere);

        float searchY = y + 66;
        this.search.draw(p, this.screen.kit, x + 20, searchY, w - 41, 34);
        if (this.search.submitted()) {
            this.screen.focus(null);
        }

        SideParts.dimensionChips(this.screen, p, x, y + 110);
        this.list(p, x, y + 144, w, h - 144 - 55);
        SideParts.footer(this.screen, p, x, y, w, h);
    }

    private void addHere() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        BlockPos pos = this.screen.dim.equals(this.screen.playerDim()) ? mc.player.blockPosition()
                : BlockPos.containing(this.screen.camera.x, mc.player.getY(), this.screen.camera.z);
        this.screen.addWaypoint(pos, this.screen.dim);
        this.screen.camera.center(pos.getX() + 0.5, pos.getZ() + 0.5);
    }

    private boolean matches(Waypoint waypoint) {
        String query = this.search.text().strip().toLowerCase(Locale.ROOT);
        return query.isEmpty() || waypoint.name().toLowerCase(Locale.ROOT).contains(query);
    }

    private void list(Paint p, float x, float top, float w, float h) {
        this.screen.hits.add("list", x, top, w, h).scroll(amount ->
                this.scroll = Math.max(0, Math.min(Math.max(0, this.content - h), this.scroll - (float) amount * 46)));
        p.push();
        p.clip(x, top, w, h);
        float at = top - this.scroll;
        List<Waypoint> own = new ArrayList<>();
        for (Waypoint waypoint : this.screen.waypoints(this.screen.dim)) {
            if (this.matches(waypoint)) {
                own.add(waypoint);
            }
        }
        for (Waypoint waypoint : own) {
            this.row(p, waypoint, x, at, w, top, h, null);
            at += 46;
        }
        AtlasPartyFeed feed = AtlasParty.current();
        if (feed != null && feed.connected()) {
            List<AtlasPartyFeed.Shared> shared = new ArrayList<>();
            feed.folders().forEach(f -> f.waypoints().stream()
                    .filter(s -> s.waypoint().dim().equals(this.screen.dim) && this.matches(s.waypoint()))
                    .forEach(shared::add));
            if (!shared.isEmpty()) {
                this.sharedHeader(p, feed, x, at, w, shared.size(), top, h);
                at += 30;
                for (AtlasPartyFeed.Shared one : shared) {
                    this.row(p, one.waypoint(), x, at, w, top, h, one);
                    at += 46;
                }
            }
        }
        this.content = at + this.scroll - top;
        if (this.content < 1) {
            p.mid(this.search.text().isBlank() ? JelloText.t("atlas.home.empty", "No waypoints here yet.")
                    : JelloText.t("atlas.home.noMatch", "Nothing matches."), x + 20, top + 24, 14, Style.ink3(),
                    Paint.Weight.LIGHT);
            p.mid(JelloText.t("atlas.home.rightClickAdd", "Right-click the map to add one."), x + 20, top + 44, 12, Style.ink3(), Paint.Weight.LIGHT);
        }
        p.pop();
    }

    private void sharedHeader(Paint p, AtlasPartyFeed feed, float x, float y, float w, int count, float top, float h) {
        if (y < top - 30 || y > top + h) {
            return;
        }
        boolean hover = this.screen.hits.hover("shared-head");
        p.icon("folder", x + 20, y + 9, 13, hover ? Style.accent() : Style.ink3(), 2);
        this.screen.widgets.section(p, JelloText.t("atlas.home.sharedWithParty", "Shared with party · {0}", count), x + 40, y + 16);
        float right = x + w - 20;
        List<AtlasPartyFeed.Member> members = feed.members();
        for (int i = Math.min(3, members.size()) - 1; i >= 0; i--) {
            AtlasPartyFeed.Member member = members.get(i);
            float left = right - 18 - (Math.min(3, members.size()) - 1 - i) * 12;
            p.sprite(Icons.head(member.face(), Style.panel(), Math.round(18 * p.pixels()), member.name()), left, y + 7, 1);
        }
        this.screen.hits.add("shared-head", x, y, w, 30).click(() -> this.screen.show(AtlasScreen.Board.PARTY));
    }

    private void row(Paint p, Waypoint waypoint, float x, float y, float w, float top, float h,
                     AtlasPartyFeed.@Nullable Shared shared) {
        if (y + 46 < top || y > top + h) {
            return;
        }
        String id = "row:" + waypoint.id();
        SideParts.rowBackground(this.screen, p, id, x, y, w, 46, waypoint.id().equals(this.screen.selected));
        SideParts.disc(p, x + 33, y + 23, 15, waypoint.color(), SideParts.listIcon(waypoint), 15);
        Double distance = this.screen.distanceTo(waypoint.pos(), waypoint.dim());
        float nameWidth = w - 56 - 76;
        p.mid(p.fit(waypoint.name(), 15, Paint.Weight.MEDIUM, nameWidth), x + 59, y + 16, 15, Style.ink(), Paint.Weight.MEDIUM);
        String meta = "x " + AtlasScreen.number(waypoint.pos().getX())
                + (waypoint.yKnown() ? "  y " + AtlasScreen.number(waypoint.pos().getY()) : "")
                + "  z " + AtlasScreen.number(waypoint.pos().getZ());
        if (waypoint.type() == Waypoint.Type.DEATH && waypoint.name().startsWith("Death ")) {
            meta += " · " + waypoint.name().substring(6);
        }
        if (shared != null) {
            meta = JelloText.t("atlas.home.by", "by {0}", shared.ownerName());
            AtlasPartyFeed feed = AtlasParty.current();
            java.awt.image.BufferedImage face = feed == null ? null : feed.members().stream()
                    .filter(m -> m.name().equals(shared.ownerName())).map(AtlasPartyFeed.Member::face).findFirst().orElse(null);
            // the player is not among the members: no face of their own
            if (face != null) {
                p.sprite(Icons.head(face, Style.panel(), Math.round(15 * p.pixels()), shared.ownerName()), x + 38, y + 27, 1);
            }
        }
        p.mid(meta, x + 59, y + 32, 12, Style.ink3(), Paint.Weight.LIGHT);
        if (distance != null) {
            p.mid(AtlasScreen.meters(distance), x + w - 17, y + 23, 13, Style.ink2(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
        }
        float clippedTop = Math.max(y, top);
        this.screen.hits.add(id, x, clippedTop, w, Math.max(0, Math.min(y + 46, top + h) - clippedTop))
                .click(() -> this.screen.select(waypoint, true))
                .rightClick((a, b) -> this.screen.waypointMenu(a, b, waypoint))
                .scroll(amount -> this.scroll = Math.max(0, Math.min(Math.max(0, this.content - h), this.scroll - (float) amount * 46)));
    }

    @Override
    void pane(Paint p, float x, float y, float w, float h) {
        MapPane.Options options = new MapPane.Options();
        options.buttons = true;
        this.screen.map.draw(p, x, y, w, h, options);
        this.savedPill(p, x + 16, y + 16);
    }

    void savedPill(Paint p, float left, float top) {
        TerrainStore store = this.screen.store();
        Minecraft mc = Minecraft.getInstance();
        String rest = "· " + (mc.level == null ? "" : JelloText.t("atlas.home.day", "Day {0}", Atlas.day(mc.level)) + " · ")
                + JelloText.t("atlas.home.explored", "{0} explored", SideParts.area(store == null ? 0 : store.exploredKm2()));
        String savedText = JelloText.t("atlas.home.saved", "Saved");
        float saved = p.textWidth(savedText, 13, Paint.Weight.MEDIUM);
        float w = 34 + saved + 6 + p.textWidth(rest, 13, Paint.Weight.LIGHT) + 14;
        this.screen.widgets.pill(p, left, top, w, 30);
        p.icon("disk", left + 13, top + 8.5F, 13, Style.success(), 2);
        p.mid(savedText, left + 32, top + 15, 13, Style.ink(), Paint.Weight.MEDIUM);
        p.mid(rest, left + 32 + saved + 6, top + 15, 13, Style.ink2(), Paint.Weight.LIGHT);
    }
}
