package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.render.AiRoute;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLookPrefs;
import com.mentalfrostbyte.jello.ai.render.AiHudWords;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiFarmWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Jello AI on the Atlas (beta 5, boards 16 and 17). Right-clicking the map opens Jello AI's menu and its Go to panel,
 * which plans a path to the spot in the background; "Mine an area here…" opens the Area panel and "Farm an area here…" the
 * Farm panel, where a drag on the map picks the box. The map shows the path Jello AI plans or walks and the box ({@link AiAtlasMap}), and the strip at the
 * bottom of the side column shows the preview or the running job. The Atlas calls in at four places: {@link #menu} and
 * {@link #map} from MapPane, {@link #view} and the strip ({@link #owns}, {@link #strip}) from AtlasScreen.
 */
final class AiAtlas {
    /** The strip's room at the bottom of the side column: the card and its margins. */
    static final float STRIP = 128;

    private static final Map<AtlasScreen, State> STATES = new WeakHashMap<>();

    private static final class State {
        @Nullable View view;
        AtlasScreen.Board over = AtlasScreen.Board.HOME;
        float shown;
        @Nullable Strip last;
    }

    /** What the strip shows: a preview (Go, Clear, Hub) or the running job (pause, Stop). */
    private record Strip(boolean job, String chip, String corner, String title, String value, float fraction, int color,
                         String foot, boolean ready, boolean paused) {
    }

    private AiAtlas() {
    }

    private static State state(AtlasScreen screen) {
        return STATES.computeIfAbsent(screen, s -> new State());
    }

    /** Jello AI is there to ask: an engine is in, and the map shows the player's dimension. */
    static boolean usable(AtlasScreen screen) {
        return JelloAi.get().available() && Minecraft.getInstance().player != null && screen.dim.equals(screen.playerDim());
    }

    // ------------------------------------------------------------------------------------------------ panels

    /** AtlasScreen's board: the Jello AI panel open over the current board, or null. Another board closes it. */
    static @Nullable View view(AtlasScreen screen) {
        State st = STATES.get(screen);
        if (st == null || st.view == null) {
            return null;
        }

        if (screen.board() != st.over) {
            leave(screen);
            return null;
        }

        return st.view;
    }

    static @Nullable View current(AtlasScreen screen) {
        State st = STATES.get(screen);
        return st == null ? null : st.view;
    }

    static void open(AtlasScreen screen, View view) {
        State st = state(screen);
        st.view = view;
        st.over = screen.board();
        screen.closeMenu();
        view.opened();
    }

    /** Back to the Atlas board the panel opened over; the Go to panel's preview ends unless it was sent off. */
    static void leave(AtlasScreen screen) {
        State st = STATES.get(screen);
        if (st != null && st.view != null) {
            View view = st.view;
            st.view = null;
            if (view instanceof AiGoToView go) {
                go.closed();
            }
        }
    }

    /** The Go to panel's preview went on as a job, into the queue or into the world: close the panel, keep it. */
    static void sentOff(AtlasScreen screen) {
        if (current(screen) instanceof AiGoToView go) {
            go.keep();
            leave(screen);
        }
    }

    /** MapPane's right-click: Jello AI's menu and Go to panel for the spot; false leaves the Atlas's own menu. */
    static boolean menu(AtlasScreen screen, MapPane map, float px, float py) {
        if (!usable(screen)) {
            return false;
        }

        AiGoToView go = current(screen) instanceof AiGoToView open ? open : null;
        if (go == null) {
            leave(screen);
            go = new AiGoToView(screen);
            open(screen, go);
        }

        go.pin(map.blockAt(px, py), px, py);
        return true;
    }

    /**
     * Whether Jello AI draws a path on this map (its preview, or its job's route here). The live goto line then steps
     * aside: a job started through the pathing service is the same path, and it is drawn once, in the Jello AI look.
     */
    static boolean drawsRoute(AtlasScreen screen) {
        return AiAtlasMap.drawsRoute(screen);
    }

    /** MapPane's route layer: Jello AI's path, its marks and the Area panel's box. */
    static void map(Paint p, MapPane map, AtlasScreen screen, MapPane.Options options, float x, float y, float w, float h) {
        if (options.route) {
            AiAtlasMap.draw(p, map, screen, x, y, w, h);
        }
    }

    // ------------------------------------------------------------------------------------------------ strip

    /** Whether Jello AI's strip takes the goto strip's place this frame (it has a preview or a job, or is sliding away). */
    static boolean owns(AtlasScreen screen) {
        State st = state(screen);
        Strip now = JelloAi.get().available() ? content() : null;
        if (now != null) {
            st.last = now;
        }

        st.shown = screen.anim.appear("ai-strip", 0, now != null, Spring.SNAPPY);
        return st.last != null && st.shown > 0.001F;
    }

    /** The strip as a card at the bottom of the side column; returns the height it takes from the column. */
    static float strip(AtlasScreen screen, Paint p, float x, float bottom, float w) {
        State st = state(screen);
        Strip s = st.last;
        if (s == null) {
            return 0;
        }

        List<AiRoute.Move> moves = routeMoves();
        boolean ribbon = AiLookPrefs.pathLook() == AiLookPrefs.PathLook.RIBBON;
        float extra = moves == null ? 0 : ribbon ? 20 : moves.isEmpty() ? 0 : Math.min(4, moves.size()) * 22 + 4;
        float top = bottom - (STRIP + extra) * st.shown;
        float cx = x + 13;
        float cw = w - 26;
        float cy = top + 14;
        p.push();
        p.clip(x, top, w, bottom - top);
        p.shadow(cx, cy, cw, 100 + extra, 14, Style.Elevation.CARD);
        p.round(cx, cy, cw, 100 + extra, 14, Style.card());

        float chipW = p.textWidth(s.chip(), 11, Paint.Weight.MEDIUM) + 27;
        int text = s.color() == Style.accent() ? Style.accentText() : s.color();
        p.round(cx + 12, cy + 9, chipW, 20, 10, Ui6Color.withAlpha(s.color(), 0.12F));
        p.circle(cx + 22, cy + 19, 3, s.color());
        p.mid(s.chip(), cx + 29, cy + 19, 11, text, Paint.Weight.MEDIUM);
        p.mid(s.corner(), cx + cw - 12, cy + 19, 11, Style.ink3(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
        float valueW = p.textWidth(s.value(), 13, Paint.Weight.LIGHT);
        p.mid(p.fit(s.title(), 16, Paint.Weight.LIGHT, cw - 36 - valueW), cx + 12, cy + 42, 16, Style.ink(), Paint.Weight.LIGHT);
        p.mid(s.value(), cx + cw - 12, cy + 42, 13, Style.ink(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);

        if (moves != null) {
            routeCard(p, moves, ribbon, cx + 12, cy + 58, cw - 24);
        }

        cy += extra;
        JelloAi ai = JelloAi.get();
        Widgets kit = screen.widgets;
        if (s.job()) {
            p.round(cx + 12, cy + 56, cw - 24, 3, 1.5F, Style.wash(0.1F));
            if (s.fraction() > 0) {
                float f = kit.ease("ai-strip", "progress", Math.min(1, s.fraction()));
                p.round(cx + 12, cy + 56, Math.max(3, (cw - 24) * f), 3, 1.5F, s.color());
            }

            float stopX = cx + cw - 12 - 44;
            kit.tinted(p, "ai-strip-stop", stopX, cy + 67, 44, 22, null, t("ai.atlas.stop", "Stop"), Style.danger(0.12F), Style.danger(),
                    ai::stop);
            float pauseX = stopX - 8 - 11;
            boolean hover = screen.hits.hover("ai-strip-pause");
            p.circle(pauseX, cy + 78, 11, Style.wash(hover ? 0.12F : 0.07F));
            p.icon(s.paused() ? "play" : "pause", pauseX - 6, cy + 72, 12, Style.ink(), 2);
            screen.hits.add("ai-strip-pause", pauseX - 11, cy + 67, 22, 22).click(ai::togglePause);
            p.mid(p.fit(s.foot(), 11, Paint.Weight.LIGHT, pauseX - 11 - 8 - cx - 12), cx + 12, cy + 78, 11, Style.ink3(), Paint.Weight.LIGHT);
        } else {
            float at = cx + 12;
            if (s.ready()) {
                kit.tinted(p, "ai-strip-go", at, cy + 64, 52, 24, "arrow", t("ai.atlas.go", "Go"), Style.accent(), Style.onAccent(), () -> {
                    if (AiActions.handle(ai::goPreview)) {
                        sentOff(screen);
                    }
                });
                at += 60;
            }

            kit.tinted(p, "ai-strip-clear", at, cy + 64, 52, 24, null, t("ai.atlas.clear", "Clear"), Style.wash(0.07F), Style.ink(), () -> {
                ai.cancelPreview();
                if (current(screen) instanceof AiGoToView) {
                    leave(screen);
                }
            });
            kit.tinted(p, "ai-strip-hub", cx + cw - 12 - 56, cy + 64, 56, 24, null, t("ai.atlas.hub", "Hub »"), Style.wash(0.07F),
                    Style.ink(), AiScreens::openHub);
        }

        p.pop();
        return (STRIP + extra) * st.shown;
    }

    /**
     * The moves still ahead on the route the strip is about (the preview, else a walking job's), or null when it has no
     * path to list.
     */
    private static @Nullable List<AiRoute.Move> routeMoves() {
        JelloAi ai = JelloAi.get();
        RouteView preview = ai.previewRoute();
        RouteView view;
        int index = 0;
        if (ai.previewSpec() instanceof JobSpec.Farm || ai.status().job() instanceof JobSpec.Farm && preview.state() != RouteView.State.READY) {
            return null; // a farm goes from crop to crop: no moves to list
        }

        if (preview.state() == RouteView.State.READY) {
            view = preview;
        } else if (ai.status().active() && !ai.status().asking() && ai.status().mining() == null) {
            view = ai.route();
            index = Math.max(0, view.index());
        } else {
            return null;
        }

        if (view.path().size() < 2) {
            return null;
        }

        List<AiRoute.Move> out = new java.util.ArrayList<>();
        for (AiRoute.Move m : AiRoute.of(view).moves) {
            if (m.node() >= index || m.end() > index) {
                out.add(m);
            }
        }

        return out;
    }

    /**
     * Round 2's route card on the Atlas: Waymarks lists the moves with their numbers (the badges on the map, the signs in
     * the world); Ribbon says what its line, beads and grey mean.
     */
    private static void routeCard(Paint p, List<AiRoute.Move> moves, boolean ribbon, float x, float y, float w) {
        if (ribbon) {
            float lx = x;
            float cy = y + 8;
            p.round(lx, cy - 1.5F, 16, 3, 1.5F, Style.accent());
            lx += 22;
            lx += p.mid(t("ai.atlas.planned", "planned"), lx, cy, 10, Style.ink3(), Paint.Weight.LIGHT) + 12;
            for (int i = 0; i < 3; i++) {
                p.ring(lx + 3 + i * 7, cy, 2.4F, 1.2F, Style.accent());
            }

            lx += 26;
            lx += p.mid(t("ai.atlas.rough", "rough, past loaded chunks"), lx, cy, 10, Style.ink3(), Paint.Weight.LIGHT) + 12;
            p.round(lx, cy - 3, 6, 6, 1, Style.wash(0.45F));
            p.mid(t("ai.atlas.walked", "walked"), lx + 11, cy, 10, Style.ink3(), Paint.Weight.LIGHT);
            return;
        }

        AiRoute route = null;
        JelloAi ai = JelloAi.get();
        RouteView view = ai.previewRoute().state() == RouteView.State.READY ? ai.previewRoute() : ai.route();
        if (view.path().size() > 1) {
            route = AiRoute.of(view);
        }

        int index = view == ai.route() ? Math.max(0, view.index()) : 0;
        float ry = y;
        for (int i = 0; i < Math.min(4, moves.size()); i++) {
            AiRoute.Move m = moves.get(i);
            float cy = ry + 11;
            AiAtlasMap.badge(p, x + 8, cy, m, i + 1);
            String far = route != null ? AiWords.distance(route.distanceTo(index, m)) : "";
            float farW = p.textWidth(far, 11, Paint.Weight.LIGHT);
            p.mid(p.fit(m.words(), 12, Paint.Weight.LIGHT, w - 30 - farW - 8), x + 24, cy, 12, Style.ink(), Paint.Weight.LIGHT);
            p.mid(far, x + w, cy, 11, Style.ink3(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
            ry += 22;
        }
    }

    /** What the strip says now: the preview first (the panel or the world is showing it), else the running job. */
    private static @Nullable Strip content() {
        JelloAi ai = JelloAi.get();
        RouteView preview = ai.previewRoute();
        if (preview.state() != RouteView.State.NONE) {
            String chip = t("ai.atlas.chip_preview", "Jello AI · preview");
            if (ai.previewSpec() instanceof JobSpec.Farm farm) {
                return new Strip(false, chip, "", AiWords.jobName(farm), AiFarmWords.where(farm), -1, Style.accent(), "", true, false);
            }

            return switch (preview.state()) {
                case PLANNING -> new Strip(false, chip, "", t("ai.atlas.planning", "Planning the path…"), "", -1, Style.accent(), "", false,
                        false);
                case FAILED -> new Strip(false, chip, "", t("ai.atlas.no_path", "No path there"), "", -1, Style.danger(), "", false, false);
                default -> new Strip(false, chip,
                        preview.planMillis() >= 0 ? t("ai.atlas.planned_in", "Planned in {0} s",
                                JelloNumbers.decimal(preview.planMillis() / 1000.0, 2)) : "",
                        t("ai.atlas.ready", "Ready to go"), join(AiWords.distance(preview.distance()), AiWords.eta(preview.etaTicks())), -1,
                        Style.accent(), "", true, false);
            };
        }

        AiStatus s = ai.status();
        JobSpec job = s.job();
        if (!s.active() || job == null) {
            return null;
        }

        int color = switch (s.phase()) {
            case PAUSED, SAFETY_STOP -> Style.warning();
            case STUCK -> Style.danger();
            default -> Style.accent();
        };
        int queued = ai.queue().size();
        String corner = queued > 0 ? t("ai.atlas.job_of", "Job 1 of {0}", queued + 1) : "";
        String value;
        String foot;
        AiStatus.Mining m = s.mining();
        if (job instanceof JobSpec.Farm farm && s.farming() != null) {
            int done = AiFarmWords.inRound(s);
            value = s.farming().ripeFound() > 0 ? AiWords.num(done) + " / " + AiWords.num(Math.max(done, s.farming().ripeFound())) : "";
            foot = join(AiFarmWords.where(farm), AiWords.clock(System.currentTimeMillis() - s.startedAtMs()));
        } else if (m != null) {
            value = AiWords.num(m.gained()) + (m.wanted() > 0 ? " / " + AiWords.num(m.wanted()) : "");
            String how = job instanceof JobSpec.Mine mine ? AiWords.pattern(mine.pattern()) : AiWords.jobName(job);
            foot = join(how, "Y " + AiWords.coord(m.y()), AiWords.clock(System.currentTimeMillis() - s.startedAtMs()));
        } else {
            value = s.distanceLeft() >= 0 ? AiWords.distance(s.distanceLeft()) : "";
            foot = join(AiWords.step(s.stepKind(), s.step(), s.steps()),
                    s.etaTicks() >= 0 ? t("ai.atlas.left", "{0} left", AiWords.eta(s.etaTicks())) : "");
        }

        return new Strip(true, t("ai.atlas.chip_job", "Jello AI · {0}", AiWords.lower(AiWords.phase(s))), corner,
                AiWords.jobTitle(job, ai.route()), value, AiHudWords.fraction(s, job, ai.route()), color, foot, false,
                s.phase() == AiStatus.Phase.PAUSED);
    }

    // ------------------------------------------------------------------------------------------------ shared pieces

    /** A label on the map: a light pill with dark text ("You", "Bridge", "Not loaded yet"). */
    static void tag(Paint p, String text, float cx, float cy) {
        float w = tagWidth(p, text);
        p.shadow(cx - w / 2, cy - 11, w, 22, 11, Style.Elevation.CARD);
        p.round(cx - w / 2, cy - 11, w, 22, 11, Style.card(0.96F));
        p.mid(text, cx, cy, 12, Style.ink(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
    }

    /**
     * The width a kit segmented control needs so no label is cut: its widest label at the style's control size (Jello 5's
     * is bigger), at least {@code min}.
     */
    static float segmentedWidth(String[] labels, float h, float min) {
        float size = com.mentalfrostbyte.jello.ui6.Ui6Tokens.type("control").size() - (h >= 30.0F ? 0.0F : 1.0F);
        float widest = 0;
        for (String label : labels) {
            widest = Math.max(widest, com.mentalfrostbyte.jello.ui6.widgets.Ui6Context.medium().width(label, size));
        }
        return Math.max(min, (widest + 16.0F) * labels.length + 4.0F);
    }

    static float tagWidth(Paint p, String text) {
        return p.textWidth(text, 12, Paint.Weight.MEDIUM) + 18;
    }

    /** A filled label on the map ("0:52", the box's size). */
    static void chip(Paint p, String text, float cx, float cy, int fill, int color) {
        float w = p.textWidth(text, 11, Paint.Weight.MEDIUM) + 16;
        p.shadow(cx - w / 2, cy - 10, w, 20, 10, Style.Elevation.CARD);
        p.round(cx - w / 2, cy - 10, w, 20, 10, fill);
        p.mid(text, cx, cy, 11, color, Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
    }

    /** The pill at the top left of the map: an icon (or an item, by its id), what is going on, and the rest in grey (boards 16 and 17). */
    static void hint(AtlasScreen screen, Paint p, float left, float top, String icon, String bold, String rest) {
        float bw = p.textWidth(bold, 13, Paint.Weight.MEDIUM);
        float rw = p.textWidth(rest, 13, Paint.Weight.LIGHT);
        screen.widgets.pill(p, left, top, 36 + bw + 6 + rw + 14, 28);
        if (icon.indexOf(':') > 0) {
            p.kit(screen.kit, () -> {
                AiKit.item(screen.kit, icon, left + 12, top + 6, 16);
                return null;
            });
        } else {
            p.icon(icon, left + 13, top + 7, 14, Style.accent(), 2);
        }

        p.mid(bold, left + 36, top + 14, 13, Style.ink(), Paint.Weight.MEDIUM);
        p.mid(rest, left + 36 + bw + 6, top + 14, 13, Style.ink2(), Paint.Weight.LIGHT);
    }

    /** {@code text} in lines no wider than {@code width}. */
    static List<String> wrap(Paint p, String text, float size, Paint.Weight weight, float width) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
            String next = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
            if (!line.isEmpty() && p.textWidth(next, size, weight) > width) {
                lines.add(line);
                line = word;
            } else {
                line = next;
            }
        }

        if (!line.isEmpty()) {
            lines.add(line);
        }

        return lines;
    }

    static String join(String... parts) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part != null && !part.isEmpty()) {
                out.append(out.isEmpty() ? "" : " · ").append(part);
            }
        }

        return out.toString();
    }

    static String t(String key, String english, Object... args) {
        return AiWords.t(key, english, args);
    }
}
