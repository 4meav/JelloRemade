package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.jobs.AiGrammar;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiFarmWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKeysText;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/**
 * What the in-game parts of Jello AI say (HUD boards 20 to 26): the progress card's lines and the toasts' words. Pure:
 * built from snapshots, drawn by {@link AiHudCard} and {@link AiToasts}.
 */
public final class AiHudWords {
    /** How long the card stays up with "Nothing running" after a job ends. */
    static final long LINGER_MS = 20_000L;
    /** How much of that a finished farm's card shows what it brought in (board f04). */
    static final long FARM_DONE_MS = 8_000L;
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

    private AiHudWords() {
    }

    /** The card's colour: the accent while it runs, orange while paused, red when stuck. */
    public enum Tone {
        ACCENT, WARN, BAD, GOOD
    }

    /**
     * The card (boards 20 to 24, 26).
     *
     * @param status      the word at the top right ("Walking", "Mining", "Paused", "Stuck", "Guide", "Idle")
     * @param fraction    the bar, 0 to 1; negative for no bar
     * @param facts       the numbers line ("287 m · 1:12 left · 2 to break"), or ""
     * @param miningBlock draw the mining counts block (board 21) instead of {@code facts}
     * @param farmBlock   draw the farm's counts block (boards f03 and f04) instead of {@code facts}
     * @param footnote    a small last line ("Jello Legit · this server bans bots"), or null
     * @param keys        draw the Pause / Stop / Hub keys
     * @param bag         a build's panel under the card (board P7): what it places, how many are left of it; or null
     * @param route       a walking job (or one just arrived): {@link AiRouteCard} draws it in the chosen Path look
     */
    public record Card(Tone tone, String status, String title, String sub, float fraction, String facts, boolean miningBlock,
                       boolean farmBlock, @Nullable String footnote, boolean keys, boolean route,
                       AiStatus.@Nullable Building bag) {
        public Card(Tone tone, String status, String title, String sub, float fraction, String facts, boolean miningBlock,
                    boolean farmBlock, @Nullable String footnote, boolean keys, boolean route) {
            this(tone, status, title, sub, fraction, facts, miningBlock, farmBlock, footnote, keys, route, null);
        }
    }

    /** One button of a toast; {@code key} is the letter that picks it with no screen open, "" for none. */
    public record Action(String key, String label, @Nullable AiChoice choice) {
    }

    // ------------------------------------------------------------------------------------------------ card

    /** The card for this snapshot, or null when there is nothing to show. */
    public static @Nullable Card card(AiStatus s, RouteView route, boolean legit, Permission walk, long now) {
        if (s.phase() == AiStatus.Phase.IDLE) {
            return null;
        }

        if (s.phase() == AiStatus.Phase.DONE) {
            JobRecord r = s.finished();
            if (r == null || now - r.endedAtMs() > LINGER_MS) {
                return null;
            }

            if (r.spec() instanceof JobSpec.Farm && r.outcome() == JobRecord.Outcome.DONE && s.farming() != null
                    && now - r.endedAtMs() < FARM_DONE_MS) {
                return farmDone(r, s.farming());
            }

            String at = hour(r.endedAtMs());
            String how = switch (r.outcome()) {
                case DONE -> t("ai.card.done_at", "done {0}", at);
                case STOPPED -> t("ai.card.stopped_at", "stopped {0}", at);
                case FAILED -> t("ai.card.failed_at", "failed {0}", at);
            };
            String why = r.outcome() == JobRecord.Outcome.FAILED ? r.reason() : AiWords.shortReason(r);
            return new Card(Tone.ACCENT, t("ai.phase.idle", "Idle"), t("ai.card.nothing", "Nothing running"),
                    join(t("ai.card.last", "Last: {0} · {1}", AiWords.jobName(r.spec()), how), why), -1.0F, "", false, false, null, false,
                    r.outcome() == JobRecord.Outcome.DONE && walks(r.spec()));
        }

        JobSpec job = s.job();
        if (job == null) {
            return null;
        }

        Tone tone = switch (s.phase()) {
            case PAUSED, SAFETY_STOP -> Tone.WARN;
            case STUCK -> Tone.BAD;
            default -> Tone.ACCENT;
        };
        String status = switch (s.phase()) {
            case SAFETY_STOP -> t("ai.phase.paused", "Paused");
            case GUIDING -> t("ai.card.guide", "Guide");
            default -> {
                String note = note(s, now);
                yield note != null ? note : s.building() != null && s.phase() == AiStatus.Phase.RUNNING && s.startedAtMs() > 0
                        ? AiWords.clock(now - s.startedAtMs()) : AiWords.phase(s);
            }
        };
        String title = switch (s.phase()) {
            case STUCK -> walks(job) ? t("ai.card.cant_reach", "Can’t reach {0}", job.label()) : AiWords.jobTitle(job, route);
            case GUIDING -> walks(job) ? t("ai.card.guiding", "Guiding to {0}", job.label()) : AiWords.jobTitle(job, route);
            default -> AiWords.jobTitle(job, route);
        };
        boolean mining = AiWords.isMining(job) && s.mining() != null;
        boolean block = mining && (s.phase() == AiStatus.Phase.RUNNING || s.phase() == AiStatus.Phase.PAUSED);
        boolean farmBlock = job instanceof JobSpec.Farm && s.farming() != null
                && (s.phase() == AiStatus.Phase.RUNNING || s.phase() == AiStatus.Phase.PAUSED || s.phase() == AiStatus.Phase.GUIDING
                || AiFarmWords.waiting(s));
        String footnote = null;
        if (s.againstRules()) {
            footnote = t("ai.card.against", "Against this server’s rules");
        } else if (legit && walk.value() == Permission.Value.GUIDE_ONLY) {
            footnote = t("ai.card.legit_ban", "Jello Legit · this server bans bots");
        }

        return new Card(tone, status, title, sub(s, job, route), fraction(s, job, route), block || farmBlock ? "" : facts(s, job), block,
                farmBlock, footnote, true, walks(job) && !block,
                s.building() != null && s.building().item() != null && s.phase() != AiStatus.Phase.STUCK ? s.building() : null);
    }

