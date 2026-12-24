package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiListener;
import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.api.Origin;
import com.mentalfrostbyte.jello.ai.api.QueuedJob;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.ai.farm.FarmScan;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiFarmWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.waypoint.impl.DimensionMath;

import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Runs one {@code .ai} line ({@link AiGrammar}) on Jello AI and says what happened in chat (board 27). */
final class AiChat {
    private AiChat() {
    }

    /** False when the line was not understood or nothing could start; a reply says why. */
    static boolean run(JelloAi ai, AiGrammar grammar, String line, int feetY, Consumer<String> say) {
        List<AiGrammar.Piece> pieces = grammar.parse(line);
        if (pieces.isEmpty()) {
            say.accept(JelloText.t("ai.cmd.say2", "Say what to do: goto, mine, tunnel, area, farm, follow, explore, put, take, pause, resume, stop, queue or engine"));
            return false;
        }
        for (int i = 0; i < pieces.size(); i++) {
            AiGrammar.Piece piece = pieces.get(i);
            if (piece instanceof AiGrammar.Error error) {
                say.accept(error.why());
                return false;
            }
            if (piece instanceof AiGrammar.Travel && i < pieces.size() - 1) {
                say.accept(JelloText.t("ai.cmd.travelThen", "A trip to another dimension can't have “then” after it yet"));
                return false;
            }
        }
        boolean first = true;
        for (int i = 0; i < pieces.size(); i++) {
            AiGrammar.Piece piece = pieces.get(i);
            switch (piece) {
                case AiGrammar.Job job -> {
                    // With "then" after it, a dig job goes straight on to the next one (not home first), as in Tell Jello.
                    JobSpec spec = i < pieces.size() - 1 ? chained(job.spec()) : job.spec();
                    StartResult result = first ? ai.start(spec, Origin.PLAYER) : ai.enqueue(spec, Origin.PLAYER);
                    if (!result.accepted()) {
                        say.accept(refusal(result));
                        return false;
                    }
                    say.accept(result.outcome() == StartResult.Outcome.QUEUED
                            ? JelloText.t("ai.cmd.queued", "Queued: {0} after this job.", what(job.spec()))
                            : started(job.spec(), result, feetY));
                    if (job.spec() instanceof JobSpec.Farm) {
                        ai.addListener(new FarmReply(ai, result.jobId(), say));
                    } else if (job.spec() instanceof JobSpec.Trade) {
                        ai.addListener(new TradeReply(ai, result.jobId(), say));
                    }
                    first = false;
                }
                case AiGrammar.Travel travel -> {
                    AiGrammar.Place p = travel.place();
                    GotoHandle handle = PathingService.get().goTo(p.pos(), p.dimension(),
                            new GotoOptions(p.yKnown() ? GotoOptions.Precision.NEAR : GotoOptions.Precision.XZ_ONLY, 2, false, false, p.name()));
                    if (!handle.accepted()) {
                        say.accept(handle.failureReason() != null ? handle.failureReason()
                                : JelloText.t("ai.cmd.travelNo", "No way to {0} is known yet", p.name()));
                        return false;
                    }
                    say.accept(JelloText.t("ai.cmd.travel", "Going to {0} in the {1}, through a portal.", p.name(),
                            DimensionMath.displayName(p.dimension())));
                    first = false;
                }
                case AiGrammar.Action action -> act(ai, action, say);
                case AiGrammar.Error error -> {
                    return false;
                }
            }
        }
        return true;
    }

    private static void act(JelloAi ai, AiGrammar.Action action, Consumer<String> say) {
        switch (action.verb()) {
            case "pause" -> {
                ai.pause();
                say.accept(JelloText.t("ai.cmd.paused", "Paused."));
            }
            case "resume" -> {
                if (!ai.choose(AiChoice.RESUME)) { // a stop that asks: carry on is its answer
                    ai.resume();
                }
                say.accept(JelloText.t("ai.cmd.resumed", "Resumed."));
            }
            case "stop" -> {
                ai.stop();
                say.accept(JelloText.t("ai.cmd.stopped", "Stopped. The queue is empty."));
            }
            case "queue" -> {
                switch (String.valueOf(action.arg())) {
                    case "next" -> {
                        ai.skipToNext();
                        say.accept(JelloText.t("ai.cmd.queue.next", "On to the next job."));
                    }
                    case "clear" -> {
                        ai.clearQueue();
                        say.accept(JelloText.t("ai.cmd.queue.cleared", "The queue is empty."));
                    }
                    default -> {
                        List<QueuedJob> queue = ai.queue();
                        if (queue.isEmpty()) {
                            say.accept(JelloText.t("ai.cmd.queue.empty", "The queue is empty."));
                        }
                        for (int i = 0; i < queue.size(); i++) {
                            say.accept((i + 1) + ". " + what(queue.get(i).spec()));
                        }
                    }
                }
            }
            case "engine" -> {
                AiSettings settings = ai.settings();
                String arg = action.arg();
                if (arg != null) {
                    settings.setEngine(switch (arg) {
                        case "jello" -> AiSettings.Engine.JELLO_AI;
                        case "baritone" -> AiSettings.Engine.BARITONE;
                        default -> AiSettings.Engine.AUTO;
                    });
                    say.accept(JelloText.t("ai.cmd.engine.set", "Engine: {0}. It applies to the next job.", engineName(settings.engine())));
                } else {
                    say.accept(JelloText.t("ai.cmd.engine.now", "Engine: {0}. Jobs run on {1}.", engineName(settings.engine()),
                            PathingService.get().backendName()));
                }
            }
            case "report" -> com.mentalfrostbyte.jello.ai.report.ReportCommand.run(action.arg(), say);
            case "sort", "storage", "keep", "restock" -> StorageChat.act(action, say);
            default -> {
            }
        }
    }

