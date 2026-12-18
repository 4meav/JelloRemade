package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.build.BuildRun;
import com.mentalfrostbyte.jello.ai.tell.build.BuildView;
import com.mentalfrostbyte.jello.ai.tell.build.ModuleEngine;
import com.mentalfrostbyte.jello.ai.tell.build.ModulePlan;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.INOUT;
import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.OUT;
import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.OUT5;
import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.SPRING;
import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.after;
import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.fade;
import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.plus;
import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.progress;
import static com.mentalfrostbyte.jello.ai.tell.ui.BuildAnim.tween;

/**
 * Build a module's stage (board mb01's right pane, 860 x 780): the words Jello AI understood, the blocks that build
 * from the plan and the engine's summary (WHEN blue, IF amber, DO green, SETTING violet), the script typing, the safety
 * sweep, the test run, the blocks merging into the module, and the card. Everything is timed from the paced
 * {@link BuildView}; nothing here knows any one module.
 */
final class BuildStage {
    static final float W = 860.0F;
    static final float H = 780.0F;
    /** The blocks' iso grid: origin, half a cell's width and height, a layer's height. */
    private static final float OX = 430.0F;
    private static final float OY = 450.0F;
    private static final float HW = 52.0F;
    private static final float HH = 26.0F;
    private static final float HZ = 62.0F;
    private static final int MAX_LAYERS = 6;
    private static final float[][] FOOT = {{0.5F, 0.5F}, {1.5F, 0.5F}, {0.5F, 1.5F}, {1.5F, 1.5F}};
    /** Where the understood words sit before they fly into the plate (centres). */
    private static final float[][] WORD_AT = {{345, 309}, {511, 279}, {391, 373}, {550, 353}, {420, 226}, {268, 362}};
    private static final int[] BLUE = {0xFF7DBBFA, 0xFF3D99F6, 0xFF2B7FD6};
    private static final int[] AMBER = {0xFFFFD27A, 0xFFF5A524, 0xFFD98A10};
    private static final int[] GREEN = {0xFF7EE29A, 0xFF34C759, 0xFF24A447};
    private static final int[] VIOLET = {0xFFC3B5FF, 0xFF8E7CF8, 0xFF6F5CE0};
    private static final int[] PLATE = {0xFFFFFFFF, 0xFFE3E8EE, 0xFFD3D9E2};
    private static final int CODE_INK = 0xFF1B1E23;
    private static final Pattern TOKEN = Pattern.compile(
            "(\"[^\"]*\"?)|\\b(module|setting|on|if|in|stop|and|or|not|else)\\b|\\b(\\d+(?:\\.\\d+)?)\\b|([A-Za-z_]\\w*)(?=\\()");

    /** What the card's buttons asked for this frame. */
    enum Action {
        NONE, SHOW_SCRIPT, CHANGE, NOT_NOW, SWITCH_ON, COPY, DONE
    }

    private record Layer(ModuleEngine.Kind kind, String label, long at) {
    }

    private final Object id;

    BuildStage(Object id) {
        this.id = id;
    }

    // ---- Timing ------------------------------------------------------------------------------------------------

    /** The blocks to build so far: from the engine's summary once it read the script, else from the plan. */
    private static List<Layer> layers(BuildView v) {
        List<Layer> out = new ArrayList<>();
        ModuleEngine.Summary sum = v.summary();
        ModulePlan plan = v.plan;
        List<String> when = new ArrayList<>();
        List<String> rules = new ArrayList<>();
        List<String> does = new ArrayList<>();
        if (sum != null && !sum.blocks().isEmpty()) {
            for (ModuleEngine.Block b : sum.blocks()) {
                switch (b.kind()) {
                    case WHEN -> when.add(b.label());
                    case IF -> rules.add(b.label());
                    case DO -> does.add(b.label());
                    case SETTING -> {
                    }
                }
            }
        } else if (plan != null) {
            when.addAll(plan.when());
            rules.addAll(plan.rules());
            does.addAll(plan.does());
        }
        long hooks = v.activeAt(BuildRun.Step.HOOKS);
        for (int j = 0; j < when.size(); j++) {
            out.add(new Layer(ModuleEngine.Kind.WHEN, when.get(j), plus(hooks, 0.6F + j * 0.7F)));
        }
        long rulesAt = v.activeAt(BuildRun.Step.RULES);
        float gap = rules.isEmpty() ? 0.0F : Math.min(1.1F, 1.6F / rules.size());
        for (int j = 0; j < rules.size(); j++) {
            out.add(new Layer(ModuleEngine.Kind.IF, rules.get(j), plus(rulesAt, 0.4F + j * gap)));
        }
        long doAt = BuildView.NEVER;
        if (v.scriptFrom != BuildView.NEVER && v.typeEndAt != BuildView.NEVER) {
            long first = v.activeAt(BuildRun.Step.WRITE);
            doAt = Math.max(plus(first, 0.9F), v.scriptFrom + Math.round((v.typeEndAt - v.scriptFrom) * 0.75));
        }
        for (int j = 0; j < does.size(); j++) {
            out.add(new Layer(ModuleEngine.Kind.DO, does.get(j), plus(doAt, j * 0.5F)));
        }
        return out.size() > MAX_LAYERS ? out.subList(0, MAX_LAYERS) : out;
    }

    private static int[] colors(ModuleEngine.Kind kind) {
        return switch (kind) {
            case WHEN -> BLUE;
            case IF -> AMBER;
            case DO -> GREEN;
            case SETTING -> VIOLET;
        };
    }

    /** How far a side panel (script, test run) has pushed the blocks aside: 0 to 1. */
    private static float panel(long now, long open, long close) {
        return INOUT.at(progress(now, open, 0.8F)) * (1.0F - INOUT.at(progress(now, close, 0.8F)));
    }

    /** When the script panel opens and closes: while writing, and again while a fix types. */
    private static long[] codeWindow(BuildView v) {
        if (v.attempt > 1 && v.scriptFrom != BuildView.NEVER) {
            return new long[]{v.scriptFrom, v.typeEndAt == BuildView.NEVER ? BuildView.NEVER : v.typeEndAt + 900L};
        }
        return new long[]{v.activeAt(BuildRun.Step.WRITE), v.endAt(BuildRun.Step.WRITE)};
    }

    private static long testOpen(BuildView v) {
        return v.activeAt(BuildRun.Step.TEST);
    }

    private static long testClose(BuildView v) {
        long end = v.endAt(BuildRun.Step.TEST);
        return v.status(BuildRun.Step.TEST) == BuildRun.Status.DONE ? end : BuildView.NEVER;
    }

    // ---- Drawing -----------------------------------------------------------------------------------------------

    /** Draws the pane at (x, y); returns what the card asked for. */
    Action draw(Ui6Context ui, float x, float y, BuildView v, long now, long sentAt, boolean on, long onAt, boolean showScript,
                @Nullable String script) {
        Ui6Canvas c = ui.canvas();
        boolean ready = v.outcome == BuildRun.Outcome.READY;
        long readyAt = v.activeAt(BuildRun.Step.READY);
        long readyEnd = ready ? v.endAt(BuildRun.Step.READY) : BuildView.NEVER;
        long cardAt = plus(readyEnd, 0.5F);
        c.push();
        c.clip(x, y, W, H);
        this.empty(ui, x, y, now, sentAt);
        float headerAlpha = fade(now, plus(sentAt, 0.8F), 0.5F, plus(readyEnd, 0.15F), 0.35F);
        if (headerAlpha > 0.0F) {
            c.push();
            c.opacity(headerAlpha);
            this.header(ui, x, y, v, now);
            c.pop();
        }

        long[] code = codeWindow(v);
        float codeFrac = panel(now, code[0], code[1]);
        float testFrac = panel(now, testOpen(v), testClose(v));
        float shift = Math.max(codeFrac, testFrac);
        List<Layer> layers = layers(v);
        float fit = Math.min(1.0F, 4.4F / (layers.size() + 0.4F));
        float ws = fit * (1.0F - 0.14F * shift);
        float offset = 205.0F * shift;
        // The stage's left and right edges, 16 px in, in the world's coordinates: the labels' pills stay inside them.
        float[] room = {OX + (16.0F + offset - OX) / ws, OX + (W - 16.0F + offset - OX) / ws};
        c.push();
        c.translate(x - offset, y);
        c.scaleAbout(ws, OX, OY);
        this.world(ui, v, now, sentAt, layers, readyAt, ready, codeFrac, testFrac, room);
        c.pop();

        this.words(ui, x, y, v, now);
        this.scan(ui, x, y, v, now);
        this.codePanel(ui, x, y, v, now, code);
        this.testPanel(ui, x, y, v, now);
        this.tile(ui, x, y, now, readyAt, readyEnd);
        Action action = Action.NONE;
        if (ready && after(now, cardAt)) {
            ModuleEngine.Summary sum = v.summary();
            if (showScript && script != null) {
                action = this.scriptView(ui, x, y, v, script);
            } else if (sum != null) {
                action = this.card(ui, x, y, v, sum, now, cardAt, on, onAt);
            }
        }
        c.pop();
        return action;
    }