    /**
     * What the engine says while the job does something else than its status word ("Fighting: Husk", "Crossing by boat",
     * "Eating"), or why it does it another way ("Some blocks came back: digging them again"), or null. The card shows it
     * instead of "Mining" or "Walking". The engine's other messages (how long a plan took, a farm's steps) say neither, or
     * the card has its own words for them.
     */
    static @Nullable String engineNote(AiStatus s) {
        String said = s.message();
        if (said == null || s.phase() != AiStatus.Phase.RUNNING && s.phase() != AiStatus.Phase.PLANNING) {
            return null;
        }

        return oneOf(said, goingOn()) || oneOf(said, saidOnce()) ? said : null;
    }

    // the engine's own texts; a name or a reason in one stands at the line break

    /** What goes on now: gone when the engine stops saying it. */
    private static String[] goingOn() {
        return new String[]{t("ai.fight.fighting", "Fighting: {0}", "\n"), t("ai.safety.away", "Getting away: {0}", "\n"),
                t("ai.trip.aroundMob", "Going around a mob"), t("ai.safety.lowHealthAway", "Low health: getting away first"),
                t("ai.safety.flee", "Creeper: walking away"), t("ai.trip.boat", "Crossing by boat"),
                t("ai.trip.retry", "{0}: trying again", "\n"), t("ai.safety.eating", "Eating"),
                t("ai.mine.droppingJunk", "Dropping junk"), t("ai.gather.now", "Getting materials: {0}", "\n"), t("ai.fly.noPause", "Can't pause a flight: Stop ends it")};
    }

    /** Why it goes on another way: the next plan's message takes its place a moment later, so the card holds on to it. */
    private static String[] saidOnce() {
        return new String[]{t("ai.trip.noBoat", "The boat didn't work, swimming instead"),
                t("ai.trip.noBoatRound", "The boat didn't work, looking for a way round"),
                t("ai.area.cameBack", "Some blocks came back: digging them again"), t("ai.mine.noBlocks", "Out of blocks to place"),
                t("ai.mine.stashTrip", "Inventory full: taking it to {0}", "\n"), t("ai.stash.failed", "Stash failed"),
                t("ai.stash.cantReach", "Can't reach the stash"), t("ai.stash.didntOpen", "The stash didn't open"),
                t("ai.stash.closed", "The stash closed"), t("ai.safety.goingAround", "Lava: going around"),
                t("ai.safety.waterAround", "Water: going around"),
                t("ai.fly.spotFailed", "Can't reach the high spot: taking off here")};
    }

    private static boolean oneOf(String said, String[] texts) {
        for (String text : texts) {
            int name = text.indexOf('\n');
            if (name < 0 ? said.equals(text) : said.startsWith(text.substring(0, name)) && said.endsWith(text.substring(name + 1))) {
                return true;
            }
        }

        return false;
    }

    /** How long the card holds on to what the engine {@link #saidOnce}. */
    private static final long HELD_MS = 5_000L;
    private static @Nullable String held;
    private static long heldJob;
    private static long heldAt;

    /** {@link #engineNote} for the card: what the engine {@link #saidOnce} stays for {@link #HELD_MS}, unless it says something newer. */
    static @Nullable String note(AiStatus s, long now) {
        String said = engineNote(s);
        if (said != null) {
            held = oneOf(said, saidOnce()) ? said : null;
            heldJob = s.jobId();
            heldAt = now;
            return said;
        }

        boolean on = s.phase() == AiStatus.Phase.RUNNING || s.phase() == AiStatus.Phase.PLANNING;
        if (!on || heldJob != s.jobId() || now - heldAt >= HELD_MS) {
            held = null;
        }

        return held;
    }

