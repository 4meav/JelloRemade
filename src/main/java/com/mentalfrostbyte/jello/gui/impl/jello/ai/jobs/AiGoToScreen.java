package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.atlas.AtlasEntry;
import com.mentalfrostbyte.jello.atlas.hud.party.Heads;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKeysText;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Chip;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiMap;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Go to (board 07): where to on the left, the places in the middle, and the planned route with its options on the
 * right. The route is Jello AI's preview of the trip, planned while the screen is open.
 */
public final class AiGoToScreen extends AiScreen {
    private static final float X = 200.0F;
    private static final float Y = 196.0F;
    private static final float W = 1520.0F;
    private static final float H = 724.0F;

    public enum Source { PLACE, COORDS, LOOK, MAP, PLAYER, BLOCK, DIRECTION }

    private final boolean queue;
    private Source source;
    private final Ui6TextModel search = new Ui6TextModel().maxLength(48);
    private int filter;
    private AiPlaces.@Nullable Place target;
    private JobSpec.Precision precision = JobSpec.Precision.NEAR;
    private boolean walkOnly;
    private boolean avoidWater = true;
    private JobSpec.@Nullable GoTo previewed;
    private boolean keepPreview;

    public AiGoToScreen(@Nullable Screen parent, boolean queue, Source source) {
        super("Go to", parent);
        this.queue = queue;
        this.source = source;
        this.walkOnly = !JelloAi.get().settings().breakBlocks();
    }

    /** Selects the place called {@code name} (dev harness and commands). */
    public void pick(String name) {
        for (AiPlaces.Place t : this.places()) {
            if (t.name().equalsIgnoreCase(name)) {
                this.source = Source.PLACE;
                this.target = t;
                return;
            }
        }
    }

    /**
     * Filled in from {@code spec} when its spot is a saved place (the place within 3 blocks in its dimension, else the
     * place with its label): returns false when it is none, since Go to's other sources wait for their boards.
     */
    public boolean fill(JobSpec.GoTo spec) {
        AiPlaces.Place match = null;
        for (AiPlaces.Place t : this.places()) {
            if (t.dim().equals(spec.dimension()) && t.pos().distManhattan(spec.pos()) <= 3) {
                match = t;
                break;
            }
            if (match == null && t.name().equalsIgnoreCase(spec.label())) {
                match = t;
            }
        }

        if (match == null) {
            return false;
        }

        this.source = Source.PLACE;
        this.target = match;
        this.precision = spec.precision();
        this.walkOnly = spec.walkOnly();
        this.avoidWater = spec.avoidWater();
        return true;
    }

    // ------------------------------------------------------------------------------------------------ places

    private List<AiPlaces.Place> places() {
        return AiPlaces.all();
    }

    private List<AiPlaces.Place> shown(List<AiPlaces.Place> all) {
        String q = this.search.text().trim().toLowerCase(Locale.ROOT);
        List<AiPlaces.Place> out = new ArrayList<>();
        for (AiPlaces.Place t : all) {
            boolean kind = switch (this.filter) {
                case 1 -> t.kind() == AiPlaces.HOME;
                case 2 -> t.kind() == AiPlaces.PORTAL;
                case 3 -> t.kind() == AiPlaces.DEATH;
                case 4 -> t.kind() == AiPlaces.PARTY;
                default -> true;
            };
            if (kind && (q.isEmpty() || t.name().toLowerCase(Locale.ROOT).contains(q))) {
                out.add(t);
            }
        }

        return out;
    }

    // ------------------------------------------------------------------------------------------------ the trip

    private JobSpec.@Nullable GoTo spec() {
        AiPlaces.Place t = this.target;
        if (t == null) {
            return null;
        }

        JobSpec.Precision p = t.yKnown() ? this.precision : JobSpec.Precision.COLUMN;
        return new JobSpec.GoTo(t.pos(), t.dim(), t.yKnown(), t.name(), p, p == JobSpec.Precision.NEAR ? 2 : 0, this.walkOnly,
                this.avoidWater);
    }

    /** Plans the trip again when what it would be changed. */
    private void syncPreview(JelloAi ai) {
        JobSpec.GoTo spec = this.spec();
        if (!Objects.equals(spec, this.previewed)) {
            this.previewed = spec;
            if (spec != null) {
                ai.preview(spec);
            } else {
                ai.cancelPreview();
            }
        }
    }

    @Override
    public void removed() {
        if (!this.keepPreview && this.previewed != null) {
            JelloAi.get().cancelPreview();
        }

        super.removed();
    }