    static String engineName(AiSettings.Engine engine) {
        return switch (engine) {
            case AUTO -> JelloText.t("ai.engine.auto", "Auto");
            case JELLO_AI -> JelloAiEngine.NAME;
            case BARITONE -> "Baritone";
        };
    }

    /** A Mine or Area job whose "when done" becomes "next in queue"; other jobs as they are. */
    static JobSpec chained(JobSpec spec) {
        if (spec instanceof JobSpec.Mine m && m.rules().whenDone() != MineRules.WhenDone.NEXT_IN_QUEUE) {
            return new JobSpec.Mine(m.blocks(), m.quantity(), m.pattern(), m.y(), m.branchEvery(), m.branchLength(),
                    m.width(), m.height(), m.facing(), m.keepOtherOres(), m.rules().withWhenDone(MineRules.WhenDone.NEXT_IN_QUEUE),
                    m.label(), m.length());
        }
        if (spec instanceof JobSpec.Area a && a.rules().whenDone() != MineRules.WhenDone.NEXT_IN_QUEUE) {
            return new JobSpec.Area(a.corner1(), a.corner2(), a.order(), a.keep(), a.staircase(), a.seal(),
                    a.rules().withWhenDone(MineRules.WhenDone.NEXT_IN_QUEUE), a.label());
        }
        return spec;
    }

    private static String refusal(StartResult result) {
        if (result.outcome() == StartResult.Outcome.NEEDS_ANSWER) {
            return JelloText.t("ai.cmd.needsAnswer", "Open Jello AI and answer the question about this server's rules first.");
        }
        return result.reason() != null ? result.reason() : JelloText.t("ai.cmd.refused", "Jello AI can't do that here.");
    }

    /** "Go to Home", "Mine 32 diamonds": a job in a few words, for chat. */
    static String what(JobSpec spec) {
        return switch (spec) {
            case JobSpec.GoTo g -> JelloText.t("ai.cmd.what.goto", "Go to {0}", g.label());
            case JobSpec.GoToBlock g -> JelloText.t("ai.cmd.what.gotoBlock", "Go to the nearest {0}", g.label());
            case JobSpec.Follow f -> JelloText.t("ai.cmd.what.follow", "Follow {0}", f.label());
            case JobSpec.Explore e -> JelloText.t("ai.cmd.what.explore", "Explore {0}", e.label());
            case JobSpec.Mine m -> m.blocks().isEmpty() ? JelloText.t("ai.cmd.what.tunnel", "Dig {0}", m.label())
                    : JelloText.t("ai.cmd.what.mine", "Mine {0}", m.label());
            case JobSpec.Area a -> JelloText.t("ai.cmd.what.area", "Clear an area of {0}", a.label());
            case JobSpec.Stash s when s.take() || !s.items().isEmpty() -> com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.jobName(s);
            case JobSpec.Stash s -> JelloText.t("ai.cmd.what.stash", "Stash at {0}", s.label());
            case JobSpec.Sort s -> com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.jobName(s);
            case JobSpec.Restock r -> com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.jobName(r);
            case JobSpec.Fly f -> JelloText.t("ai.cmd.what.fly", "Fly to {0}", f.label());
            case JobSpec.Farm f -> JelloText.t("ai.cmd.what.farm", "Farm {0}", AiFarmWords.crops(f.crops()));
            case JobSpec.Goal g -> g.label();
            case JobSpec.Fill f -> com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.jobName(f);
            case JobSpec.Build b when b.change() != null -> b.label();
            case JobSpec.Build b when b.only() -> com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.jobName(b);
            case JobSpec.Build b -> JelloText.t("ai.cmd.what.build", "Build {0}", b.label());
            case JobSpec.Trade t -> com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.jobName(t);
            case JobSpec.Design d -> AiWords.jobName(d);
        };
    }