    /** Walking jobs: the ones "Can’t reach" and "Guiding to" read right for. */
    private static boolean walks(JobSpec job) {
        return job instanceof JobSpec.GoTo || job instanceof JobSpec.GoToBlock || job instanceof JobSpec.Stash;
    }

    // ---- farms (boards f03 and f04)

    /** "Harvested 170 crops": what a farm brought in, for a few seconds after it ends. */
    private static Card farmDone(JobRecord r, AiStatus.Farming f) {
        String cut = AiFarmWords.shortReason(r.reason(), f);
        String sub = cut != null ? cut : join(f.replanted() > 0 ? replanted(f) : "", AiFarmWords.rounds(f.round()),
                r.startedAtMs() > 0 ? AiWords.clock(r.endedAtMs() - r.startedAtMs()) : "");
        return new Card(Tone.GOOD, t("ai.phase.done", "Done"), AiFarmWords.harvested(f.harvested()), sub, -1.0F,
                AiFarmWords.byCrop(f.byCrop(), 3), false, false, null, false, false);
    }

    private static String replanted(AiStatus.Farming f) {
        return t("ai.farming.replanted_n", "Replanted {0}", AiWords.num(f.replanted()));
    }

    /** On its way to a chest for seeds: it has a chest to go to, and isn't storing. */
    private static boolean fetching(AiStatus.Farming f) {
        return f.chest() != null && f.stage() != AiStatus.Farming.Stage.STORING;
    }

    private static String farmSub(AiStatus s, JobSpec.Farm farm) {
        AiStatus.Farming f = s.farming();
        AiStatus.Farming.Stage stage = AiFarmWords.stage(s);
        String where = join(AiFarmWords.where(farm), AiFarmWords.how(farm));
        if (f == null || stage == null || s.phase() == AiStatus.Phase.PAUSED) {
            return where;
        }

        if (fetching(f)) {
            return t("ai.farming.fetching", "Fetching seeds from {0}", AiFarmWords.shortChest(f.chest()));
        }

        boolean guide = s.phase() == AiStatus.Phase.GUIDING; // the player does the work (board f07)
        return switch (stage) {
            case HARVESTING -> guide ? t("ai.farming.guide_cut", "You harvest · Jello AI marks the ripe crops") : where;
            case REPLANTING -> guide ? t("ai.farming.guide_plant", "You plant · mint marks show where") : t("ai.farming.planting", "Planting what it cut · mint marks show where");
            case STORING -> {
                AiStatus.Supplies sup = s.supplies();
                boolean full = sup != null && sup.usedSlots() >= sup.totalSlots() - 1;
                yield join(full ? t("ai.safety.full", "Inventory full") : t("ai.farming.round_over", "Round done"),
                        AiWords.lowerFirst(t("ai.farming.taking_to", "Taking the harvest to {0}", AiFarmWords.shortChest(f.chest()))));
            }
            case WAITING -> join(t("ai.farming.nothing_ripe", "Nothing ripe yet"),
                    t("ai.farming.round_done", "round {0} done", AiWords.num(f.round())), AiFarmWords.how(farm));
        };
    }

    /**
     * The farm block's first row (boards f03 and f04): the item (null for the clock), the big words, the dim ones beside
     * them, and two short lines at the right.
     */
    record FarmRow(@Nullable String item, String big, String mid, String top, String bottom) {
    }

