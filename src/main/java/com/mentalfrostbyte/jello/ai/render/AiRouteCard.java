package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.api.QueuedJob;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKeysText;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLookPrefs;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/**
 * The Jello AI card while it walks a route, in the chosen Path look and the Jello 5 HUD look (round 2 boards
 * {@code r2-w-waymarks-6-hud} and {@code r2-w-ribbon-6-hud}), one look per phase: planning, walking, doing a job on the
 * way, paused, safety stop, stuck, arrived and Jello Legit's guide.
 *
 * <ul>
 *   <li><b>Waymarks</b>: a sat-nav card. The band is the next move, its glyph and how far (blue walking, mint during a
 *   job, amber paused or stuck, coral at a safety stop, white for the guide); below it the two moves after, or the
 *   choices when Jello waits.</li>
 *   <li><b>Ribbon</b>: a route card with the route's shape seen from above (walked part grey, you as a dot, the next job
 *   as a diamond), the distance and time left, and one line: the next job or the choices.</li>
 * </ul>
 *
 * <p>The words are worked out when the phase or the route changes and at most 4 times a second in between.
 */
public final class AiRouteCard {
    static final int W = AiHudCard.W;
    private static final int PAD_X = 16;
    private static final int BAND = 84;
    private static final int ROW = 30;
    private static final int SPARK_W = 134;
    private static final int SPARK_H = 52;
    private static final HudUx.Font SMALL = HudUx.LIGHT14;
    private static final HudUx.Font NOTE = HudUx.LIGHT12;
    private static final HudUx.Font MID = HudUx.LIGHT18;
    private static final HudUx.Font TITLE = HudUx.LIGHT25;
    private static final HudUx.Font BIG = HudUx.LIGHT36;
    private static final int WHITE = 0xFFFFFFFF;
    private static final long REFRESH_MS = 250L;

    /** One row under the band: a glyph, words, and a figure on the right. */
    record Row(AiIcon icon, String words, String right) {
    }

    /**
     * Everything one card shows.
     *
     * @param band      the band's colour (Waymarks); 0 for none (planning)
     * @param tone      the phase's colour: the Ribbon's dot, line and status word
     * @param status    the word at the top right
     * @param statusInk its colour
     * @param big       Waymarks: the band's big words ("19 m", "Paused"); Ribbon: the distance
     * @param sub       Waymarks: the band's second line; Ribbon: under the distance ("1:12 left", "waiting")
     * @param head      Waymarks: the dim line over the rows ("Then · Going to Village · 2:05 left")
     * @param title     Ribbon: "Going to Village", "Lava ahead"
     * @param line      Ribbon: the next job or the choices
     * @param lock      "hypixel.net · guide only · Jello Legit", or ""
     */
    record Model(boolean ribbon, AiStatus.Phase phase, int band, int tone, AiIcon glyph, boolean spinner, String status, int statusInk,
                 String big, String sub, String head, List<Row> rows, String title, String line, String lock, List<String[]> keys,
                 @Nullable AiRoute route, double me, int job) {
    }

    private static @Nullable Model model;
    private static long builtAt;
    private static AiStatus.@Nullable Phase builtPhase;
    private static @Nullable RouteView builtRoute;
    private static boolean builtRibbon;

    private AiRouteCard() {
    }

    /** The card for Jello AI's state now, rebuilt on a new phase, route or look, else at most 4 times a second. */
    static Model model() {
        JelloAi ai = JelloAi.get();
        AiStatus s = ai.status();
        RouteView route = ai.route();
        boolean ribbon = AiLookPrefs.pathLook() == AiLookPrefs.PathLook.RIBBON;
        long now = System.currentTimeMillis();
        Model m = model;
        if (m == null || builtPhase != s.phase() || builtRoute != route || builtRibbon != ribbon || now - builtAt >= REFRESH_MS) {
            m = build(ai, s, route, ribbon, now);
            model = m;
            builtAt = now;
            builtPhase = s.phase();
            builtRoute = route;
            builtRibbon = ribbon;
        }

        return m;
    }

    // ------------------------------------------------------------------------------------------------ words

    /**
     * While planning, the card's big words: what the engine says it waits on ("Waiting for the landing", while a stopped
     * flight comes down), else "Finding the way". A mob in the way, or a boat, goes on the line under them.
     */
    static String planningWords(AiStatus s) {
        return s.message() != null && AiHudWords.engineNote(s) == null ? s.message() : t("ai.card.finding", "Finding the way");
    }

