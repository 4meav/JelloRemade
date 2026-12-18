package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mentalfrostbyte.jello.atlas.AtlasPartyFeed;
import com.mentalfrostbyte.jello.atlas.party.AtlasParty;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.waypoint.impl.DimensionMath;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The party on the Atlas: who is where, what they share and pings. */
final class PartyView extends View {
    private static final float ROW = 46;

    /** Which members the list shows: null everyone. */
    private @Nullable ResourceKey<Level> filter;
    private float scroll;
    private @Nullable BlockPos target;
    private AtlasPartyFeed.@Nullable Ping mine;
    private int minePlayers;

    PartyView(AtlasScreen screen) {
        super(screen);
    }

    @Override
    String subtitle() {
        return JelloText.t("atlas.party.title", "Party");
    }

    @Override
    void opened() {
        this.scroll = 0;
        this.target = null;
        this.screen.showDimension(Level.OVERWORLD);
        this.screen.centreOnPlayer();
    }

    private static @Nullable AtlasPartyFeed feed() {
        AtlasPartyFeed feed = AtlasParty.current();
        return feed != null && feed.connected() ? feed : null;
    }

    private static List<AtlasPartyFeed.Member> online(AtlasPartyFeed feed) {
        return feed.members().stream().filter(AtlasPartyFeed.Member::online).toList();
    }

    void ping(BlockPos pos, ResourceKey<Level> dimension) {
        AtlasPartyFeed feed = feed();
        if (feed == null) {
            this.screen.toast(JelloText.t("atlas.party.joinToPing", "Join a party to ping the map"));
            return;
        }
        AtlasPartyFeed.Ping ping = feed.ping(pos, dimension, AtlasPings.kind());
        if (ping == null) {
            this.screen.toast(JelloText.t("atlas.party.pingFailed", "Could not ping right now"));
            return;
        }
        this.mine = ping;
        this.minePlayers = online(feed).size();
        this.target = pos;
    }

    // ------------------------------------------------------------------------------------------------ side