    static @Nullable FarmRow farmRow(AiStatus s, long now) {
        AiStatus.Farming f = s.farming();
        AiStatus.Farming.Stage stage = AiFarmWords.stage(s);
        if (f == null || stage == null || !(s.job() instanceof JobSpec.Farm farm)) {
            return null;
        }

        String clock = s.startedAtMs() > 0 ? AiWords.clock(now - s.startedAtMs()) : "";
        if (f.chest() != null && f.chestDistance() >= 0) {
            return new FarmRow("minecraft:chest", AiWords.distance(f.chestDistance()),
                    t("ai.farming.to_chest", "to {0}", AiFarmWords.shortChest(f.chest())),
                    fetching(f) ? t("ai.farming.then_plants", "then plants them") : t("ai.farming.then_on", "then farms on"), clock);
        }

        if (stage == AiStatus.Farming.Stage.WAITING) {
            return new FarmRow(null, f.waitTicks() >= 0 ? t("ai.farming.about", "about {0}", AiWords.about(f.waitTicks()))
                    : t("ai.farming.watching", "Watching"), "",
                    f.waitCrop() != null ? t("ai.farming.next", "Next: {0}", AiGrammar.cropWord(f.waitCrop())) : "",
                    t("ai.farming.n_harvested", "{0} harvested", AiWords.num(f.harvested())));
        }

        JobSpec.Crop crop = f.crop();
        List<Map.Entry<JobSpec.Crop, Integer>> most = AiFarmWords.most(f.byCrop());
        String item = crop != null ? AiFarmWords.item(crop) : most.isEmpty() ? AiWords.jobIcon(farm) : AiFarmWords.item(most.getFirst().getKey());
        String name = crop != null ? AiGrammar.cropWord(crop) : "";
        if (stage == AiStatus.Farming.Stage.REPLANTING) {
            return new FarmRow(item, AiWords.num(f.replanted()),
                    t("ai.farming.of_replanted", "/ {0} replanted", AiWords.num(f.replanted() + f.replantsLeft())), name,
                    t("ai.card.left", "{0} left", AiWords.num(f.replantsLeft())));
        }

        int in = AiFarmWords.inRound(s);
        String skipped = f.skipped() > 0 ? t("ai.farming.n_skipped", "{0} skipped", AiWords.num(f.skipped())) : "";
        return new FarmRow(item, AiWords.num(in), t("ai.farming.of_ripe", "/ {0} ripe", AiWords.num(Math.max(in, f.ripeFound()))), name,
                join(skipped, clock));
    }

    /** A finished farm's toast body (board f05): "Replanted 138 · 52 carrots, 28 wheat … · some are in Farm chest." */
    public static String farmBody(JobRecord r, AiStatus.Farming f, @Nullable String chest) {
        String body = join(AiFarmWords.shortReason(r.reason(), f), f.replanted() > 0 ? replanted(f) : "",
                AiFarmWords.byCropList(f.byCrop(), 3),
                chest != null ? t("ai.farming.some_in", "some are in {0}", chest) : "");
        return body.isEmpty() ? hour(r.endedAtMs()) : body + ".";
    }

    static String sub(AiStatus s, JobSpec job, RouteView route) {
        if (job instanceof JobSpec.Farm farm) {
            switch (s.phase()) {
                case PLANNING -> {
                    return AiFarmWords.waiting(s) ? farmSub(s, farm) : t("ai.farming.looking", "Looking over the farm");
                }
                case RUNNING, PAUSED, GUIDING -> {
                    return farmSub(s, farm);
                }
                default -> {
                }
            }
        }

        switch (s.phase()) {
            case SAFETY_STOP -> {
                AiStatus.SafetyStop stop = s.safetyStop();
                String what = stop == null ? "" : stop.detail() != null ? AiWords.lowerFirst(stop.detail())
                        : AiWords.lower(AiWords.safetyTitle(stop.reason()));
                return join(stop != null && stop.reason() == AiStatus.SafetyStop.Reason.NO_MATERIALS ? AiWords.safetyTitle(stop.reason())
                        : t("ai.phase.safety", "Safety stop"), what);
            }
            case STUCK -> {
                AiStatus.Stuck stuck = s.stuck();
                if (stuck == null) {
                    return "";
                }

                String tried = stuck.tried().isEmpty() ? "" : t("ai.card.tried", "Tried {0} ways", stuck.tried().size());
                return join(tried, AiWords.lowerFirst(firstClause(stuck.reason())));
            }
            case GUIDING -> {
                return t("ai.card.guide_sub", "You walk; Jello AI redraws the line as you go");
            }
            case PLANNING -> {
                return s.message() != null && engineNote(s) == null ? s.message() : t("ai.card.planning", "Planning the route");
            }
            default -> {
            }
        }

        if (job instanceof JobSpec.Mine m) {
            return join(AiWords.pattern(m.pattern()), keeps(s.mining()));
        }

        if (job instanceof JobSpec.Area a) {
            // The box only: how many blocks are really in it is what the count under it says.
            return t("ai.card.area_size", "{0} × {1} × {2}", a.sizeX(), a.sizeY(), a.sizeZ());
        }

        if (s.building() != null) {
            String size = job instanceof JobSpec.Fill f && s.building().stage() == AiStatus.Building.Stage.PLACING
                    ? t("ai.card.area_size", "{0} × {1} × {2}", f.sizeX(), f.sizeY(), f.sizeZ()) : "";
            return size.isEmpty() ? buildSub(s.building())
                    : join(size, AiWords.lowerFirst(AiWords.step(AiStatus.StepKind.LAYER, s.building().layer(), s.building().layers())));
        }

        String step = AiWords.step(s.stepKind(), s.step(), s.steps());
        String note = route.note() == null ? "" : AiWords.lowerFirst(firstClause(route.note()));
        String line = join(step, note);
        return line.isEmpty() ? AiWords.jobDetail(job) : line;
    }

