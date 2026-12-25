package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.FlightEstimate;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiRouteMap;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiTerrainMap;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Go to, map first (round 2 boards {@code r2-g0…g6}): the Atlas map fills the card; the field, the source chips and
 * what each source offers float on the left; the trip card floats bottom right. Picking anything plans a preview
 * (150 ms after the last change; a new one replaces the last), and the map and card follow it.
 */
public final class AiGoToScreen extends AiScreen {
    static final float X = 260.0F;
    static final float Y = 214.0F;
    static final float W = 1400.0F;
    static final float H = 707.0F;
    static final float PX = 280.0F;
    static final float PY = 234.0F;
    static final float PW = 440.0F;
    static final float PH = 668.0F;
    private static final long DEBOUNCE_MS = 150L;

    public enum Source { PLACE, COORDS, LOOK, PLAYER, BLOCK, DIRECTION, MAP, FLY }

    /**
     * Where to: {@code pos} (null for a block type or a player not in sight), the dimension, a colour for its dot and
     * pin, the small words after its name, and for anything but a spot the job itself ({@link JobSpec.GoToBlock},
     * {@link JobSpec.Follow}, {@link JobSpec.Explore}).
     */
    record Target(String label, @Nullable BlockPos pos, ResourceKey<Level> dim, boolean yKnown, int color, String meta,
                  @Nullable JobSpec job) {
    }

    final boolean queue;
    Source source;
    final Ui6TextModel field = new Ui6TextModel().maxLength(64);
    @Nullable Target target;
    JobSpec.Precision precision = JobSpec.Precision.EXACT;
    boolean walkOnly;
    boolean avoidWater = true;
    final AiTerrainMap map = new AiTerrainMap();
    final GoToSources.State sources = new GoToSources.State();
    private @Nullable JobSpec wanted;
    private long wantedAt;
    private @Nullable JobSpec previewed;
    private boolean keepPreview;
    /** Fly there's Take off choice (r2-g4): from where you stand, or walk to a high spot nearby first. */
    private ElytraFlight.TakeOff takeOff = ElytraFlight.TakeOff.FROM_HERE;
    private @Nullable String refusal;
    private @Nullable Target framedFor;

    public AiGoToScreen(@Nullable Screen parent, boolean queue, Source source) {
        super("Go to", parent);
        this.queue = queue;
        this.source = source == Source.FLY && !flyReady() ? Source.PLACE : source;
        this.walkOnly = !JelloAi.get().settings().breakBlocks() || JelloAi.get().legit();
    }

    /**
     * Dev harness and commands: a place's name selects it; {@code source:coords} and the like pick a source;
     * {@code type:120 64 -340} types into the field.
     */
    public void pick(String what) {
        if (what.startsWith("source:")) {
            String name = what.substring(7).trim().toUpperCase(java.util.Locale.ROOT);
            this.select(Source.valueOf(name));
            return;
        }

        if (what.startsWith("type:")) {
            this.field.setText(what.substring(5));
            return;
        }

        if (what.equals("takeoff:high")) { // Fly there's "Walk to a high spot first"
            this.takeOff = ElytraFlight.TakeOff.HIGH_SPOT_FIRST;
            return;
        }

        for (AiPlaces.Place t : AiPlaces.all()) {
            if (t.name().equalsIgnoreCase(what)) {
                this.select(this.source == Source.FLY ? Source.FLY : Source.PLACE);
                this.target = GoToSources.place(t);
                return;
            }
        }
    }

    /**
     * Filled in from {@code spec} when its spot is a saved place (the place within 3 blocks in its dimension, else the
     * place with its label); otherwise as coordinates.
     */
    public boolean fill(JobSpec.GoTo spec) {
        AiPlaces.Place match = null;
        for (AiPlaces.Place t : AiPlaces.all()) {
            if (t.dim().equals(spec.dimension()) && t.pos().distManhattan(spec.pos()) <= 3) {
                match = t;
                break;
            }

            if (match == null && t.name().equalsIgnoreCase(spec.label())) {
                match = t;
            }
        }

        if (match != null) {
            this.source = Source.PLACE;
            this.target = GoToSources.place(match);
        } else {
            this.source = Source.COORDS;
            BlockPos p = spec.pos();
            this.field.setText(p.getX() + " " + (spec.yKnown() ? p.getY() + " " : "") + p.getZ());
            this.sources.world = spec.dimension();
        }

        this.precision = spec.precision();
        this.walkOnly = spec.walkOnly();
        this.avoidWater = spec.avoidWater();
        return true;
    }

    void select(Source next) {
        if (next == this.source) {
            return;
        }

        this.source = next;
        this.target = null;
        this.field.setText("");
        this.refusal = null;
    }

    float oy() {
        return this.oy;
    }

    Ui6Context context() {
        return this.ui;
    }

    static boolean flyReady() {
        return ElytraFlight.get().ready();
    }