    /** How long it has been planning ("1.2 s"); nothing while it waits on something, as that isn't planning time. */
    static String planningTime(AiStatus s, long now) {
        return s.message() == null && s.startedAtMs() > 0 ? JelloNumbers.decimal((now - s.startedAtMs()) / 1000.0, 1) + " s" : "";
    }

    private static Model build(JelloAi ai, AiStatus s, RouteView view, boolean ribbon, long now) {
        Minecraft mc = Minecraft.getInstance();
        JobSpec job = s.job();
        String label = job != null ? job.label() : "";
        AiRoute route = view.path().size() > 1 ? AiRoute.of(view) : null;
        int index = Math.max(0, Math.min(view.index(), view.path().size() - 1));
        double me = route != null && mc.player != null ? AiWorld.progress(route, index, mc.player.position(), false) : 0.0;
        String left = s.etaTicks() > 0 ? AiWords.clock((long) (s.etaTicks() * 50.0)) : "";
        String distLeft = s.distanceLeft() >= 0 ? AiWords.distance(s.distanceLeft()) : "";
        AiRoute.Move next = route != null ? route.next(index) : null;
        AiRoute.Move doing = route != null ? route.jobAt(index) : null;
        List<String[]> walkKeys = AiHudCard.canPause(s)
                ? List.of(new String[]{AiKeysText.pause(), t("ai.card.pause", "Pause")},
                new String[]{AiKeysText.stop(), t("ai.card.stop", "Stop")}, new String[]{AiKeysText.hub(), t("ai.card.hub", "Hub")})
                : List.of(new String[]{AiKeysText.stop(), t("ai.card.stop", "Stop")}, new String[]{AiKeysText.hub(), t("ai.card.hub", "Hub")});
        List<String[]> chooseKeys = List.<String[]>of(new String[]{AiKeysText.hub(), t("ai.card.choose", "Choose in the Hub")});
        int jobNode = -1;
        for (AiRoute.Move m : route != null ? route.moves : List.<AiRoute.Move>of()) {
            if (m.end() > index) {
                jobNode = m.node();
                break;
            }
        }

        String lock = "";
        Permission walk = ai.legit() ? ai.permission(Permission.Activity.WALK) : Permission.ALLOWED;
        if (s.phase() == AiStatus.Phase.GUIDING && walk.value() == Permission.Value.GUIDE_ONLY) {
            lock = join(walk.server() != null ? walk.server() : "", t("ai.guide.only", "guide only"), t("ai.card.legit", "Jello Legit"));
        }

        String note = AiHudWords.note(s, now);
        return switch (s.phase()) {
            case PLANNING -> {
                double straight = job instanceof JobSpec.GoTo g && mc.player != null ? Math.sqrt(mc.player.blockPosition().distSqr(g.pos())) : -1;
                String took = planningTime(s, now);
                String where = job instanceof JobSpec.GoTo g ? "X " + AiWords.coord(g.pos().getX()) + " Z " + AiWords.coord(g.pos().getZ()) : "";
                yield new Model(ribbon, s.phase(), 0, HudLook.alpha(0xFFFFFF, 0.55F), AiIcon.RETRY, true,
                        ribbon && note != null ? note : t("ai.phase.planning", "Planning"),
                        ribbon ? HudLook.alpha(0xFFFFFF, 0.6F) : WHITE, ribbon ? straight >= 0 ? AiWords.distance(straight) : "" : planningWords(s),
                        ribbon ? "—" : note != null ? note : join(straight >= 0 ? AiWords.distance(straight) : "", took),
                        t("ai.card.going", "Going to {0}", label), List.of(new Row(AiIcon.FLAG, label, where)),
                        t("ai.card.going", "Going to {0}", label),
                        join(s.message() != null && note == null ? s.message() : t("ai.card.planning", "Planning the route"), took), "",
                        List.<String[]>of(new String[]{AiKeysText.stop(), t("ai.card.stop", "Stop")}), route, me, -1);
            }
            case RUNNING, PAUSED, GUIDING -> {
                boolean paused = s.phase() == AiStatus.Phase.PAUSED;
                boolean guide = s.phase() == AiStatus.Phase.GUIDING;
                String going = guide ? t("ai.card.guiding", "Guiding to {0}", label) : t("ai.card.going", "Going to {0}", label);
                // with no job to name, or guiding, the band itself says how far the goal is
                boolean far = !paused && (guide || doing == null && next == null);
                String head = far ? going : join(t("ai.card.then", "Then"), going, left.isEmpty() ? "" : t("ai.card.left", "{0} left", left));
                List<Row> rows = new ArrayList<>();
                AiRoute.Move from = doing != null && !guide ? doing : next;
                for (int k = paused || guide ? 0 : 1; route != null && from != null && rows.size() < 2; k++) {
                    AiRoute.Move m = route.after(from, k);
                    if (m == null) {
                        break;
                    }

                    rows.add(new Row(m.icon(), m.words(), AiWords.distance(route.distanceTo(index, m))));
                }

                if (!far && rows.size() < 2 && !label.isEmpty() && view.goal() != null) {
                    rows.add(new Row(AiIcon.FLAG, label, distLeft));
                }

                int tone = paused ? AiHudCard.ORANGE : guide ? WHITE : AiHudCard.ACCENT;
                String status = guide ? t("ai.card.guide", "Guide") : AiWords.phase(s);
                AiIcon glyph;
                String big;
                String sub;
                int band;
                if (paused) {
                    band = dim(AiHudCard.ORANGE, 0.32F);
                    glyph = AiIcon.PAUSE;
                    big = t("ai.phase.paused", "Paused");
                    sub = t("ai.card.go_on", "{0} to go on", AiKeysText.pause());
                } else if (doing != null && !guide) {
                    band = doing.color();
                    glyph = doing.icon();
                    double rest = Math.max(0.0, route.along(doing.end()) - me);
                    int done = Math.max(1, Math.min(doing.size(), (int) Math.round((index - doing.node() + 1) * (double) doing.size()
                            / Math.max(1, doing.end() - doing.node()))));
                    big = switch (doing.kind()) {
                        case BRIDGE, BREAK -> t("ai.card.of", "{0} of {1}", done, doing.size());
                        default -> AiWords.distance(rest);
                    };
                    sub = switch (doing.kind()) {
                        case BRIDGE -> t("ai.card.bridging_sub", "Placing the bridge · mint blocks show where");
                        case BREAK -> t("ai.card.breaking_sub", "Breaking the way through · coral blocks show where");
                        case SWIM -> t("ai.card.swimming_sub", "Swimming across");
                        case BOAT -> t("ai.trip.boat", "Crossing by boat");
                        case CLIMB -> t("ai.card.climbing_sub", "Climbing {0} blocks", doing.size());
                        default -> t("ai.card.hill_sub", "Up the hill · {0} blocks up", doing.size());
                    };
                    status = switch (doing.kind()) {
                        case BRIDGE -> t("ai.card.bridging", "Bridging");
                        case BREAK -> t("ai.card.breaking", "Breaking");
                        case SWIM -> t("ai.card.swimming", "Swimming");
                        case BOAT -> t("ai.card.boating", "By boat");
                        default -> t("ai.card.climbing", "Climbing");
                    };
                } else if (!far && route != null) {
                    band = AiHudCard.ACCENT;
                    glyph = next.icon();
                    big = AiWords.distance(route.distanceTo(index, next));
                    AiRoute.Move then = route.after(next, 1);
                    String words = next.words();
                    if (then != null && route.distanceTo(index, then) - route.distanceTo(index, next) < 30.0) {
                        words = t("ai.card.then_move", "{0}, then {1}", words, AiWords.lowerFirst(then.words()));
                    }

                    sub = words;
                } else {
                    band = guide ? dim(0xFFFFFFFF, 0.12F) : AiHudCard.ACCENT;
                    glyph = AiIcon.FLAG; // guiding draws the arrow to walk by here instead
                    big = distLeft;
                    sub = guide ? join(left.isEmpty() ? "" : t("ai.card.on_foot", "{0} on foot", left), t("ai.card.you_walk", "you walk"))
                            : left.isEmpty() ? "" : t("ai.card.left", "{0} left", left);
                }

                String line;
                if (paused) {
                    line = t("ai.card.paused_line", "Paused · {0} to go on", AiKeysText.pause());
                } else if (guide) {
                    line = t("ai.card.guide_line", "You walk · the line shows the way");
                } else if (doing != null && (doing.kind() != AiRoute.Kind.BOAT || note == null)) {
                    line = doing.kind() == AiRoute.Kind.BRIDGE ? t("ai.card.placing_line", "Placing {0} blocks · {1}", doing.size(), big)
                            : doing.kind() == AiRoute.Kind.BREAK ? t("ai.card.breaking_line", "Breaking {0} blocks · {1}", doing.size(), big)
                            : sub;
                } else {
                    AiRoute.Move nextJob = null;
                    for (AiRoute.Move m : route != null ? route.moves : List.<AiRoute.Move>of()) {
                        if (m.node() > index) {
                            nextJob = m;
                            break;
                        }
                    }

                    // in the boat the top row says so: the line is for what comes after it
                    AiRoute.Move say = nextJob != null || doing != null ? nextJob : next;
                    line = say != null && route != null ? t("ai.card.next", "Next: {0} in {1}", AiWords.lowerFirst(say.words()),
                            AiWords.distance(route.distanceTo(index, say))) : "";
                }

                if (note != null) {
                    // the Ribbon's top row has room for it; beside the band's big words it hasn't, so it goes under them
                    status = ribbon ? note : "";
                    sub = note;
                }

                String rightSub = guide ? left.isEmpty() ? "" : t("ai.card.on_foot", "{0} on foot", left)
                        : left.isEmpty() ? "" : t("ai.card.left", "{0} left", left);
                yield new Model(ribbon, s.phase(), band, tone, glyph, false, status, WHITE, ribbon ? distLeft : big, ribbon ? rightSub : sub, head,
                        rows, going, line, lock, walkKeys, route, me, jobNode);
            }
            case SAFETY_STOP, STUCK -> {
                boolean safety = s.phase() == AiStatus.Phase.SAFETY_STOP;
                List<Row> rows = new ArrayList<>();
                List<String> names = new ArrayList<>();
                for (int i = 0; i < s.choices().size() && rows.size() < 3; i++) {
                    AiChoice c = s.choices().get(i);
                    String words = AiHudWords.choiceLabel(c, s);
                    names.add(i == 0 ? words : AiWords.lowerFirst(words));
                    String right = i == 0 ? t("ai.card.best", "best") : c == AiChoice.GUIDE_ME ? t("ai.card.you_walk", "you walk") : "";
                    rows.add(new Row(choiceIcon(c), words, right));
                }

                String big;
                String sub;
                if (safety) {
                    AiStatus.SafetyStop stop = s.safetyStop();
                    big = stop != null ? AiWords.safetyTitle(stop.reason()) : t("ai.phase.safety", "Safety stop");
                    sub = stop != null && stop.detail() != null ? AiWords.lowerFirst(past(big, stop.detail())) : "";
                } else {
                    AiStatus.Stuck stuck = s.stuck();
                    String why = stuck != null ? AiHudWords.firstClause(stuck.reason()) : "";
                    big = ribbon && !why.isEmpty() ? why : t("ai.phase.stuck", "Stuck");
                    sub = stuck != null ? join(ribbon ? "" : AiWords.lowerFirst(why),
                            stuck.tried().isEmpty() ? "" : t("ai.card.tried_n", "tried {0} ways", stuck.tried().size())) : "";
                }

                int tone = safety ? AiHudCard.RED : AiHudCard.ORANGE;
                String choices = or(names);
                String line = safety ? join(sub.isEmpty() ? "" : upperFirst(sub), choices) : join(upperFirst(sub), choices);
                yield new Model(ribbon, s.phase(), dim(tone, safety ? 0.34F : 0.3F), tone, safety ? AiIcon.WARN : AiIcon.LEDGE, false,
                        AiWords.phase(s), tone, ribbon ? distLeft.isEmpty() && route != null ? AiWords.distance(route.length() - me) : distLeft : big,
                        ribbon ? t("ai.card.waiting", "waiting") : sub, t("ai.card.choose_head", "Choose · Jello waits"), rows,
                        ribbon ? big : "", line, "", chooseKeys, route, me, jobNode);
            }
            case DONE -> {
                JobRecord r = s.finished();
                String place = r != null ? r.spec().label() : label;
                String took = r != null ? AiWords.clock(r.endedAtMs() - r.startedAtMs()) : "";
                String walked = r != null && r.walked() > 0 ? AiWords.distance(r.walked()) : "";
                List<Row> rows = new ArrayList<>();
                AiStatus.Mining m = s.mining();
                if (m != null && m.blocksBroken() > 0) {
                    rows.add(new Row(AiIcon.BOX, t("ai.card.broke", "Broke {0}", m.blocksBroken()), ""));
                }

                List<QueuedJob> queue = ai.queue();
                if (!queue.isEmpty()) {
                    JobSpec nextJob = queue.getFirst().spec();
                    String far = nextJob instanceof JobSpec.GoTo g && mc.player != null ? AiWords.distance(Math.sqrt(mc.player.blockPosition().distSqr(g.pos()))) : "";
                    rows.add(new Row(AiIcon.FLAG, t("ai.card.queue_next", "Next in queue: {0}", nextJob.label()), far));
                }

                yield new Model(ribbon, s.phase(), AiHudCard.GREEN, AiHudCard.GREEN, AiIcon.FLAG, false, t("ai.phase.done", "Done"),
                        ribbon ? AiHudCard.GREEN : WHITE, ribbon ? t("ai.card.here", "Here") : t("ai.card.arrived", "Arrived"),
                        ribbon ? took : join(place, walked.isEmpty() ? "" : t("ai.card.in", "{0} in {1}", walked, took)),
                        t("ai.phase.done", "Done"), rows, t("ai.card.arrived_at", "Arrived at {0}", place),
                        join(walked.isEmpty() ? "" : t("ai.card.in", "{0} in {1}", walked, took), m != null && m.blocksBroken() > 0
                                ? t("ai.card.broke_low", "broke {0}", m.blocksBroken()) : ""), "",
                        List.<String[]>of(new String[]{AiKeysText.hub(), t("ai.card.hub", "Hub")}), route, route != null ? route.length() : 0, -1);
            }
            default -> new Model(ribbon, s.phase(), 0, WHITE, AiIcon.STRAIGHT, false, "", WHITE, "", "", "", List.of(), "", "", "", List.of(),
                    null, 0, -1);
        };
    }

