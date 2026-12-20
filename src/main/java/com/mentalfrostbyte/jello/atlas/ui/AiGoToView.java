package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.atlas.party.AtlasParty;
import com.mentalfrostbyte.jello.atlas.route.RouteSession;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static com.mentalfrostbyte.jello.atlas.ui.AiAtlas.t;

/**
 * Jello AI's Go to panel on the Atlas (board 16): a right-click puts the pin on the map and opens the menu, and Jello AI
 * plans the path there in the background while the panel shows what it found. Enter goes, Shift Enter shows the path in
 * the world, Esc closes the panel (and the preview).
 */
final class AiGoToView extends View {
    /** The right-click menu's least width. */
    private static final float MENU_W = 176;

    private record Item(String icon, String label, @Nullable String key, boolean primary, boolean divider, Runnable run) {
    }

    private @Nullable BlockPos pin;
    private JobSpec.Precision precision = JobSpec.Precision.COLUMN;
    private boolean walkOnly;
    /** The preview goes on after the panel closes: it was sent off (Go, the queue, the world). */
    private boolean keep;
    private boolean menu;
    private float menuX;
    private float menuY;
    private Object menuKey = new Object();

    AiGoToView(AtlasScreen screen) {
        super(screen);
    }

    @Override
    String subtitle() {
        return t("ai.atlas.goto_sub", "Go to a spot");
    }

    /** A right-click at {@code (px, py)}: the pin moves there, Jello AI plans again, the menu opens. */
    void pin(BlockPos pos, float px, float py) {
        this.pin = pos;
        this.menu = true;
        this.menuX = px + 2;
        this.menuY = py + 2;
        this.menuKey = new Object();
        this.plan();
    }

    void closeMenu() {
        this.menu = false;
    }

    void keep() {
        this.keep = true;
    }

    void closed() {
        if (!this.keep) {
            JelloAi.get().cancelPreview();
        }
    }

    private JobSpec.@Nullable GoTo spec() {
        BlockPos pos = this.pin;
        if (pos == null) {
            return null;
        }

        String label = t("ai.atlas.spot_label", "X {0} · Z {1}", AiWords.coord(pos.getX()), AiWords.coord(pos.getZ()));
        return new JobSpec.GoTo(pos, this.screen.dim, false, label, this.precision, this.precision == JobSpec.Precision.NEAR ? 2 : 0,
                this.walkOnly, false);
    }

    /** Asks Jello AI for the path when what to plan changed (the pin, How close, Walk only). */
    private void plan() {
        JobSpec.GoTo spec = this.spec();
        if (spec != null && !spec.equals(JelloAi.get().previewSpec())) {
            JelloAi.get().preview(spec);
        }
    }

    // ------------------------------------------------------------------------------------------------ actions

    private void go() {
        JobSpec.GoTo spec = this.spec();
        if (spec == null) {
            return;
        }

        JelloAi ai = JelloAi.get();
        boolean planned = ai.previewRoute().state() == RouteView.State.READY && spec.equals(ai.previewSpec());
        if (!planned) {
            ai.cancelPreview();
        }

        if (planned ? AiActions.handle(ai::goPreview) : AiActions.run(spec, false)) {
            this.screen.toast(AiWords.jobTitle(spec));
            AiAtlas.sentOff(this.screen);
        }
    }

    private void queue() {
        JobSpec.GoTo spec = this.spec();
        if (spec == null) {
            return;
        }

        JelloAi ai = JelloAi.get();
        boolean planned = ai.previewRoute().state() == RouteView.State.READY && spec.equals(ai.previewSpec());
        if (planned ? AiActions.handle(ai::queuePreview) : AiActions.run(spec, true)) {
            AiAtlas.sentOff(this.screen);
        }
    }

    /** The preview stays and the Atlas closes, so the path shows in the world with Enter / Shift Enter / Esc. */
    private void inWorld() {
        if (this.pin == null) {
            return;
        }

        this.plan();
        AiAtlas.sentOff(this.screen);
        this.screen.onClose();
    }