    /** "Your module takes shape here", until the first request. */
    private void empty(Ui6Context ui, float x, float y, long now, long sentAt) {
        float a = sentAt == BuildView.NEVER ? 1.0F : 1.0F - INOUT.at(progress(now, plus(sentAt, 0.7F), 0.4F));
        if (a <= 0.0F) {
            return;
        }
        Ui6Canvas c = ui.canvas();
        c.push();
        c.opacity(a);
        float cx = x + W * 0.5F;
        float top = y + 350.0F;
        int ink = 0xFFC5CBD4;
        float l = cx - 32.0F;
        c.polyline(new float[]{l + 32, top + 4, l + 58, top + 17, l + 32, top + 30, l + 6, top + 17, l + 32, top + 4}, 2.0F, 4.0F, 4.0F, ink);
        c.polyline(new float[]{l + 6, top + 17, l + 6, top + 37, l + 32, top + 50, l + 58, top + 37, l + 58, top + 17}, 2.0F, 4.0F, 4.0F, ink);
        c.polyline(new float[]{l + 32, top + 30, l + 32, top + 50}, 2.0F, 4.0F, 4.0F, ink);
        ui.textMiddle(AiLook.light(), JelloText.t("ai.build.stage.empty", "Your module takes shape here"), cx, top + 77.0F,
                15.0F, AiLook.muted(), Ui6Canvas.Align.CENTER);
        c.pop();
    }

    /** "NEW MODULE", the name once understood, its category, and the state chip. */
    private void header(Ui6Context ui, float x, float y, BuildView v, long now) {
        AiKit.sect(ui, JelloText.t("ai.build.stage.new", "New module"), x + 36.0F, y + 30.0F);
        ModulePlan plan = v.plan;
        Ui6Canvas c = ui.canvas();
        float untitled = 1.0F - progress(now, plus(v.planAt, 0.3F), 0.3F);
        if (untitled > 0.0F) {
            ui.textMiddle(AiLook.medium(), JelloText.t("ai.build.stage.untitled", "Untitled"), x + 36.0F, y + 66.0F, 26.0F,
                    Ui6Color.mulAlpha(AiLook.faint(), untitled));
        }
        if (plan != null) {
            long at = plus(v.planAt, 0.4F);
            float a = progress(now, at, 0.5F);
            float dx = tween(now, at, 0.6F, -6.0F, 0.0F, OUT5);
            ui.textMiddle(AiLook.medium(), plan.name(), x + 36.0F + dx, y + 66.0F, 26.0F, Ui6Color.mulAlpha(AiLook.ink(), a));
            float sub = progress(now, plus(v.planAt, 0.65F), 0.4F);
            ui.textMiddle(AiLook.light(), categoryName(plan.category()), x + 36.0F, y + 97.0F + 4.0F * (1.0F - sub), 14.0F,
                    Ui6Color.mulAlpha(AiLook.muted(), sub));
        }

        Chip chip = chip(v);
        if (chip != null) {
            float w = AiKit.chipWidth(ui, chip.text, true, 13.0F);
            c.push();
            c.opacity(progress(now, chip.since, 0.3F));
            float cx = x + W - 36.0F - w;
            AiKit.chip(ui, chip.text, chip.kind, true, cx, y + 34.0F);
            if (chip.pulse) {
                // A ring that grows from the dot and fades, once a second and a bit, while the work goes on.
                float phase = (float) ((now % 1300L) / 1300.0);
                c.ring(cx + 14.5F, y + 47.0F, 3.5F + 5.0F * OUT.at(phase), 1.5F,
                        Ui6Color.mulAlpha(chipInk(chip.kind), 0.45F * (1.0F - phase)));
            }
            c.pop();
        }
    }

    private record Chip(String text, AiKit.Chip kind, boolean pulse, long since) {
    }

    private static int chipInk(AiKit.Chip kind) {
        return switch (kind) {
            case AC -> AiLook.accent();
            case OK -> AiLook.successInk();
            case WA -> AiLook.warnInk();
            case BAD -> AiLook.danger();
            default -> AiLook.muted();
        };
    }

    /** Building, Checking, Testing, Ready, or how it ended. */
    private static @Nullable Chip chip(BuildView v) {
        if (v.outcome != null && v.outcome != BuildRun.Outcome.READY) {
            String text = switch (v.outcome) {
                case CANT_BUILD -> JelloText.t("ai.build.chip.cantBuild", "Can't build yet");
                case NOT_ALLOWED -> JelloText.t("ai.build.chip.notAllowed", "Not allowed here");
                case CHECK_FAILED -> JelloText.t("ai.build.chip.checkFailed", "Didn't pass");
                case NOT_SAVED -> JelloText.t("ai.build.chip.notSaved", "Not saved");
                default -> JelloText.t("ai.build.chip.stopped", "Stopped");
            };
            return new Chip(text, v.outcome == BuildRun.Outcome.CANT_BUILD ? AiKit.Chip.WA : AiKit.Chip.BAD, false, v.endedAt);
        }
        BuildRun.Step latest = null;
        for (BuildRun.Step step : BuildRun.Step.values()) {
            if (v.activeAt(step) != BuildView.NEVER) {
                latest = step;
            }
        }
        if (latest == null) {
            return null;
        }
        return switch (latest) {
            case CHECK -> new Chip(JelloText.t("ai.build.chip.checking", "Checking"), AiKit.Chip.AC, true, v.activeAt(latest));
            case TEST -> new Chip(JelloText.t("ai.build.chip.testing", "Testing"), AiKit.Chip.WA, true, v.activeAt(latest));
            case READY -> new Chip(JelloText.t("ai.build.chip.ready", "Ready"), AiKit.Chip.OK, false, v.activeAt(latest));
            default -> new Chip(JelloText.t("ai.build.chip.building", "Building"), AiKit.Chip.AC, true,
                    v.activeAt(BuildRun.Step.UNDERSTAND));
        };
    }

    static String categoryName(String category) {
        return switch (category.toLowerCase(Locale.ROOT)) {
            case "combat" -> JelloText.t("ai.build.category.combat", "Combat");
            case "player" -> JelloText.t("ai.build.category.player", "Player");
            case "movement" -> JelloText.t("ai.build.category.movement", "Movement");
            case "render" -> JelloText.t("ai.build.category.render", "Render");
            case "world" -> JelloText.t("ai.build.category.world", "World");
            case "item" -> JelloText.t("ai.build.category.item", "Item");
            default -> JelloText.t("ai.build.category.misc", "Misc");
        };
    }

    // ---- The blocks --------------------------------------------------------------------------------------------

    private static float[] p(float x, float y, float z) {
        return new float[]{OX + (x - y) * HW, OY + (x + y) * HH - z * HZ};
    }