    @Override
    void side(Paint p, float x, float y, float w, float h) {
        AtlasPartyFeed feed = feed();
        if (feed == null) {
            SideParts.title(p, x, y, JelloText.t("atlas.party.title", "Party"), JelloText.t("atlas.party.offline", "Offline"), Style.wash(0.08F), Style.ink2());
            p.mid(JelloText.t("atlas.party.notIn", "You are not in a party."), x + 20, y + 80, 15, Style.ink(), Paint.Weight.MEDIUM);
            p.mid(JelloText.t("atlas.party.notIn2", "In a party you see each other on the"), x + 20, y + 104, 13, Style.ink3(), Paint.Weight.LIGHT);
            p.mid(JelloText.t("atlas.party.notIn3", "Atlas, share pins and ping places."), x + 20, y + 121, 13, Style.ink3(), Paint.Weight.LIGHT);
            AtlasPartyFeed idle = AtlasParty.current();
            if (idle != null) {
                this.screen.widgets.button(p, "party-invite", x + 20, y + 140, 34, "plus", JelloText.t("atlas.party.invite", "Invite"), Ui6Widgets.ButtonKind.PRIMARY,
                        idle::invite);
            }
            SideParts.footer(this.screen, p, x, y, w, h);
            return;
        }
        List<AtlasPartyFeed.Member> members = online(feed);
        SideParts.title(p, x, y, JelloText.t("atlas.party.title", "Party"), JelloText.t("atlas.party.online", "{0} online", members.size()), Style.success(0.14F), Style.successText());
        this.screen.widgets.button(p, "party-invite", x + w - 100, y + 23, 79, 30, "plus", JelloText.t("atlas.party.invite", "Invite"), Ui6Widgets.ButtonKind.PRIMARY,
                feed::invite);

        int overworld = (int) members.stream().filter(m -> m.dimension().equals(Level.OVERWORLD)).count();
        int nether = (int) members.stream().filter(m -> m.dimension().equals(Level.NETHER)).count();
        float cx = x + 20;
        cx += this.screen.widgets.chip(p, "party-all", cx, y + 66, 26, JelloText.t("atlas.party.everyone", "Everyone"), Integer.toString(members.size()), this.filter == null,
                Style.accent(), Style.card(), () -> this.filter = null) + 6;
        cx += this.screen.widgets.chip(p, "party-ow", cx, y + 66, 26, JelloText.t("atlas.dimension.overworld", "Overworld"), Integer.toString(overworld),
                Level.OVERWORLD.equals(this.filter), Style.accent(), Style.card(), () -> this.filter = Level.OVERWORLD) + 6;
        this.screen.widgets.chip(p, "party-nether", cx, y + 66, 26, JelloText.t("atlas.dimension.nether", "Nether"), Integer.toString(nether), Level.NETHER.equals(this.filter),
                Style.portal(), Style.card(), () -> this.filter = Level.NETHER);

        List<AtlasPartyFeed.Member> listed = members.stream()
                .filter(m -> this.filter == null || m.dimension().equals(this.filter)).toList();
        List<AtlasPartyFeed.Shared> shared = new ArrayList<>();
        feed.folders().forEach(folder -> shared.addAll(folder.waypoints()));

        float top = y + 98;
        float height = h - 98 - 58;
        float content = listed.size() * ROW + AtlasPings.height(feed) + (shared.isEmpty() ? 0 : 34 + shared.size() * ROW) + 6;
        float max = Math.max(0, content - height);
        this.scroll = Math.max(0, Math.min(max, this.scroll));
        this.screen.hits.add("party-list", x, top, w, height)
                .scroll(amount -> this.scroll = Math.max(0, Math.min(max, this.scroll - (float) amount * ROW)));
        p.push();
        p.clip(x, top, w, height);
        float at = top - this.scroll;
        for (AtlasPartyFeed.Member member : listed) {
            this.memberRow(p, feed, member, x, at, w, top, height);
            at += ROW;
        }
        if (listed.isEmpty()) {
            p.mid(JelloText.t("atlas.party.nobody", "Nobody here right now."), x + 20, at + 14, 13, Style.ink3(), Paint.Weight.LIGHT);
            at += 30;
        }
        at = AtlasPings.list(this.screen, p, feed, members, x, at, w, top, height, amount -> this.scroll -= (float) amount * ROW);
        if (!shared.isEmpty()) {
            p.icon("folder", x + 21, at + 11, 13, Style.ink3(), 2);
            this.screen.widgets.section(p, JelloText.t("atlas.home.sharedWithParty", "Shared with party · {0}", shared.size()), x + 40, at + 18);
            float hx = x + w - 21 - 12;
            for (int i = Math.min(3, members.size()) - 1; i >= 0; i--) {
                this.smallHead(p, members.get(i), hx - 16, at + 10, 16);
                hx -= 12;
            }
            at += 34;
            for (AtlasPartyFeed.Shared entry : shared) {
                this.sharedRow(p, members, entry, x, at, w, top, height);
                at += ROW;
            }
        }
        p.pop();

        float footer = y + h - 56;
        p.rect(x, footer, w, 1, Style.divider());
        p.round(x + 20, footer + 13, 30, 30, 9, Style.accent(0.14F));
        p.icon("share", x + 27, footer + 20, 16, Style.accentText(), 2);
        float lead = p.mid(JelloText.t("atlas.party.live", "Live party"), x + 61, footer + 21, 12.5F, Style.ink(), Paint.Weight.MEDIUM);
        p.mid(JelloText.t("atlas.party.via", " via {0}", feed.providerName()), x + 61 + lead, footer + 21, 12.5F, Style.ink(), Paint.Weight.LIGHT);
        p.mid(JelloText.t("atlas.party.onlyMembers", "Only members see pings and shared pins"), x + 61, footer + 37, 11, Style.ink3(), Paint.Weight.LIGHT);
    }

    private void smallHead(Paint p, AtlasPartyFeed.Member member, float x, float y, float size) {
        int px = Math.round(size * p.pixels());
        p.sprite(Icons.head(member.face(), Style.card(), px, member.name()), x, y, 1);
    }