    /** Another Atlas action from the menu: the panel and its preview go first. */
    private Runnable leaving(Runnable action) {
        return () -> {
            AiAtlas.leave(this.screen);
            action.run();
        };
    }

    // ------------------------------------------------------------------------------------------------ side

    @Override
    void side(Paint p, float x, float y, float w, float h) {
        BlockPos pos = this.pin;
        RouteView r = JelloAi.get().previewRoute();
        p.mid(t("ai.atlas.goto", "Go to"), x + 20, y + 26, 17, Style.ink(), Paint.Weight.LIGHT);

        p.circle(x + 32, y + 62, 12.5F, Style.accent(0.14F));
        p.icon("pinline", x + 25, y + 55, 14, Style.accent(), 2);
        p.mid(t("ai.atlas.spot", "Spot on the map"), x + 53, y + 55, 13, Style.ink(), Paint.Weight.MEDIUM);
        if (pos != null) {
            p.mid(t("ai.atlas.spot_at", "X {0} · Z {1} · Y from the map, {2}", AiWords.coord(pos.getX()), AiWords.coord(pos.getZ()),
                    AiWords.coord(pos.getY())), x + 53, y + 71, 11, Style.ink3(), Paint.Weight.LIGHT);
        }

        String wait = r.state() == RouteView.State.PLANNING ? "…" : "–";
        boolean ready = r.state() == RouteView.State.READY;
        String[][] facts = {
                {t("ai.atlas.distance", "Distance"), ready ? AiWords.distance(r.distance()) : wait},
                {t("ai.atlas.time", "Time"), ready ? t("ai.atlas.about", "about {0}", AiWords.eta(r.etaTicks())) : wait},
                {t("ai.atlas.to_break", "To break"), ready ? breaks(r) : wait}};
        float col = (w - 40) / 3;
        for (int i = 0; i < facts.length; i++) {
            float fx = x + 20 + i * col;
            p.mid(facts[i][0], fx, y + 95, 10.5F, Style.ink3(), Paint.Weight.LIGHT);
            p.mid(p.fit(facts[i][1], 15, Paint.Weight.LIGHT, col - 6), fx, y + 110, 15, Style.ink(), Paint.Weight.LIGHT);
        }

        this.screen.widgets.section(p, t("ai.atlas.path_key", "Path key"), x + 20, y + 141);
        String[] key = {t("ai.atlas.key_planned", "Planned block by block"),
                t("ai.atlas.key_rough", "Rough: past loaded chunks, planned on the way"),
                t("ai.atlas.key_break", "Blocks to break"), t("ai.atlas.key_place", "Blocks to place")};
        for (int i = 0; i < key.length; i++) {
            float cy = y + 160 + i * 21.5F;
            switch (i) {
                case 0 -> p.line(x + 20, cy, x + 41, cy, 3.5F, Style.accent());
                case 1 -> {
                    for (int d = 0; d < 3; d++) {
                        p.circle(x + 22 + d * 8.5F, cy, 2.2F, Style.accent());
                    }
                }
                case 2 -> p.polygon(new float[]{x + 30.5F, x + 35.5F, x + 30.5F, x + 25.5F}, new float[]{cy - 5, cy, cy + 5, cy}, 4,
                        Style.danger());
                default -> p.round(x + 26.5F, cy - 4, 8, 8, 1.5F, Style.success());
            }

            p.mid(p.fit(key[i], 11.5F, Paint.Weight.LIGHT, w - 64), x + 49, cy, 11.5F, Style.ink(), Paint.Weight.LIGHT);
        }

        p.mid(t("ai.atlas.how_close", "How close"), x + 20, y + 262, 13, Style.ink(), Paint.Weight.LIGHT);
        String[] close = {t("ai.atlas.exact", "Exact"), t("ai.atlas.within", "Within 2"), t("ai.atlas.column", "Column")};
        int selected = switch (this.precision) {
            case EXACT -> 0;
            case NEAR -> 1;
            default -> 2;
        };
        float sw = AiAtlas.segmentedWidth(close, 23, 156);
        this.screen.widgets.segmented(p, "ai-goto-close", x + w - 15 - sw, y + 251, sw, 23, close, selected, i -> {
            this.precision = i == 0 ? JobSpec.Precision.EXACT : i == 1 ? JobSpec.Precision.NEAR : JobSpec.Precision.COLUMN;
            this.plan();
        });

        p.mid(t("ai.atlas.walk_only", "Walk only"), x + 20, y + 292, 13, Style.ink(), Paint.Weight.LIGHT);
        p.mid(t("ai.atlas.walk_only_sub", "No breaking or placing"), x + 20, y + 306, 10.5F, Style.ink3(), Paint.Weight.LIGHT);
        this.screen.widgets.toggle(p, "ai-goto-walk", x + w - 15, y + 298, this.walkOnly, () -> {
            this.walkOnly = !this.walkOnly;
            this.plan();
        });

        Widgets kit = this.screen.widgets;
        kit.tinted(p, "ai-goto-world", x + 19, y + 329, 128, 28, "eye", t("ai.atlas.preview_world", "Preview in world"),
                Style.card(0.98F), Style.ink(), this::inWorld);
        kit.tinted(p, "ai-goto-queue", x + 155, y + 329, 114, 28, "plus", t("ai.atlas.add_queue", "Add to queue"), Style.card(0.98F),
                Style.ink(), this::queue);

        List<String> note = AiAtlas.wrap(p, t("ai.atlas.goto_note",
                "Jello AI plans in the background while the Atlas is open; the path updates as you move the pin."), 11, Paint.Weight.LIGHT,
                w - 40);
        for (int i = 0; i < note.size(); i++) {
            p.mid(note.get(i), x + 20, y + 377 + i * 13, 11, Style.ink3(), Paint.Weight.LIGHT);
        }
    }