    /** The plate, the layers falling in, their labels, the setting knob, the merge. Drawn in the world's coordinates. */
    private void world(Ui6Context ui, BuildView v, long now, long sentAt, List<Layer> layers, long readyAt, boolean ready,
                       float codeFrac, float testFrac, float[] room) {
        Ui6Canvas c = ui.canvas();
        long plateAt = plus(sentAt, 1.0F);
        long mergeAt = ready ? plus(readyAt, 0.45F) : BuildView.NEVER;
        float plateA = progress(now, plateAt, 0.6F) * (1.0F - progress(now, plus(mergeAt, 0.35F), 0.5F));
        if (plateA <= 0.0F) {
            return;
        }
        int landed = 0;
        for (Layer layer : layers) {
            if (after(now, plus(layer.at, 0.5F))) {
                landed++;
            }
        }
        // The shadow darkens as the tower grows.
        float shadowA = Math.min(0.22F, landed == 0 ? 0.0F : 0.10F + 0.03F * landed) * plateA;
        if (shadowA > 0.0F) {
            float[] mid = p(1.55F, 1.55F, 0.0F);
            c.glow(mid[0] - 120.0F, mid[1] - 46.0F, 240.0F, 92.0F, 46.0F, 22.0F, Ui6Color.withAlpha(0xFF0B2440, shadowA));
        }
        c.push();
        c.opacity(plateA);
        c.translate(0.0F, tween(now, plateAt, 1.0F, 34.0F, 0.0F, SPRING));
        cube(c, 0.0F, 0.0F, -0.24F, 3.0F, 3.0F, 0.24F, PLATE, 0.0F, 0.0F);
        for (int i = 1; i < 3; i++) {
            float[] a = p(i, 0, 0);
            float[] b = p(i, 3, 0);
            c.line(a[0], a[1], b[0], b[1], 1.2F, 0x12001E3C);
            a = p(0, i, 0);
            b = p(3, i, 0);
            c.line(a[0], a[1], b[0], b[1], 1.2F, 0x12001E3C);
        }
        c.pop();

        long pulseAt = firstPass(v);
        float[] conv = {OX, OY - 46.0F};
        int total = layers.size() * FOOT.length + 1;
        int order = 0;
        for (int z = 0; z < layers.size(); z++) {
            Layer layer = layers.get(z);
            for (int j = 0; j < FOOT.length; j++) {
                long t0 = plus(layer.at, j * 0.085F);
                long merge = plus(mergeAt, (total - 1 - order) * 0.025F);
                order++;
                this.drop(c, now, t0, merge, FOOT[j][0], FOOT[j][1], z, 1.0F, 1.0F, 1.0F, colors(layer.kind), 0.035F,
                        glow(now, pulseAt, z), conv);
            }
        }
        ModuleEngine.Summary sum = v.summary();
        long knobAt = sum != null && !sum.settings().isEmpty() ? plus(v.firstCheckAt, 0.2F) : BuildView.NEVER;
        int top = layers.size();
        this.drop(c, now, knobAt, plus(mergeAt, 0.0F), 1.25F, 1.25F, top, 0.5F, 0.5F, 0.34F, VIOLET, 0.02F,
                glow(now, pulseAt, top), conv);

        this.labels(ui, v, now, layers, knobAt, codeFrac, testFrac, mergeAt, room);
    }

    /** One block falling in at {@code t0}, glowing by {@code glow}, and merging into the tile from {@code merge}. */
    private void drop(Ui6Canvas c, long now, long t0, long merge, float x, float y, float z, float dx, float dy, float dz,
                      int[] colors, float gap, float glow, float[] conv) {
        if (!after(now, t0)) {
            return;
        }
        float a = progress(now, t0, 0.22F) * (1.0F - progress(now, plus(merge, 0.25F), 0.25F));
        if (a <= 0.0F) {
            return;
        }
        float[] center = p(x + dx * 0.5F, y + dy * 0.5F, z + dz * 0.5F);
        float m = BuildAnim.IN.at(progress(now, merge, 0.5F));
        c.push();
        c.opacity(a);
        c.translate((conv[0] - center[0]) * m, tween(now, t0, 0.8F, -240.0F, 0.0F, OUT5) + (conv[1] - center[1]) * m);
        c.scaleAbout(1.0F - 0.75F * m, center[0], center[1]);
        cube(c, x, y, z, dx, dy, dz, colors, gap, glow);
        c.pop();
    }

    /** The first passing test's tick: the blocks light up from the bottom then. */
    private static long firstPass(BuildView v) {
        if (v.test == null || v.test.outcomes().isEmpty() || !v.test.outcomes().get(0).passed()) {
            return BuildView.NEVER;
        }
        return plus(v.testAt, 0.35F + 0.3F);
    }

    private static float glow(long now, long pulseAt, int z) {
        long at = plus(pulseAt, z * 0.12F);
        if (!after(now, at)) {
            return 0.0F;
        }
        float up = progress(now, at, 0.15F);
        float down = progress(now, plus(at, 0.15F), 0.4F);
        return 0.55F * OUT.at(up) * (1.0F - OUT.at(down));
    }

    /** An iso box: left, right and top faces, a light edge on top, and a white glow over it all. */
    private static void cube(Ui6Canvas c, float x0, float y0, float z0, float dx, float dy, float dz, int[] col, float gap,
                             float glow) {
        float x = x0 + gap;
        float y = y0 + gap;
        float xx = x0 + dx - gap;
        float yy = y0 + dy - gap;
        float z = z0;
        float zz = z0 + dz - (gap > 0.0F ? 0.03F : 0.0F);
        float[][] top = {p(x, y, zz), p(xx, y, zz), p(xx, yy, zz), p(x, yy, zz)};
        float[][] left = {p(x, yy, zz), p(xx, yy, zz), p(xx, yy, z), p(x, yy, z)};
        float[][] right = {p(xx, y, zz), p(xx, yy, zz), p(xx, yy, z), p(xx, y, z)};
        quad(c, left, col[1]);
        quad(c, right, col[2]);
        quad(c, top, col[0]);
        c.polyline(new float[]{top[3][0], top[3][1], top[2][0], top[2][1], top[1][0], top[1][1]}, 1.2F, 0.0F, 0.0F, 0x8CFFFFFF);
        if (glow > 0.0F) {
            int white = Ui6Color.withAlpha(0xFFFFFFFF, glow);
            quad(c, left, white);
            quad(c, right, white);
            quad(c, top, white);
        }
    }

    /** A filled four-cornered face, grown by a pixel with round corners like the board's 2 px stroke. */
    private static void quad(Ui6Canvas c, float[][] q, int color) {
        c.triangle(q[0][0], q[0][1], q[1][0], q[1][1], q[2][0], q[2][1], 1.0F, color);
        c.triangle(q[0][0], q[0][1], q[2][0], q[2][1], q[3][0], q[3][1], 1.0F, color);
    }

    /** The labels beside each layer, and the setting's above the knob; ticks as the safety sweep passes them. */
    private void labels(Ui6Context ui, BuildView v, long now, List<Layer> layers, long knobAt, float codeFrac, float testFrac,
                        long mergeAt, float[] room) {
        float hidden = (1.0F - codeFrac) * (1.0F - testFrac) * (1.0F - progress(now, mergeAt, 0.25F));
        if (hidden <= 0.0F) {
            return;
        }
        long checkAt = v.activeAt(BuildRun.Step.CHECK);
        boolean passed = v.status(BuildRun.Step.CHECK) == BuildRun.Status.DONE || v.check != null && v.check.passed();
        for (int z = 0; z < layers.size(); z++) {
            Layer layer = layers.get(z);
            float py = OY + 3.0F * HH - (z + 0.5F) * HZ;
            boolean right = z % 2 == 0;
            long showAt = plus(layer.at, 0.75F);
            long tick = passed ? plus(checkAt, 0.4F + Math.max(0.0F, (py - 227.0F) / 485.0F) * 1.8F) : BuildView.NEVER;
            this.label(ui, layer.kind, layer.label, right ? 1 : -1, py, now, showAt, tick, hidden, room);
        }
        ModuleEngine.Summary sum = v.summary();
        if (sum != null && knobAt != BuildView.NEVER) {
            String text = null;
            for (ModuleEngine.Block b : sum.blocks()) {
                if (b.kind() == ModuleEngine.Kind.SETTING) {
                    text = b.label();
                    break;
                }
            }
            if (text != null) {
                float knobTop = p(1.5F, 1.5F, layers.size() + 0.34F)[1];
                long tick = passed ? plus(checkAt, 0.4F) : BuildView.NEVER;
                this.label(ui, ModuleEngine.Kind.SETTING, text, 0, knobTop - 57.0F, now, plus(knobAt, 0.75F), tick, hidden,
                        room);
            }
        }
    }