    /** "Layer 3 of 4 · Oak Planks", or what it does besides placing. */
    private static String buildSub(AiStatus.Building b) {
        return switch (b.stage()) {
            case CLEARING -> t("ai.card.build_clearing", "Taking away what is in the way");
            case FETCHING -> t("ai.build.fetching", "Getting blocks from a chest");
            case TIDYING -> t("ai.card.build_tidying", "Taking away what it climbed on");
            case PLACING -> join(AiWords.step(AiStatus.StepKind.LAYER, b.layer(), b.layers()), b.item() == null ? "" : itemName(b.item()));
        };
    }

    static String itemName(String id) {
        try {
            return AiKit.itemName(id);
        } catch (RuntimeException e) {
            return id.substring(id.indexOf(':') + 1).replace('_', ' '); // no item components yet (unit tests)
        }
    }

    /** "18 in the bag · 46 to place". */
    static String bagWords(AiStatus.Building b) {
        return join(b.inBag() < 0 ? "" : t("ai.card.in_bag", "{0} in the bag", AiWords.num(b.inBag())),
                t("ai.card.to_place", "{0} to place", AiWords.num(b.toPlace())));
    }

    /** "keeps iron, gold, redstone": the first three other items kept, or "". */
    static String keeps(AiStatus.@Nullable Mining mining) {
        if (mining == null || mining.alsoKept().isEmpty()) {
            return "";
        }

        List<String> names = new ArrayList<>();
        for (String id : mining.alsoKept().keySet()) {
            names.add(shortName(id));
            if (names.size() == 3) {
                break;
            }
        }

        return t("ai.card.keeps", "keeps {0}", String.join(", ", names));
    }

    /** "minecraft:raw_iron" → "iron": the lower-case name without "raw". */
    static String shortName(String id) {
        String name;
        try {
            name = AiWords.lowerName(AiKit.itemName(id));
        } catch (RuntimeException e) {
            // item components not bound yet (unit tests, very early start): the id's own words
            name = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        }

        name = name.startsWith("raw ") ? name.substring(4) : name;
        return name.endsWith(" dust") ? name.substring(0, name.length() - 5) : name;
    }

    public static float fraction(AiStatus s, JobSpec job, RouteView route) {
        AiStatus.Farming f = s.farming();
        if (f != null && job instanceof JobSpec.Farm) {
            if (AiFarmWords.waiting(s)) {
                return AiFarmWords.waited(s);
            }

            if (s.phase() == AiStatus.Phase.STUCK || s.phase() == AiStatus.Phase.PLANNING) {
                return -1.0F;
            }

            if (AiFarmWords.stage(s) == AiStatus.Farming.Stage.REPLANTING && f.chest() == null
                    && (s.phase() == AiStatus.Phase.RUNNING || s.phase() == AiStatus.Phase.GUIDING)) {
                int all = f.replanted() + f.replantsLeft();
                return all == 0 ? 0.0F : clamp(f.replanted() / (float) all);
            }

            int in = AiFarmWords.inRound(s);
            int ripe = Math.max(in, f.ripeFound());
            return ripe == 0 ? 0.0F : clamp(in / (float) ripe);
        }

        if (s.phase() == AiStatus.Phase.STUCK || s.phase() == AiStatus.Phase.PLANNING) {
            return -1.0F;
        }

        AiStatus.Mining m = s.mining();
        if (AiWords.isMining(job)) {
            return m != null && m.wanted() > 0 ? clamp(m.gained() / (float) m.wanted()) : -1.0F;
        }

        AiStatus.Building b = s.building();
        if (b != null) {
            return b.total() > 0 ? clamp(b.placed() / (float) b.total()) : 0.0F;
        }

        if (route.distance() > 0 && s.distanceLeft() >= 0) {
            return clamp(1.0F - (float) (s.distanceLeft() / route.distance()));
        }

        return -1.0F;
    }