    private static AiIcon choiceIcon(AiChoice c) {
        return switch (c) {
            case SEAL_AND_GO -> AiIcon.LOCK;
            case DIG_AROUND -> AiIcon.TURN_RIGHT;
            case GO_HOME -> AiIcon.HOME;
            case STOP -> AiIcon.PAUSE;
            case ALLOW_BREAKING -> AiIcon.BREAK;
            case GUIDE_ME -> AiIcon.STRAIGHT;
            case RESUME -> AiIcon.PLAY;
            case RETRY -> AiIcon.RETRY;
            case TAKE_FROM_CHEST -> AiIcon.BOX;
            case LEAVE_BARE -> AiIcon.PLAY;
            case SKIP_THEM -> AiIcon.TURN_RIGHT;
            case NEXT_JOB -> AiIcon.PLAY;
        };
    }

    /** "Seal and go, dig around or go home". */
    private static String or(List<String> names) {
        if (names.isEmpty()) {
            return "";
        }

        if (names.size() == 1) {
            return names.getFirst();
        }

        return String.join(", ", names.subList(0, names.size() - 1)) + " " + t("ai.card.or", "or") + " " + names.getLast();
    }

    /** "keeping away: Husk" under the big words "Low health": a detail that begins with them, without them. */
    static String past(String title, String detail) {
        String start = title + ", ";
        return detail.length() > start.length() && detail.startsWith(start) ? detail.substring(start.length()) : detail;
    }

