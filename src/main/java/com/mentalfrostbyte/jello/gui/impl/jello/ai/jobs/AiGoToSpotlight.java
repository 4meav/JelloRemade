package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.FlightEstimate;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Known;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.atlas.hud.party.Heads;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiRouteMap;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiTerrainMap;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.ui6.Ui6SpotlightScreen;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Spotlight Go to (round 2 boards {@code r2-g7} and {@code r2-g8}): the Spotlight's pill with a Go to chip; typing
 * searches places, blocks, players and coordinates together, grouped, and the selected place, block or flight gets a
 * route card with a small map in the path look (coordinates, players and Jello Legit don't: g8). No screen behind it: the quick way, planned as Go to plans (150 ms after the selection
 * last moved). Backspace on an empty field goes back to the Spotlight; Tab narrows to one kind of result.
 */
public final class AiGoToSpotlight extends Ui6Screen {
    private static final float FX = 560.0F;
    private static final float FY = 250.0F;
    private static final float FW = 800.0F;
    private static final float FH = 64.0F;
    private static final float RY = 326.0F;
    private static final float RW = 470.0F;
    private static final float CX = 1046.0F;
    private static final float CW = 314.0F;
    private static final float MAP_H = 210.0F;
    private static final float ROW = 58.0F;
    private static final String FIELD = "goto_spot_field";
    private static final long DEBOUNCE_MS = 150L;

    enum Scope { ALL, PLACES, PLAYERS, BLOCKS }

    enum Act { GO, FLY, SAVE, FOLLOW, TELL }

    /** A result: its group, words, what it shows on the left, and what Enter does. */
    record Row(String group, String title, String sub, String right, int color, @Nullable String item, @Nullable UUID head,
               @Nullable AiIcon icon, AiGoToScreen.@Nullable Target target, Act act) {
    }

    private final Ui6TextModel field = new Ui6TextModel().maxLength(64);
    private final AiTerrainMap map = new AiTerrainMap();
    private Scope scope = Scope.ALL;
    private List<Row> rows = List.of();
    private String built = "\u0000";
    private long builtAt;
    private int selected;
    private boolean navigated;
    private @Nullable JobSpec wanted;
    private long wantedAt;
    private @Nullable JobSpec previewed;
    private boolean keepPreview;
    private @Nullable String refusal;
    private float ox;
    private float oy;

    public AiGoToSpotlight(String typed) {
        super(Component.literal("Go to"));
        this.field.setText(typed);
    }

    @Override
    protected float density() {
        return Math.min(1.0F, Math.min(Ui6Scale.logicalWidth() / AiKit.BOARD_W, Ui6Scale.logicalHeight() / AiKit.BOARD_H));
    }

    // ------------------------------------------------------------------------------------------------ results