    static String facts(AiStatus s, JobSpec job) {
        AiStatus.Mining m = s.mining();
        if (AiWords.isMining(job) && m != null) {
            String count = m.wanted() > 0 ? AiWords.num(m.gained()) + " / " + AiWords.num(m.wanted()) : AiWords.num(m.gained());
            return join(count, AiWords.lowerFirst(AiWords.step(s.stepKind(), s.step(), s.steps())));
        }

        AiStatus.Farming f = s.farming();
        if (f != null && job instanceof JobSpec.Farm) {
            int in = AiFarmWords.inRound(s);
            return s.phase() == AiStatus.Phase.PLANNING ? "" : AiWords.num(in) + " "
                    + t("ai.farming.of_ripe", "/ {0} ripe", AiWords.num(Math.max(in, f.ripeFound())));
        }

        switch (s.phase()) {
            case STUCK -> {
                AiStatus.Stuck stuck = s.stuck();
                return stuck != null && stuck.remaining() >= 0 ? t("ai.card.left", "{0} left", AiWords.distance(stuck.remaining())) : "";
            }
            case GUIDING -> {
                if (s.distanceLeft() < 0) {
                    return "";
                }

                return join(AiWords.distance(s.distanceLeft()),
                        s.etaTicks() >= 0 ? t("ai.card.about_on_foot", "about {0} on foot", AiWords.eta(s.etaTicks())) : "");
            }
            case PLANNING -> {
                return "";
            }
            default -> {
            }
        }

        AiStatus.Building b = s.building();
        if (b != null) {
            return join(t("ai.card.blocks_of", "{0} of {1} blocks", AiWords.num((int) b.placed()), AiWords.num((int) b.total())),
                    s.phase() == AiStatus.Phase.RUNNING && s.etaTicks() > 0
                            ? t("ai.card.eta_left", "{0} left", AiWords.roughly(s.etaTicks())) : "");
        }

        List<String> parts = new ArrayList<>();
        if (s.distanceLeft() >= 0) {
            parts.add(AiWords.distance(s.distanceLeft()));
        }

        if (s.etaTicks() >= 0) {
            parts.add(t("ai.card.eta_left", "{0} left", AiWords.eta(s.etaTicks())));
        }

        if (s.toBreak() > 0) {
            parts.add(t("ai.card.to_break", "{0} to break", s.toBreak()));
        }

        if (s.toPlace() > 0) {
            parts.add(t("ai.card.to_place", "{0} to place", s.toPlace()));
        }

        return String.join(" · ", parts);
    }

    // ------------------------------------------------------------------------------------------------ toasts

    /** A safety stop's toast body (board 22): what it stopped for, and the suggested answer as a question. */
    public static String safetyBody(AiStatus s) {
        AiStatus.SafetyStop stop = s.safetyStop();
        if (stop == null) {
            return "";
        }

        if (outOf(s) != null && s.job() != null) {
            List<AiStatus.Building.Missing> lacks = s.building().missing();
            List<String> others = new ArrayList<>();
            for (AiStatus.Building.Missing m : lacks.subList(1, Math.min(3, lacks.size()))) {
                others.add(AiWords.num(m.count()) + " " + itemName(m.item()));
            }

            if (lacks.size() > 3) {
                others.add("…");
            }

            String first = t("ai.toast.more_for", "{0} more for {1}.", AiWords.num(lacks.getFirst().count()), AiWords.built(s.job()));
            return first + (others.isEmpty() ? "" : " " + t("ai.toast.also_missing", "Also missing: {0}.", String.join(", ", others)))
                    + " " + t("ai.toast.no_chest", "Nothing in the chests Jello AI knows. Put some in your bag and it goes on.");
        }

        if (stop.reason() == AiStatus.SafetyStop.Reason.NO_SEEDS && s.farming() != null && s.job() instanceof JobSpec.Farm farm) {
            String chest = AiFarmWords.chestSeeds(farm, s.farming());
            return AiFarmWords.noSeeds(s.farming()) + (chest.isEmpty() ? "" : " " + chest);
        }

        String what = switch (stop.reason()) {
            case LAVA -> t("ai.toast.lava", "Jello AI stopped before breaking into lava.");
            case WATER -> t("ai.toast.air", "Jello AI paused the job and is swimming up for air.");
            case FALL -> t("ai.toast.fall", "Jello AI stopped before a drop it can’t land safely.");
            case LOW_HEALTH -> t("ai.toast.health", "Jello AI paused the job: your health is low.");
            case HOSTILE -> t("ai.toast.hostile", "Jello AI paused the job: a hostile mob is close.");
            case CREEPER -> t("ai.toast.creeper", "Jello AI paused the job: a creeper is close.");
            case DAMAGE -> t("ai.toast.damage", "Jello AI paused the job: you are taking damage.");
            case TOOL_WORN -> t("ai.toast.tool", "Jello AI paused the job: your tool is almost broken.");
            case INVENTORY_FULL -> t("ai.toast.full", "Jello AI paused the job: your inventory is full.");
            case NO_FOOD -> t("ai.toast.food", "Jello AI paused the job: you are out of food.");
            case NO_SEEDS -> t("ai.toast.seeds", "Jello AI paused the farm: no seeds left to plant back.");
            case NO_TOOL -> t("ai.toast.no_tool", "Jello AI paused the job: it has no pickaxe for this, and no chest it knows has one.");
            case NO_MATERIALS -> t("ai.toast.materials", "Jello AI paused the build. Missing: {0}.", stop.detail());
        };
        // Jello AI's own note for this stop follows the reason's line. A WATER stop is the air running out: its note
        // ("Out of air: swimming up") says what the title and the line above already say, so it isn't repeated.
        String note = stop.detail();
        if (note != null && !note.isBlank() && stop.reason() != AiStatus.SafetyStop.Reason.WATER
                && stop.reason() != AiStatus.SafetyStop.Reason.NO_MATERIALS) {
            what = AiWords.sentences(what, AiWords.sentence(Character.toUpperCase(note.charAt(0)) + note.substring(1)));
        }
        if (!s.choices().isEmpty() && s.choices().getFirst() == AiChoice.SEAL_AND_GO) {
            AiStatus.Supplies supplies = s.supplies();
            String with = supplies != null && supplies.throwaway() != null ? AiWords.lowerName(AiKit.itemName(supplies.throwaway()))
                    : t("ai.toast.a_block", "a block");
            what += " " + t("ai.toast.seal_q", "Seal it with {0} and carry on?", with);
        }

        return what;
    }