    /** Board 27: "Mine 32 diamonds · branch mine at Y −58. Digging a staircase down first." */
    private static String started(JobSpec spec, StartResult result, int feetY) {
        String what = what(spec);
        if (result.outcome() == StartResult.Outcome.GUIDING && spec instanceof JobSpec.Farm) {
            return JelloText.t("ai.cmd.guiding_farm", "{0}: this server's rules ban bots, so Jello AI marks the ripe crops and you harvest.", what);
        }
        if (result.outcome() == StartResult.Outcome.GUIDING) {
            return JelloText.t("ai.cmd.guiding", "{0}: this server's rules ban bots, so follow the line.", what);
        }
        if (spec instanceof JobSpec.Mine m && !m.blocks().isEmpty()) {
            return switch (m.pattern()) {
                case BRANCH -> {
                    int y = m.y() == Integer.MIN_VALUE ? feetY : m.y();
                    String line = JelloText.t("ai.cmd.mine.branch", "{0} · branch mine at Y {1}.", what, y);
                    yield y < feetY ? line + " " + JelloText.t("ai.cmd.mine.stairs", "Digging a staircase down first.") : line;
                }
                case STRIP -> JelloText.t("ai.cmd.mine.strip", "{0} · strip mine from here.", what);
                case TUNNEL -> JelloText.t("ai.cmd.mine.tunnel", "{0} · a tunnel from here.", what);
                case NEAREST_KNOWN, SEEN -> JelloText.t("ai.cmd.mine.nearest", "{0} · the nearest ones first.", what);
            };
        }
        if (spec instanceof JobSpec.Farm f) {
            return farm(f, what);
        }
        return what + ".";
    }

    /** Board f08: "Farm all crops · 20 blocks around you · 170 ripe. Stores in Farm chest when full." */
    private static String farm(JobSpec.Farm f, String what) {
        FarmScan scan = FarmScan.of(f.corner1(), f.corner2());
        int ripe = 0;
        for (Map.Entry<JobSpec.Crop, FarmScan.Counts> e : scan.counts().entrySet()) {
            ripe += f.farms(e.getKey()) ? e.getValue().ripe() : 0;
        }
        int r = AiFarmWords.radius(f);
        String line = what + " · " + (r > 0 ? JelloText.t("ai.cmd.farm.blocks", "{0} blocks around you", r) : f.sizeX() + " × " + f.sizeZ())
                + " · " + JelloText.t("ai.farming.ripe", "{0} ripe", AiWords.num(ripe))
                + (f.keep() ? " · " + JelloText.t("ai.detail.farm_keep", "keeps farming") : "") + ".";
        if (!f.store()) {
            return line;
        }
        BlockPos chest = f.chest() != null ? f.chest() : scan.nearestChest();
        return line + " " + (chest == null ? JelloText.t("ai.cmd.farm.noChest", "No chest there: it stops when your inventory is full.")
                : JelloText.t("ai.cmd.farm.stores", "Stores in {0} when full.", AiFarmWords.theChest(chest)));
    }

    /** "Bought 16 × ender pearl for 80 emeralds." once a trade that chat started is over, or why it is. */
    private record TradeReply(JelloAi ai, long jobId, Consumer<String> say) implements AiListener {
        @Override
        public void jobFinished(JobRecord r) {
            if (r.id() == this.jobId) {
                this.ai.removeListener(this);
                if (r.reason() != null) {
                    this.say.accept(r.reason() + ".");
                }
            }
        }
    }

    /** "Harvested 170 crops, replanted 138." once a farm job that chat started is done. */
    private record FarmReply(JelloAi ai, long jobId, Consumer<String> say) implements AiListener {
        @Override
        public void statusChanged(AiStatus previous, AiStatus current) {
            JobRecord r = current.finished();
            if (current.phase() == AiStatus.Phase.DONE && r != null && r.id() == this.jobId && r.outcome() == JobRecord.Outcome.DONE
                    && current.farming() != null) {
                this.ai.removeListener(this);
                AiStatus.Farming f = current.farming();
                String why = AiFarmWords.shortReason(r.reason(), f);
                this.say.accept(JelloText.t("ai.cmd.farm.done", "{0}, replanted {1}.", AiFarmWords.harvested(f.harvested()), AiWords.num(f.replanted()))
                        + (why == null ? "" : " " + why + "."));
            }
        }

        @Override
        public void jobFinished(JobRecord r) {
            if (r.id() == this.jobId && r.outcome() != JobRecord.Outcome.DONE) {
                this.ai.removeListener(this); // stopped or stuck: the HUD says so
            }
        }
    }
}