    private List<Row> build(String typed) {
        JelloAi ai = JelloAi.get();
        String q = typed.strip();
        boolean legit = ai.legit();
        boolean fly = AiGoToScreen.flyReady() && !legit;
        List<Row> out = new ArrayList<>();
        if (q.isEmpty()) {
            List<BlockPos> seen = new ArrayList<>();
            for (JobSpec.GoTo g : recentTrips(2)) {
                AiPlaces.Place p = placeAt(g);
                seen.add(g.pos());
                out.add(p != null ? this.placeRow(AiWords.t("ai.spot.recent", "Recent"), p, legit)
                        : new Row(AiWords.t("ai.spot.recent", "Recent"), AiWords.coords(g.pos(), g.yKnown()),
                        AiWords.t("ai.goto.coordinates", "Coordinates") + when(g), distance(g.pos(), g.dimension(), g.yKnown()), 0,
                        null, null, AiIcon.CLOCK, target(AiWords.coords(g.pos(), g.yKnown()), g.pos(), g.dimension(), g.yKnown()), Act.GO));
            }

            for (AiPlaces.Place p : GoToSources.places("")) {
                if (out.size() >= 3) {
                    break;
                }

                if (!seen.contains(p.pos()) && W2Services.distanceTo(p.pos(), p.dim(), p.yKnown()) < 300.0) {
                    out.add(this.placeRow(AiWords.t("ai.spot.near_you", "Near you"), p, legit));
                }
            }

            return out;
        }

        GoToParse.Coords c = GoToParse.coords(q);
        if (c != null) {
            String group = AiWords.t("ai.goto.coordinates", "Coordinates");
            ResourceKey<Level> dim = W2Services.inWorld() ? W2Services.playerDimension() : Level.OVERWORLD;
            BlockPos pos = new BlockPos(c.x(), c.y() == null ? 64 : c.y(), c.z());
            String words = (c.x() + " " + (c.y() == null ? "" : c.y() + " ") + c.z()).replace("-", "−");
            AiGoToScreen.Target t = target(words, pos, dim, c.y() != null);
            String away = distance(pos, dim, c.y() != null);
            out.add(new Row(group, legit ? AiWords.t("ai.spot.guide_to", "Guide me to {0}", words) : AiWords.t("ai.spot.go_to", "Go to {0}", words),
                    AiWords.dimension(dim) + " · " + away + " · " + AiWords.t("ai.spot.on_foot", "{0} on foot",
                            AiWords.clock(Math.round(W2Services.distanceTo(pos, dim, c.y() != null) / 4.3 * 1000.0))),
                    "", 0, null, null, AiIcon.CROSSHAIR, t, Act.GO));
            if (fly) {
                FlightEstimate e = ElytraFlight.get().estimate(pos, c.y() != null, dim);
                out.add(new Row(group, AiWords.t("ai.spot.fly_to", "Fly to {0}", words), flyWords(e), "", 0, "minecraft:elytra", null, null,
                        t, Act.FLY));
            }

            if (!legit) {
                out.add(new Row(group, AiWords.t("ai.spot.save", "Save as a place"), AiWords.t("ai.spot.save_sub", "Adds an Atlas place"), "", 0,
                        null, null, AiIcon.PIN, t, Act.SAVE));
            }

            return out;
        }

        String f = q.toLowerCase(Locale.ROOT);
        AiPlaces.Place firstPlace = null;
        if (this.scope == Scope.ALL || this.scope == Scope.PLACES) {
            int n = 0;
            for (AiPlaces.Place p : GoToSources.places(f)) {
                if (n++ >= 3) {
                    break;
                }

                if (firstPlace == null) {
                    firstPlace = p;
                }

                out.add(this.placeRow(AiWords.t("ai.spot.places", "Places"), p, legit));
            }
        }

        if (legit) {
            return out;
        }

        if ((this.scope == Scope.ALL || this.scope == Scope.BLOCKS) && f.length() >= 2) {
            int n = 0;
            for (String id : GoToSources.blocks(f)) {
                if (n++ >= 3) {
                    break;
                }

                Known k = ai.known(id);
                String name = AiKit.itemName(id);
                ResourceKey<Level> dim = W2Services.inWorld() ? W2Services.playerDimension() : Level.OVERWORLD;
                AiGoToScreen.Target t = new AiGoToScreen.Target(name, k.nearest(), dim, true, GoToSources.TEAL, GoToSources.knownWords(k),
                        new JobSpec.GoToBlock(id, name, false));
                out.add(new Row(AiWords.t("ai.spot.blocks", "Blocks"), name, AiWords.t("ai.spot.nearest", "Nearest · {0}",
                        GoToSources.knownWords(k)), k.nearest() == null ? "" : AiWords.distance(k.distance()), 0,
                        id.equals("minecraft:water") ? "minecraft:water_bucket" : id, null, null, t, Act.GO));
            }
        }

        if (this.scope == Scope.ALL || this.scope == Scope.PLAYERS) {
            int n = 0;
            for (GoToSources.Person p : GoToSources.players(f)) {
                if (n++ >= 3) {
                    break;
                }

                String group = AiWords.t("ai.spot.players", "Players");
                AiGoToScreen.Target t = p.pos() == null ? null : new AiGoToScreen.Target(p.name(), p.pos(), p.dim(), true,
                        AiLook.accent(), p.sub(), null);
                String away = p.pos() == null ? "—" : (p.inSight() ? "" : "~") + AiWords.distance(W2Services.distanceTo(p.pos(), p.dim(), true));
                out.add(new Row(group, p.name(), AiWords.t("ai.spot.player_sub", "Player · {0}", AiWords.lowerFirst(p.sub())), away, 0, null,
                        p.id(), null, t, Act.GO));
                if (n == 1 && p.inSight()) {
                    AiGoToScreen.Target follow = new AiGoToScreen.Target(p.name(), p.pos(), p.dim(), true, AiLook.accent(), p.sub(),
                            new JobSpec.Follow(p.name(), false, 3, p.name()));
                    out.add(new Row(group, AiWords.t("ai.spot.follow", "Follow {0}", p.name()), AiWords.t("ai.spot.keep", "Keep {0} m away", 3), "",
                            0, null, p.id(), null, follow, Act.FOLLOW));
                }
            }
        }

        if (this.scope == Scope.ALL && fly && firstPlace != null
                && (!W2Services.inWorld() || firstPlace.dim().equals(W2Services.playerDimension()))) {
            FlightEstimate e = ElytraFlight.get().estimate(firstPlace.pos(), firstPlace.yKnown(), firstPlace.dim());
            out.add(new Row(AiWords.t("ai.spot.do", "Do"), AiWords.t("ai.spot.fly_to", "Fly to {0}", firstPlace.name()),
                    AiWords.t("ai.spot.elytra_worn", "Elytra worn · {0}", flyWords(e)),
                    distance(firstPlace.pos(), firstPlace.dim(), firstPlace.yKnown()), 0, "minecraft:elytra", null, null,
                    GoToSources.place(firstPlace), Act.FLY));
        }

        // g7/g9: "Tell Jello: “…”" hands the words to Tell Jello, last of the Do rows; not for coordinates (g8)
        if (this.scope == Scope.ALL && !legit && GoToParse.coords(q) == null && tellReady(ai)) {
            out.add(new Row(AiWords.t("ai.spot.do", "Do"), AiWords.t("ai.spot.tell", "Tell Jello: “{0}”", q), "", "", 0, null, null, null,
                    null, Act.TELL));
        }

        return out;
    }