    /**
     * One {@code .lb}: side 1 right of the tower, -1 left of it, 0 above it; {@code cy} its middle. The whole pill, tag
     * and tick included, stays between {@code room}'s edges: a long text ends in "…" (the card keeps it whole).
     */
    private void label(Ui6Context ui, ModuleEngine.Kind kind, String text, int side, float cy, long now, long showAt, long tick,
                       float alpha, float[] room) {
        float a = progress(now, showAt, 0.35F) * alpha;
        if (a <= 0.0F) {
            return;
        }
        Ui6Canvas c = ui.canvas();
        String kindText = kindWord(kind);
        float kindW = kindWidth(ui, kindText);
        float space = side > 0 ? room[1] - (OX + 2.0F * HW + 22.0F)
                : side < 0 ? OX - 2.0F * HW - 22.0F - room[0]
                : 2.0F * Math.min(OX - room[0], room[1] - OX);
        // The tick's place is kept from the start, so the text doesn't shorten again when it lands.
        float textRoom = space - (10.0F + 10.0F + 8.0F + kindW + 8.0F + 14.0F + 18.0F);
        String fitted = c.fit(AiLook.light(), text, 14.0F, Math.max(40.0F, Math.min(260.0F, textRoom)));
        float textW = ui.textWidth(AiLook.light(), fitted, 14.0F);
        float tickP = progress(now, tick, 0.2F);
        float w = 10.0F + 10.0F + 8.0F + kindW + 8.0F + textW + 14.0F + (after(now, tick) ? 18.0F : 0.0F);
        float slide = side == 0 ? 0.0F : tween(now, showAt, 0.5F, side > 0 ? -8.0F : 8.0F, 0.0F, OUT5);
        float lift = side == 0 ? tween(now, showAt, 0.5F, -8.0F, 0.0F, OUT5) : 0.0F;
        float x;
        if (side > 0) {
            x = OX + 2.0F * HW + 22.0F;
        } else if (side < 0) {
            x = OX - 2.0F * HW - 22.0F - w;
        } else {
            x = OX - w * 0.5F;
        }
        x += slide;
        float y = cy - 16.0F + lift;
        c.push();
        c.opacity(a);
        // The lead to the tower: a short line and a dot.
        int lead = 0x381B1E23;
        if (side > 0) {
            c.line(x - 18.0F, cy, x - 2.0F, cy, 1.5F, lead);
            c.circle(x - 19.0F, cy, 3.0F, 0x471B1E23);
        } else if (side < 0) {
            c.line(x + w + 2.0F, cy, x + w + 18.0F, cy, 1.5F, lead);
            c.circle(x + w + 19.0F, cy, 3.0F, 0x471B1E23);
        } else {
            float mx = x + w * 0.5F;
            c.line(mx, y + 32.0F, mx, y + 52.0F, 1.5F, lead);
            c.circle(mx, y + 53.0F, 3.0F, 0x471B1E23);
        }
        c.shadow(x, y, w, 32.0F, 16.0F, new ShadowStyle(0.0F, 4.0F, 14.0F, 0.0F, 0x1A001630));
        c.roundRect(x, y, w, 32.0F, 16.0F, 0xFFFFFFFF, 1.0F, 0x0A000000);
        float at = x + 10.0F;
        c.roundRect(at, cy - 5.0F, 10.0F, 10.0F, 3.0F, colors(kind)[1]);
        at += 18.0F;
        at += kindLetters(ui, kindText, at, cy) + 8.0F;
        ui.textMiddle(AiLook.light(), fitted, at, cy, 14.0F, AiLook.ink());
        if (after(now, tick)) {
            float k = tween(now, tick, 0.5F, 0.3F, 1.0F, SPRING);
            float tx = at + textW + 2.0F + 8.0F;
            c.push();
            c.opacity(tickP);
            c.scaleAbout(k, tx, cy);
            c.circle(tx, cy, 8.0F, AiLook.success());
            checkMark(c, tx, cy, 9.0F, 0xFFFFFFFF);
            c.pop();
        }
        c.pop();
    }

    static String kindWord(ModuleEngine.Kind kind) {
        return switch (kind) {
            case WHEN -> JelloText.t("ai.build.kind.when", "WHEN");
            case IF -> JelloText.t("ai.build.kind.if", "IF");
            case DO -> JelloText.t("ai.build.kind.do", "DO");
            case SETTING -> JelloText.t("ai.build.kind.setting", "SETTING");
        };
    }

    private static float kindWidth(Ui6Context ui, String word) {
        float w = 0.0F;
        for (int i = 0; i < word.length(); i++) {
            w += ui.textWidth(AiLook.medium(), String.valueOf(word.charAt(i)), 11.0F) + 0.77F;
        }
        return w;
    }

    /** The kind word in 11 px letter-spaced capitals; returns its width. */
    private static float kindLetters(Ui6Context ui, String word, float x, float cy) {
        float at = x;
        for (int i = 0; i < word.length(); i++) {
            at += ui.textMiddle(AiLook.medium(), String.valueOf(word.charAt(i)), at, cy, 11.0F, AiLook.muted()) + 0.77F;
        }
        return at - x;
    }

    /** A tick, {@code size} wide, centred on (cx, cy). */
    static void checkMark(Ui6Canvas c, float cx, float cy, float size, int color) {
        float u = size / 10.0F;
        c.polyline(new float[]{cx - 3.0F * u, cy + 0.2F * u, cx - 0.8F * u, cy + 2.4F * u, cx + 3.0F * u, cy - 2.0F * u},
                1.8F * u, 0.0F, 0.0F, color);
    }

    // ---- Words, sweep and panels -------------------------------------------------------------------------------

    /** The understood words: they pop up around the plate, then fly into it as the hooks are chosen. */
    private void words(Ui6Context ui, float x, float y, BuildView v, long now) {
        ModulePlan plan = v.plan;
        if (plan == null) {
            return;
        }
        Ui6Canvas c = ui.canvas();
        long hooks = v.activeAt(BuildRun.Step.HOOKS);
        int n = Math.min(plan.words().size(), WORD_AT.length);
        for (int i = 0; i < n; i++) {
            String word = c.fit(AiLook.ui(), plan.words().get(i), 15.0F, 220.0F);
            long at = plus(v.planAt, 0.05F + i * 0.32F);
            long fly = plus(hooks, 0.15F + i * 0.07F);
            float a = progress(now, at, 0.35F) * (1.0F - progress(now, plus(fly, 0.3F), 0.25F));
            if (a <= 0.0F) {
                continue;
            }
            float w = 12.0F + 9.0F + 8.0F + ui.textWidth(AiLook.ui(), word, 15.0F) + 15.0F;
            float f = BuildAnim.IN.at(progress(now, fly, 0.55F));
            float cx = WORD_AT[i][0] + (OX - WORD_AT[i][0]) * f;
            float cy = WORD_AT[i][1] + tween(now, at, 0.6F, 10.0F, 0.0F, OUT5) + (528.0F - WORD_AT[i][1]) * f;
            float k = tween(now, at, 0.6F, 0.8F, 1.0F, SPRING) * (1.0F - 0.65F * f);
            c.push();
            c.opacity(a);
            c.translate(x, y);
            c.scaleAbout(k, cx, cy);
            float bx = cx - w * 0.5F;
            float by = cy - 17.0F;
            c.shadow(bx, by, w, 34.0F, 17.0F, new ShadowStyle(0.0F, 6.0F, 18.0F, 0.0F, 0x1F001630));
            c.roundRect(bx, by, w, 34.0F, 17.0F, 0xFFFFFFFF, 1.0F, 0x0A000000);
            c.circle(bx + 12.0F + 4.5F, cy, 4.5F, wordColor(plan, plan.words().get(i)));
            ui.textMiddle(AiLook.ui(), word, bx + 12.0F + 9.0F + 8.0F, cy, 15.0F, AiLook.ink());
            c.pop();
        }
    }