    /** "None", "3 blocks", or "3 oak leaves" when they are all one kind. */
    private static String breaks(RouteView r) {
        int n = r.toBreak().size();
        if (n == 0) {
            return t("ai.atlas.none", "None");
        }

        Minecraft mc = Minecraft.getInstance();
        String kind = null;
        boolean same = mc.level != null;
        for (BlockPos b : r.toBreak()) {
            if (!same) {
                break;
            }

            String name = AiWords.lowerName(mc.level.getBlockState(b).getBlock().getName().getString());
            if (kind == null) {
                kind = name;
            } else if (!kind.equals(name)) {
                same = false;
            }
        }

        if (!same || kind == null || kind.equals("air")) {
            return n == 1 ? t("ai.atlas.one_block", "1 block") : t("ai.atlas.blocks", "{0} blocks", n);
        }

        return n + " " + (n == 1 ? kind : AiWords.plural(kind));
    }

    // ------------------------------------------------------------------------------------------------ map

    @Override
    void pane(Paint p, float x, float y, float w, float h) {
        MapPane.Options options = new MapPane.Options();
        options.buttons = true;
        options.coordsTail = t("ai.atlas.right_click", "Right-click for Jello AI");
        this.screen.map.draw(p, x, y, w, h, options);

        RouteView r = JelloAi.get().previewRoute();
        String from = this.from();
        String rest = switch (r.state()) {
            case READY -> "· " + AiAtlas.join(t("ai.atlas.from_to", "{0} → spot", from), AiWords.distance(r.distance()));
            case FAILED -> "· " + (r.failure() != null ? r.failure() : t("ai.atlas.no_path", "No path there"));
            default -> "· " + t("ai.atlas.from_to", "{0} → spot", from);
        };
        String bold = r.state() == RouteView.State.PLANNING ? t("ai.atlas.planning_short", "Planning path")
                : r.state() == RouteView.State.FAILED ? t("ai.atlas.no_path_short", "No path") : t("ai.atlas.planned_path", "Planned path");
        AiAtlas.hint(this.screen, p, x + 15, y + 15, "route", bold, rest);

        if (this.menu && this.pin != null) {
            this.drawMenu(p, x, y, w, h);
        }
    }