    /** Tell Jello can take the words now: Jello AI takes jobs, and Tell Jello is on, set up and idle. */
    private static boolean tellReady(JelloAi ai) {
        return ai.available() && TellJello.get().state() == TellJello.State.READY;
    }

    private Row placeRow(String group, AiPlaces.Place p, boolean legit) {
        double d = W2Services.distanceTo(p.pos(), p.dim(), p.yKnown());
        String foot = AiWords.t("ai.spot.on_foot", "{0} on foot", AiWords.clock(Math.round(d / 4.3 * 1000.0)));
        String sub = legit ? AiWords.t("ai.spot.you_walk", "You walk · {0}", foot) : AiWords.dimension(p.dim()) + " · " + foot;
        return new Row(group, legit ? AiWords.t("ai.spot.guide_to", "Guide me to {0}", p.name()) : p.name(), sub, AiWords.distance(d),
                p.color(), null, null, null, GoToSources.place(p), Act.GO);
    }

    private static String flyWords(FlightEstimate e) {
        return e.canFly() ? AiWords.t("ai.goto.fly_row", "{0} in the air · {1} rockets", AiWords.clock(e.airSeconds() * 1000L), e.rocketsNeeded())
                : e.refusal() != null ? e.refusal() : "";
    }

    private static AiGoToScreen.Target target(String label, BlockPos pos, ResourceKey<Level> dim, boolean yKnown) {
        return new AiGoToScreen.Target(label, pos, dim, yKnown, AiLook.accent(),
                AiWords.t("ai.goto.coordinates", "Coordinates") + " · " + AiWords.dimension(dim), null);
    }

    private static String distance(BlockPos pos, ResourceKey<Level> dim, boolean yKnown) {
        return AiWords.distance(W2Services.distanceTo(pos, dim, yKnown));
    }

    private static List<JobSpec.GoTo> recentTrips(int n) {
        List<JobSpec.GoTo> out = new ArrayList<>();
        List<JobRecord> history = JelloAi.get().history();
        for (int i = history.size() - 1; i >= 0 && out.size() < n; i--) {
            if (history.get(i).spec() instanceof JobSpec.GoTo g && out.stream().noneMatch(o -> o.pos().equals(g.pos()))) {
                out.add(g);
            }
        }

        return out;
    }

    private static AiPlaces.@Nullable Place placeAt(JobSpec.GoTo g) {
        for (AiPlaces.Place p : AiPlaces.all()) {
            if (p.dim().equals(g.dimension()) && p.pos().distManhattan(g.pos()) <= 3) {
                return p;
            }
        }

        return null;
    }

    private static String when(JobSpec.GoTo g) {
        for (JobRecord rec : JelloAi.get().history()) {
            if (rec.spec().equals(g)) {
                return " · " + AiWords.when(rec.endedAtMs());
            }
        }

        return "";
    }

    // ------------------------------------------------------------------------------------------------ the plan

    private @Nullable Row selectedRow() {
        return this.selected >= 0 && this.selected < this.rows.size() ? this.rows.get(this.selected) : null;
    }