    /** A stuck job's toast body (board 23). */
    public static String stuckBody(AiStatus s) {
        AiStatus.Stuck stuck = s.stuck();
        if (stuck == null) {
            return "";
        }

        JobSpec job = s.job();
        if (stuck.walkOnly() && job != null) {
            return t("ai.toast.walk_only", "No way to {0} without breaking blocks, and Walk only is on.", job.label());
        }

        return stuck.reason();
    }

    /**
     * The buttons of an asking toast (boards 22, 23, f05): the suggested answer on R, Go home on H, Guide me on G, Stop on
     * X, Next job on J, and a farm's Take from chest on C, Leave bare on L and Skip them on K. At most three.
     */
    /** The block a build ran out of first, when that is why it stopped; else null. */
    static AiStatus.Building.@Nullable Missing outOf(AiStatus s) {
        AiStatus.SafetyStop stop = s.safetyStop();
        return stop != null && stop.reason() == AiStatus.SafetyStop.Reason.NO_MATERIALS && s.building() != null
                && !s.building().missing().isEmpty() ? s.building().missing().getFirst() : null;
    }

    /** Waiting for blocks: Pause's key goes on, and Stop's stops, as on the card. */
    public static boolean wantsBlocks(AiStatus s) {
        return s.phase() == AiStatus.Phase.SAFETY_STOP && s.safetyStop() != null
                && s.safetyStop().reason() == AiStatus.SafetyStop.Reason.NO_MATERIALS && s.choices().contains(AiChoice.RESUME);
    }

    public static List<Action> actions(AiStatus s) {
        List<Action> out = new ArrayList<>();
        List<AiChoice> choices = s.choices();
        if (choices.isEmpty()) {
            return out;
        }

        if (wantsBlocks(s)) {
            for (AiChoice c : choices) {
                String key = c == AiChoice.RESUME ? AiKeysText.pause() : c == AiChoice.STOP ? AiKeysText.stop() : "";
                out.add(new Action(key, choiceLabel(c, s), c));
            }

            return out;
        }

        AiChoice first = choices.getFirst();
        out.add(new Action(key(first), choiceLabel(first, s), first));
        boolean farm = first == AiChoice.SKIP_THEM;
        for (AiChoice c : new AiChoice[]{AiChoice.GO_HOME, AiChoice.GUIDE_ME, AiChoice.LEAVE_BARE, AiChoice.RETRY, AiChoice.NEXT_JOB,
                AiChoice.STOP}) {
            if (c == AiChoice.RETRY && !farm) {
                continue;
            }

            if (c != first && choices.contains(c) && out.size() < 3) {
                out.add(new Action(key(c), choiceLabel(c, s), c));
            }
        }

        return out;
    }

    static String key(AiChoice choice) {
        return switch (choice) {
            case GO_HOME -> "H";
            case GUIDE_ME -> "G";
            case TAKE_FROM_CHEST -> "C";
            case LEAVE_BARE -> "L";
            case SKIP_THEM -> "K"; // not S: that walks you back
            case NEXT_JOB -> "U"; // not N or J: they pause and open the Hub
            case STOP -> "X";
            default -> "R";
        };
    }

    /** The toast title when Jello AI answered by itself. */
    public static String autoTitle(AiChoice choice) {
        return choice == AiChoice.SKIP_THEM ? t("ai.toast.auto_skip", "Skipped crops it can't reach")
                : t("ai.toast.auto", "Jello AI chose: {0}", choiceLabel(choice, AiStatus.IDLE));
    }