    /** An elytra on, so the card says why Fly there isn't offered. */
    static boolean elytraWorn() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        return mc.player != null && ItemModuleUtil.isUsableElytra(mc.player.getItemBySlot(EquipmentSlot.CHEST));
    }

    // ------------------------------------------------------------------------------------------------ the plan

    /** The job for the target with the card's options. */
    @Nullable JobSpec spec() {
        Target t = this.target;
        if (t == null) {
            return null;
        }

        if (t.job() != null) {
            return t.job() instanceof JobSpec.GoToBlock b ? new JobSpec.GoToBlock(b.blockId(), b.label(), this.walkOnly) : t.job();
        }

        if (t.pos() == null) {
            return null;
        }

        JobSpec.Precision p = t.yKnown() ? this.precision : JobSpec.Precision.COLUMN;
        return new JobSpec.GoTo(t.pos(), t.dim(), t.yKnown(), t.label(), p, p == JobSpec.Precision.NEAR ? 2 : 0,
                this.walkOnly || JelloAi.get().legit(), this.avoidWater);
    }

    /** Plans again 150 ms after the job last changed; a new preview replaces the last. */
    private void syncPreview(JelloAi ai) {
        JobSpec spec = this.source == Source.FLY ? null : this.spec();
        long now = System.currentTimeMillis();
        if (!Objects.equals(spec, this.wanted)) {
            this.wanted = spec;
            this.wantedAt = now;
        }

        if (!Objects.equals(this.wanted, this.previewed) && now - this.wantedAt >= DEBOUNCE_MS) {
            this.previewed = this.wanted;
            if (this.previewed != null) {
                ai.preview(this.previewed);
            } else {
                ai.cancelPreview();
            }
        }
    }

    /** The preview, when it is this screen's (not one left from somewhere else). */
    RouteView route(JelloAi ai) {
        return this.previewed != null && Objects.equals(this.previewed, this.wanted) ? ai.previewRoute() : RouteView.NONE;
    }

    @Override
    public void removed() {
        if (!this.keepPreview && this.previewed != null) {
            JelloAi.get().cancelPreview();
        }

        this.map.close();
        super.removed();
    }

    void go(boolean queueIt) {
        if (this.source == Source.FLY) {
            this.fly(queueIt);
            return;
        }

        JobSpec spec = this.spec();
        if (spec != null && AiActions.run(spec, queueIt)) {
            this.keepPreview = false;
            if (queueIt) {
                this.onClose();
            } else {
                this.minecraft.gui.setScreen(null);
            }
        }
    }

    void previewInWorld() {
        if (this.source == Source.FLY) {
            this.previewFlight();
            return;
        }

        if (this.previewed != null) {
            this.keepPreview = true;
            this.minecraft.gui.setScreen(null);
        }
    }

    /** The flight Fly there would start: the target, with the Take off choice. */
    private JobSpec.@Nullable Fly flySpec() {
        Target t = this.target;
        return t == null || t.pos() == null ? null : new JobSpec.Fly(t.pos(), t.dim(), t.yKnown(), t.label(), this.takeOff);
    }

    /**
     * Fly there's Preview in world (r2-g4): Jello AI previews the flight (the autopilot draws it in the sky, Jello AI the
     * walk to a high take-off spot), and the Preview bar under it flies (Enter), queues (Shift Enter) or cancels (Esc).
     */
    void previewFlight() {
        JobSpec.Fly f = this.flySpec();
        if (f == null || !ElytraFlight.get().estimate(f.pos(), f.yKnown(), f.dimension(), f.takeOff()).canFly()) {
            return;
        }

        JelloAi.get().preview(f);
        this.keepPreview = true;
        this.minecraft.gui.setScreen(null);
    }

    /** Fly there as a Jello AI job (it walks to a high spot first when asked), so the queue and history see it. */
    void fly(boolean queueIt) {
        JobSpec.Fly f = this.flySpec();
        if (f != null && AiActions.run(f, queueIt && !JelloAi.get().legit())) {
            if (queueIt) {
                this.onClose();
            } else {
                this.minecraft.gui.setScreen(null);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ keys

    @Override
    public boolean keyPressed(KeyEvent event) {
        boolean typing = GoToSources.FIELD.equals(this.ui.input.focus());
        int key = event.key();
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            this.go(this.queue != (event.hasShiftDown() && !JelloAi.get().legit())); // Jello Legit has no queue
            return true;
        }

        if (key == InputConstants.KEY_TAB) {
            Source[] all = Source.values();
            int i = this.source.ordinal();
            do {
                i = Math.floorMod(i + (event.hasShiftDown() ? -1 : 1), all.length);
            } while (all[i] == Source.FLY && !flyReady());
            this.select(all[i]);
            return true;
        }

        if (!typing && key == InputConstants.KEY_SLASH) {
            this.ui.input.focus(GoToSources.FIELD);
            return true;
        }

        if (this.source == Source.DIRECTION && (!typing || this.field.text().isEmpty())
                && (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT)) {
            int step = event.hasShiftDown() ? 1 : 5;
            GoToSources.turn(this, key == InputConstants.KEY_LEFT ? -step : step);
            return true;
        }

        if (!typing && key == InputConstants.KEY_P) {
            this.previewInWorld();
            return true;
        }

        return super.keyPressed(event);
    }

    // ------------------------------------------------------------------------------------------------ drawing

    @Override
    public HubPage hubPage() {
        return HubPage.JOBS;
    }

    @Override
    public String hubTitle() {
        return AiWords.t("ai.goto.title", "Go to");
    }

    @Override
    protected Board board() {
        return new Board(X, Y, W, H);
    }

    @Override
    protected void drawBoard(Ui6Context ui) {
        JelloAi ai = JelloAi.get();
        float x = this.ox + X;
        float y = this.oy + Y;
        if (this.source == Source.FLY && !flyReady()) {
            this.select(Source.PLACE);
        }

        AiKit.title(ui, AiWords.t("ai.goto.title", "Go to"), x, y - 80.0F);
        if (flyReady() && !AiKit.paged()) {
            float center = y - 58.0F + 12.0F;
            float at = x + W - ui.textMiddle(AiLook.light(), AiWords.t("ai.goto.fly_on", "· elytra worn, so Fly there is on"), x + W,
                    center, 20.0F, AiLook.onWorld(0.78F), Ui6Canvas.Align.RIGHT) - 10.0F;
            ui.textMiddle(AiLook.medium(), "Jello AI", at, center, 20.0F, 0xFFFFFFFF, Ui6Canvas.Align.RIGHT);
        } else {
            AiKit.engineLabel(ui, x + W, y - 58.0F);
        }

        // the left panel works out the target first, so the map and card draw this frame's
        GoToSources.prepare(this, ai);
        this.syncPreview(ai);
        RouteView route = this.route(ai);
        Target t = this.target;
        ResourceKey<Level> dim = t != null ? t.dim() : W2Services.inWorld() ? W2Services.playerDimension() : Level.OVERWORLD;
        float radius = AiLook.six() ? 24.0F : 8.0F;
        ui.canvas().shadow(x, y, W, H, radius, AiLook.cardShadow());
        this.map.grabbable(GoToSources.dropped(this));
        BlockPos clicked = this.map.draw(ui, "map", x, y, W, H, radius, dim, GoToSources.pins(this), true);
        if (clicked != null) {
            GoToSources.mapClicked(this, clicked);
        }

        float tripH = this.tripHeight(ai, route);
        float tripX = x + W - 20.0F - GoToTrip.W;
        float tripY = y + H - 16.0F - tripH;
        this.frameMap(x, y, route, tripY);
        if (this.source == Source.FLY && t != null && t.pos() != null && W2Services.inWorld()) {
            FlightEstimate e = ElytraFlight.get().estimate(t.pos(), t.yKnown(), t.dim());
            var player = this.minecraft.player;
            if (player != null) {
                AiRouteMap.flight(ui, this.map, player.getX(), player.getZ(), t.pos().getX() + 0.5, t.pos().getZ() + 0.5,
                        e.roughRocketPoints(), x, y, W, H);
            }
        } else if (route.state() != RouteView.State.NONE) {
            AiRouteMap.route(ui, this.map, route, x, y, W, H, 1.0F);
        }

        GoToSources.overlay(this, ui, x, y);
        if (t != null && t.pos() != null) {
            String sub = this.source == Source.FLY ? AiWords.t("ai.goto.in_air", "{0} in the air",
                    AiWords.clock(ElytraFlight.get().estimate(t.pos(), t.yKnown(), t.dim()).airSeconds() * 1000L))
                    : AiWords.distance(route.state() == RouteView.State.READY ? route.distance() : W2Services.distanceTo(t.pos(), t.dim(), t.yKnown()));
            ui.canvas().push();
            ui.canvas().clip(x, y, W, H);
            AiRouteMap.goal(ui, this.map, t.pos(), t.color(), t.label(), sub);
            ui.canvas().pop();
        }

        this.map.controls(ui, "map_controls", x + W - 20.0F, y + 20.0F);
        GoToSources.panel(this, ui, this.ox + PX, this.oy + PY);
        this.trip(ui, ai, route, tripX, tripY, tripH);
        // only the keys that work: Jello Legit has no queue
        boolean fly = this.source == Source.FLY;
        boolean queues = !JelloAi.get().legit();
        AiKit.footerKeys(ui, x + 4.0F, y + H + 22.0F,
                "Enter", fly ? AiWords.t("ai.goto.fly_there", "Fly there")
                        : JelloAi.get().legit() ? AiWords.t("ai.goto.guide", "Guide me") : AiWords.t("ai.goto.key_go", "Go"),
                queues ? "Shift Enter" : "", queues ? AiWords.t("ai.goto.key_queue", "Add to queue") : "",
                "P", AiWords.t("ai.goto.key_preview", "Preview in world"),
                "Tab", AiWords.t("ai.goto.key_source", "Next source"),
                "H", AiWords.t("ai.goto.key_h", "In game: go to what you look at"),
                "Esc", AiWords.t("ai.goto.key_back", "Back"));
    }

    /** Frames you, the target and the route in the map's open part, once per target unless moved by hand. */
    private void frameMap(float x, float y, RouteView route, float tripTop) {
        Target t = this.target;
        var player = this.minecraft.player;
        if (player == null) {
            return;
        }

        if (!Objects.equals(t, this.framedFor)) {
            this.framedFor = t;
            if (!this.map.pinGrabbed()) { // a pin dragged by hand keeps the camera where it is
                this.map.release();
            }
        }

        double minX = player.getX();
        double maxX = minX;
        double minZ = player.getZ();
        double maxZ = minZ;
        List<BlockPos> box = new ArrayList<>();
        if (t != null && t.pos() != null) {
            box.add(t.pos());
            box.addAll(route.path());
            box.addAll(route.rough());
        } else {
            for (AiPlaces.Place p : GoToSources.nearest(4)) {
                box.add(p.pos());
            }
        }

        for (BlockPos b : box) {
            minX = Math.min(minX, b.getX());
            maxX = Math.max(maxX, b.getX());
            minZ = Math.min(minZ, b.getZ());
            maxZ = Math.max(maxZ, b.getZ());
        }

        float fx = this.ox + PX + PW + 40.0F;
        float fy = y + 60.0F;
        float fw = x + W - 90.0F - fx;
        float fh = (t == null ? y + H - 60.0F : tripTop - 20.0F) - fy;
        this.map.frame(minX, minZ, maxX, maxZ, fx, fy, fw, fh);
    }

    // ------------------------------------------------------------------------------------------------ the trip card

    private float tripHeight(JelloAi ai, RouteView route) {
        if (this.target == null) {
            return 148.0F;
        }

        if (this.source == Source.FLY) {
            return 396.0F;
        }

        if (jobOnly(this.target, route)) {
            return 214.0F;
        }

        if (route.state() == RouteView.State.FAILED) {
            return 226.0F;
        }

        float h = ai.legit() ? 394.0F : route.state() == RouteView.State.READY && route.rough().isEmpty() ? 344.0F : 312.0F;
        if (ai.status().active() && !ai.legit()) {
            h += 44.0F;
        }

        if (!flyReady() && elytraWorn() && !ai.legit()) {
            h += 70.0F;
        }

        return h;
    }

    private void trip(Ui6Context ui, JelloAi ai, RouteView route, float x, float y, float h) {
        GoToTrip.panel(ui, x, y, GoToTrip.W, h);
        Target t = this.target;
        float ix = x + 20.0F;
        float iw = GoToTrip.W - 40.0F;
        if (t == null) {
            AiKit.text(ui, AiLook.ui(), AiWords.t("ai.goto.where_to", "Where to?"), ix, y + 22.0F, 20.0F, AiLook.ink());
            AiKit.para(ui, AiWords.t("ai.goto.where_to_sub", "Pick a place on the left, type x y z, a player or a block, or click anywhere on the map."),
                    ix, y + 52.0F, iw, 15.0F, 22.0F, AiLook.ink(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());
            float kw = AiKit.keycap(ui, "H", ix, y + 104.0F);
            AiKit.text(ui, AiLook.ui(), AiWords.t("ai.goto.h_hint", "In game, H goes to what you look at."), ix + kw + 8.0F, y + 109.0F,
                    13.0F, AiLook.muted());
            return;
        }

        if (this.source == Source.FLY) {
            this.flyCard(ui, t, x, y);
            return;
        }

        if (jobOnly(t, route)) {
            this.jobCard(ui, ai, t, x, y, h);
            return;
        }

        GoToTrip.Act act = GoToTrip.Act.NONE;
        float at = y + 20.0F;
        AiStatus status = ai.status();
        boolean legit = ai.legit();
        if (legit) {
            AiIcon.LOCK.draw(ui.canvas(), ix, at + 1.0F, 14.0F, AiLook.muted());
            AiKit.textFit(ui, AiLook.ui(), AiWords.t("ai.goto.legit_line", "{0} · Jello Legit · guide only, you walk", serverName()),
                    ix + 22.0F, at, 13.0F, AiLook.muted(), iw - 22.0F);
            at += 30.0F;
        } else if (status.active()) {
            ui.canvas().roundRect(ix, at, iw, 32.0F, AiLook.six() ? 8.0F : 3.0F, AiLook.accentSoft());
            AiIcon.BOX.draw(ui.canvas(), ix + 12.0F, at + 8.0F, 16.0F, AiLook.accent());
            AiKit.textFit(ui, AiLook.ui(), AiWords.t("ai.goto.busy", "Jello is {0}", AiWords.phase(status).toLowerCase(java.util.Locale.ROOT)),
                    ix + 36.0F, at + 8.0F, 13.0F, AiLook.ink(), iw - 48.0F);
            at += 44.0F;
        }

        RouteView.State state = route.state() == RouteView.State.NONE ? RouteView.State.PLANNING : route.state();
        if (state == RouteView.State.FAILED) {
            at = GoToTrip.title(ui, ix, at, t.color(), t.label(), this.meta(t));
            String why = route.failure() != null ? route.failure() : AiWords.t("ai.goto.no_way", "Jello AI found no way there.");
            String title = AiWords.t("ai.goto.cant_reach", "Can’t reach {0}", t.label().equalsIgnoreCase("pin") ? "the pin" : t.label());
            at += GoToTrip.notice(ui, ix, at, iw, null, title, why, AiLook.six() ? 0xFFF3E6D2 : 0xFFF2E6D6, 0xFFD9731A) + 18.0F;
            boolean canDig = this.walkOnly && !legit;
            if (canDig && AiKit.button(ui, "allow_dig", ix, at, Btn.SEC, AiWords.t("ai.goto.allow_dig", "Allow digging"), null, false, true)) {
                act = GoToTrip.Act.ALLOW_DIGGING;
            }

            String main = AiWords.t("ai.goto.nearest", "Nearest point");
            float mw = AiKit.buttonWidth(ui, Btn.PRI, main, null, false, 22.0F);
            if (AiKit.button(ui, "nearest", ix + iw - mw, at, Btn.PRI, main, null, false, true, 22.0F)) {
                act = GoToTrip.Act.NEAREST;
            }

            this.act(act, t);
            return;
        }

        String meta = status.active() && !legit
                ? AiWords.t("ai.goto.after_job", "after {0} · {1}", afterWords(status.job()), AiWords.distance(this.straight(t)))
                : this.meta(t);
        at = GoToTrip.title(ui, ix, at, t.color(), t.label(), meta);
        boolean ready = state == RouteView.State.READY;
        boolean far = ready && !route.rough().isEmpty();
        String dash = "—";
        List<String[]> facts = new ArrayList<>();
        if (!ready) {
            facts.add(new String[]{AiWords.distance(this.straight(t)), AiWords.t("ai.goto.straight", "straight line")});
            facts.add(new String[]{dash, AiWords.t("ai.goto.on_foot", "on foot")});
            facts.add(new String[]{dash, AiWords.t("ai.goto.climb", "climb")});
        } else {
            double planned = plannedLength(route);
            facts.add(new String[]{AiWords.distance(route.distance()), AiWords.t("ai.goto.distance", "distance")});
            String eta = route.etaTicks() > 0 ? AiWords.clock(Math.round(route.etaTicks() * 50.0)) : dash;
            facts.add(new String[]{far ? "~" + eta : eta, AiWords.t("ai.goto.on_foot", "on foot")});
            if (far) {
                facts.add(new String[]{AiWords.distance(planned), AiWords.t("ai.goto.planned", "planned")});
            } else if (status.active() && !legit) {
                facts.add(new String[]{"#" + (ai.queue().size() + 1), AiWords.t("ai.goto.in_queue", "in queue")});
            } else if (!legit) {
                facts.add(new String[]{"↑" + route.climb() + " ↓" + route.maxDrop(), AiWords.t("ai.goto.climb", "climb")});
                facts.add(new String[]{AiWords.num(route.toPlace().size()), AiWords.t("ai.goto.to_place", "to place")});
                facts.add(new String[]{AiWords.num(route.toBreak().size()), AiWords.t("ai.goto.to_break", "to break")});
            }
        }

        at = GoToTrip.facts(ui, ix, at, facts.toArray(new String[0][]), new int[facts.size()]);
        if (!flyReady() && elytraWorn() && !legit) {
            float nh = 58.0F;
            ui.canvas().roundRect(ix, at, iw, nh, AiLook.six() ? 10.0F : 3.0F, 0xFFFFFFFF);
            AiKit.item(ui, "minecraft:firework_rocket", ix + 14.0F, at + 17.0F, 22.0F);
            AiKit.text(ui, AiLook.ui(), AiWords.t("ai.goto.fly_not_ready", "Fly there isn’t ready"), ix + 50.0F, at + 11.0F, 15.0F, AiLook.ink());
            AiKit.textFit(ui, AiLook.ui(), AiWords.t("ai.goto.walking_instead", "{0}. Walking instead.", trimDot(ElytraFlight.get().unavailableReason())),
                    ix + 50.0F, at + 31.0F, 13.0F, AiLook.muted(), iw - 64.0F);
            at += nh + 12.0F;
        }

        if (!ready) {
            ui.canvas().roundRect(ix, at, iw, 5.0F, 2.5F, AiLook.track());
            at += 18.0F;
            float spin = (System.currentTimeMillis() % 1000L) / 1000.0F * 360.0F;
            ui.canvas().arc(ix + 7.0F, at + 8.0F, 6.0F, 1.6F, spin, 100.0F, AiLook.accent());
            AiKit.textFit(ui, AiLook.ui(), AiWords.t("ai.goto.planning_now", "Planning · {0} s. Go now starts as soon as the route is ready.",
                    JelloNumbers.decimal((System.currentTimeMillis() - this.wantedAt) / 1000.0, 1)), ix + 20.0F, at, 13.0F, AiLook.muted(), iw - 20.0F);
            at += 30.0F;
        } else if (far) {
            double planned = plannedLength(route);
            float frac = (float) Math.max(0.04, Math.min(1.0, planned / Math.max(1.0, route.distance())));
            ui.canvas().roundRect(ix, at, iw * frac, 5.0F, 2.5F, GoToTrip.WALK);
            AiKit.dashedBox(ui, ix + iw * frac + 3.0F, at, iw * (1.0F - frac) - 3.0F, 5.0F, 2.5F, 1.0F, AiLook.accent(0.6F));
            at += 16.0F;
            AiKit.textFit(ui, AiLook.ui(), AiWords.t("ai.goto.far_note", "First {0} planned; the rest roughly, past loaded chunks. It fills in as you go.",
                    AiWords.distance(planned)), ix, at, 13.0F, AiLook.muted(), iw);
            at += 30.0F;
        } else {
            GoToTrip.timeline(ui, ix, at, iw, GoToTrip.segments(route));
            GoToTrip.profile(ui, ix, at + 12.0F, iw, 34.0F, route.path());
            at += 54.0F;
            at = GoToTrip.legend(ui, ix, at, this.legendFor(route, legit));
            if (legit) {
                AiKit.text(ui, AiLook.ui(), AiWords.t("ai.goto.legit_note", "Guide routes walk and swim only: nothing to place or break."),
                        ix, at - 4.0F, 13.0F, AiLook.muted());
                at += 26.0F;
            }
        }

        at = this.options(ui, ix, at + 4.0F, t, legit);
        float by = y + h - 20.0F - AiKit.buttonHeight(false);
        AiKit.Flow flow = new AiKit.Flow(ix, by, 10.0F);
        boolean busy = status.active() && !legit;
        if (busy) {
            if (flow.button(ui, "replace", Btn.SEC, AiWords.t("ai.goto.replace", "Replace the job"), null)) {
                act = GoToTrip.Act.REPLACE;
            }
        } else {
            if (flow.button(ui, "preview", Btn.SEC, AiWords.t("ai.goto.preview", "Preview in world"), AiIcon.EYE)) {
                act = GoToTrip.Act.PREVIEW;
            }

            if (ready && !legit && flow.button(ui, "queue", Btn.SEC, AiWords.t("ai.goto.add_queue", "Add to queue"), null)) {
                act = GoToTrip.Act.QUEUE;
            }
        }

        String main = busy || this.queue ? AiWords.t("ai.goto.add_queue", "Add to queue")
                : legit ? AiWords.t("ai.goto.guide", "Guide me") : AiWords.t("ai.goto.go", "Go");
        float mw = AiKit.buttonWidth(ui, Btn.PRI, main, null, false, legit || busy ? 22.0F : 46.0F);
        if (AiKit.button(ui, "go", ix + iw - mw, by, Btn.PRI, main, null, false, true, legit || busy ? 22.0F : 46.0F)) {
            act = busy || this.queue ? GoToTrip.Act.QUEUE : GoToTrip.Act.GO;
        }

        this.act(act, t);
    }

    /** A job with no route to show (the nearest of a block, following, exploring): its card says what it does. */
    private static boolean jobOnly(@Nullable Target t, RouteView route) {
        return t != null && t.job() != null && !(t.job() instanceof JobSpec.GoTo) && route.state() == RouteView.State.NONE;
    }

    private void jobCard(Ui6Context ui, JelloAi ai, Target t, float x, float y, float h) {
        float ix = x + 20.0F;
        float iw = GoToTrip.W - 40.0F;
        JobSpec job = Objects.requireNonNull(t.job());
        float at = GoToTrip.title(ui, ix, y + 20.0F, t.color(), t.label(), t.meta());
        AiKit.textFit(ui, AiLook.ui(), AiWords.jobDetail(job), ix, at, 17.0F, AiLook.ink(), iw);
        String note = switch (job) {
            case JobSpec.GoToBlock b -> AiWords.t("ai.goto.block_note", "Goes to the nearest one Jello knows; with none known, it searches as it walks.");
            case JobSpec.Follow f -> AiWords.t("ai.goto.follow_note", "Keeps {0} m behind until you stop it.", f.distance());
            default -> AiWords.t("ai.goto.explore_note", "Walks until you stop it. The safety rules still apply.");
        };
        boolean legit = ai.legit();
        if (legit) {
            note = AiWords.t("ai.goto.legit_jobs", "Jello Legit is guide only here: no jobs, so this can’t run.");
        }

        AiKit.para(ui, note, ix, at + 30.0F, iw, 13.0F, 19.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());
        float by = y + h - 20.0F - AiKit.buttonHeight(false);
        boolean busy = ai.status().active();
        if (!busy && !legit && AiKit.button(ui, "queue", ix, by, Btn.SEC, AiWords.t("ai.goto.add_queue", "Add to queue"), null, false, true)) {
            this.go(true);
        }

        String main = busy || this.queue ? AiWords.t("ai.goto.add_queue", "Add to queue") : AiWords.t("ai.goto.go", "Go");
        float pad = busy ? 22.0F : 46.0F;
        float mw = AiKit.buttonWidth(ui, Btn.PRI, main, null, false, pad);
        if (AiKit.button(ui, "go", ix + iw - mw, by, Btn.PRI, main, null, false, !legit, pad)) {
            this.go(busy || this.queue);
        }
    }

    private float options(Ui6Context ui, float x, float y, Target t, boolean legit) {
        if (t.job() == null) {
            AiKit.text(ui, AiLook.ui(), AiWords.t("ai.goto.how_close", "How close"), x, y + 10.0F, 13.0F, AiLook.muted());
            String[] how = {AiWords.t("ai.goto.exact", "Exact"), AiWords.t("ai.goto.near", "Near"), AiWords.t("ai.goto.column", "Column")};
            int on = t.yKnown() ? this.precision.ordinal() : 2;
            float sx = x + 76.0F;
            int picked = AiKit.seg(ui, "precision", sx, y, how, on, 13.0F, t.yKnown());
            if (picked != on) {
                this.precision = JobSpec.Precision.values()[picked];
            }

            float wx = sx + AiKit.segWidth(ui, how, 13.0F) + 10.0F;
            boolean walk = GoToTrip.switchChip(ui, "walk_only", AiWords.t("ai.goto.walk_only", "Walk only"), wx, y + 2.0F,
                    this.walkOnly || legit, !legit);
            if (!legit) {
                this.walkOnly = walk;
            }

            y += 46.0F;
        }

        this.avoidWater = GoToTrip.switchChip(ui, "water", AiWords.t("ai.goto.water", "Keep out of water"), x, y, this.avoidWater, true);
        return y + 44.0F;
    }

    private void act(GoToTrip.Act act, Target t) {
        JelloAi ai = JelloAi.get();
        switch (act) {
            case GO, GUIDE -> this.go(false);
            case QUEUE -> this.go(true);
            case PREVIEW -> this.previewInWorld();
            case REPLACE -> {
                ai.stop();
                this.go(false);
            }
            case ALLOW_DIGGING -> this.walkOnly = false;
            case NEAREST -> {
                this.precision = JobSpec.Precision.NEAR;
                this.target = new Target(t.label(), t.pos(), t.dim(), false, t.color(), t.meta(), t.job());
            }
            default -> {
            }
        }
    }

    private void flyCard(Ui6Context ui, Target t, float x, float y) {
        float ix = x + 20.0F;
        float iw = GoToTrip.W - 40.0F;
        ElytraFlight flight = ElytraFlight.get();
        FlightEstimate e = t.pos() == null ? FlightEstimate.UNAVAILABLE : flight.estimate(t.pos(), t.yKnown(), t.dim(), this.takeOff);
        boolean high = this.takeOff == ElytraFlight.TakeOff.HIGH_SPOT_FIRST;
        BlockPos spot = high && t.pos() != null ? flight.takeOffSpot(t.pos(), t.dim()) : null;
        AiKit.item(ui, "minecraft:elytra", ix, y + 18.0F, 16.0F);
        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.goto.fly_head", "Fly there · Elytra Autopilot"), ix + 24.0F, y + 18.0F, 13.0F, AiLook.muted());
        float at = GoToTrip.title(ui, ix, y + 40.0F, t.color(), t.label(), AiWords.t("ai.goto.fly_meta", "{0} · {1} in the air",
                AiWords.dimension(t.dim()), AiWords.clock(e.airSeconds() * 1000L)));
        String[][] facts = {
                {AiWords.distance(e.distance()), AiWords.t("ai.goto.distance", "distance")},
                {AiWords.clock(e.airSeconds() * 1000L), AiWords.t("ai.goto.in_the_air", "in the air")},
                {"~" + e.rocketsNeeded() + " " + AiWords.t("ai.goto.of", "of") + " " + e.rockets(), AiWords.t("ai.goto.rockets", "rockets")},
                {e.elytraSecondsNeeded() + " " + AiWords.t("ai.goto.of", "of") + " " + e.elytraSeconds(), AiWords.t("ai.goto.elytra_uses", "elytra uses")}};
        at = GoToTrip.facts(ui, ix, at, facts, new int[]{0, 0, GoToTrip.rocketColor(e), GoToTrip.elytraColor(e)});
        var player = this.minecraft.player;
        GoToTrip.flightProfile(ui, ix, at + 4.0F, iw, 76.0F, e, player == null ? 64.0 : player.getY());
        at += 90.0F;
        String climb = e.cruiseY() == com.mentalfrostbyte.jello.ai.api.FlightView.UNKNOWN ? "" : AiWords.t("ai.goto.climb_to", "climb to Y {0}", e.cruiseY());
        String from = spot != null ? AiWords.t("ai.goto.take_off_high", "from a high spot") : AiWords.t("ai.goto.take_off_here", "take off here");
        AiKit.text(ui, AiLook.ui(), from, ix, at, 13.0F, AiLook.muted());
        // one after another, at least where the board puts them
        float cx = ix + Math.max(92.0F, ui.canvas().textWidth(AiLook.ui(), from, 13.0F) + 14.0F);
        AiKit.text(ui, AiLook.ui(), climb, cx, at, 13.0F, AiLook.muted());
        float rx = Math.max(ix + 194.0F, climb.isEmpty() ? cx : cx + ui.canvas().textWidth(AiLook.ui(), climb, 13.0F) + 14.0F);
        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.goto.cruise_over", "cruise 40 over the highest ground"), rx, at, 13.0F, AiLook.muted());
        ui.textMiddle(AiLook.ui(), AiWords.t("ai.goto.land", "land"), ix + iw, at + 8.0F, 13.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
        at += 28.0F;
        // Take off: from here, or walk to a high spot nearby first (the Fly job walks there, then takes off)
        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.goto.take_off", "Take off"), ix, at + 10.0F, 13.0F, AiLook.muted());
        String[] how = {AiWords.t("ai.goto.from_here", "From here"), AiWords.t("ai.goto.high_spot", "Walk to a high spot first")};
        int picked = AiKit.seg(ui, "take_off", ix + 62.0F, at, how, this.takeOff.ordinal(), 13.0F, true);
        this.takeOff = ElytraFlight.TakeOff.values()[picked];
        at += 46.0F;
        String why = this.refusal != null ? this.refusal : e.refusal();
        if (why != null) {
            AiKit.textFit(ui, AiLook.ui(), why, ix, at, 14.0F, GoToTrip.CORAL, iw);
        } else if (high && spot == null && t.pos() != null) {
            AiKit.textFit(ui, AiLook.ui(), AiWords.t("ai.goto.no_high_spot", "No higher spot nearby: takes off here"), ix, at, 13.0F,
                    AiLook.muted(), iw);
        }

        float by = y + 396.0F - 20.0F - AiKit.buttonHeight(false);
        float bx = ix;
        if (AiKit.button(ui, "fly_preview", bx, by, Btn.SEC, AiWords.t("ai.goto.preview", "Preview in world"), AiIcon.EYE, false,
                e.canFly(), 22.0F)) {
            this.previewFlight();
        }

        bx += AiKit.buttonWidth(ui, Btn.SEC, AiWords.t("ai.goto.preview", "Preview in world"), AiIcon.EYE, false, 22.0F) + 10.0F;
        if (!JelloAi.get().legit() && AiKit.button(ui, "fly_queue", bx, by, Btn.SEC, AiWords.t("ai.goto.add_queue", "Add to queue"), null,
                false, e.canFly(), 22.0F)) {
            this.fly(true);
        }

        String main = AiWords.t("ai.goto.fly_there", "Fly there");
        float mw = AiKit.buttonWidth(ui, Btn.PRI, main, null, false, 22.0F);
        if (AiKit.button(ui, "fly", ix + iw - mw, by, Btn.PRI, main, null, false, e.canFly(), 22.0F)) {
            this.fly(false);
        }
    }

    private List<GoToTrip.Key> legendFor(RouteView route, boolean legit) {
        List<GoToTrip.Key> out = new ArrayList<>();
        out.add(new GoToTrip.Key(AiWords.t("ai.goto.walk", "walk"), GoToTrip.WALK));
        if (!legit && !route.toPlace().isEmpty()) {
            out.add(new GoToTrip.Key(AiWords.t("ai.goto.bridge_n", "bridge {0}", route.toPlace().size()), GoToTrip.MINT));
        }

        if (!legit && !route.toBreak().isEmpty()) {
            out.add(new GoToTrip.Key(AiWords.t("ai.goto.break_n", "break {0}", GoToSources.breakWords(route.toBreak())), GoToTrip.CORAL));
        }

        int swim = GoToTrip.metres(route, com.mentalfrostbyte.jello.ai.api.RouteDetail.Move.SWIM);
        if (swim > 0) {
            out.add(new GoToTrip.Key(AiWords.t("ai.goto.swim_n", "swim {0}", AiWords.distance(swim)), GoToTrip.AMBER));
        }

        int boat = GoToTrip.metres(route, com.mentalfrostbyte.jello.ai.api.RouteDetail.Move.BOAT);
        if (boat > 0) {
            out.add(new GoToTrip.Key(AiWords.t("ai.goto.boat_n", "boat {0}", AiWords.distance(boat)), GoToTrip.AMBER));
        }

        return out;
    }

    /** "Overworld · X 610 Y 71 Z −95", or the target's own words. */
    private String meta(Target t) {
        return t.meta();
    }

    private double straight(Target t) {
        return t.pos() == null ? 0.0 : W2Services.distanceTo(t.pos(), t.dim(), t.yKnown());
    }

    /** The length of the part planned block by block. */
    static double plannedLength(RouteView route) {
        List<BlockPos> path = route.path();
        double total = 0.0;
        for (int i = 1; i < path.size(); i++) {
            total += Math.sqrt(path.get(i).distSqr(path.get(i - 1)));
        }

        return total;
    }

    /** "the mine", "this trip": the running job, for "after …". */
    private static String afterWords(@Nullable JobSpec job) {
        return switch (job) {
            case JobSpec.Mine m -> AiWords.t("ai.goto.after_mine", "the mine");
            case JobSpec.Area a -> AiWords.t("ai.goto.after_area", "the area");
            case JobSpec.Stash s -> AiWords.t("ai.goto.after_chest", "the chest trip");
            case JobSpec.Follow f -> AiWords.t("ai.goto.after_follow", "following");
            case JobSpec.Explore e -> AiWords.t("ai.goto.after_explore", "exploring");
            case JobSpec.Fly f -> AiWords.t("ai.goto.after_fly", "the flight");
            case null, default -> AiWords.t("ai.goto.after_trip", "this trip");
        };
    }

    private static String trimDot(String s) {
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }

    private String serverName() {
        var server = this.minecraft.getCurrentServer();
        return server == null ? AiWords.t("ai.goto.this_server", "this server") : server.ip;
    }
}