    /** Where the path starts, as the board says it: a place within 12 blocks of the player, or "You". */
    private String from() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            BlockPos at = mc.player.blockPosition();
            for (Waypoint waypoint : this.screen.waypoints(this.screen.playerDim())) {
                if (Math.hypot(waypoint.pos().getX() - at.getX(), waypoint.pos().getZ() - at.getZ()) < 12) {
                    return waypoint.name();
                }
            }
        }

        return t("ai.atlas.you", "You");
    }

    /** As wide as its widest row and its head need, {@link #MENU_W} at least, and no wider than the map. */
    private static float menuWidth(Paint p, List<Item> items, String head, float pw) {
        float w = Math.max(MENU_W, 12 + p.textWidth(head, 10.5F, Paint.Weight.LIGHT) + 12);
        for (Item item : items) {
            float row = 35 + p.textWidth(item.label(), 12.5F, item.primary() ? Paint.Weight.MEDIUM : Paint.Weight.LIGHT);
            row += item.key() != null ? 14 + p.textWidth(item.key(), 10, Paint.Weight.LIGHT) + 13 : 14;
            w = Math.max(w, row);
        }

        return Math.min((float) Math.ceil(w), pw - 16);
    }

    /** Where the menu starts along one side of the map: from the pin on, or {@code back} before it where that doesn't fit. */
    static float beside(float at, float size, float from, float room, float back) {
        float start = at + size + 8 < from + room ? at : at - size - back;
        return Math.max(from + 8, Math.min(start, from + room - size - 8));
    }

    private void drawMenu(Paint p, float px, float py, float pw, float ph) {
        BlockPos pos = this.pin;
        if (pos == null) {
            return;
        }

        ResourceDim dim = new ResourceDim(this.screen);
        List<Item> items = new ArrayList<>();
        items.add(new Item("arrow", t("ai.atlas.go_here", "Go here"), t("ai.atlas.enter", "Enter"), true, false, this::go));
        items.add(new Item("pinline", t("atlas.menu.addWaypoint", "Add waypoint"), null, false, false,
                this.leaving(() -> this.screen.addWaypoint(pos, dim.dim()))));
        items.add(new Item("eye", t("ai.atlas.preview_path", "Preview path"), t("ai.atlas.shift_enter", "Shift Enter"), false, false,
                this::inWorld));
        items.add(new Item("plus", t("ai.atlas.add_queue", "Add to queue"), null, false, false, this::queue));
        items.add(new Item("cube", t("ai.atlas.mine_area", "Mine an area here…"), null, false, true, () -> {
            AiAtlas.leave(this.screen);
            AiAtlas.open(this.screen, new AiAreaView(this.screen, pos));
        }));
        items.add(new Item("sprout", t("ai.atlas.farm_area", "Farm an area here…"), null, false, false, () -> {
            AiAtlas.leave(this.screen);
            AiAtlas.open(this.screen, AiFarmView.at(this.screen, pos));
        }));
        // the Atlas's own entries stay, after Jello AI's
        RouteSession route = this.screen.atlas.route();
        items.add(new Item("route", route.isEmpty() ? t("atlas.menu.routeHere", "Route here") : t("atlas.menu.addStopHere", "Add stop here"), null, false, false, this.leaving(() ->
                this.screen.addStop(new RouteSession.Stop(t("atlas.map.stopN", "Stop {0}", Math.max(1, route.stops().size())), dim.dim(), pos, Style.accent())))));
        if (AtlasParty.active()) {
            items.add(new Item("ping", t("atlas.menu.pingHere", "Ping here"), null, false, false, this.leaving(() -> this.screen.ping(pos, dim.dim()))));
            items.add(new Item("share", t("atlas.menu.shareWithParty", "Share with party"), null, false, false, this.leaving(() -> this.screen.share(
                    Waypoint.create(t("atlas.map.sharedSpot", "Shared spot"), pos, dim.dim(), Style.accent(), WaypointIcons.PIN, Waypoint.Type.MANUAL)))));
        }

        items.add(new Item("copy", t("ai.atlas.copy", "Copy coordinates"), null, false, false,
                this.leaving(() -> this.screen.copyCoords(pos))));

        RouteView r = JelloAi.get().previewRoute();
        Minecraft mc = Minecraft.getInstance();
        double straight = mc.player == null ? -1 : Math.hypot(pos.getX() - mc.player.getX(), pos.getZ() - mc.player.getZ());
        String head = AiAtlas.join(t("ai.atlas.spot_label", "X {0} · Z {1}", AiWords.coord(pos.getX()), AiWords.coord(pos.getZ())),
                AiWords.distance(r.state() == RouteView.State.READY ? r.distance() : straight));
        float w = menuWidth(p, items, head, pw);
        float row = 24;
        float h = 25 + items.size() * row + 9 + 5;
        // beside the pin, toward the side with room
        float x = beside(this.menuX, w, px, pw, 14);
        float y = beside(this.menuY, h, py, ph, 22);
        float t = this.screen.anim.value(this.menuKey, 0, 1, Spring.SNAPPY);
        // a click beside the menu closes it; a right-click there moves the pin
        this.screen.hits.block("ai-menu-scrim", px, py, pw, ph).click(() -> this.menu = false)
                .rightClick((a, b) -> this.pin(this.screen.map.blockAt(a, b), a, b));
        p.push();
        p.alpha(t);
        p.scaleAbout(0.94F + 0.06F * t, x, y);
        this.screen.hits.block("ai-menu-card", x, y, w, h);
        p.shadow(x, y, w, h, 10, Style.Elevation.POPOVER);
        p.round(x, y, w, h, 10, Style.card(0.97F));
        p.mid(head, x + 12, y + 13, 10.5F, Style.ink3(), Paint.Weight.LIGHT);
        float at = y + 25;
        for (Item item : items) {
            if (item.divider()) {
                p.rect(x + 10, at + 4, w - 20, 1, Style.divider());
                at += 9;
            }

            String id = "ai-menu:" + item.label();
            boolean hover = this.screen.hits.hover(id);
            if (item.primary()) {
                p.round(x + 5, at, w - 10, row - 1, 7, hover ? Style.accentHover() : Style.accent());
            } else if (hover) {
                p.round(x + 5, at, w - 10, row - 1, 7, Style.wash(0.07F));
            }

            int color = item.primary() ? Style.onAccent() : Style.ink();
            p.icon(item.icon(), x + 14, at + 5.5F, 13, color, 2);
            p.mid(item.label(), x + 35, at + 12, 12.5F, color, item.primary() ? Paint.Weight.MEDIUM : Paint.Weight.LIGHT);
            if (item.key() != null) {
                p.mid(item.key(), x + w - 13, at + 12, 10, item.primary() ? Style.onDark(0.85F) : Style.ink3(), Paint.Weight.LIGHT,
                        Ui6Canvas.Align.RIGHT);
            }

            this.screen.hits.add(id, x + 5, at, w - 10, row - 1).click(() -> {
                this.menu = false;
                item.run().run();
            });
            at += row;
        }

        p.pop();
    }

    /** The map's dimension, read when an entry runs. */
    private record ResourceDim(AtlasScreen screen) {
        net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim() {
            return this.screen.dim;
        }
    }

    // ------------------------------------------------------------------------------------------------ keys

    @Override
    boolean key(int key) {
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (Minecraft.getInstance().hasShiftDown()) {
                this.inWorld();
            } else {
                this.go();
            }

            return true;
        }

        if (key == InputConstants.KEY_ESCAPE) {
            if (this.menu) {
                this.menu = false;
            } else {
                AiAtlas.leave(this.screen);
            }

            return true;
        }

        if (key == InputConstants.KEY_SLASH) {
            AiAtlas.leave(this.screen); // the waypoint search is on the Atlas's own board
        }

        return false;
    }
}