    /** A toast button's words: shorter than the Hub's rows. */
    static String choiceLabel(AiChoice choice, AiStatus s) {
        return switch (choice) {
            case RESUME -> wantsBlocks(s) ? t("ai.toast.go_on", "Go on") : t("ai.toast.resume", "Carry on");
            case SEAL_AND_GO -> s.safetyStop() != null && s.safetyStop().reason() == AiStatus.SafetyStop.Reason.WATER
                    ? t("ai.toast.block_go", "Block it and go on") : t("ai.toast.seal_go", "Seal and go on");
            case DIG_AROUND -> t("ai.toast.around", "Go around");
            case GO_HOME -> t("ai.choice.home", "Go home");
            case STOP -> t("ai.action.stop", "Stop");
            case ALLOW_BREAKING -> t("ai.toast.allow", "Allow breaking");
            case GUIDE_ME -> t("ai.choice.guide", "Guide me");
            case RETRY -> t("ai.choice.retry", "Try again");
            case TAKE_FROM_CHEST -> t("ai.toast.take_chest", "Take from chest");
            case LEAVE_BARE -> t("ai.toast.leave_bare", "Leave bare");
            case SKIP_THEM -> t("ai.toast.skip_them", "Skip them");
            case NEXT_JOB -> t("ai.key.next", "Next job");
        };
    }

    /** A finished job's toast title (board 24): "32 diamonds mined", "Arrived at Home". */
    public static String doneTitle(JobRecord r) {
        return AiWords.recordTitle(r);
    }

    /** The toast title of a Go to that ended without getting there ("Didn't get to Village"), or null for any other job. */
    static @Nullable String missedTitle(JobRecord r) {
        String label = r.spec() instanceof JobSpec.GoTo g ? g.label() : r.spec() instanceof JobSpec.GoToBlock b ? b.label() : null;
        return label != null && r.outcome() == JobRecord.Outcome.FAILED ? t("ai.toast.goto_failed", "Didn't get to {0}", label) : null;
    }

    /** A finished job's toast body (board 24). */
    public static String doneBody(JobRecord r) {
        JobSpec spec = r.spec();
        if (spec instanceof JobSpec.GoTo g) {
            return switch (g.precision()) {
                case EXACT -> t("ai.toast.on_block", "On the block");
                case NEAR -> t("ai.toast.within", "Within {0} blocks", g.radius());
                case COLUMN -> t("ai.toast.column", "Above or below the spot");
            };
        }

        if (AiWords.isMining(spec)) {
            String also = also(r.loot(), spec instanceof JobSpec.Mine m ? m.blocks() : List.of(), r.mining());
            String when = also.isEmpty() ? hour(r.endedAtMs()) : hour(r.endedAtMs()) + " · " + also;
            String why = AiWords.shortReason(r); // ended short: why, first
            return why != null ? why + " · " + when : when;
        }

        return hour(r.endedAtMs());
    }

    /** "also 41 iron, 12 gold, 30 redstone.": the three biggest other finds, or "". */
    static String also(Map<String, Integer> loot, List<String> blocks, AiStatus.@Nullable Mining mining) {
        String target = mining != null ? mining.target() : null;
        List<Map.Entry<String, Integer>> others = new ArrayList<>();
        for (Map.Entry<String, Integer> e : loot.entrySet()) {
            if (!e.getKey().equals(target) && !blocks.contains(e.getKey()) && e.getValue() > 0) {
                others.add(e);
            }
        }

        if (others.isEmpty()) {
            return "";
        }

        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Integer> e : others.subList(0, Math.min(3, others.size()))) {
            parts.add(AiWords.num(e.getValue()) + " " + shortName(e.getKey()));
        }

        return t("ai.toast.also", "also {0}.", String.join(", ", parts));
    }

    /** "Stashed 412 items" (board 24, counted in items: the engine reports items, not stacks). */
    public static String stashTitle(int items) {
        return t("ai.toast.stashed", "Stashed {0} items", AiWords.num(items));
    }

    public static String stashBody(JobSpec.Place place) {
        return t("ai.toast.stash_body", "{0} chest · kept tools, food and torches", place.name());
    }

    // ------------------------------------------------------------------------------------------------ helpers

    static String hour(long atMs) {
        return HOUR.format(Instant.ofEpochMilli(atMs).atZone(ZoneId.systemDefault()));
    }

    /** "Crosses the river at the ford; no drops over 3." → "Crosses the river at the ford". Chinese and Japanese have their own marks. */
    static String firstClause(String text) {
        int cut = text.length();
        for (char c : new char[]{';', '.', ':', '；', '。', '：'}) {
            int at = text.indexOf(c);
            if (at > 0 && at < cut) {
                cut = at;
            }
        }

        return text.substring(0, cut).trim();
    }

    /** Joins the non-empty parts with " · ". */
    static String join(String... parts) {
        StringBuilder out = new StringBuilder();
        for (String p : parts) {
            if (p != null && !p.isEmpty()) {
                if (!out.isEmpty()) {
                    out.append(" · ");
                }

                out.append(p);
            }
        }

        return out.toString();
    }

    private static float clamp(float f) {
        return Math.max(0.0F, Math.min(1.0F, f));
    }
}