    private static @Nullable JobSpec spec(@Nullable Row row) {
        if (row == null || row.target() == null || row.act() == Act.SAVE) {
            return null;
        }

        AiGoToScreen.Target t = row.target();
        if (t.job() != null) {
            return t.job();
        }

        if (t.pos() == null) {
            return null;
        }

        JelloAi ai = JelloAi.get();
        boolean walkOnly = ai.legit() || !ai.settings().breakBlocks();
        return new JobSpec.GoTo(t.pos(), t.dim(), t.yKnown(), t.label(), t.yKnown() ? JobSpec.Precision.EXACT : JobSpec.Precision.COLUMN,
                0, walkOnly, true);
    }

    private void syncPreview() {
        Row row = this.selectedRow();
        JobSpec spec = row == null || row.act() == Act.FLY ? null : spec(row);
        long now = System.currentTimeMillis();
        if (!Objects.equals(spec, this.wanted)) {
            this.wanted = spec;
            this.wantedAt = now;
        }

        if (!Objects.equals(this.wanted, this.previewed) && now - this.wantedAt >= DEBOUNCE_MS) {
            this.previewed = this.wanted;
            if (this.previewed != null) {
                JelloAi.get().preview(this.previewed);
            } else {
                JelloAi.get().cancelPreview();
            }
        }
    }

    private RouteView route() {
        return this.previewed != null && Objects.equals(this.previewed, this.wanted) ? JelloAi.get().previewRoute() : RouteView.NONE;
    }

    private void act(@Nullable Row row, boolean queue) {
        if (row == null) {
            return;
        }

        AiGoToScreen.Target t = row.target();
        switch (row.act()) {
            case TELL -> TellJello.openWith(this.field.text()); // opens the Hub over this screen, the words typed
            case FLY -> {
                if (t != null && t.pos() != null) {
                    StartResult r = ElytraFlight.get().flyTo(t.pos(), t.yKnown(), t.dim(), t.label());
                    if (r.accepted()) {
                        com.mentalfrostbyte.jello.ai.render.AiToasts.flightStarted(t.label());
                        this.minecraft.gui.setScreen(null);
                    } else {
                        this.refusal = r.reason();
                    }
                }
            }
            case SAVE -> {
                if (t != null && t.pos() != null) {
                    String name = AiWords.t("ai.goto.pin_name", "Pin {0} {1}", t.pos().getX(), t.pos().getZ());
                    W2Services.waypoints().add(Waypoint.create(name, t.pos(), t.dim(), AiLook.accent(), WaypointIcons.PIN, Waypoint.Type.MANUAL));
                    this.built = "\u0000";
                    this.field.setText(name);
                }
            }
            default -> {
                JobSpec spec = spec(row);
                if (spec != null && AiActions.run(spec, queue)) {
                    this.keepPreview = false;
                    this.minecraft.gui.setScreen(null);
                }
            }
        }
    }

    /** Tell Jello's four-pointed sparkle, 14 across. */
    private static void sparkle(Ui6Canvas c, float cx, float cy, int color) {
        c.triangle(cx, cy - 7.0F, cx + 2.0F, cy, cx - 2.0F, cy, 0.0F, color);
        c.triangle(cx, cy + 7.0F, cx - 2.0F, cy, cx + 2.0F, cy, 0.0F, color);
        c.triangle(cx - 7.0F, cy, cx, cy - 2.0F, cx, cy + 2.0F, 0.0F, color);
        c.triangle(cx + 7.0F, cy, cx, cy + 2.0F, cx, cy - 2.0F, 0.0F, color);
    }

    private void previewInWorld() {
        if (this.previewed != null) {
            this.keepPreview = true;
            this.minecraft.gui.setScreen(null);
        }
    }

    @Override
    public void removed() {
        if (!this.keepPreview && this.previewed != null) {
            JelloAi.get().cancelPreview();
        }

        this.map.close();
        super.removed();
    }