    /** A word's dot takes the colour of the block it went into: WHEN blue, IF amber, DO green. */
    static int wordColor(ModulePlan plan, String word) {
        String w = word.toLowerCase(Locale.ROOT);
        List<List<String>> kinds = List.of(plan.when(), plan.rules(), plan.does());
        int[] colors = {BLUE[1], AMBER[1], GREEN[1]};
        for (int k = 0; k < kinds.size(); k++) {
            for (String label : kinds.get(k)) {
                if (label.toLowerCase(Locale.ROOT).contains(w)) {
                    return colors[k];
                }
            }
        }
        for (int k = 0; k < kinds.size(); k++) {
            for (String label : kinds.get(k)) {
                String l = label.toLowerCase(Locale.ROOT);
                for (String part : w.split("[^\\p{L}\\p{N}]+")) {
                    if (part.length() >= 4 && l.contains(part)) {
                        return colors[k];
                    }
                }
            }
        }
        return AiLook.accent();
    }

    /** The safety check's sweep down the blocks. */
    private void scan(Ui6Context ui, float x, float y, BuildView v, long now) {
        long at = plus(v.activeAt(BuildRun.Step.CHECK), 0.4F);
        float a = progress(now, plus(at, -0.05F), 0.25F) * (1.0F - progress(now, plus(at, 1.6F), 0.3F));
        if (a <= 0.0F) {
            return;
        }
        Ui6Canvas c = ui.canvas();
        float top = y + tween(now, at, 1.8F, 165.0F, 650.0F, BuildAnim.LIN);
        float left = x + 190.0F;
        float side = 480.0F * 0.22F;
        float mid = 480.0F - 2.0F * side;
        int soft = AiLook.accent(0.12F * a);
        int clear = AiLook.accent(0.0F);
        int line = AiLook.accent(0.9F * a);
        c.gradient(left, top, side, 60.0F, 0.0F, clear, clear, soft, clear);
        c.gradientV(left + side, top, mid, 60.0F, 0.0F, clear, soft);
        c.gradient(left + side + mid, top, side, 60.0F, 0.0F, clear, clear, clear, soft);
        c.gradientH(left, top + 60.0F, side, 2.0F, 0.0F, clear, line);
        c.rect(left + side, top + 60.0F, mid, 2.0F, line);
        c.gradientH(left + side + mid, top + 60.0F, side, 2.0F, 0.0F, line, clear);
    }

    /** The white glass panel the script and the test run sit on. */
    private static void glassPanel(Ui6Canvas c, float x, float y, float w, float h) {
        c.shadow(x, y, w, h, 18.0F, new ShadowStyle(0.0F, 18.0F, 44.0F, 0.0F, 0x29001630));
        c.roundRect(x, y, w, h, 18.0F, 0xEBFFFFFF, 1.0F, 0x0A000000);
    }

    /** The script typing in, its file name and "Jello script". */
    private void codePanel(Ui6Context ui, float x, float y, BuildView v, long now, long[] window) {
        float a = fade(now, plus(window[0], 0.3F), 0.5F, window[1] == BuildView.NEVER ? BuildView.NEVER : window[1] - 150L, 0.3F);
        if (a <= 0.0F || v.script == null && !after(now, window[0])) {
            return;
        }
        Ui6Canvas c = ui.canvas();
        float slide = tween(now, plus(window[0], 0.3F), 0.6F, 30.0F, 0.0F, OUT5)
                + tween(now, window[1] == BuildView.NEVER ? BuildView.NEVER : window[1] - 150L, 0.4F, 0.0F, 20.0F, BuildAnim.IN);
        float px = x + 450.0F + slide;
        float py = y + 170.0F;
        c.push();
        c.opacity(a);
        glassPanel(c, px, py, 384.0F, 316.0F);
        float iy = py + 18.0F;
        c.polyline(new float[]{px + 22, iy + 1, px + 29, iy + 1, px + 32, iy + 4, px + 32, iy + 15, px + 22, iy + 15, px + 22, iy + 1},
                1.5F, 0.0F, 0.0F, AiLook.faint());
        String name = v.plan == null ? "module" : v.plan.name();
        ui.textMiddle(codeFont(), fileName(name), px + 42.0F, py + 26.0F, 13.0F, AiLook.muted());
        String chip = JelloText.t("ai.build.code.chip", "Jello script");
        AiKit.chip(ui, chip, AiKit.Chip.NEU, false, px + 384.0F - 18.0F - AiKit.chipWidth(ui, chip, false, 13.0F), py + 14.0F);
        c.rect(px, py + 52.0F, 384.0F, 1.0F, AiLook.divider());
        String typed = v.typedScript();
        String[] lines = typed.split("\n", -1);
        int visible = 9;
        int first = Math.max(0, lines.length - visible);
        c.push();
        c.clip(px, py + 54.0F, 384.0F, 316.0F - 56.0F);
        float ly = py + 62.0F;
        float end = px + 20.0F;
        for (int i = first; i < lines.length; i++) {
            end = codeLine(ui, lines[i], px + 20.0F, ly + 12.5F, 13.5F, 330.0F);
            ly += 25.0F;
        }
        if (v.typing()) {
            c.rect(end + 1.0F, ly - 25.0F + 4.5F, 2.0F, 16.0F, AiLook.accent());
        }
        c.pop();
        c.pop();
    }

    static Ui6Font codeFont() {
        return Ui6Font.get("uiRegular");
    }

    static String fileName(String module) {
        String base = module.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        return (base.isEmpty() ? "module" : base) + ".jello";
    }

    /** One line of the script, coloured like the board's: keywords, strings, numbers, calls. Returns where it ends. */
    static float codeLine(Ui6Context ui, String line, float x, float cy, float size, float maxW) {
        Ui6Canvas c = ui.canvas();
        Matcher m = TOKEN.matcher(line);
        int last = 0;
        float at = x;
        float limit = x + maxW;
        while (m.find() && at < limit) {
            if (m.start() > last) {
                at += ui.textMiddle(codeFont(), line.substring(last, m.start()), at, cy, size, CODE_INK);
            }
            int color;
            Ui6Font font = codeFont();
            if (m.group(1) != null) {
                color = 0xFFC9442D;
            } else if (m.group(2) != null) {
                color = 0xFFA23DB8;
                font = AiLook.medium();
            } else if (m.group(3) != null) {
                color = 0xFF2B57D6;
            } else {
                color = 0xFF2F7D8A;
            }
            at += ui.textMiddle(font, m.group(), at, cy, size, color);
            last = m.end();
        }
        if (last < line.length() && at < limit) {
            at += ui.textMiddle(codeFont(), line.substring(last), at, cy, size, CODE_INK);
        }
        return at;
    }