    private void memberRow(Paint p, AtlasPartyFeed feed, AtlasPartyFeed.Member member, float x, float y, float w, float top,
                           float height) {
        String id = "party-member:" + member.id();
        float from = Math.max(y, top);
        float tall = Math.max(0, Math.min(y + ROW, top + height) - from);
        SideParts.rowBackground(this.screen, p, id, x, y, w, ROW, false);
        int px = Math.round(32 * p.pixels());
        p.sprite(Icons.head(member.face(), member.color() | 0xFF000000, px, member.name()), x + 18, y + 7, 1);
        p.mid(p.fit(member.name(), 15, Paint.Weight.MEDIUM, w - 150), x + 61, y + 16, 15, Style.ink(), Paint.Weight.MEDIUM);
        String doing = AtlasPings.doing(feed, member);
        String line = !member.located() ? doing
                : DimensionMath.displayName(member.dimension()) + (doing.isEmpty() ? "" : " · " + doing);
        p.mid(p.fit(line, 12, Paint.Weight.LIGHT, w - 130), x + 61, y + 33, 12, Style.ink3(), Paint.Weight.LIGHT);
        if (member.dimension().equals(Level.NETHER)) {
            p.round(x + w - 68, y + 13, 48, 20, 10, Style.portal(0.16F));
            p.mid(JelloText.t("atlas.dimension.nether", "Nether"), x + w - 44, y + 23, 11.5F, Style.portalText(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
        } else {
            Double distance = this.screen.distanceTo(member.pos(), member.dimension());
            if (distance != null) {
                p.mid(AtlasScreen.meters(distance), x + w - 20, y + ROW / 2, 13, Style.ink2(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
            }
        }
        this.screen.hits.add(id, x, from, w, tall).click(() -> {
            if (!member.located()) {
                return;
            }
            this.screen.showDimension(member.dimension());
            this.screen.camera.center(member.pos().getX() + 0.5, member.pos().getZ() + 0.5);
        }).scroll(amount -> this.scroll -= (float) amount * ROW);
    }

    private void sharedRow(Paint p, List<AtlasPartyFeed.Member> members, AtlasPartyFeed.Shared entry, float x, float y, float w,
                           float top, float height) {
        var waypoint = entry.waypoint();
        String id = "party-shared:" + waypoint.id();
        float from = Math.max(y, top);
        float tall = Math.max(0, Math.min(y + ROW, top + height) - from);
        SideParts.rowBackground(this.screen, p, id, x, y, w, ROW, waypoint.id().equals(this.screen.selected));
        SideParts.disc(p, x + 33, y + ROW / 2, 15, waypoint.color(), SideParts.listIcon(waypoint), 14);
        AtlasPartyFeed.Member owner = members.stream().filter(m -> m.id().equals(entry.owner())).findFirst().orElse(null);
        if (owner != null) {
            this.smallHead(p, owner, x + 38, y + 26, 15);
        }
        p.mid(p.fit(waypoint.name(), 15, Paint.Weight.MEDIUM, w - 130), x + 61, y + 16, 15, Style.ink(), Paint.Weight.MEDIUM);
        p.mid(JelloText.t("atlas.home.by", "by {0}", entry.ownerName()), x + 61, y + 33, 12, Style.ink3(), Paint.Weight.LIGHT);
        Double distance = this.screen.distanceTo(waypoint.pos(), waypoint.dim());
        if (distance != null) {
            p.mid(AtlasScreen.meters(distance), x + w - 20, y + ROW / 2, 13, Style.ink2(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
        }
        this.screen.hits.add(id, x, from, w, tall).click(() -> {
            this.screen.showDimension(waypoint.dim());
            this.screen.select(waypoint, true);
        }).rightClick((a, b) -> this.screen.waypointMenu(a, b, waypoint))
                .scroll(amount -> this.scroll -= (float) amount * ROW);
    }

    // ------------------------------------------------------------------------------------------------ pane

    @Override
    void pane(Paint p, float x, float y, float w, float h) {
        AtlasPartyFeed feed = feed();
        MapPane map = this.screen.map;
        MapPane.Options options = new MapPane.Options();
        options.buttons = true;
        options.coords = false;
        options.scale = false; // the ping bar sits there
        options.menuOpened = pos -> this.target = pos;
        map.draw(p, x, y, w, h, options);
        if (feed == null) {
            map.coords(p, x + 16, y + h - 16, null);
            return;
        }
        List<AtlasPartyFeed.Member> members = online(feed);
        this.ownerHeads(p, members, feed);
        this.elsewhere(p, members);
        this.edges(p, members, x, y, w, h);
        this.targetRing(p);
        this.partyPill(p, members, x + 16, y + 16);
        this.sentPill(p, feed, x, y, w);
        this.pingCard(p, feed, x + w - 28, y + h - 62);
        map.coords(p, x + 16, y + h - 16, JelloText.t("atlas.party.pingTarget", "Ping target"));
    }

    /** A little face on each shared pin. */
    private void ownerHeads(Paint p, List<AtlasPartyFeed.Member> members, AtlasPartyFeed feed) {
        for (AtlasPartyFeed.Folder folder : feed.folders()) {
            for (AtlasPartyFeed.Shared shared : folder.waypoints()) {
                if (!shared.waypoint().dim().equals(this.screen.dim)) {
                    continue;
                }
                float cx = this.screen.map.sx(shared.waypoint().pos().getX() + 0.5);
                float cy = this.screen.map.sy(shared.waypoint().pos().getZ() + 0.5);
                members.stream().filter(m -> m.id().equals(shared.owner())).findFirst()
                        .ifPresent(owner -> this.smallHead(p, owner, cx + 5, cy - 48, 17));
            }
        }
    }

    /** Members in the other dimension, shown where they would be in this one. */
    private void elsewhere(Paint p, List<AtlasPartyFeed.Member> members) {
        for (AtlasPartyFeed.Member member : members) {
            if (member.dimension().equals(this.screen.dim)) {
                continue;
            }
            BlockPos here = DimensionMath.convert(member.pos(), member.dimension(), this.screen.dim).orElse(null);
            if (here != null) {
                this.screen.map.head(p, this.screen.map.sx(here.getX() + 0.5), this.screen.map.sy(here.getZ() + 0.5), member.face(),
                        Style.portal(), member.name(), member.name() + " · " + DimensionMath.displayName(member.dimension()));
            }
        }
    }

    /** A chip at the edge for each member out of view. */
    private void edges(Paint p, List<AtlasPartyFeed.Member> members, float x, float y, float w, float h) {
        float used = -100;
        for (AtlasPartyFeed.Member member : members) {
            if (!member.dimension().equals(this.screen.dim)) {
                continue;
            }
            float cx = this.screen.map.sx(member.pos().getX() + 0.5);
            float cy = this.screen.map.sy(member.pos().getZ() + 0.5);
            if (cx >= x && cx <= x + w && cy >= y && cy <= y + h) {
                continue;
            }
            Double distance = this.screen.distanceTo(member.pos(), member.dimension());
            String text = distance == null ? "" : AtlasScreen.meters(distance);
            float nw = p.textWidth(member.name(), 13, Paint.Weight.MEDIUM);
            float tw = nw + p.textWidth(text, 12, Paint.Weight.LIGHT) + 72;
            float left = Math.max(x + 16, Math.min(x + w - 60 - tw, cx - tw / 2));
            float top = Math.max(y + 60, Math.min(y + h - 110, cy - 16));
            if (Math.abs(top - used) < 36) {
                top = used + 36;
            }
            used = top;
            String id = "party-edge:" + member.id();
            this.screen.widgets.pill(p, left, top, tw, 32);
            boolean onLeft = cx < x + w / 2;
            float tip = onLeft ? left + 12 : left + 20;
            float back = onLeft ? left + 20 : left + 12;
            p.triangle(tip, top + 16, back, top + 10, back, top + 22, Style.ink());
            int px = Math.round(20 * p.pixels());
            p.sprite(Icons.head(member.face(), member.color() | 0xFF000000, px, member.name()), left + 28, top + 6, 1);
            p.mid(member.name(), left + 55, top + 16, 13, Style.ink(), Paint.Weight.MEDIUM);
            p.mid(text, left + 61 + nw, top + 16.5F, 12, Style.ink3(), Paint.Weight.LIGHT);
            this.screen.hits.add(id, left, top, tw, 32)
                    .click(() -> this.screen.camera.center(member.pos().getX() + 0.5, member.pos().getZ() + 0.5));
        }
    }

    private void targetRing(Paint p) {
        if (this.target == null) {
            return;
        }
        float cx = this.screen.map.sx(this.target.getX() + 0.5);
        float cy = this.screen.map.sy(this.target.getZ() + 0.5);
        p.circle(cx, cy, 9, Style.card());
        p.circle(cx, cy, 6.5F, Style.ink2());
        p.circle(cx, cy, 4, Style.card());
    }

    private void partyPill(Paint p, List<AtlasPartyFeed.Member> members, float x, float y) {
        int heads = Math.min(4, members.size());
        float stack = heads == 0 ? 0 : 20 + (heads - 1) * 15;
        String note = "· " + JelloText.t("atlas.party.online", "{0} online", members.size());
        String partyText = JelloText.t("atlas.party.title", "Party");
        float pw = p.textWidth(partyText, 14, Paint.Weight.MEDIUM);
        float w = stack + pw + p.textWidth(note, 13, Paint.Weight.LIGHT) + 42;
        this.screen.widgets.pill(p, x, y, w, 34);
        for (int i = 0; i < heads; i++) {
            this.smallHead(p, members.get(i), x + 9 + i * 15, y + 7, 20);
        }
        float left = x + 9 + stack + 9;
        p.mid(partyText, left, y + 17, 14, Style.ink(), Paint.Weight.MEDIUM);
        p.mid(note, left + pw + 8, y + 17.5F, 13, Style.ink2(), Paint.Weight.LIGHT);
    }

    /** After the player pings: who saw it, and taking it back. */
    private void sentPill(Paint p, AtlasPartyFeed feed, float x, float y, float w) {
        if (this.mine == null) {
            return;
        }
        UUID id = this.mine.id();
        AtlasPartyFeed.Ping live = feed.pings().stream().filter(ping -> ping.id().equals(id)).findFirst().orElse(null);
        if (live == null) {
            this.mine = null;
            return;
        }
        long left = Math.max(0, (live.expiresAtMillis() - System.currentTimeMillis() + 999) / 1000);
        String text = this.minePlayers == 1
                ? JelloText.t("atlas.party.pingedForOne", "Pinged for {0} player · fades in {1} s", this.minePlayers, left)
                : JelloText.t("atlas.party.pingedForMany", "Pinged for {0} players · fades in {1} s", this.minePlayers, left);
        float tw = p.textWidth(text, 13, Paint.Weight.LIGHT);
        float total = tw + 92;
        float at = x + (w - total) / 2;
        this.screen.widgets.pill(p, at, y + 58, total, 36);
        p.mid(text, at + 15, y + 76, 13, Style.ink(), Paint.Weight.LIGHT);
        this.screen.widgets.tinted(p, "party-undo", at + total - 66, y + 62, 58, 28, null, JelloText.t("atlas.party.undo", "Undo"), Style.accent(0.12F), Style.accentText(),
                () -> {
                    feed.undoPing(id);
                    this.mine = null;
                });
    }

    private void pingCard(Paint p, AtlasPartyFeed feed, float right, float y) {
        if (!feed.livePings().isEmpty() || feed.pingKey() != null) {
            AtlasPings.bar(this.screen, p, right, y, feed, () -> this.pingHere());
            return;
        }
        float x = right - 382;
        this.screen.hits.block("party-card", x, y, 382, 46);
        this.screen.widgets.pill(p, x, y, 382, 46);
        p.mid(JelloText.t("atlas.party.rightClickPing", "Right-click the map to ping."), x + 19, y + 15, 12.5F, Style.ink(), Paint.Weight.LIGHT);
        p.mid(JelloText.t("atlas.party.seeIt", "Party members see it for 10 s."), x + 19, y + 31, 12.5F, Style.ink2(), Paint.Weight.LIGHT);
        this.screen.widgets.tinted(p, "party-ping", x + 258, y + 6, 121, 34, "ping", JelloText.t("atlas.menu.pingHere", "Ping here"), Style.accent(), Style.onAccent(),
                this::pingHere);
    }

    private void pingHere() {
        BlockPos at = this.target != null ? this.target
                : BlockPos.containing(this.screen.camera.x, this.screen.surfaceY((int) this.screen.camera.x,
                        (int) this.screen.camera.z, this.screen.dim), this.screen.camera.z);
        this.ping(at, this.screen.dim);
    }
}