    private void go(boolean queueIt) {
        JobSpec.GoTo spec = this.spec();
        if (spec == null) {
            return;
        }

        if (AiActions.run(spec, queueIt)) {
            this.keepPreview = false;
            if (queueIt) {
                this.onClose();
            } else {
                this.minecraft.gui.setScreen(null);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ drawing

    @Override
    protected void drawBoard(Ui6Context ui) {
        JelloAi ai = JelloAi.get();
        float x = this.ox + X;
        float y = this.oy + Y;
        AiKit.engineFrame(ui, AiWords.t("ai.goto.title", "Go to"), x, y, W, H);
        this.sources(ui, x, y);
        AiKit.divV(ui, x + 286.0F, y + 24.0F, H - 48.0F);
        if (this.source == Source.PLACE) {
            this.placeList(ui, x, y);
        }

        AiKit.divV(ui, x + 842.0F, y + 24.0F, H - 48.0F);
        this.syncPreview(ai);
        this.preview(ui, ai, x + 868.0F, y);
    }

    private void sources(Ui6Context ui, float x, float y) {
        AiKit.sect(ui, AiWords.t("ai.goto.where", "Where to"), x + 30.0F, y + 30.0F);
        Source[] all = Source.values();
        String[][] words = {
                {AiWords.t("ai.goto.place", "Place"), AiWords.t("ai.goto.place_sub", "Atlas places and waypoints")},
                {AiWords.t("ai.goto.coords", "Coordinates"), AiWords.t("ai.goto.coords_sub", "X, Y and Z, or just X and Z")},
                {AiWords.t("ai.goto.look", "What I look at"), AiWords.t("ai.goto.look_sub", "Up to 256 blocks away")},
                {AiWords.t("ai.goto.map", "Atlas map"), AiWords.t("ai.goto.map_sub", "Pick a spot on the map")},
                {AiWords.t("ai.goto.player", "Player"), AiWords.t("ai.goto.player_sub", "Go to or follow")},
                {AiWords.t("ai.goto.block", "Block"), AiWords.t("ai.goto.block_sub", "Nearest of a type")},
                {AiWords.t("ai.goto.direction", "Direction"), AiWords.t("ai.goto.direction_sub", "N blocks the way I face")}};
        Ui6Canvas c = ui.canvas();
        for (int i = 0; i < all.length; i++) {
            Source s = all[i];
            float rx = x + 18.0F;
            float ry = y + 58.0F + i * 64.0F;
            boolean on = s == this.source;
            Ui6Input.State st = AiKit.row(ui, AiKit.part("source", i), rx, ry, 252.0F, 58.0F, on, true);
            float ix = rx + 12.0F;
            float iy = ry + 18.0F;
            switch (s) {
                case PLACE -> AiIcon.PIN.draw(c, ix, iy, 22.0F, on ? AiLook.accent() : AiLook.muted());
                case COORDS -> AiIcon.CROSSHAIR.draw(c, ix, iy, 22.0F, on ? AiLook.accent() : AiLook.muted());
                case LOOK -> AiIcon.EYE.draw(c, ix, iy, 22.0F, on ? AiLook.accent() : AiLook.muted());
                case MAP -> AiIcon.MAP.draw(c, ix, iy, 22.0F, on ? AiLook.accent() : AiLook.muted());
                case PLAYER -> {
                    if (this.minecraft.player != null) {
                        Heads.draw(c, this.minecraft.player.getUUID(), ix, iy, 22.0F, 4.0F, 0xFFFFFFFF);
                    }
                }
                case BLOCK -> AiKit.item(ui, "minecraft:oak_log", ix - 1.0F, iy - 1.0F, 24.0F);
                case DIRECTION -> AiIcon.NAV.draw(c, ix, iy, 22.0F, on ? AiLook.accent() : AiLook.muted());
            }

            float right = rx + 240.0F;
            if (s == Source.LOOK) {
                float kw = AiKit.keycapWidth(ui, AiKeysText.go());
                AiKit.keycap(ui, AiKeysText.go(), right - kw, ry + 16.0F);
                right -= kw + 8.0F;
            }

            AiKit.textFit(ui, AiLook.ui(), words[i][0], rx + 46.0F, ry + 10.4F, 16.0F, on ? AiLook.accent() : AiLook.ink(), right - rx - 46.0F);
            AiKit.textFit(ui, AiLook.ui(), words[i][1], rx + 46.0F, ry + 31.4F, 12.0F, AiLook.muted(), right - rx - 46.0F);
            if (st.clicked()) {
                if (s == Source.MAP) {
                    AtlasEntry.open();
                } else if (s == Source.PLACE) {
                    this.source = s;
                }
            }
        }

        AiKit.para(ui, AiWords.t("ai.goto.chat", "Also from chat: *.ai goto Village*, *.ai goto 412 −180*, and from the Spotlight."),
                x + 30.0F, y + 520.0F, 232.0F, 12.5F, 18.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 4, AiLook.ui());
    }

    private void placeList(Ui6Context ui, float x, float y) {
        AiKit.field(ui, "search", this.search, x + 312.0F, y + 26.0F, 500.0F, 40.0F,
                AiWords.t("ai.goto.search", "Search places"), AiIcon.SEARCH);
        List<AiPlaces.Place> all = this.places();
        boolean party = all.stream().anyMatch(t -> t.kind() == AiPlaces.PARTY);
        String[] chips = {AiWords.t("ai.goto.all", "All"), AiWords.t("ai.goto.home", "Home"), AiWords.t("ai.goto.portals", "Portals"),
                AiWords.t("ai.goto.deaths", "Deaths"), AiWords.t("ai.goto.party", "Party")};
        float cx = x + 312.0F;
        for (int i = 0; i < chips.length; i++) {
            if (i == 4 && !party) {
                break;
            }

            boolean on = i == this.filter;
            float w = AiKit.chipWidth(ui, chips[i], false, 13.0F);
            Ui6Input.State st = ui.input.widget(AiKit.part("filter", i), cx, y + 80.0F, w, 26.0F, true);
            if (st.hovered() && !on) {
                ui.cursor(CursorTypes.POINTING_HAND);
            }

            AiKit.chip(ui, chips[i], on ? Chip.SOLID : Chip.NEU, false, cx, y + 80.0F);
            if (st.clicked()) {
                this.filter = i;
            }

            cx += w + 8.0F;
        }

        List<AiPlaces.Place> shown = this.shown(all);
        if (this.target == null && !shown.isEmpty()) {
            this.target = shown.getFirst();
        }

        float top = y + 122.0F;
        float height = H - 146.0F;
        if (shown.isEmpty()) {
            String empty = all.isEmpty()
                    ? AiWords.t("ai.goto.no_places", "No places here yet. Add waypoints in the Atlas, or pick Coordinates.")
                    : AiWords.t("ai.goto.no_match", "No place matches.");
            AiKit.para(ui, empty, x + 314.0F, top + 12.0F, 480.0F, 14.0F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 3, AiLook.ui());
            return;
        }

        Ui6Scroll scroll = Ui6Scroll.of(ui, "places");
        float off = scroll.begin(ui, "places", x + 298.0F, top, 532.0F, height, shown.size() * 56.0F + 8.0F);
        Ui6Canvas c = ui.canvas();
        for (int i = 0; i < shown.size(); i++) {
            AiPlaces.Place t = shown.get(i);
            float ry = top + 4.0F + i * 56.0F - off;
            if (ry + 52.0F < top || ry > top + height) {
                continue;
            }

            boolean on = t.equals(this.target);
            Ui6Input.State st = AiKit.row(ui, AiKit.part("place", i), x + 302.0F, ry, 520.0F, 52.0F, on, true);
            AiIcon.PIN.draw(c, x + 314.0F, ry + 15.0F, 22.0F, t.color());
            String dist = AiWords.distance(W2Services.distanceTo(t.pos(), t.dim(), t.yKnown()));
            float dw = ui.textMiddle(AiLook.ui(), dist, x + 810.0F, ry + 26.0F, 14.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
            float tw = 810.0F - 346.0F - dw - 16.0F;
            AiKit.textFit(ui, AiLook.ui(), t.name(), x + 346.0F, ry + 7.2F, 16.0F, AiLook.ink(), tw);
            AiKit.textFit(ui, AiLook.ui(), AiWords.dimension(t.dim()) + " · " + AiWords.coords(t.pos(), t.yKnown()),
                    x + 346.0F, ry + 28.2F, 12.0F, AiLook.muted(), tw);
            if (st.clicked()) {
                this.target = t;
            }

            if (st.doubleClicked()) {
                this.target = t;
                this.go(this.queue || shift());
            }
        }

        scroll.end(ui);
    }

    private void preview(Ui6Context ui, JelloAi ai, float x, float y) {
        AiPlaces.Place t = this.target;
        if (t == null) {
            AiKit.para(ui, AiWords.t("ai.goto.pick", "Pick a place to see the route."), x, y + 34.0F, 600.0F, 15.0F, 22.0F,
                    AiLook.muted(), Ui6Canvas.Align.LEFT, 2);
            return;
        }

        RouteView route = ai.previewRoute();
        boolean mine = this.previewed != null && route.goal() != null || route.state() != RouteView.State.NONE;
        RouteView.State state = mine ? route.state() : RouteView.State.PLANNING;
        float nameW = AiKit.textFit(ui, AiLook.medium(), t.name(), x, y + 28.0F, AiLook.h2(), AiLook.ink(), 440.0F);
        String chip;
        Chip kind;
        switch (state) {
            case READY -> {
                chip = AiWords.t("ai.goto.ready", "Route ready");
                kind = Chip.OK;
            }
            case FAILED -> {
                chip = AiWords.t("ai.goto.failed", "No route");
                kind = Chip.BAD;
            }
            default -> {
                chip = AiWords.t("ai.goto.planning", "Planning");
                kind = Chip.NEU;
            }
        }

        AiKit.chip(ui, chip, kind, true, x + nameW + 10.0F, y + 28.0F + AiLook.h2() * 0.6F - 13.0F);

        BlockPos player = W2Services.inWorld() ? W2Services.playerPos() : null;
        List<AiMap.Label> labels = new ArrayList<>();
        List<BlockPos> path = state == RouteView.State.READY ? route.path() : List.of();
        if (path.size() > 8 && route.etaTicks() > 0) {
            labels.add(new AiMap.Label(path.get(path.size() / 2), AiWords.clock(Math.round(route.etaTicks() * 0.5 * 50.0))));
            labels.add(new AiMap.Label(path.get(path.size() * 86 / 100), AiWords.clock(Math.round(route.etaTicks() * 0.86 * 50.0))));
        }

        AiMap.draw(ui, x, y + 74.0F, 624.0F, 290.0F, new AiMap.Layers(path, state == RouteView.State.READY ? route.rough() : List.of(),
                List.of(), player, t.pos(), t.color(), labels));

        boolean ready = state == RouteView.State.READY;
        String dash = "—";
        String[][] facts = {
                {AiWords.t("ai.goto.distance", "Distance"), ready ? AiWords.distance(route.distance()) : dash},
                {AiWords.t("ai.goto.time", "Time"), ready && route.etaTicks() > 0 ? AiWords.t("ai.goto.about", "about {0}", AiWords.eta(Math.round(route.etaTicks()))) : dash},
                {AiWords.t("ai.goto.climb", "Climb"), ready ? AiWords.t("ai.goto.blocks", "{0} blocks", route.climb()) : dash},
                {AiWords.t("ai.goto.to_break", "To break"), ready ? this.breakWords(route.toBreak()) : dash},
                {AiWords.t("ai.goto.to_place", "To place"), ready ? AiWords.num(route.toPlace().size()) : dash}};
        for (int i = 0; i < facts.length; i++) {
            float fx = x + i * 126.0F;
            AiKit.text(ui, AiLook.ui(), facts[i][0], fx, y + 382.0F, 13.0F, AiLook.muted());
            AiKit.textFit(ui, AiLook.medium(), facts[i][1], fx, y + 400.0F, 19.0F, AiLook.ink(), 120.0F);
        }

        String note = switch (state) {
            case READY -> this.noteFor(route);
            case FAILED -> route.failure() != null ? route.failure() : AiWords.t("ai.goto.no_way", "Jello AI found no way there.");
            default -> AiWords.t("ai.goto.planning_note", "Planning the route on your device…");
        };
        AiKit.textFit(ui, AiLook.ui(), note, x, y + 440.0F, 13.0F, AiLook.muted(), 624.0F);

        // options
        float oy = y + 478.0F;
        this.optionRow(ui, x, oy, AiWords.t("ai.goto.how_close", "How close"),
                AiWords.t("ai.goto.how_close_sub", "Exact block, within 2 blocks, or the column at any height"));
        String[] how = {AiWords.t("ai.goto.exact", "Exact"), AiWords.t("ai.goto.within", "Within 2"), AiWords.t("ai.goto.column", "Column")};
        int on = t.yKnown() ? this.precision.ordinal() : 2;
        float sw = AiKit.segWidth(ui, how, 14.0F);
        int picked = AiKit.seg(ui, "precision", x + 624.0F - sw, oy + 4.0F, how, on, 14.0F, t.yKnown());
        if (picked != on) {
            this.precision = JobSpec.Precision.values()[picked];
        }

        this.optionRow(ui, x, oy + 54.0F, AiWords.t("ai.goto.walk_only", "Walk only"),
                AiWords.t("ai.goto.walk_only_sub", "Never break or place blocks on this trip"));
        this.walkOnly = AiKit.toggle(ui, "walk_only", x + 624.0F - 46.0F, oy + 54.0F + 8.5F, this.walkOnly, true);
        this.optionRow(ui, x, oy + 108.0F, AiWords.t("ai.goto.water", "Keep out of water"),
                AiWords.t("ai.goto.water_sub", "Swims only when there is no other way"));
        this.avoidWater = AiKit.toggle(ui, "water", x + 624.0F - 46.0F, oy + 108.0F + 8.5F, this.avoidWater, true);

        // buttons
        float by = y + H - 70.0F;
        AiKit.Flow flow = new AiKit.Flow(x, by, 10.0F);
        if (flow.button(ui, "preview", Btn.SEC, AiWords.t("ai.goto.preview", "Preview in world"), AiIcon.EYE)) {
            this.keepPreview = true;
            this.minecraft.gui.setScreen(null);
        }

        String second = this.queue ? AiWords.t("ai.goto.go_now", "Go now") : AiWords.t("ai.goto.add_queue", "Add to queue");
        if (flow.button(ui, "second", Btn.SEC, second, this.queue ? AiIcon.NAV : AiIcon.PLUS)) {
            this.go(!this.queue);
        }

        String main = this.queue ? AiWords.t("ai.goto.add_queue", "Add to queue") : AiWords.t("ai.goto.go", "Go");
        AiIcon mainIcon = this.queue ? AiIcon.PLUS : AiIcon.NAV;
        float mw = AiKit.buttonWidth(ui, Btn.PRI, main, mainIcon, false, 34.0F);
        if (AiKit.button(ui, "go", x + 624.0F - mw, by, Btn.PRI, main, mainIcon, false, true, 34.0F)) {
            this.go(this.queue);
        }
    }

    private void optionRow(Ui6Context ui, float x, float y, String title, String sub) {
        AiKit.text(ui, AiLook.ui(), title, x, y + 3.0F, 16.0F, AiLook.ink());
        AiKit.textFit(ui, AiLook.ui(), sub, x, y + 23.0F, 12.5F, AiLook.muted(), 380.0F);
    }

    /** "2 leaves", "1 stone", "3 blocks". */
    private String breakWords(List<BlockPos> blocks) {
        if (blocks.isEmpty()) {
            return "0";
        }

        String name = null;
        if (this.minecraft.level != null) {
            for (BlockPos p : blocks) {
                String n = this.minecraft.level.getBlockState(p).getBlock().getName().getString();
                if (name == null) {
                    name = n;
                } else if (!name.equals(n)) {
                    name = null;
                    break;
                }
            }
        }

        int n = blocks.size();
        if (name == null || name.isEmpty() || name.equals("Air")) {
            return AiWords.t("ai.goto.n_blocks", "{0} blocks", n);
        }

        String word = name.replaceAll("^Oak |^Birch |^Spruce |^Jungle |^Acacia |^Dark Oak |^Cherry |^Mangrove ", "");
        return n + " " + (n == 1 || word.endsWith("s") || word.equals("Snow") ? word : AiWords.plural(word)).toLowerCase(Locale.ROOT);
    }

    private String noteFor(RouteView route) {
        List<String> parts = new ArrayList<>();
        parts.add(AiWords.t("ai.goto.planned", "Planned on your device in {0} s", String.format(Locale.ROOT, "%.2f", route.planMillis() / 1000.0)));
        if (route.note() != null && !route.note().isBlank()) {
            String n = route.note().strip();
            return parts.getFirst() + ". " + capitalize(n) + (n.endsWith(".") ? "" : ".");
        }

        parts.add(route.maxDrop() > 0 ? AiWords.t("ai.goto.drops", "no drops over {0} blocks", route.maxDrop())
                : AiWords.t("ai.goto.no_drops", "no drops"));
        parts.add(route.lavaNear() ? AiWords.t("ai.goto.lava_near", "passes near lava") : AiWords.t("ai.goto.no_lava", "no lava within 4"));
        if (route.swims()) {
            parts.add(AiWords.t("ai.goto.swims", "swims a short way"));
        }

        return parts.getFirst() + ". " + capitalize(String.join("; ", parts.subList(1, parts.size()))) + ".";
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }
}