    /** The sandbox run: each scenario, what the module did, and a tick. */
    private void testPanel(Ui6Context ui, float x, float y, BuildView v, long now) {
        long open = testOpen(v);
        long close = testClose(v);
        float a = fade(now, plus(open, 0.25F), 0.5F, close == BuildView.NEVER ? BuildView.NEVER : close - 500L, 0.3F);
        if (a <= 0.0F) {
            return;
        }
        Ui6Canvas c = ui.canvas();
        float slide = tween(now, plus(open, 0.25F), 0.6F, 30.0F, 0.0F, OUT5)
                + tween(now, close == BuildView.NEVER ? BuildView.NEVER : close - 500L, 0.4F, 0.0F, 20.0F, BuildAnim.IN);
        float px = x + 450.0F + slide;
        float py = y + 160.0F;
        c.push();
        c.opacity(a);
        glassPanel(c, px, py, 384.0F, 400.0F);
        ui.textMiddle(AiLook.medium(), JelloText.t("ai.build.test.title", "Test run"), px + 22.0F, py + 31.0F, 17.0F, AiLook.ink());
        String chip = JelloText.t("ai.build.test.chip", "Sandbox");
        AiKit.chip(ui, chip, AiKit.Chip.NEU, false, px + 384.0F - 18.0F - AiKit.chipWidth(ui, chip, false, 13.0F), py + 16.0F);
        ui.textMiddle(AiLook.light(), JelloText.t("ai.build.test.sub", "Nothing in your world changes."), px + 22.0F, py + 57.0F,
                13.5F, AiLook.muted());
        c.rect(px + 22.0F, py + 80.0F, 340.0F, 1.0F, AiLook.divider());
        ModuleEngine.TestRun run = v.test;
        if (run == null) {
            ui.textMiddle(AiLook.light(), v.detail(BuildRun.Step.TEST), px + 22.0F, py + 108.0F, 14.0F, AiLook.muted());
            c.pop();
            return;
        }
        List<ModuleEngine.Outcome> outcomes = run.outcomes();
        int rows = Math.min(4, outcomes.size());
        long lastTick = v.testAt;
        for (int i = 0; i < rows; i++) {
            ModuleEngine.Outcome o = outcomes.get(i);
            long at = plus(v.testAt, 0.35F + i * 0.5F);
            long tick = plus(at, 0.3F);
            lastTick = tick;
            float ra = progress(now, at, 0.35F);
            if (ra <= 0.0F) {
                continue;
            }
            float ry = py + 92.0F + i * 58.0F + tween(now, at, 0.35F, 6.0F, 0.0F, OUT);
            c.push();
            c.opacity(ra);
            float nw = ui.textMiddle(AiLook.medium(), String.valueOf(i + 1), px + 22.0F, ry + 15.0F, 14.0F, AiLook.ink());
            AiKit.textFit(ui, AiLook.light(), o.scenario().given(), px + 32.0F + nw, ry + 15.0F - 8.4F, 14.0F, AiLook.ink(), 300.0F);
            AiKit.textFit(ui, AiLook.light(), o.result(), px + 32.0F + nw, ry + 39.0F - 8.1F, 13.5F, AiLook.muted(), 280.0F);
            if (after(now, tick)) {
                float k = tween(now, tick, 0.5F, 0.3F, 1.0F, SPRING);
                float tx = px + 384.0F - 22.0F - 9.0F;
                c.push();
                c.opacity(progress(now, tick, 0.2F));
                c.scaleAbout(k, tx, ry + 15.0F);
                c.circle(tx, ry + 15.0F, 9.0F, o.passed() ? AiLook.success() : AiLook.danger());
                if (o.passed()) {
                    checkMark(c, tx, ry + 15.0F, 10.0F, 0xFFFFFFFF);
                } else {
                    c.line(tx - 3.0F, ry + 12.0F, tx + 3.0F, ry + 18.0F, 1.8F, 0xFFFFFFFF);
                    c.line(tx + 3.0F, ry + 12.0F, tx - 3.0F, ry + 18.0F, 1.8F, 0xFFFFFFFF);
                }
                c.pop();
            }
            c.pop();
        }
        c.rect(px + 22.0F, py + 334.0F, 340.0F, 1.0F, AiLook.divider());
        float sa = progress(now, plus(lastTick, 0.1F), 0.35F);
        if (sa > 0.0F) {
            boolean all = run.allPassed();
            String sum = all ? JelloText.t("ai.build.test.allPassed", "{0} of {1} tests passed", run.passed(), outcomes.size())
                    : JelloText.t("ai.build.test.somePassed", "{0} of {1} passed", run.passed(), outcomes.size());
            ui.textMiddle(AiLook.medium(), sum, px + 22.0F, py + 359.0F + 4.0F * (1.0F - sa), 15.0F,
                    Ui6Color.mulAlpha(all ? AiLook.successInk() : AiLook.warnInk(), sa));
        }
        c.pop();
    }

    // ---- The module --------------------------------------------------------------------------------------------

    /** The blocks become the module's tile in the middle, which then flies to the card's corner. */
    private void tile(Ui6Context ui, float x, float y, long now, long readyAt, long readyEnd) {
        long at = plus(readyAt, 0.9F);
        if (readyEnd == BuildView.NEVER || !after(now, at)) {
            return;
        }
        Ui6Canvas c = ui.canvas();
        long fly = plus(readyEnd, 0.4F);
        float f = INOUT.at(progress(now, fly, 0.9F));
        // Once the card is up the card draws the tile itself.
        if (after(now, plus(fly, 0.9F))) {
            return;
        }
        float k = tween(now, at, 0.9F, 0.35F, 1.0F, SPRING) * (1.0F + (64.0F / 150.0F - 1.0F) * f);
        float cx = x + 430.0F - 334.0F * f;
        float cy = y + 404.0F - 308.0F * f;
        c.push();
        c.opacity(progress(now, at, 0.3F));
        c.scaleAbout(k, cx, cy);
        tileIcon(c, cx - 75.0F, cy - 75.0F, 150.0F, true);
        c.pop();
    }

    /** The module's tile: the accent-to-green square with the stacked layers. */
    static void tileIcon(Ui6Canvas c, float x, float y, float size, boolean shadow) {
        float r = size * 36.0F / 150.0F;
        if (shadow) {
            c.shadow(x, y, size, size, r, new ShadowStyle(0.0F, size * 0.12F, size * 0.27F, 0.0F, 0x59145AA0));
        }
        c.gradient(x, y, size, size, r, 0xFF62B0FA, 0xFF3D99F6, 0xFF2FBF6A, 0xFF3FA6E8);
        float u = size * 86.0F / 150.0F / 86.0F;
        float gx = x + (size - 86.0F * u) * 0.5F;
        float gy = y + (size - 86.0F * u) * 0.5F;
        c.triangle(gx + 43 * u, gy + 14 * u, gx + 70 * u, gy + 27.5F * u, gx + 43 * u, gy + 41 * u, 0.0F, 0xF2FFFFFF);
        c.triangle(gx + 43 * u, gy + 14 * u, gx + 43 * u, gy + 41 * u, gx + 16 * u, gy + 27.5F * u, 0.0F, 0xF2FFFFFF);
        int[] alphas = {0xD9FFFFFF, 0xB3FFFFFF, 0x8CFFFFFF};
        for (int i = 0; i < 3; i++) {
            float yy = gy + (37.5F + 11.0F * i) * u;
            c.polyline(new float[]{gx + 16 * u, yy, gx + 43 * u, yy + 13.5F * u, gx + 70 * u, yy}, 5.0F * u, 0.0F, 0.0F, alphas[i]);
        }
    }

    // ---- The card ----------------------------------------------------------------------------------------------

    private int scriptTop;

    /** An element of the card fading up in turn after {@code cardAt}. */
    private static float stagger(long now, long cardAt, int i) {
        return progress(now, plus(cardAt, 0.4F + i * 0.055F), 0.45F);
    }