    // ------------------------------------------------------------------------------------------------ keys

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        switch (key) {
            case InputConstants.KEY_ESCAPE -> {
                this.minecraft.gui.setScreen(null);
                return true;
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                this.act(this.selectedRow(), event.hasShiftDown() && !JelloAi.get().legit());
                return true;
            }
            case InputConstants.KEY_UP, InputConstants.KEY_DOWN -> {
                if (!this.rows.isEmpty()) {
                    this.selected = Math.floorMod(this.selected + (key == InputConstants.KEY_UP ? -1 : 1), this.rows.size());
                    this.navigated = true;
                }

                return true;
            }
            case InputConstants.KEY_TAB -> {
                Scope[] all = Scope.values();
                this.scope = all[Math.floorMod(this.scope.ordinal() + (event.hasShiftDown() ? -1 : 1), all.length)];
                this.built = "\u0000";
                return true;
            }
            case InputConstants.KEY_BACKSPACE -> {
                if (this.field.text().isEmpty()) {
                    Ui6SpotlightScreen back = new Ui6SpotlightScreen();
                    this.minecraft.gui.setScreen(back);
                    return true;
                }
            }
            case InputConstants.KEY_P -> {
                if (this.navigated) {
                    this.previewInWorld();
                    return true;
                }
            }
            case InputConstants.KEY_M -> {
                if (this.field.text().isEmpty()) {
                    AiGoToScreen go = new AiGoToScreen(null, false, AiGoToScreen.Source.MAP);
                    this.minecraft.gui.setScreen(go);
                    return true;
                }
            }
            default -> {
            }
        }