    private static String upperFirst(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static String join(String... parts) {
        StringBuilder out = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.isEmpty()) {
                continue;
            }

            if (!out.isEmpty()) {
                out.append(" · ");
            }

            out.append(p);
        }

        return out.toString();
    }

    /** {@code color} at {@code alpha} over the card's dark glass, as one opaque colour. */
    private static int dim(int color, float alpha) {
        return HudUx.mix(0xFF1F2430, color | 0xFF000000, alpha);
    }

    // ------------------------------------------------------------------------------------------------ size

    /** Room for the band's big words, beside the glyph and the status. */
    private static int bigRoom(Model m) {
        return W - PAD_X - 64 - 16 - HudUx.width(NOTE, m.status());
    }

    private static HudUx.Font bigFont(Model m) {
        return HudUx.width(BIG, m.big()) <= bigRoom(m) ? BIG : TITLE;
    }

    private static List<String> bigRows(Model m) {
        return AiHudCard.rows(bigFont(m), m.big(), bigRoom(m), 2);
    }

    /** The band's second line, in two rows when it is too long for one (what the engine says about a mob, a boat or a stop). */
    private static List<String> subRows(Model m) {
        return AiHudCard.rows(SMALL, m.sub(), W - PAD_X - 64 - 14, 2);
    }

    /** The band's words alone. */
    private static int bandWords(Model m) {
        return HudUx.height(bigFont(m)) * bigRows(m).size() + HudUx.height(SMALL) * subRows(m).size();
    }

    /** The band's height: {@link #BAND}, more when its words take more rows than it has room for. */
    private static int band(Model m) {
        return Math.max(BAND, bandWords(m) + 20);
    }

    static int height(Model m) {
        int small = HudUx.height(SMALL);
        if (!m.ribbon()) {
            int h = band(m) + 12 + small + 6 + m.rows().size() * ROW;
            if (!m.lock().isEmpty()) {
                h += 24;
            }

            return h + (m.keys().isEmpty() ? 4 : 8 + 22) + 14;
        }

        int h = 14 + AiHudCard.headerHeight(m.status()) + 6 + HudUx.height(TITLE) * titleRows(m).size() + 10 + SPARK_H + 10;
        h += lineRows(m).size() * (small + 2);
        if (!m.lock().isEmpty()) {
            h += 6 + HudUx.height(NOTE);
        }

        return h + (m.keys().isEmpty() ? 4 : 12 + 22) + 14;
    }

    /** The Ribbon card's title: two rows when long, as a reason it is stuck can be. */
    private static List<String> titleRows(Model m) {
        return AiHudCard.rows(TITLE, m.title(), W - PAD_X * 2, 2);
    }

    /** The Ribbon card's line: up to three rows (why it stopped, then the choices). */
    private static List<String> lineRows(Model m) {
        return m.line().isEmpty() ? List.of() : AiHudCard.rows(SMALL, m.line(), W - PAD_X * 2, 3);
    }

    // ------------------------------------------------------------------------------------------------ drawing

    static void draw(Model m, float alpha) {
        Ui6Canvas c = HudUx.canvas();
        int h = height(m);
        c.push();
        c.opacity(alpha);
        AiHudCard.backdrop(c, 0.0F, 0.0F, W, h);
        if (m.ribbon()) {
            ribbon(c, m);
        } else {
            waymarks(c, m);
        }

        c.pop();
    }

    private static void waymarks(Ui6Canvas c, Model m) {
        int small = HudUx.height(SMALL);
        int band = band(m);
        if (m.band() != 0) {
            c.rect(0.0F, 0.0F, W, band, m.band());
        }

        float gx = PAD_X + 24.0F;
        float gy = band / 2.0F;
        if (m.spinner()) {
            float turn = (System.currentTimeMillis() % 1200L) / 1200.0F * 360.0F;
            c.ring(gx, gy, 17.0F, 3.0F, HudLook.alpha(0xFFFFFF, 0.2F));
            c.arc(gx, gy, 17.0F, 3.0F, turn, 260.0F, HudLook.alpha(0xFFFFFF, 0.8F));
        } else if (m.phase() == AiStatus.Phase.GUIDING && !Float.isNaN(AiHudBars.Guide.way())) {
            AiHudBars.Guide.arrow(c, gx, gy, 44.0F, AiHudBars.Guide.way());
        } else {
            m.glyph().drawCentered(c, gx, gy, 44.0F, WHITE);
        }

        float tx = PAD_X + 64.0F;
        int statusW = HudUx.width(NOTE, m.status());
        HudUx.text(NOTE, W - 14.0F - statusW, 12.0F, m.status(), m.statusInk());
        HudUx.Font bigFont = bigFont(m);
        float by = (band - bandWords(m)) / 2.0F - 2.0F;
        for (String row : bigRows(m)) {
            HudUx.textFit(bigFont, tx, by, row, bigRoom(m), WHITE);
            by += HudUx.height(bigFont);
        }

        for (String row : subRows(m)) {
            HudUx.textFit(SMALL, tx, by, row, (int) (W - tx - 14.0F), HudLook.alpha(0xFFFFFF, 0.9F));
            by += small;
        }

        float y = band + 12.0F;
        HudUx.textFit(SMALL, PAD_X, y, m.head(), W - PAD_X * 2, HudLook.alpha(0xFFFFFF, 0.6F));
        y += small + 6;
        int ink = HudLook.alpha(0xFFFFFF, 0.9F);
        for (Row r : m.rows()) {
            r.icon().draw(c, PAD_X, y + (ROW - 16) / 2.0F - 2.0F, 16.0F, ink);
            int rw = r.right().isEmpty() ? 0 : HudUx.width(SMALL, r.right());
            HudUx.textFit(SMALL, PAD_X + 26.0F, y + (ROW - small) / 2.0F - 2.0F, r.words(), (int) (W - PAD_X * 2 - 34 - rw), ink);
            if (rw > 0) {
                HudUx.text(SMALL, W - PAD_X - rw, y + (ROW - small) / 2.0F - 2.0F, r.right(), HudLook.alpha(0xFFFFFF, 0.75F));
            }

            y += ROW;
        }

        if (!m.lock().isEmpty()) {
            AiIcon.LOCK.draw(c, PAD_X, y + 3.0F, 13.0F, HudLook.alpha(0xFFFFFF, 0.7F));
            HudUx.textFit(NOTE, PAD_X + 20.0F, y + 3.0F, m.lock(), W - PAD_X * 2 - 20, HudLook.alpha(0xFFFFFF, 0.7F));
            y += 24;
        }

        if (!m.keys().isEmpty()) {
            AiHudCard.keyRow(c, PAD_X, y + 8.0F, m.keys(), 0.8F);
        }
    }

    private static void ribbon(Ui6Canvas c, Model m) {
        int small = HudUx.height(SMALL);
        float y = 14.0F;
        AiHudCard.header(y, m.tone(), m.status(), m.statusInk());
        y += AiHudCard.headerHeight(m.status()) + 6;
        for (String row : titleRows(m)) {
            HudUx.textFit(TITLE, PAD_X, y, row, W - PAD_X * 2, WHITE);
            y += HudUx.height(TITLE);
        }

        y += 10;
        c.rect(PAD_X, y, SPARK_W, SPARK_H, HudLook.alpha(0xFFFFFF, 0.07F));
        spark(c, m, PAD_X, y);
        float rx = PAD_X + SPARK_W + 16.0F;
        HudUx.textFit(TITLE, rx, y + 6.0F, m.big(), (int) (W - rx - PAD_X), WHITE);
        HudUx.textFit(SMALL, rx, y + 8.0F + HudUx.height(TITLE), m.sub(), (int) (W - rx - PAD_X), HudLook.alpha(0xFFFFFF, 0.7F));
        y += SPARK_H + 10;
        int ink = HudLook.alpha(0xFFFFFF, 0.85F);
        for (String row : lineRows(m)) {
            HudUx.textFit(SMALL, PAD_X, y, row, W - PAD_X * 2, ink);
            y += small + 2;
        }

        if (!m.lock().isEmpty()) {
            y += 6;
            AiIcon.LOCK.draw(c, PAD_X, y, 12.0F, HudLook.alpha(0xFFFFFF, 0.7F));
            HudUx.textFit(NOTE, PAD_X + 18.0F, y, m.lock(), W - PAD_X * 2 - 18, HudLook.alpha(0xFFFFFF, 0.7F));
            y += HudUx.height(NOTE);
        }

        if (!m.keys().isEmpty()) {
            AiHudCard.keyRow(c, PAD_X, y + 12.0F, m.keys(), 0.8F);
        }
    }

    // ------------------------------------------------------------------------------------------------ the route's shape

    private static @Nullable AiRoute sparkRoute;
    private static float[] sparkPts = new float[0];
    private static double[] sparkAlong = new double[0];

    /** 48 points along the route seen from above, start to goal left to right, fitted into the box. */
    private static void fit(AiRoute r) {
        if (sparkRoute == r) {
            return;
        }

        int count = 48;
        double len = r.length();
        double[] q = new double[5];
        double[] xs = new double[count];
        double[] zs = new double[count];
        sparkAlong = new double[count];
        for (int i = 0; i < count; i++) {
            double d = len * i / (count - 1);
            r.pointAt(d, q);
            xs[i] = q[0];
            zs[i] = q[2];
            sparkAlong[i] = d;
        }

        double ang = Math.atan2(zs[count - 1] - zs[0], xs[count - 1] - xs[0]);
        double cos = Math.cos(-ang);
        double sin = Math.sin(-ang);
        double minU = Double.MAX_VALUE;
        double maxU = -Double.MAX_VALUE;
        double minV = Double.MAX_VALUE;
        double maxV = -Double.MAX_VALUE;
        double[] us = new double[count];
        double[] vs = new double[count];
        for (int i = 0; i < count; i++) {
            double dx = xs[i] - xs[0];
            double dz = zs[i] - zs[0];
            us[i] = dx * cos - dz * sin;
            vs[i] = dx * sin + dz * cos;
            minU = Math.min(minU, us[i]);
            maxU = Math.max(maxU, us[i]);
            minV = Math.min(minV, vs[i]);
            maxV = Math.max(maxV, vs[i]);
        }

        double padX = 12.0;
        double padY = 10.0;
        double scale = Math.min((SPARK_W - padX * 2) / Math.max(1.0, maxU - minU), (SPARK_H - padY * 2) / Math.max(1.0, maxV - minV));
        double ox = (SPARK_W - (maxU - minU) * scale) / 2.0;
        double oy = (SPARK_H - (maxV - minV) * scale) / 2.0;
        float[] pts = new float[count * 2];
        for (int i = 0; i < count; i++) {
            pts[i * 2] = (float) (ox + (us[i] - minU) * scale);
            // gently rising to the right, as on the board: the side the route bends to goes up
            pts[i * 2 + 1] = (float) (SPARK_H - oy - (vs[i] - minV) * scale);
        }

        sparkPts = pts;
        sparkRoute = r;
    }

    private static void spark(Ui6Canvas c, Model m, float x, float y) {
        AiRoute r = m.route();
        if (m.phase() == AiStatus.Phase.PLANNING || r == null || r.n < 2) {
            c.polyline(new float[]{x + 14, y + SPARK_H - 14, x + SPARK_W - 18, y + 14}, 2.0F, 3.0F, 4.0F, HudLook.alpha(0xFFFFFF, 0.5F));
            return;
        }

        fit(r);
        int count = sparkPts.length / 2;
        int split = 0;
        while (split < count - 1 && sparkAlong[split + 1] <= m.me()) {
            split++;
        }

        float[] walked = new float[(split + 1) * 2];
        float[] ahead = new float[(count - split) * 2];
        for (int i = 0; i < count; i++) {
            float px = x + sparkPts[i * 2];
            float py = y + sparkPts[i * 2 + 1];
            if (i <= split) {
                walked[i * 2] = px;
                walked[i * 2 + 1] = py;
            }

            if (i >= split) {
                ahead[(i - split) * 2] = px;
                ahead[(i - split) * 2 + 1] = py;
            }
        }

        boolean done = m.phase() == AiStatus.Phase.DONE;
        boolean guide = m.phase() == AiStatus.Phase.GUIDING;
        int line = done ? HudLook.alpha(0xFFFFFF, 0.45F) : m.tone();
        if (walked.length >= 4) {
            HudUx.polyline(walked, 2.0F, HudLook.alpha(0xFFFFFF, 0.45F));
        }

        if (ahead.length >= 4) {
            HudUx.polyline(ahead, guide ? 3.0F : 2.4F, line);
        }

        float ex = x + sparkPts[(count - 1) * 2];
        float ey = y + sparkPts[(count - 1) * 2 + 1];
        if (done) {
            c.circle(ex, ey, 4.5F, AiHudCard.GREEN);
            return;
        }

        c.ring(ex, ey, 4.0F, 1.6F, WHITE);
        if (m.job() >= 0) {
            double at = r.along(m.job());
            int k = 0;
            while (k < count - 1 && sparkAlong[k + 1] <= at) {
                k++;
            }

            float jx = x + sparkPts[k * 2];
            float jy = y + sparkPts[k * 2 + 1];
            c.push();
            c.translate(jx, jy);
            c.triangle(0.0F, -5.0F, 5.0F, 0.0F, -5.0F, 0.0F, 0.0F, AiHudCard.GREEN);
            c.triangle(-5.0F, 0.0F, 5.0F, 0.0F, 0.0F, 5.0F, 0.0F, AiHudCard.GREEN);
            c.pop();
        }

        float ux = x + sparkPts[split * 2];
        float uy = y + sparkPts[split * 2 + 1];
        c.circle(ux, uy, 5.0F, WHITE);
        c.circle(ux, uy, 3.2F, guide ? WHITE : m.tone());
    }
}