    /** The readable card: how it works (from the engine's summary), its settings, the safety note, the buttons. */
    private Action card(Ui6Context ui, float x, float y, BuildView v, ModuleEngine.Summary sum, long now, long cardAt, boolean on,
                        long onAt) {
        Ui6Canvas c = ui.canvas();
        float w = 804.0F;
        float h = 724.0F;
        float cx = x + 28.0F;
        float cy = y + 28.0F + tween(now, cardAt, 0.8F, 18.0F, 0.0F, OUT5);
        Action action = Action.NONE;
        c.push();
        c.opacity(progress(now, cardAt, 0.45F));
        c.scaleAbout(tween(now, cardAt, 0.8F, 0.97F, 1.0F, OUT5), cx + w * 0.5F, cy + h * 0.5F);
        c.shadow(cx, cy, w, h, 22.0F, new ShadowStyle(0.0F, 10.0F, 40.0F, 0.0F, 0x1F001630));
        c.roundRect(cx, cy, w, h, 22.0F, 0xFFFFFFFF, 1.0F, 0x08000000);
        tileIcon(c, cx + 36.0F, cy + 36.0F, 64.0F, true);
        int i = 0;
        float a = stagger(now, cardAt, i++);
        String category = categoryName(sum.category());
        c.push();
        c.opacity(a);
        ui.textMiddle(AiLook.medium(), c.fit(AiLook.medium(), sum.name(), 28.0F, 520.0F), cx + 120.0F, cy + 51.0F + 8.0F * (1.0F - a),
                28.0F, AiLook.ink());
        c.pop();
        a = stagger(now, cardAt, i++);
        ui.textMiddle(AiLook.light(), JelloText.t("ai.build.card.sub", "{0} · made with Jello AI · just now", category),
                cx + 120.0F, cy + 80.0F + 8.0F * (1.0F - a), 14.0F, Ui6Color.mulAlpha(AiLook.muted(), a));
        a = stagger(now, cardAt, i++);
        c.push();
        c.opacity(a);
        float onP = progress(now, plus(onAt, 0.15F), 0.25F);
        String chipText = on ? JelloText.t("ai.build.chip.on", "On") : JelloText.t("ai.build.chip.ready", "Ready");
        AiKit.Chip chipKind = on ? AiKit.Chip.SOLID : AiKit.Chip.OK;
        float chipW = AiKit.chipWidth(ui, chipText, true, 13.0F);
        if (on) {
            c.scaleAbout(tween(now, plus(onAt, 0.15F), 0.5F, 0.8F, 1.0F, SPRING), cx + w - 36.0F - chipW * 0.5F, cy + 57.0F);
            c.opacity(onP);
        }
        AiKit.chip(ui, chipText, chipKind, true, cx + w - 36.0F - chipW, cy + 44.0F);
        c.pop();
        a = stagger(now, cardAt, i++);
        c.rect(cx + 36.0F, cy + 128.0F, w - 72.0F, 1.0F, Ui6Color.mulAlpha(AiLook.divider(), a));
        a = stagger(now, cardAt, i++);
        c.push();
        c.opacity(a);
        AiKit.sect(ui, JelloText.t("ai.build.card.how", "How it works"), cx + 36.0F, cy + 150.0F);
        c.pop();

        float rowTop = cy + 176.0F;
        for (ModuleEngine.Kind kind : new ModuleEngine.Kind[]{ModuleEngine.Kind.WHEN, ModuleEngine.Kind.IF, ModuleEngine.Kind.DO}) {
            List<ModuleEngine.Block> blocks = sum.blocks().stream().filter(b -> b.kind() == kind).toList();
            if (blocks.isEmpty()) {
                continue;
            }
            a = stagger(now, cardAt, i++);
            c.push();
            c.opacity(a);
            float mid = rowTop + 23.0F + 8.0F * (1.0F - a);
            miniCube(c, cx + 36.0F, mid - 15.0F, colors(kind));
            float kx = cx + 36.0F + 44.0F;
            int kc = switch (kind) {
                case WHEN -> 0xFF2B7FD6;
                case IF -> 0xFFA86400;
                default -> 0xFF1F8F43;
            };
            String word = kindWord(kind);
            float at = kx;
            for (int ch = 0; ch < word.length(); ch++) {
                at += ui.textMiddle(AiLook.medium(), String.valueOf(word.charAt(ch)), at, mid, 12.0F, kc) + 0.84F;
            }
            rich(ui, sentence(kind, blocks), values(blocks), kx + 60.0F, mid, cx + w - 36.0F - (kx + 60.0F));
            c.pop();
            rowTop += 54.0F;
        }

        float setTop = rowTop + 22.0F;
        a = stagger(now, cardAt, i++);
        c.push();
        c.opacity(a);
        AiKit.sect(ui, JelloText.t("ai.build.card.settings", "Settings"), cx + 36.0F, setTop);
        c.pop();
        float rowY = setTop + 26.0F;
        int shown = 0;
        for (ModuleEngine.Setting s : sum.settings()) {
            if (s.type() == ModuleEngine.SettingType.KEY || shown == 2) {
                continue;
            }
            shown++;
            a = stagger(now, cardAt, i++);
            c.push();
            c.opacity(a);
            float mid = rowY + 22.0F;
            AiKit.textFit(ui, AiLook.light(), s.label(), cx + 36.0F, mid - 9.6F, 16.0F, AiLook.ink(), 230.0F);
            if (s.type() == ModuleEngine.SettingType.SLIDER && s.max() > s.min()) {
                float tx = cx + 36.0F + 240.0F;
                float frac = (float) Math.max(0.0, Math.min(1.0, (s.value() - s.min()) / (s.max() - s.min())));
                c.roundRect(tx, mid - 2.0F, 330.0F, 4.0F, 2.0F, AiLook.track());
                c.roundRect(tx, mid - 2.0F, Math.max(4.0F, 330.0F * frac), 4.0F, 2.0F, AiLook.accent());
            }
            ui.textMiddle(AiLook.light(), s.shown(), cx + w - 36.0F, mid, 15.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
            c.pop();
            rowY += 52.0F;
        }
        a = stagger(now, cardAt, i++);
        c.push();
        c.opacity(a);
        String key = JelloText.t("ai.build.card.keyNone", "None");
        for (ModuleEngine.Setting s : sum.settings()) {
            if (s.type() == ModuleEngine.SettingType.KEY) {
                key = s.shown();
            }
        }
        ui.textMiddle(AiLook.light(), JelloText.t("ai.build.card.keybind", "Keybind"), cx + 36.0F, rowY + 22.0F, 16.0F, AiLook.ink());
        ui.textMiddle(AiLook.light(), key, cx + 36.0F + 240.0F, rowY + 22.0F, 15.0F, AiLook.muted());
        c.pop();
        rowY += 60.0F;
        a = stagger(now, cardAt, i++);
        c.rect(cx + 36.0F, rowY, w - 72.0F, 1.0F, Ui6Color.mulAlpha(AiLook.divider(), a));
        a = stagger(now, cardAt, i++);
        c.push();
        c.opacity(a);
        com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon.SHIELD.draw(c, cx + 36.0F, rowY + 22.0F, 16.0F, AiLook.muted());
        String safe = sum.safety().isEmpty()
                ? JelloText.t("ai.build.card.safe",
                        "Uses only Jello's hooks. It can't touch your files, the network or other programs. Allowed on this server.")
                : JelloText.t("ai.build.card.hooks", "Uses only Jello's hooks.") + " " + String.join(" ", sum.safety());
        AiKit.para(ui, safe,
                cx + 62.0F, rowY + 20.0F, w - 98.0F, 14.0F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2);
        c.pop();

        a = stagger(now, cardAt, i);
        boolean live = a > 0.6F;
        c.push();
        c.opacity(a);
        float by = cy + 644.0F;
        String show = JelloText.t("ai.build.card.showScript", "Show script");
        if (AiKit.button(ui, AiKit.part(this.id, "show"), cx + 36.0F, by, AiKit.Btn.SEC, show, null, false, live)) {
            action = Action.SHOW_SCRIPT;
        }
        float next = cx + 36.0F + AiKit.buttonWidth(ui, AiKit.Btn.SEC, show, null, false) + 12.0F;
        if (AiKit.button(ui, AiKit.part(this.id, "change"), next, by, AiKit.Btn.SEC,
                JelloText.t("ai.build.card.change", "Change something"), null, false, live)) {
            action = Action.CHANGE;
        }
        float onW = 150.0F;
        float onX = cx + w - 36.0F - onW;
        String notNow = JelloText.t("ai.build.card.notNow", "Not now");
        float nnW = AiKit.buttonWidth(ui, AiKit.Btn.GHOST, notNow, null, false);
        if (!on && AiKit.button(ui, AiKit.part(this.id, "notNow"), onX - 20.0F - nnW, by, AiKit.Btn.GHOST, notNow, null, false, live)) {
            action = Action.NOT_NOW;
        }
        String switchOn = JelloText.t("ai.build.card.switchOn", "Switch on");
        float pad = (onW - ui.textWidth(AiLook.ui(), switchOn, 16.0F)) * 0.5F;
        if (!on) {
            if (AiKit.button(ui, AiKit.part(this.id, "on"), onX, by, AiKit.Btn.PRI, switchOn, null, false, live, pad)) {
                action = Action.SWITCH_ON;
            }
        } else {
            float g = progress(now, onAt, 0.25F);
            float bh = AiKit.buttonHeight(false);
            c.roundRect(onX, by, onW, bh, bh * 0.5F, Ui6Color.lerp(AiLook.accent(), AiLook.success(), g));
            String onText = JelloText.t("ai.build.chip.on", "On");
            float tw = ui.textWidth(AiLook.ui(), onText, 16.0F) + 22.0F;
            float tx = onX + (onW - tw) * 0.5F;
            float l = progress(now, plus(onAt, 0.07F), 0.3F);
            c.push();
            c.opacity(l);
            checkMark(c, tx + 7.0F, by + bh * 0.5F, 14.0F, 0xFFFFFFFF);
            ui.textMiddle(AiLook.ui(), onText, tx + 22.0F, by + bh * 0.5F + 4.0F * (1.0F - l), 16.0F, 0xFFFFFFFF);
            c.pop();
        }
        c.pop();
        c.pop();
        return action;
    }

    /** One row's words: the blocks of a kind joined ("Health is below 6 and no menu is open"). */
    static String sentence(ModuleEngine.Kind kind, List<ModuleEngine.Block> blocks) {
        StringBuilder out = new StringBuilder();
        String joint = switch (kind) {
            case WHEN -> JelloText.t("ai.build.card.or", " or ");
            case DO -> JelloText.t("ai.build.card.then", ", then ");
            default -> JelloText.t("ai.build.card.and", " and ");
        };
        for (int i = 0; i < blocks.size(); i++) {
            String text = blocks.get(i).text();
            if (i > 0) {
                out.append(joint);
                if (text.length() > 1 && Character.isUpperCase(text.charAt(0)) && !Character.isUpperCase(text.charAt(1))) {
                    text = Character.toLowerCase(text.charAt(0)) + text.substring(1);
                }
            }
            out.append(text);
        }
        return out.toString();
    }

    private static List<String> values(List<ModuleEngine.Block> blocks) {
        List<String> out = new ArrayList<>();
        for (ModuleEngine.Block b : blocks) {
            out.addAll(b.values());
        }
        return out;
    }

    /** Words with each of {@code values} in an accent pill, cut short at {@code maxW}. */
    private static void rich(Ui6Context ui, String text, List<String> values, float x, float cy, float maxW) {
        Ui6Canvas c = ui.canvas();
        float at = x;
        float end = x + maxW;
        int from = 0;
        int vi = 0;
        while (from < text.length() && at < end) {
            int hit = -1;
            String value = null;
            for (int k = vi; k < values.size() && hit < 0; k++) {
                int found = wordAt(text, values.get(k), from);
                if (found >= 0) {
                    hit = found;
                    value = values.get(k);
                    vi = k + 1;
                }
            }
            String plain = hit < 0 ? text.substring(from) : text.substring(from, hit);
            if (!plain.isEmpty()) {
                String fitted = c.fit(AiLook.light(), plain, 16.0F, end - at);
                at += ui.textMiddle(AiLook.light(), fitted, at, cy, 16.0F, AiLook.ink());
                if (!fitted.equals(plain)) {
                    return;
                }
            }
            if (hit < 0) {
                return;
            }
            float pw = ui.textWidth(AiLook.ui(), value, 15.0F) + 20.0F;
            if (at + 4.0F + pw > end) {
                return;
            }
            c.roundRect(at + 4.0F, cy - 13.0F, pw, 26.0F, 8.0F, AiLook.accentSoft());
            ui.textMiddle(AiLook.ui(), value, at + 14.0F, cy, 15.0F, AiLook.accent());
            at += pw + 8.0F;
            from = hit + value.length();
        }
    }

    /** Where {@code word} starts in {@code text} at or after {@code from}, as a whole word; -1 if nowhere. */
    static int wordAt(String text, String word, int from) {
        if (word.isEmpty()) {
            return -1;
        }
        int at = text.indexOf(word, from);
        while (at >= 0) {
            boolean before = at == 0 || !Character.isLetterOrDigit(text.charAt(at - 1));
            int e = at + word.length();
            boolean afterOk = e >= text.length() || !Character.isLetterOrDigit(text.charAt(e));
            if (before && afterOk) {
                return at;
            }
            at = text.indexOf(word, at + 1);
        }
        return -1;
    }

    /** The card rows' 30 px cube. */
    private static void miniCube(Ui6Canvas c, float x, float y, int[] col) {
        c.triangle(x + 15, y + 4, x + 26, y + 9.5F, x + 15, y + 15, 0.0F, col[0]);
        c.triangle(x + 15, y + 4, x + 15, y + 15, x + 4, y + 9.5F, 0.0F, col[0]);
        c.triangle(x + 4, y + 9.5F, x + 15, y + 15, x + 15, y + 26, 0.0F, col[1]);
        c.triangle(x + 4, y + 9.5F, x + 15, y + 26, x + 4, y + 20.5F, 0.0F, col[1]);
        c.triangle(x + 26, y + 9.5F, x + 15, y + 15, x + 15, y + 26, 0.0F, col[2]);
        c.triangle(x + 26, y + 9.5F, x + 15, y + 26, x + 26, y + 20.5F, 0.0F, col[2]);
    }

    // ---- Show script -------------------------------------------------------------------------------------------

    /** The script, read only, numbered, with Copy and Done (board mb02, frame 6). */
    private Action scriptView(Ui6Context ui, float x, float y, BuildView v, String script) {
        Ui6Canvas c = ui.canvas();
        float w = 804.0F;
        float h = 724.0F;
        float px = x + 28.0F;
        float py = y + 28.0F;
        c.shadow(px, py, w, h, 22.0F, new ShadowStyle(0.0F, 10.0F, 40.0F, 0.0F, 0x1F001630));
        c.roundRect(px, py, w, h, 22.0F, 0xFFFFFFFF, 1.0F, 0x08000000);
        float iy = py + 50.0F;
        c.polyline(new float[]{px + 42, iy - 6, px + 37, iy, px + 42, iy + 6}, 1.8F, 0.0F, 0.0F, AiLook.ink());
        c.polyline(new float[]{px + 48, iy - 6, px + 53, iy, px + 48, iy + 6}, 1.8F, 0.0F, 0.0F, AiLook.ink());
        String name = v.installed != null ? v.installed.name() : v.plan != null ? v.plan.name() : "";
        ui.textMiddle(AiLook.medium(), JelloText.t("ai.build.script.title", "{0} script", name), px + 64.0F, iy, 24.0F, AiLook.ink());
        String chip = JelloText.t("ai.build.script.readOnly", "Read only");
        AiKit.chip(ui, chip, AiKit.Chip.NEU, false, px + w - 36.0F - AiKit.chipWidth(ui, chip, false, 13.0F), py + 38.0F);
        String[] lines = script.split("\n", -1);
        ui.textMiddle(AiLook.light(), JelloText.t("ai.build.script.sub", "{0} · {1} lines · written by Jello AI · read only",
                fileName(name), lines.length), px + 36.0F, py + 81.0F, 14.0F, AiLook.muted());
        c.rect(px + 36.0F, py + 112.0F, w - 72.0F, 1.0F, AiLook.divider());
        float areaTop = py + 122.0F;
        float areaH = 270.0F;
        int fits = (int) (areaH / 25.0F);
        float wheel = ui.input.scroll(AiKit.part(this.id, "code"), px, areaTop, w, areaH);
        this.scriptTop = Math.max(0, Math.min(Math.max(0, lines.length - fits), this.scriptTop - Math.round(wheel * 3.0F)));
        c.push();
        c.clip(px, areaTop, w, areaH);
        for (int i = this.scriptTop; i < lines.length && i < this.scriptTop + fits + 1; i++) {
            float cy = areaTop + 12.5F + (i - this.scriptTop) * 25.0F;
            ui.textMiddle(codeFont(), String.valueOf(i + 1), px + 62.0F, cy, 13.0F, AiLook.faint(), Ui6Canvas.Align.RIGHT);
            codeLine(ui, lines[i], px + 76.0F, cy, 14.0F, w - 112.0F);
        }
        c.pop();
        c.rect(px + 36.0F, py + 400.0F, w - 72.0F, 1.0F, AiLook.divider());
        AiKit.para(ui, JelloText.t("ai.build.script.note",
                        "To change it, tell Jello AI what to change. Jello checks and tests every change before it's saved."),
                px + 36.0F, py + 420.0F, w - 72.0F, 13.0F, 19.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2);
        Action action = Action.NONE;
        float by = py + 644.0F;
        if (AiKit.button(ui, AiKit.part(this.id, "copy"), px + 36.0F, by, AiKit.Btn.SEC,
                JelloText.t("ai.build.script.copy", "Copy"), null, false, true)) {
            action = Action.COPY;
        }
        String done = JelloText.t("ai.build.script.done", "Done");
        float dw = AiKit.buttonWidth(ui, AiKit.Btn.PRI, done, null, false);
        if (AiKit.button(ui, AiKit.part(this.id, "done"), px + w - 36.0F - dw, by, AiKit.Btn.PRI, done, null, false, true)) {
            action = Action.DONE;
        }
        return action;
    }
}