        this.navigated = false;
        return super.keyPressed(event);
    }

    // ------------------------------------------------------------------------------------------------ drawing

    @Override
    protected void draw(Ui6Context ui) {
        this.ox = Math.round((ui.width() - AiKit.BOARD_W) * 0.5F);
        this.oy = Math.round((ui.height() - AiKit.BOARD_H) * 0.5F);
        ui.input.focus(FIELD);
        String typed = this.field.text();
        long now = System.currentTimeMillis();
        if (!typed.equals(this.built) || now - this.builtAt > 500L) {
            Row was = this.selectedRow();
            boolean retyped = !typed.equals(this.built);
            this.rows = this.build(typed);
            this.built = typed;
            this.builtAt = now;
            if (retyped) {
                this.selected = 0;
                this.refusal = null;
            } else if (was != null) {
                int keep = this.rows.indexOf(was);
                this.selected = keep >= 0 ? keep : Math.min(this.selected, Math.max(0, this.rows.size() - 1));
            }
        }

        this.syncPreview();
        this.pill(ui, this.ox + FX, this.oy + FY);
        Row sel = this.selectedRow();
        boolean card = !typed.isBlank() && sel != null && sel.target() != null && sel.target().pos() != null && sel.act() != Act.SAVE
                && mapped(sel);
        float rw = card ? RW : FW;
        this.results(ui, this.ox + FX, this.oy + RY, rw, typed.isBlank());
        if (card) {
            this.routeCard(ui, sel, this.ox + CX, this.oy + RY);
        }
    }

    /**
     * Whether a row gets the route card: g7's search does (a place, a block, a flight); g8's states don't (coordinates,
     * a player, and everything in Jello Legit), where the results take the whole width.
     */
    private static boolean mapped(Row row) {
        return !JelloAi.get().legit() && !row.group().equals(AiWords.t("ai.goto.coordinates", "Coordinates"))
                && !row.group().equals(AiWords.t("ai.spot.players", "Players"));
    }

    private void pill(Ui6Context ui, float x, float y) {
        Ui6Canvas c = ui.canvas();
        boolean six = AiLook.six();
        float r = six ? FH / 2.0F : 8.0F;
        c.shadow(x, y, FW, FH, r, AiLook.cardShadow());
        c.roundRect(x, y, FW, FH, r, 0xFFFFFFFF);
        AiIcon.SEARCH.draw(c, x + 24.0F, y + 22.0F, 20.0F, AiLook.muted());
        String chip = switch (this.scope) {
            case PLACES -> AiWords.t("ai.spot.scope_places", "Go to · Places");
            case PLAYERS -> AiWords.t("ai.spot.scope_players", "Go to · Players");
            case BLOCKS -> AiWords.t("ai.spot.scope_blocks", "Go to · Blocks");
            default -> AiWords.t("ai.spot.scope", "Go to");
        };
        float cw = ui.textWidth(AiLook.medium(), chip, 15.0F) + 44.0F;
        float ch = 30.0F;
        c.roundRect(x + 58.0F, y + (FH - ch) / 2.0F, cw, ch, six ? ch / 2.0F : 4.0F, AiLook.accentSoft());
        AiIcon.NAV.draw(c, x + 70.0F, y + FH / 2.0F - 6.5F, 13.0F, AiLook.accent());
        ui.textMiddle(AiLook.medium(), chip, x + 89.0F, y + FH / 2.0F, 15.0F, AiLook.accent());
        String hint = AiWords.t("ai.spot.hint", "Tab: source · Enter: go");
        float hw = ui.textMiddle(AiLook.ui(), hint, x + FW - 22.0F, y + FH / 2.0F, 13.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
        float tx = x + 58.0F + cw + 14.0F;
        Ui6TextField.Bare look = new Ui6TextField.Bare(AiLook.ui(), 22.0F, AiLook.ink(), AiLook.faint(), AiLook.accent(), AiLook.accent(0.25F));
        float tw = x + FW - 40.0F - hw - tx;
        Ui6TextField.bareInput(ui, FIELD, this.field, tx, y, tw, FH, look);
        Ui6TextField.bareDraw(ui, FIELD, this.field, tx, y, tw, FH,
                AiWords.t("ai.spot.placeholder", "Go to a place, x y z, a player or a block"), look);
    }

    private void results(Ui6Context ui, float x, float y, float w, boolean empty) {
        Ui6Canvas c = ui.canvas();
        boolean six = AiLook.six();
        boolean legit = JelloAi.get().legit();
        float h = 14.0F;
        String last = null;
        for (Row row : this.rows) {
            if (!row.group().equals(last)) {
                h += 30.0F;
                last = row.group();
            }

            h += ROW;
        }

        boolean foot = empty || legit;
        if (this.rows.isEmpty()) {
            h += 50.0F;
        }

        if (foot) {
            h += 44.0F;
        }

        h += 12.0F;
        float r = six ? 22.0F : 6.0F;
        c.shadow(x, y, w, h, r, AiLook.cardShadow());
        c.roundRect(x, y, w, h, r, six ? 0xF2EEF0F3 : 0xF5F2F3F4);
        float at = y + 14.0F;
        last = null;
        if (this.rows.isEmpty()) {
            AiKit.text(ui, AiLook.ui(), AiWords.t("ai.spot.nothing", "Nothing here by that name. Type x y z, or press M for the map."),
                    x + 24.0F, at + 14.0F, 14.0F, AiLook.muted());
            at += 50.0F;
        }

        for (int i = 0; i < this.rows.size(); i++) {
            Row row = this.rows.get(i);
            if (!row.group().equals(last)) {
                AiKit.sect(ui, row.group(), x + 24.0F, at + 8.0F);
                at += 30.0F;
                last = row.group();
            }

            this.row(ui, i, row, x + 12.0F, at, w - 24.0F);
            at += ROW;
        }

        if (foot) {
            at += 10.0F;
            if (legit) {
                AiIcon.LOCK.draw(c, x + 24.0F, at + 5.0F, 13.0F, AiLook.muted());
                AiKit.text(ui, AiLook.ui(), AiWords.t("ai.spot.legit_foot", "guide only on this server: no Fly there, no jobs"), x + 44.0F,
                        at + 3.0F, 13.0F, AiLook.muted());
            } else {
                float kx = x + 22.0F;
                kx += AiKit.keycap(ui, "Enter", kx, at) + 8.0F;
                kx += AiKit.text(ui, AiLook.ui(), AiWords.t("ai.spot.k_go", "go ·"), kx, at + 5.0F, 13.0F, AiLook.muted()) + 10.0F;
                kx += AiKit.keycap(ui, "Tab", kx, at) + 8.0F;
                kx += AiKit.text(ui, AiLook.ui(), AiWords.t("ai.spot.k_source", "next source ·"), kx, at + 5.0F, 13.0F, AiLook.muted()) + 10.0F;
                kx += AiKit.keycap(ui, "M", kx, at) + 8.0F;
                AiKit.text(ui, AiLook.ui(), AiWords.t("ai.spot.k_map", "a place on the map instead"), kx, at + 5.0F, 13.0F, AiLook.muted());
            }
        }
    }

    private void row(Ui6Context ui, int i, Row row, float x, float y, float w) {
        Ui6Canvas c = ui.canvas();
        boolean on = i == this.selected;
        Ui6Input.State st = ui.input.widget(AiKit.part("spot_row", i), x, y, w, ROW - 2.0F, true);
        float r = AiLook.six() ? 12.0F : 3.0F;
        if (on) {
            c.roundRect(x, y, w, ROW - 2.0F, r, AiLook.six() ? 0xFFE3EEFC : 0xFFDDE9F7);
        } else if (st.hovered()) {
            c.roundRect(x, y, w, ROW - 2.0F, r, 0x0C000000);
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        float cy = y + (ROW - 2.0F) / 2.0F;
        float lx = x + 12.0F;
        if (row.head() != null) {
            Heads.draw(c, row.head(), lx, cy - 13.0F, 26.0F, 4.0F, 0xFFFFFFFF);
        } else if (row.item() != null) {
            AiKit.item(ui, row.item(), lx, cy - 13.0F, 26.0F);
        } else if (row.act() == Act.TELL) {
            sparkle(c, lx + 9.0F, cy, AiLook.accent());
        } else if (row.icon() != null) {
            row.icon().draw(c, lx + 3.0F, cy - 9.0F, 18.0F, row.icon() == AiIcon.CROSSHAIR ? AiLook.accent() : AiLook.muted());
        } else {
            c.circle(lx + 7.0F, cy, 6.0F, row.color() == 0 ? AiLook.accent() : row.color());
        }

        String right = on && row.right().isEmpty() ? AiWords.t("ai.spot.enter", "Enter")
                : on && row.head() != null && row.act() == Act.GO ? AiWords.t("ai.spot.go_word", "Go to") : row.right();
        float rw = ui.textMiddle(AiLook.ui(), right, x + w - 14.0F, cy, 13.5F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
        float tx = x + 48.0F;
        float tw = w - 48.0F - rw - 26.0F;
        if (row.sub().isEmpty()) { // one line (Tell Jello's row): the title in the middle
            AiKit.textFit(ui, AiLook.ui(), row.title(), tx, cy - 10.0F, 17.0F, AiLook.ink(), tw);
        } else {
            AiKit.textFit(ui, AiLook.ui(), row.title(), tx, y + 8.0F, 17.0F, AiLook.ink(), tw);
            AiKit.textFit(ui, AiLook.ui(), row.sub(), tx, y + 30.0F, 13.0F, AiLook.muted(), tw);
        }
        if (st.clicked()) {
            this.selected = i;
            this.navigated = true;
        }

        if (st.doubleClicked()) {
            this.act(row, false);
        }
    }

    private void routeCard(Ui6Context ui, Row row, float x, float y) {
        Ui6Canvas c = ui.canvas();
        boolean six = AiLook.six();
        AiGoToScreen.Target t = Objects.requireNonNull(row.target());
        BlockPos goal = Objects.requireNonNull(t.pos());
        RouteView route = this.route();
        boolean flying = row.act() == Act.FLY;
        float h = 390.0F;
        float r = six ? 22.0F : 6.0F;
        c.shadow(x, y, CW, h, r, AiLook.cardShadow());
        c.roundRect(x, y, CW, h, r, 0xFFFFFFFF);
        var player = this.minecraft.player;
        if (player != null) {
            double minX = Math.min(player.getX(), goal.getX());
            double maxX = Math.max(player.getX(), goal.getX());
            double minZ = Math.min(player.getZ(), goal.getZ());
            double maxZ = Math.max(player.getZ(), goal.getZ());
            for (BlockPos b : route.path()) {
                minX = Math.min(minX, b.getX());
                maxX = Math.max(maxX, b.getX());
                minZ = Math.min(minZ, b.getZ());
                maxZ = Math.max(maxZ, b.getZ());
            }

            this.map.release();
            this.map.frame(minX, minZ, maxX, maxZ, x + 16.0F, y + 16.0F, CW - 32.0F, MAP_H - 32.0F);
        }

        this.map.draw(ui, "spot_map", x, y, CW, MAP_H + r, r, t.dim(), List.of(), false);
        c.rect(x, y + MAP_H, CW, r, 0xFFFFFFFF);
        c.push();
        c.clip(x, y, CW, MAP_H);
        if (flying && player != null) {
            FlightEstimate e = ElytraFlight.get().estimate(goal, t.yKnown(), t.dim());
            AiRouteMap.flight(ui, this.map, player.getX(), player.getZ(), goal.getX() + 0.5, goal.getZ() + 0.5, e.roughRocketPoints(),
                    x, y, CW, MAP_H);
        } else if (route.state() != RouteView.State.NONE) {
            AiRouteMap.route(ui, this.map, route, x, y, CW, MAP_H, 0.8F);
        }

        AiTerrainMap.pinAt(c, this.map.sx(goal.getX() + 0.5), this.map.sy(goal.getZ() + 0.5), t.color(), 0.85F);
        c.pop();
        float ix = x + 16.0F;
        float iw = CW - 32.0F;
        AiKit.textFit(ui, AiLook.ui(), t.label(), ix, y + 222.0F, 19.0F, AiLook.ink(), iw);
        String facts;
        if (flying) {
            FlightEstimate e = ElytraFlight.get().estimate(goal, t.yKnown(), t.dim());
            facts = AiWords.distance(e.distance()) + " · " + flyWords(e);
        } else if (route.state() == RouteView.State.READY) {
            List<String> parts = new ArrayList<>();
            parts.add(AiWords.distance(route.distance()));
            if (route.etaTicks() > 0) {
                parts.add(AiWords.clock(Math.round(route.etaTicks() * 50.0)));
            }

            if (!route.toPlace().isEmpty()) {
                parts.add(AiWords.t("ai.spot.n_place", "{0} to place", route.toPlace().size()));
            }

            if (!route.toBreak().isEmpty()) {
                parts.add(AiWords.t("ai.spot.n_break", "{0} to break", route.toBreak().size()));
            }

            facts = String.join(" · ", parts);
        } else if (route.state() == RouteView.State.FAILED) {
            facts = route.failure() != null ? route.failure() : AiWords.t("ai.goto.no_way", "Jello AI found no way there.");
        } else if (route.state() == RouteView.State.NONE && t.job() != null) {
            facts = AiWords.distance(W2Services.distanceTo(goal, t.dim(), t.yKnown())) + " · " + t.meta();
        } else {
            facts = AiWords.t("ai.spot.planning", "{0} · planning…", AiWords.distance(W2Services.distanceTo(goal, t.dim(), t.yKnown())));
        }

        if (this.refusal != null) {
            facts = this.refusal;
        }

        AiKit.textFit(ui, AiLook.ui(), facts, ix, y + 248.0F, 13.0F, this.refusal != null || route.state() == RouteView.State.FAILED
                ? GoToTrip.CORAL : AiLook.muted(), iw);
        if (!flying && route.state() == RouteView.State.READY) {
            GoToTrip.timeline(ui, ix, y + 272.0F, iw, GoToTrip.segments(route));
        } else {
            c.roundRect(ix, y + 272.0F, iw, 5.0F, 2.5F, AiLook.track());
        }

        float by = y + 292.0F;
        boolean legit = JelloAi.get().legit();
        String main = flying ? AiWords.t("ai.goto.fly_there", "Fly there") : legit ? AiWords.t("ai.goto.guide", "Guide me")
                : AiWords.t("ai.goto.go", "Go");
        String look = AiWords.t("ai.spot.preview", "Preview");
        float pw = AiKit.buttonWidth(ui, Btn.SEC, look, AiIcon.EYE, true);
        float gw = flying ? iw : iw - pw - 10.0F;
        if (this.wideButton(ui, "spot_go", ix, by, gw, main)) {
            this.act(row, false);
        }

        if (!flying && AiKit.button(ui, "spot_preview", ix + iw - pw, by, Btn.SEC, look, AiIcon.EYE, true, this.previewed != null)) {
            this.previewInWorld();
        }

        float ky = y + 336.0F;
        String[][] keys = flying ? new String[][]{{"Enter", AiWords.t("ai.goto.fly_there", "Fly there")}}
                : legit ? new String[][]{{"Enter", main}, {"P", look}}
                : new String[][]{{"Enter", AiWords.t("ai.goto.go", "Go")}, {"Shift Enter", AiWords.t("ai.spot.queue", "Queue")},
                {"P", look}};
        float[] kx = legit && !flying ? new float[]{ix, ix + 208.0F} : new float[]{ix, ix + 78.0F, ix + 208.0F};
        for (int k = 0; k < keys.length; k++) {
            AiKit.keycap(ui, keys[k][0], kx[k], ky);
            AiKit.text(ui, AiLook.ui(), keys[k][1], kx[k], ky + 29.0F, 12.5F, AiLook.muted());
        }
    }

    /** The route card's Go: as wide as {@code w}. */
    private boolean wideButton(Ui6Context ui, Object id, float x, float y, float w, String label) {
        Ui6Canvas c = ui.canvas();
        float h = AiKit.buttonHeight(true);
        Ui6Input.State st = ui.input.widget(id, x, y, w, h, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        c.roundRect(x, y, w, h, AiLook.six() ? h / 2.0F : 4.0F, st.hovered() ? AiLook.accent(0.88F) : AiLook.accent());
        ui.textMiddle(AiLook.medium(), label, x + w / 2.0F, y + h / 2.0F, 15.0F, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
        return st.clicked();
    }

    /** From the dev harness: opens with {@code typed}, row {@code row} selected. */
    public static void open(String typed, int row) {
        AiGoToSpotlight s = new AiGoToSpotlight(typed);
        s.selected = row;
        s.built = typed;
        s.rows = s.build(typed);
        s.builtAt = System.currentTimeMillis();
        Minecraft.getInstance().gui.setScreen(s);
    }
}
