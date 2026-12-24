package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Known;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.design.Designer;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.schematic.SchematicChange;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Turns the model's tool calls into job drafts (PLAN.md section 6). Every call is rebuilt here against the
 * {@link JobSpec} constructors; nothing the model sent is used without a check. A call that can't become a valid job
 * becomes a refused draft with the reason. Client thread only (it reads the world and Jello AI).
 */
public final class TellParser {
    public static final int MAX_JOBS = 8;
    static final int MAX_COORD = 29_999_984;
    static final int MAX_COUNT = 2304;
    static final int MAX_EXPLORE = 10_000;
    static final int MAX_SIDE = 64;
    static final long MAX_VOLUME = 400_000;
    static final long MAX_FILL = 100_000;
    static final int FOLLOW_DISTANCE = 3;
    static final int NEAR_RADIUS = 2;
    static final int BRANCH_EVERY = 3;
    static final int BRANCH_LENGTH = 32;
    static final int TUNNEL_SIZE = 3;
    static final int MESSAGE_MAX = 160;

    /** Short ore names and their block ids (the deepslate twin second). Gold in the Nether is handled apart. */
    private static final Map<String, List<String>> ORES = Map.of(
            "iron", List.of("minecraft:iron_ore", "minecraft:deepslate_iron_ore"),
            "gold", List.of("minecraft:gold_ore", "minecraft:deepslate_gold_ore"),
            "diamond", List.of("minecraft:diamond_ore", "minecraft:deepslate_diamond_ore"),
            "coal", List.of("minecraft:coal_ore", "minecraft:deepslate_coal_ore"),
            "copper", List.of("minecraft:copper_ore", "minecraft:deepslate_copper_ore"),
            "redstone", List.of("minecraft:redstone_ore", "minecraft:deepslate_redstone_ore"),
            "lapis", List.of("minecraft:lapis_ore", "minecraft:deepslate_lapis_ore"),
            "emerald", List.of("minecraft:emerald_ore", "minecraft:deepslate_emerald_ore"),
            "quartz", List.of("minecraft:nether_quartz_ore"),
            "ancient_debris", List.of("minecraft:ancient_debris"));

    public enum StartMode {
        /** Run all starts the first job now (the main button). */
        NOW,
        /** The player said to wait for the running job: Add all to queue is the main button. */
        AFTER_CURRENT_JOB
    }

    /**
     * One job the model asked for.
     *
     * @param tool    the tool's name
     * @param title   one line for the card ("Mine 20 iron ore", "Go to Base")
     * @param spec    the job, or null when refused
     * @param refusal why it can't be a job, or null
     * @param notes   lines under the title ("When done: next job", "Ores you have seen only")
     */
    public record Draft(String tool, String title, @Nullable JobSpec spec, @Nullable String refusal, List<String> notes) {
        public Draft {
            notes = List.copyOf(notes);
        }

        public boolean refused() {
            return this.spec == null;
        }
    }

    /**
     * What the answer came to.
     *
     * @param drafts        the jobs, at most {@link #MAX_JOBS}, in order
     * @param mode          when they start
     * @param notUnderstood the model's own short reason when it made no job ("" when it gave none), else null
     * @param leftOut       jobs past {@link #MAX_JOBS} that were dropped
     */
    public record Result(List<Draft> drafts, StartMode mode, @Nullable String notUnderstood, int leftOut) {
        public Result {
            drafts = List.copyOf(drafts);
        }

        public boolean understood() {
            return !this.drafts.isEmpty();
        }
    }

    /** A call whose arguments are not what the schema promised. */
    private static final class BadInput extends Exception {
        BadInput() {
            super(null, null, false, false);
        }
    }

    private final TellWorld world;
    private final JelloAi ai;

    public TellParser(TellWorld world, JelloAi ai) {
        this.world = world;
        this.ai = ai;
    }

    public Result parse(ModelReply reply) {
        List<Draft> drafts = new ArrayList<>();
        StartMode mode = StartMode.NOW;
        String cannotDo = null;
        for (ModelReply.ToolCall call : reply.calls()) {
            JsonObject input = call.input() != null ? call.input() : new JsonObject();
            switch (call.name()) {
                case TellPrompt.QUEUE_OPTIONS -> {
                    if ("after_current_job".equalsIgnoreCase(loose(input, "start"))) {
                        mode = StartMode.AFTER_CURRENT_JOB;
                    }
                }
                case TellPrompt.CANNOT_DO -> {
                    if (cannotDo == null) {
                        cannotDo = TellText.oneLine(loose(input, "message"), MESSAGE_MAX);
                    }
                }
                default -> drafts.add(this.draft(call));
            }
        }
        if (drafts.isEmpty()) {
            String reason = cannotDo != null ? cannotDo : firstLine(reply.text());
            return new Result(List.of(), mode, reason, 0);
        }
        int leftOut = Math.max(0, drafts.size() - MAX_JOBS);
        List<Draft> kept = new ArrayList<>(drafts.subList(0, Math.min(MAX_JOBS, drafts.size())));
        chainWhenDone(kept);
        lookFirst(kept);
        return new Result(kept, mode, null, leftOut);
    }

    /** A mining job with more jobs after it goes on to the next one instead of its own "when done" (go home). */
    private static void chainWhenDone(List<Draft> drafts) {
        for (int i = 0; i < drafts.size(); i++) {
            Draft draft = drafts.get(i);
            boolean more = drafts.subList(i + 1, drafts.size()).stream().anyMatch(d -> !d.refused());
            if (!more) {
                continue;
            }
            JobSpec spec = draft.spec();
            JobSpec chained = null;
            if (spec instanceof JobSpec.Mine mine && mine.rules().whenDone() != MineRules.WhenDone.NEXT_IN_QUEUE) {
                chained = new JobSpec.Mine(mine.blocks(), mine.quantity(), mine.pattern(), mine.y(), mine.branchEvery(),
                        mine.branchLength(), mine.width(), mine.height(), mine.facing(), mine.keepOtherOres(),
                        mine.rules().withWhenDone(MineRules.WhenDone.NEXT_IN_QUEUE), mine.label());
            } else if (spec instanceof JobSpec.Area area && area.rules().whenDone() != MineRules.WhenDone.NEXT_IN_QUEUE) {
                chained = new JobSpec.Area(area.corner1(), area.corner2(), area.order(), area.keep(), area.staircase(),
                        area.seal(), area.rules().withWhenDone(MineRules.WhenDone.NEXT_IN_QUEUE), area.label());
            }
            if (chained != null) {
                List<String> notes = new ArrayList<>(draft.notes());
                notes.add(JelloText.t("ai.tell.note.next", "When done: next job"));
                drafts.set(i, new Draft(draft.tool(), draft.title(), chained, null, notes));
            }
        }
    }

    /**
     * One tool call as a draft, without the rest of the answer (no "when done: next job" chaining). The agent
     * control server (milestone 3) uses this for its job tools, so agents get the same checks as Tell Jello.
     */
    public Draft draft(ModelReply.ToolCall call) {
        try {
            JsonObject input = call.input();
            if (input == null) {
                throw new BadInput();
            }
            return switch (call.name()) {
                case TellPrompt.GO_TO -> this.goTo(input);
                case TellPrompt.GO_TO_BLOCK -> this.goToBlock(input);
                case TellPrompt.FOLLOW -> this.follow(input);
                case TellPrompt.EXPLORE -> this.explore(input);
                case TellPrompt.MINE -> this.mine(input);
                case TellPrompt.CLEAR_AREA -> this.clearArea(input);
                case TellPrompt.FILL_BOX -> this.fillBox(input);
                case TellPrompt.STASH -> this.stash(input);
                case TellPrompt.TRADE -> this.trade(input);
                case TellPrompt.SORT_STORAGE -> {
                    JobSpec.Sort sort = new JobSpec.Sort(this.world.storage());
                    yield ready(TellPrompt.SORT_STORAGE, com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.jobName(sort), sort, List.of());
                }
                case TellPrompt.RESTOCK -> restock(input);
                case TellPrompt.GOAL -> this.goal(input);
                case TellPrompt.DESIGN -> this.design(input);
                case TellPrompt.SCHEMATIC -> this.schematic(input);
                default -> refused(call.name(), JelloText.t("ai.tell.title.unknown", "Unknown job"),
                        JelloText.t("ai.tell.refuse.unknownTool", "Jello AI has no job like that"));
            };
        } catch (BadInput e) {
            return refused(call.name(), JelloText.t("ai.tell.title.unreadable", "A job Jello couldn't read"),
                    JelloText.t("ai.tell.refuse.unreadable", "Jello couldn't read this job"));
        }
    }

    // ---- Design ------------------------------------------------------------------------------------------------

    private Draft design(JsonObject in) throws BadInput {
        String current = this.world.design();
        JobSpec.Design.Action action = switch (text(in, "action")) {
            case "new" -> JobSpec.Design.Action.NEW;
            case "change" -> JobSpec.Design.Action.CHANGE;
            case "build" -> JobSpec.Design.Action.BUILD;
            default -> throw new BadInput();
        };
        String words = TellText.oneLine(text(in, "description"), Designer.MAX_WORDS);
        if (action == JobSpec.Design.Action.BUILD && current != null) {
            words = current;
        }
        JobSpec.Design spec = new JobSpec.Design(action, words);
        String title = AiWords.jobName(spec);
        return action != JobSpec.Design.Action.NEW && current == null ? refused(TellPrompt.DESIGN, title, Designer.none())
                : ready(TellPrompt.DESIGN, title, spec, List.of());
    }

    /** A design is looked at before it is built: no build in the answer that makes or changes it. */
    private static void lookFirst(List<Draft> drafts) {
        boolean drawn = false;
        for (int i = 0; i < drafts.size(); i++) {
            if (drafts.get(i).spec() instanceof JobSpec.Design d) {
                if (d.action() == JobSpec.Design.Action.BUILD && drawn) {
                    drafts.set(i, refused(TellPrompt.DESIGN, drafts.get(i).title(),
                            JelloText.t("ai.design.lookFirst", "Look at the preview first, then say “build it”.")));
                }
                drawn |= d.action() != JobSpec.Design.Action.BUILD;
            }
        }
    }

    // ---- Go to -------------------------------------------------------------------------------------------------

    private Draft goTo(JsonObject in) throws BadInput {
        String placeName = optText(in, "place");
        Long x = optLong(in, "x");
        Long y = optLong(in, "y");
        Long z = optLong(in, "z");
        String how = optText(in, "how_close");
        boolean walkOnly = optBool(in, "walk_only");

        JobSpec.Precision precision = JobSpec.Precision.NEAR;
        int radius = NEAR_RADIUS;
        if ("exact".equalsIgnoreCase(how)) {
            precision = JobSpec.Precision.EXACT;
            radius = 0;
        } else if ("column".equalsIgnoreCase(how)) {
            precision = JobSpec.Precision.COLUMN;
            radius = 0;
        }

        if (x != null || z != null) {
            String coords = coords(x, y, z);
            String label = placeName != null && !placeName.isBlank() ? TellText.oneLine(placeName, 32) : coords;
            String title = JelloText.t("ai.tell.title.goTo", "Go to {0}", label);
            if (x == null || z == null) {
                return refused(TellPrompt.GO_TO, title, JelloText.t("ai.tell.refuse.xz", "Give both X and Z"));
            }
            String bad = this.checkXz(x, z);
            if (bad == null && y != null) {
                bad = this.checkY(y);
            }
            if (bad != null) {
                return refused(TellPrompt.GO_TO, title, bad);
            }
            BlockPos pos = new BlockPos(x.intValue(), y != null ? y.intValue() : this.world.feet().getY(), z.intValue());
            return ready(TellPrompt.GO_TO, title, new JobSpec.GoTo(pos, this.world.dimension(), y != null, label,
                    precision, radius, walkOnly, false), List.of());
        }

        if (placeName == null || placeName.isBlank()) {
            return refused(TellPrompt.GO_TO, JelloText.t("ai.tell.title.goToNowhere", "Go to…"),
                    JelloText.t("ai.tell.refuse.where", "Say where to go: a saved place or X and Z"));
        }
        Resolved resolved = this.resolvePlace(placeName);
        TellWorld.Place place = resolved.place();
        if (place == null) {
            return refused(TellPrompt.GO_TO, JelloText.t("ai.tell.title.goTo", "Go to {0}", resolved.shown()),
                    resolved.refusal());
        }
        return ready(TellPrompt.GO_TO, JelloText.t("ai.tell.title.goTo", "Go to {0}", place.name()),
                new JobSpec.GoTo(place.pos(), place.dimension(), place.yKnown(), place.name(), precision, radius,
                        walkOnly, false), List.of());
    }

    private Draft goToBlock(JsonObject in) throws BadInput {
        String asked = text(in, "block");
        Blocks blocks = this.blocks(asked);
        String shown = blocks.name();
        String title = JelloText.t("ai.tell.title.goToBlock", "Go to the nearest {0}", shown);
        if (blocks.problem() != null) {
            return refused(TellPrompt.GO_TO_BLOCK, title, blocks.walkProblem());
        }
        // An ore with a deepslate twin: walk to the kind Jello AI knows more of.
        String best = blocks.ids().get(0);
        if (blocks.ids().size() > 1) {
            Map<String, Known> known = this.ai.known(blocks.ids());
            int most = -1;
            for (String id : blocks.ids()) {
                Known k = known.get(id);
                int count = k == null ? 0 : k.count();
                if (count > most) {
                    most = count;
                    best = id;
                }
            }
        }
        List<String> notes = new ArrayList<>();
        this.legitKnownNote(blocks, notes);
        return ready(TellPrompt.GO_TO_BLOCK, title, new JobSpec.GoToBlock(best,
                JelloText.t("ai.tell.label.nearest", "Nearest {0}", shown), false), notes);
    }

    // ---- Follow, explore ---------------------------------------------------------------------------------------

    private Draft follow(JsonObject in) throws BadInput {
        String target = TellText.oneLine(text(in, "target"), 64);
        boolean mob = "mob".equalsIgnoreCase(text(in, "kind"));
        if (!mob) {
            String title = JelloText.t("ai.tell.title.follow", "Follow {0}", target);
            if (target.isEmpty()) {
                return refused(TellPrompt.FOLLOW, title, JelloText.t("ai.tell.refuse.whoFollow", "Say who to follow"));
            }
            if (target.equalsIgnoreCase(this.world.selfName())) {
                return refused(TellPrompt.FOLLOW, title, JelloText.t("ai.tell.refuse.followSelf", "You can't follow yourself"));
            }
            for (String name : this.world.onlinePlayers()) {
                if (name.equalsIgnoreCase(target)) {
                    return ready(TellPrompt.FOLLOW, JelloText.t("ai.tell.title.follow", "Follow {0}", name),
                            new JobSpec.Follow(name, false, FOLLOW_DISTANCE, name), List.of());
                }
            }
            return refused(TellPrompt.FOLLOW, title, JelloText.t("ai.tell.refuse.notOnline", "{0} isn't on this server now", target));
        }
        String id = blockOrEntityId(target);
        String name = id == null ? target : this.world.entityName(id);
        String title = JelloText.t("ai.tell.title.followMob", "Follow the nearest {0}", name);
        TellWorld.EntityKind kind = id == null ? TellWorld.EntityKind.MISSING : this.world.entityKind(id);
        return switch (kind) {
            case MOB -> ready(TellPrompt.FOLLOW, title, new JobSpec.Follow(id, true, FOLLOW_DISTANCE,
                    JelloText.t("ai.tell.label.nearest", "Nearest {0}", name)), List.of());
            case NOT_MOB -> refused(TellPrompt.FOLLOW, title, JelloText.t("ai.tell.refuse.notMob", "{0} isn't a mob", name));
            case MISSING -> refused(TellPrompt.FOLLOW, title,
                    JelloText.t("ai.tell.refuse.noMob", "Jello doesn't know a mob called “{0}”", target));
        };
    }

    private Draft explore(JsonObject in) throws BadInput {
        String way = text(in, "direction").toLowerCase(Locale.ROOT);
        Long blocks = optLong(in, "blocks");
        Direction direction = switch (way) {
            case "north" -> Direction.NORTH;
            case "east" -> Direction.EAST;
            case "south" -> Direction.SOUTH;
            case "west" -> Direction.WEST;
            case "ahead" -> this.world.facing();
            default -> null;
        };
        if (direction == null && !"outward".equals(way)) {
            throw new BadInput();
        }
        String where = direction == null
                ? JelloText.t("ai.tell.dir.outward", "outward")
                : directionName(direction);
        String title = blocks != null && blocks > 0
                ? JelloText.t("ai.tell.title.exploreFor", "Explore {0} for {1} blocks", where, number(blocks))
                : JelloText.t("ai.tell.title.explore", "Explore {0}", where);
        if (blocks != null && (blocks < 0 || blocks > MAX_EXPLORE)) {
            return refused(TellPrompt.EXPLORE, title, JelloText.t("ai.tell.refuse.exploreFar",
                    "Explore at most {0} blocks at a time", number(MAX_EXPLORE)));
        }
        return ready(TellPrompt.EXPLORE, title, new JobSpec.Explore(direction, blocks == null ? 0 : blocks.intValue(),
                JelloText.t("ai.tell.label.explore", "Explore {0}", where)), List.of());
    }

    // ---- Mine, area, stash -------------------------------------------------------------------------------------

    private Draft mine(JsonObject in) throws BadInput {
        JsonElement listElement = in.get("blocks");
        if (listElement == null || !listElement.isJsonArray()) {
            throw new BadInput();
        }
        JsonArray list = listElement.getAsJsonArray();
        Long count = optLong(in, "count");
        Long y = optLong(in, "y");
        String patternText = optText(in, "pattern");
        boolean keepOtherOres = optBool(in, "keep_other_ores");

        Set<String> ids = new LinkedHashSet<>();
        List<String> names = new ArrayList<>();
        String problem = null;
        for (JsonElement element : list) {
            if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                throw new BadInput();
            }
            Blocks blocks = this.blocks(element.getAsString());
            names.add(blocks.name());
            if (blocks.problem() != null && problem == null) {
                problem = blocks.mineProblem();
            }
            ids.addAll(blocks.ids());
        }
        String what = names.isEmpty() ? "?" : names.size() <= 2 ? String.join(", ", names)
                : JelloText.t("ai.tell.label.andMore", "{0}, {1} and {2} more", names.get(0), names.get(1), names.size() - 2);
        String label = count != null && count > 0
                ? JelloText.t("ai.tell.label.mineCount", "{0} {1}", number(count), what)
                : what;
        String title = JelloText.t("ai.tell.title.mine", "Mine {0}", label);
        if (names.isEmpty()) {
            return refused(TellPrompt.MINE, title, JelloText.t("ai.tell.refuse.whatMine", "Say what to mine"));
        }
        if (problem != null) {
            return refused(TellPrompt.MINE, title, problem);
        }
        if (count != null && (count < 0 || count > MAX_COUNT)) {
            return refused(TellPrompt.MINE, title, JelloText.t("ai.tell.refuse.count",
                    "Mine at most {0} at a time (a full inventory)", number(MAX_COUNT)));
        }
        if (y != null) {
            String bad = this.checkY(y);
            if (bad != null) {
                return refused(TellPrompt.MINE, title, bad);
            }
        }

        boolean legit = this.ai.legit();
        List<String> notes = new ArrayList<>();
        JobSpec.Pattern pattern = switch (patternText == null ? "nearest" : patternText.toLowerCase(Locale.ROOT)) {
            case "branch" -> JobSpec.Pattern.BRANCH;
            case "strip" -> JobSpec.Pattern.STRIP;
            case "tunnel" -> JobSpec.Pattern.TUNNEL;
            default -> legit ? JobSpec.Pattern.SEEN : JobSpec.Pattern.NEAREST_KNOWN;
        };
        if (pattern == JobSpec.Pattern.SEEN) {
            notes.add(JelloText.t("ai.tell.note.seenOnly", "Ores you have seen only"));
        }
        if (pattern == JobSpec.Pattern.SEEN || pattern == JobSpec.Pattern.NEAREST_KNOWN) {
            this.legitKnownNote(new Blocks(List.copyOf(ids), what, null, null), notes);
        }
        boolean tunnel = pattern == JobSpec.Pattern.TUNNEL;
        MineRules rules = this.ai.settings().mineRules();
        return ready(TellPrompt.MINE, title, new JobSpec.Mine(List.copyOf(ids), count == null ? 0 : count.intValue(),
                pattern, y == null ? Integer.MIN_VALUE : y.intValue(), BRANCH_EVERY, BRANCH_LENGTH,
                tunnel ? TUNNEL_SIZE : 1, tunnel ? TUNNEL_SIZE : 2, null, keepOtherOres, rules, label), notes);
    }

    private Draft clearArea(JsonObject in) throws BadInput {
        BlockPos from = optPoint(in, "from");
        BlockPos to = optPoint(in, "to");
        Long width = optLong(in, "width");
        Long length = optLong(in, "length");
        Long depth = optLong(in, "depth");
        String keepText = optText(in, "keep");
        JobSpec.Keep keep = switch (keepText == null ? "ores" : keepText.toLowerCase(Locale.ROOT)) {
            case "everything" -> JobSpec.Keep.EVERYTHING;
            case "nothing" -> JobSpec.Keep.NOTHING;
            default -> JobSpec.Keep.ORES;
        };

        BlockPos corner1;
        BlockPos corner2;
        String sizeError = null;
        if (from != null || to != null) {
            if (from == null || to == null) {
                return refused(TellPrompt.CLEAR_AREA, JelloText.t("ai.tell.title.area", "Clear an area"),
                        JelloText.t("ai.tell.refuse.corners", "Give both corners"));
            }
            corner1 = from;
            corner2 = to;
            for (BlockPos corner : List.of(from, to)) {
                String bad = this.checkXz(corner.getX(), corner.getZ());
                if (bad == null) {
                    bad = this.checkY(corner.getY());
                }
                if (bad != null) {
                    sizeError = bad;
                }
            }
        } else {
            if (width == null || length == null || depth == null) {
                return refused(TellPrompt.CLEAR_AREA, JelloText.t("ai.tell.title.area", "Clear an area"),
                        JelloText.t("ai.tell.refuse.size", "Give two corners, or the width, length and depth"));
            }
            for (long side : new long[]{width, length, depth}) {
                if (side < 1 || side > MAX_SIDE) {
                    return refused(TellPrompt.CLEAR_AREA, JelloText.t("ai.tell.title.areaSize", "Clear {0} × {1} × {2}",
                                    number(width), number(depth), number(length)),
                            JelloText.t("ai.tell.refuse.side", "Each side can be 1 to {0} blocks", MAX_SIDE));
                }
            }
            Direction forward = this.world.facing();
            Direction right = forward.getClockWise();
            BlockPos feet = this.world.feet();
            int w = width.intValue();
            corner1 = feet.relative(forward).relative(right, -((w - 1) / 2));
            corner2 = corner1.relative(forward, length.intValue() - 1).relative(right, w - 1).below(depth.intValue() - 1);
            if (corner2.getY() < this.world.minY()) {
                sizeError = JelloText.t("ai.tell.refuse.belowWorld", "That goes below the bottom of the world");
            }
        }

        JobSpec.Area area = new JobSpec.Area(corner1, corner2, JobSpec.AreaOrder.LAYERS, keep, false, true,
                this.ai.settings().mineRules(), "");
        String size = JelloText.t("ai.tell.label.areaSize", "{0} × {1} × {2}",
                area.sizeX(), area.sizeY(), area.sizeZ());
        String title = JelloText.t("ai.tell.title.areaSize", "Clear {0} × {1} × {2}", area.sizeX(), area.sizeY(), area.sizeZ());
        if (sizeError != null) {
            return refused(TellPrompt.CLEAR_AREA, title, sizeError);
        }
        if (area.volume() > MAX_VOLUME) {
            return refused(TellPrompt.CLEAR_AREA, title, JelloText.t("ai.tell.refuse.volume",
                    "That's {0} blocks; an area can be at most {1}", number(area.volume()), number(MAX_VOLUME)));
        }
        return ready(TellPrompt.CLEAR_AREA, title, new JobSpec.Area(area.corner1(), area.corner2(), area.order(),
                area.keep(), area.staircase(), area.seal(), area.rules(), size), List.of());
    }

    private Draft fillBox(JsonObject in) throws BadInput {
        JobSpec.Fill.Shape shape = switch (text(in, "mode").toLowerCase(Locale.ROOT)) {
            case "walls" -> JobSpec.Fill.Shape.WALLS;
            case "shell" -> JobSpec.Fill.Shape.SHELL;
            case "replace" -> JobSpec.Fill.Shape.REPLACE;
            default -> JobSpec.Fill.Shape.FILL;
        };
        Blocks block = this.blocks(text(in, "block"));
        List<String> replace = new ArrayList<>();
        String problem = block.problem() != null || block.ids().isEmpty() ? cantPlace(block) : null;
        JsonElement list = in.get("replace");
        if (list != null && list.isJsonArray() && shape == JobSpec.Fill.Shape.REPLACE) {
            for (JsonElement element : list.getAsJsonArray()) {
                if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                    throw new BadInput();
                }
                Blocks out = this.blocks(element.getAsString());
                if (out.ids().isEmpty() || out.problem() == TellWorld.BlockKind.MISSING) {
                    problem = problem != null ? problem : out.walkProblem();
                }
                replace.addAll(out.ids());
            }
        }
        if (shape == JobSpec.Fill.Shape.REPLACE && replace.isEmpty() && problem == null) {
            problem = JelloText.t("ai.fill.whatOut", "Say which blocks to take out");
        }

        BlockPos from = optPoint(in, "from");
        BlockPos to = optPoint(in, "to");
        Long width = optLong(in, "width");
        Long length = optLong(in, "length");
        Long height = optLong(in, "height");
        String title = JelloText.t("ai.tell.title.fill", "Place {0}", block.name());
        if (from == null && to == null) {
            if (width == null || length == null || height == null) {
                return refused(TellPrompt.FILL_BOX, title, JelloText.t("ai.tell.refuse.boxSize",
                        "Give two corners, or the width, length and height"));
            }
            for (long side : new long[]{width, length, height}) {
                if (side < 1 || side > MAX_SIDE) {
                    return refused(TellPrompt.FILL_BOX, title, JelloText.t("ai.tell.refuse.side", "Each side can be 1 to {0} blocks", MAX_SIDE));
                }
            }
            Direction forward = this.world.facing();
            Direction right = forward.getClockWise();
            int w = width.intValue();
            from = this.world.feet().relative(forward).relative(right, -((w - 1) / 2));
            to = from.relative(forward, length.intValue() - 1).relative(right, w - 1).above(height.intValue() - 1);
        } else if (from == null || to == null) {
            return refused(TellPrompt.FILL_BOX, title, JelloText.t("ai.tell.refuse.corners", "Give both corners"));
        }
        for (BlockPos corner : List.of(from, to)) {
            String bad = this.checkXz(corner.getX(), corner.getZ());
            bad = bad != null ? bad : this.checkY(corner.getY());
            problem = problem != null ? problem : bad;
        }
        if (problem != null) {
            return refused(TellPrompt.FILL_BOX, title, problem);
        }
        JobSpec.Fill fill = com.mentalfrostbyte.jello.ai.jobs.AiGrammar.fillSpec(from, to, shape, block.ids().getFirst(), replace,
                optBool(in, "take_out_first"), optBool(in, "clear_inside"), true);
        title = com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.jobName(fill);
        if (fill.volume() > MAX_FILL) {
            return refused(TellPrompt.FILL_BOX, title, JelloText.t("ai.tell.refuse.volume",
                    "That's {0} blocks; an area can be at most {1}", number(fill.volume()), number(MAX_FILL)));
        }
        return ready(TellPrompt.FILL_BOX, title, fill, List.of());
    }

    private static String cantPlace(Blocks block) {
        return block.problem() == null || block.problem() == TellWorld.BlockKind.MISSING ? block.walkProblem()
                : JelloText.t("ai.fill.cantPlace", "Jello can't place that: {0}", block.name());
    }

    private Draft stash(JsonObject in) throws BadInput {
        boolean take = "take".equalsIgnoreCase(optText(in, "action"));
        Long count = optLong(in, "count");
        List<String> items = new ArrayList<>();
        String unknown = null;
        JsonElement list = in.get("items");
        if (list != null && list.isJsonArray()) {
            for (JsonElement element : list.getAsJsonArray()) {
                if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                    throw new BadInput();
                }
                String name = TellText.oneLine(element.getAsString(), 48);
                List<String> ids = com.mentalfrostbyte.jello.ai.jobs.AiItems.ids(name);
                unknown = ids.isEmpty() && unknown == null ? name : unknown;
                ids.stream().filter(id -> !items.contains(id)).forEach(items::add);
            }
        }
        Resolved resolved = this.resolveChest(optText(in, "place"), take, items);
        TellWorld.Place place = resolved.place();
        if (place == null || unknown != null) {
            return refused(TellPrompt.STASH, take ? JelloText.t("ai.tell.title.take", "Take from {0}", resolved.shown())
                            : JelloText.t("ai.tell.title.stash", "Stash at {0}", resolved.shown()),
                    unknown != null ? JelloText.t("ai.tell.refuse.noItem", "Jello doesn't know an item called “{0}”", unknown)
                            : java.util.Objects.requireNonNull(resolved.refusal()));
        }
        if (count != null && (count < 0 || count > MAX_COUNT)) {
            return refused(TellPrompt.STASH, JelloText.t("ai.tell.title.stash", "Stash at {0}", resolved.shown()),
                    JelloText.t("ai.tell.refuse.goalCount", "Ask for 1 to {0}", number(MAX_COUNT)));
        }
        JobSpec.Stash stash = new JobSpec.Stash(new JobSpec.Place(place.name(), place.pos(), place.dimension()), place.name(),
                take, items, count == null || items.isEmpty() ? 0 : count.intValue());
        return ready(TellPrompt.STASH, take || !items.isEmpty() ? com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.jobName(stash)
                : JelloText.t("ai.tell.title.stash", "Stash at {0}", place.name()), stash, List.of());
    }

    private Draft trade(JsonObject in) throws BadInput {
        String action = text(in, "action");
        boolean buy = "buy".equalsIgnoreCase(action);
        if (!buy && !"sell".equalsIgnoreCase(action)) {
            return refused(TellPrompt.TRADE, JelloText.t("ai.name.trade", "Trade"), JelloText.t("ai.trade.buyOrSell", "Say whether to buy or to sell"));
        }
        Long level = optLong(in, "level");
        Long count = optLong(in, "count");
        Long price = optLong(in, "max_price");
        String item = TellText.oneLine(text(in, "item"), 64);
        String enchantment = optText(in, "enchantment");
        com.mentalfrostbyte.jello.ai.jobs.TradeWords.Read read = com.mentalfrostbyte.jello.ai.jobs.TradeWords.of(buy, item,
                enchantment == null ? null : TellText.oneLine(enchantment, 48), small(level), count != null && count < 1 ? -1 : small(count),
                price != null && price < 1 ? -1 : small(price), optBool(in, "price_each"), optBool(in, "reroll")).sellFirst(optBool(in, "sell_first"));
        JobSpec.Trade trade = read.trade();
        if (trade == null) {
            return refused(TellPrompt.TRADE, buy ? JelloText.t("ai.name.buy", "Buy {0}", item) : JelloText.t("ai.name.sell", "Sell {0}", item),
                    String.valueOf(read.error()));
        }
        String title = com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.jobName(trade);
        return this.ai.legit() ? refused(TellPrompt.TRADE, title, JelloText.t("ai.trade.notLegit", "Trading runs in Jello, not in Jello Legit"))
                : ready(TellPrompt.TRADE, title, trade, List.of());
    }

    /** A count as an int; 0 for none. */
    private static int small(@Nullable Long n) {
        return n == null ? 0 : (int) Math.max(0, Math.min(1_000_000, n));
    }

    private static Draft restock(JsonObject in) throws BadInput {
        String title = JelloText.t("ai.name.restock", "Restock");
        List<JobSpec.Restock.Keep> keep = new ArrayList<>();
        if (in.get("items") instanceof JsonArray list) {
            for (JsonElement element : list) {
                if (!(element instanceof JsonObject one)) {
                    throw new BadInput();
                }
                String name = TellText.oneLine(text(one, "item"), 48);
                List<String> ids = com.mentalfrostbyte.jello.ai.jobs.AiItems.ids(name);
                Long count = optLong(one, "count");
                if (ids.isEmpty()) {
                    return refused(TellPrompt.RESTOCK, title, JelloText.t("ai.tell.refuse.noItem", "Jello doesn't know an item called “{0}”", name));
                }
                if (com.mentalfrostbyte.jello.ai.jobs.AiItems.groupName(ids) != null) {
                    return refused(TellPrompt.RESTOCK, title, JelloText.t("ai.cmd.keep.which", "Name one kind of {0}, such as {1}", name,
                            ids.getFirst().replace("minecraft:", "")));
                }
                if (count == null || count < 0 || count > com.mentalfrostbyte.jello.ai.storage.StorageStore.MOST) {
                    return refused(TellPrompt.RESTOCK, title, JelloText.t("ai.tell.refuse.goalCount", "Ask for 1 to {0}",
                            number(com.mentalfrostbyte.jello.ai.storage.StorageStore.MOST)));
                }
                keep.add(new JobSpec.Restock.Keep(ids.getFirst(), count.intValue()));
            }
        }
        JobSpec.Restock restock = new JobSpec.Restock(keep, optBool(in, "put_away"));
        return ready(TellPrompt.RESTOCK, title, restock, List.of(com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.jobDetail(restock)));
    }

    /** A saved place, or for "the chest" and no name at all, the chest {@link TellWorld#chest} picks. */
    private Resolved resolveChest(@Nullable String asked, boolean take, List<String> items) {
        String name = TellText.oneLine(asked, 64).toLowerCase(Locale.ROOT).replaceFirst("^(the|my|a|this|that) ", "").replaceFirst("^(nearest|closest) ", "");
        if (!name.isEmpty()) {
            Resolved saved = this.resolvePlace(name);
            if (saved.place() != null || !List.of("chest", "barrel", "shulker", "shulker box", "container", "storage", "stash").contains(name)) {
                return saved;
            }
        }
        TellWorld.Place chest = this.world.chest(take, items);
        return chest != null ? new Resolved(chest, chest.name(), null)
                : new Resolved(null, JelloText.t("ai.tell.label.chest", "a chest"), com.mentalfrostbyte.jello.ai.jobs.AiGrammar.noChest(take, items));
    }

    // ---- The placed schematic (CR-B6-SCHEM-HELPER) -------------------------------------------------------------

    private Draft schematic(JsonObject in) throws BadInput {
        String action = text(in, "action").toLowerCase(Locale.ROOT);
        String name = this.world.schematic();
        JobSpec.Build build;
        switch (action) {
            case "build", "gather_and_build" -> build = new JobSpec.Build(false, name == null ? "" : name, action.startsWith("gather"), null);
            case "swap" -> build = change(SchematicChange.swap(TellText.oneLine(text(in, "from"), 48), TellText.oneLine(text(in, "to"), 48), optBool(in, "all")));
            case "own_blocks" -> build = change(SchematicChange.of(SchematicChange.Kind.CLEAR_SWAPS));
            case "repeat_off" -> build = change(SchematicChange.of(SchematicChange.Kind.REPEAT_OFF));
            case "repeat" -> {
                Long times = optLong(in, "times");
                Direction way = Direction.byName(String.valueOf(optText(in, "direction")).toLowerCase(Locale.ROOT));
                if (times == null || way == null) {
                    throw new BadInput();
                }
                Long gap = optLong(in, "gap");
                Long times2 = optLong(in, "times2");
                Long gap2 = optLong(in, "gap2");
                try {
                    build = change(SchematicChange.repeat(times, way, gap == null ? 0 : gap, times2 == null ? 1 : times2,
                            Direction.byName(String.valueOf(optText(in, "direction2")).toLowerCase(Locale.ROOT)), gap2 == null ? 0 : gap2));
                } catch (IllegalArgumentException e) {
                    return refused(TellPrompt.SCHEMATIC, JelloText.t("ai.tell.title.repeat", "Repeat the schematic"), e.getMessage());
                }
            }
            default -> throw new BadInput();
        }
        String title = com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.jobName(build);
        if (name == null) {
            return refused(TellPrompt.SCHEMATIC, title.strip(), JelloText.t("ai.build.none", "Load a schematic first"));
        }
        if (build.gather() && this.ai.legit()) {
            return refused(TellPrompt.SCHEMATIC, title, JelloText.t("ai.gather.notLegit", "Jello gets a build's materials in Jello, not in Jello Legit"));
        }
        return ready(TellPrompt.SCHEMATIC, title, build, build.gather() ? List.of(JelloText.t("ai.tell.note.gather", "Gets what it needs first")) : List.of());
    }

    private static JobSpec.Build change(SchematicChange change) {
        return new JobSpec.Build(false, change.label(), false, change);
    }

    // ---- Goal (CR-B5-AI-GOAL) ----------------------------------------------------------------------------------

    /** The goal tool's item words to item ids: "iron" is ingots, "raw_iron" what the ore drops. */
    static @Nullable String goalItem(@Nullable String asked) {
        if (asked == null) {
            return null;
        }
        String a = asked.trim().toLowerCase(Locale.ROOT).replace("minecraft:", "").replace(' ', '_');
        if (a.endsWith("s") && !a.endsWith("ss") && !a.equals("lapis")) {
            a = a.substring(0, a.length() - 1);
        }
        return switch (a) {
            case "diamond" -> "minecraft:diamond";
            case "emerald" -> "minecraft:emerald";
            case "redstone", "redstone_dust" -> "minecraft:redstone";
            case "lapis", "lapis_lazuli" -> "minecraft:lapis_lazuli";
            case "coal" -> "minecraft:coal";
            case "iron", "iron_ingot" -> "minecraft:iron_ingot";
            case "raw_iron" -> "minecraft:raw_iron";
            case "gold", "gold_ingot" -> "minecraft:gold_ingot";
            case "raw_gold" -> "minecraft:raw_gold";
            case "copper", "copper_ingot" -> "minecraft:copper_ingot";
            case "raw_copper" -> "minecraft:raw_copper";
            case "cobblestone", "cobble", "stone" -> "minecraft:cobblestone";
            case "wood", "log", "oak_log" -> "minecraft:oak_log";
            default -> null;
        };
    }

    private Draft goal(JsonObject in) throws BadInput {
        String task = optText(in, "task");
        String asked = optText(in, "item");
        Long count = optLong(in, "count");
        String chestName = optText(in, "chest");
        String whenText = optText(in, "when_done");
        String stopText = optText(in, "stop_by");
        if (task == null && asked == null) {
            throw new BadInput();
        }
        boolean agent = com.mentalfrostbyte.jello.ai.jobs.GoalAgent.ready();
        String item = goalItem(asked);
        if (item == null && asked != null && agent) {
            item = anyItem(asked);
        }
        long n = count == null ? 0 : count;
        if (item != null && n <= 0 && task != null) {
            item = null;
        }
        String name = item != null ? com.mentalfrostbyte.jello.ai.jobs.GoalPlan.itemName(item)
                : TellText.oneLine(asked != null ? asked : java.util.Objects.requireNonNull(task), 32);
        String label = item != null ? JelloText.t("ai.tell.label.mineCount", "{0} {1}", number(n), name)
                : TellText.oneLine(java.util.Objects.requireNonNull(task != null ? task : asked), 48);
        JobSpec.Away.WhenDone done = switch (whenText == null ? "" : whenText.toLowerCase(Locale.ROOT)) {
            case "log_off" -> JobSpec.Away.WhenDone.LOG_OFF;
            case "go_home" -> JobSpec.Away.WhenDone.GO_HOME;
            case "stay" -> JobSpec.Away.WhenDone.STAY;
            default -> JobSpec.Away.WhenDone.STAY;
        };
        String title = goalTitle(label, chestName != null, done);
        boolean planned = item != null && com.mentalfrostbyte.jello.ai.jobs.GoalPlan.target(item) != null;
        if (!planned && !agent) {
            return refused(TellPrompt.GOAL, item != null ? JelloText.t("ai.tell.title.goal", "Get {0}", name) : title,
                    item != null ? JelloText.t("ai.tell.refuse.goalItem", "Jello can't plan for {0} yet", name)
                            : JelloText.t("ai.agent.needsModel", "This goal needs Tell Jello's model to plan it: set it up in Tell Jello"));
        }
        if (item != null && (n < 1 || n > MAX_COUNT)) {
            return refused(TellPrompt.GOAL, title, JelloText.t("ai.tell.refuse.goalCount", "Ask for 1 to {0}", number(MAX_COUNT)));
        }
        if (this.ai.legit()) {
            return refused(TellPrompt.GOAL, title, JelloText.t("ai.goal.notLegit", "Goals run in Jello, not in Jello Legit"));
        }
        JobSpec.Place chest = null;
        if (chestName != null) {
            Resolved resolved = this.resolveChest(chestName, false, List.of());
            TellWorld.Place place = resolved.place();
            if (place == null) {
                return refused(TellPrompt.GOAL, title, resolved.refusal());
            }
            chest = new JobSpec.Place(place.name(), place.pos(), place.dimension());
            title = goalTitle(label, true, done);
        }
        java.time.LocalTime stopBy = null;
        // "None", "" and the like: the model filled in a time nobody gave.
        if (stopText != null && stopText.chars().anyMatch(Character::isDigit)) {
            try {
                stopBy = java.time.LocalTime.parse(stopText.trim().length() == 4 ? "0" + stopText.trim() : stopText.trim());
            } catch (java.time.format.DateTimeParseException e) {
                return refused(TellPrompt.GOAL, title, JelloText.t("ai.tell.refuse.stopBy", "Give the time as HH:MM"));
            }
        }
        JobSpec.Goal goal = new JobSpec.Goal(item != null ? item : "", item != null ? (int) n : 0, chest,
                JobSpec.Away.DEFAULTS.withWhenDone(done).withStopBy(stopBy), label, task != null ? task : label);
        List<String> notes = new ArrayList<>();
        if (chest != null) {
            notes.add(JelloText.t("ai.tell.note.into", "Into “{0}”", chest.name()));
        }
        if (stopBy != null) {
            notes.add(JelloText.t("ai.tell.note.stopBy", "Stops by {0}", stopBy.toString()));
        }
        return ready(TellPrompt.GOAL, title, goal, notes);
    }

    /** Any item's id from the model's words ("ancient debris", "minecraft:netherite_ingot"), or null for none. */
    static @Nullable String anyItem(String asked) {
        String a = asked.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        String id = a.contains(":") ? a : "minecraft:" + a;
        net.minecraft.resources.Identifier key = net.minecraft.resources.Identifier.tryParse(id);
        return key != null && net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(key) ? id : null;
    }

    /** "128 diamonds, into the chest, then log off" (board G1). */
    public static String goalTitle(String label, boolean chest, JobSpec.Away.WhenDone done) {
        String then = switch (done) {
            case LOG_OFF -> JelloText.t("ai.tell.goal.logOff", ", then log off");
            case GO_HOME -> JelloText.t("ai.tell.goal.goHome", ", then go home");
            case STAY -> "";
        };
        return label + (chest ? JelloText.t("ai.tell.goal.chest", ", into the chest") : "") + then;
    }

    // ---- Places ------------------------------------------------------------------------------------------------

    /** A place, or why there is none; {@code shown} is the name for the card's title. */
    private record Resolved(TellWorld.@Nullable Place place, String shown, @Nullable String refusal) {
    }

    /** Exact name (any case), then Home, then one unique partial match (PLAN.md section 6). */
    private Resolved resolvePlace(@Nullable String asked) {
        String wanted = TellText.oneLine(asked, 64);
        if (wanted.isEmpty()) {
            return new Resolved(null, "…", JelloText.t("ai.tell.refuse.whichPlace", "Say which place"));
        }
        String lower = wanted.toLowerCase(Locale.ROOT);
        List<TellWorld.Place> places = this.world.places();

        List<TellWorld.Place> exact = places.stream()
                .filter(p -> p.name().equalsIgnoreCase(wanted)
                        || TellText.cut(p.name(), GameFacts.MAX_PLACE_NAME).equalsIgnoreCase(wanted))
                .toList();
        TellWorld.Place found = this.pick(exact);

        if (found == null && lower.contains("home")) {
            List<TellWorld.Place> homes = places.stream()
                    .filter(p -> p.home() || p.name().toLowerCase(Locale.ROOT).contains("home"))
                    .sorted((a, b) -> Boolean.compare(b.home(), a.home()))
                    .toList();
            found = this.pick(homes);
        }

        if (found == null) {
            List<TellWorld.Place> partial = places.stream()
                    .filter(p -> {
                        String name = p.name().toLowerCase(Locale.ROOT);
                        return name.length() >= 2 && (name.contains(lower) || lower.contains(name));
                    })
                    .toList();
            List<TellWorld.Place> here = partial.stream().filter(p -> p.dimension() == this.world.dimension()).toList();
            if (here.size() == 1) {
                found = here.get(0);
            } else if (here.isEmpty() && partial.size() == 1) {
                found = partial.get(0);
            } else if (partial.size() > 1) {
                return new Resolved(null, wanted, JelloText.t("ai.tell.refuse.manyPlaces",
                        "More than one saved place matches “{0}”", wanted));
            }
        }

        if (found == null) {
            return new Resolved(null, wanted, JelloText.t("ai.tell.refuse.noPlace", "No saved place called “{0}”", wanted));
        }
        if (found.dimension() != this.world.dimension()) {
            return new Resolved(null, found.name(), JelloText.t("ai.tell.refuse.otherDimension", "{0} is in {1}",
                    found.name(), dimensionName(found.dimension())));
        }
        return new Resolved(found, found.name(), null);
    }

    /** One of {@code matches}: the first in this dimension, else the first anywhere, else null. */
    private TellWorld.@Nullable Place pick(List<TellWorld.Place> matches) {
        for (TellWorld.Place place : matches) {
            if (place.dimension() == this.world.dimension()) {
                return place;
            }
        }
        return matches.isEmpty() ? null : matches.get(0);
    }

    // ---- Blocks ------------------------------------------------------------------------------------------------

    /**
     * Block ids for one name the model sent, with the name for labels, or a problem.
     *
     * @param problem   null when every id is a block Jello AI can work with
     * @param asked     the name as sent, for messages
     */
    private record Blocks(List<String> ids, String name, TellWorld.@Nullable BlockKind problem, @Nullable String asked) {
        String mineProblem() {
            return switch (this.problem) {
                case MISSING -> JelloText.t("ai.tell.refuse.noBlock", "Jello doesn't know a block called “{0}”", this.asked);
                case null -> "";
                default -> JelloText.t("ai.tell.refuse.cantMine", "{0} can't be mined", this.name);
            };
        }

        String walkProblem() {
            return switch (this.problem) {
                case MISSING -> JelloText.t("ai.tell.refuse.noBlock", "Jello doesn't know a block called “{0}”", this.asked);
                case null -> "";
                default -> JelloText.t("ai.tell.refuse.cantWalkTo", "Jello can't walk to {0}", this.name);
            };
        }
    }

    private Blocks blocks(@Nullable String asked) {
        String shown = TellText.oneLine(asked, 48);
        String ore = oreName(shown);
        if (ore != null) {
            List<String> ids = "gold".equals(ore) && this.world.dimension() == Level.NETHER
                    ? List.of("minecraft:nether_gold_ore")
                    : ORES.get(ore);
            for (String id : ids) {
                TellWorld.BlockKind kind = this.world.blockKind(id);
                if (kind != TellWorld.BlockKind.OK) {
                    return new Blocks(ids, shown, kind, shown);
                }
            }
            return new Blocks(ids, this.world.blockName(ids.get(0)), null, shown);
        }
        String id = blockOrEntityId(shown);
        if (id == null) {
            return new Blocks(List.of(), shown, TellWorld.BlockKind.MISSING, shown);
        }
        TellWorld.BlockKind kind = this.world.blockKind(id);
        String name = kind == TellWorld.BlockKind.MISSING ? shown : this.world.blockName(id);
        return new Blocks(List.of(id), name, kind == TellWorld.BlockKind.OK ? null : kind, shown);
    }

    /** "iron", "iron_ore", "minecraft:deepslate_iron_ore" → "iron"; null when it isn't one of the short ores. */
    static @Nullable String oreName(String asked) {
        String name = asked.strip().toLowerCase(Locale.ROOT).replace(' ', '_');
        if (name.startsWith("minecraft:")) {
            name = name.substring("minecraft:".length());
        }
        if (ORES.containsKey(name)) {
            return name;
        }
        if (name.equals("nether_quartz_ore") || name.equals("nether_quartz")) {
            return "quartz";
        }
        if (name.equals("nether_gold_ore")) {
            return "gold";
        }
        String bare = name;
        if (bare.startsWith("deepslate_")) {
            bare = bare.substring("deepslate_".length());
        }
        if (bare.endsWith("_ore")) {
            bare = bare.substring(0, bare.length() - "_ore".length());
            if (ORES.containsKey(bare)) {
                return bare;
            }
        }
        return null;
    }

    /** "Oak Log", "oak_log", "minecraft:oak_log" → "minecraft:oak_log"; null when it can't be an id. */
    static @Nullable String blockOrEntityId(@Nullable String asked) {
        if (asked == null) {
            return null;
        }
        String id = asked.strip().toLowerCase(Locale.ROOT).replace(' ', '_');
        if (id.isEmpty()) {
            return null;
        }
        if (id.indexOf(':') < 0) {
            id = "minecraft:" + id;
        }
        int colon = id.indexOf(':');
        if (colon == 0 || colon == id.length() - 1 || id.indexOf(':', colon + 1) >= 0) {
            return null;
        }
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.'
                    || c == '/' || c == ':';
            if (!ok) {
                return null;
            }
        }
        return id;
    }

    /** Jello Legit: a warning when the player hasn't seen any of these blocks. */
    private void legitKnownNote(Blocks blocks, List<String> notes) {
        if (!this.ai.legit() || blocks.ids().isEmpty()) {
            return;
        }
        int total = 0;
        for (Known known : this.ai.known(blocks.ids()).values()) {
            total += known == null ? 0 : known.count();
        }
        if (total == 0) {
            notes.add(JelloText.t("ai.tell.note.notSeen", "You haven't seen any {0} yet", blocks.name()));
        }
    }

    // ---- Checks and small helpers ------------------------------------------------------------------------------

    private @Nullable String checkXz(long x, long z) {
        if (Math.abs(x) > MAX_COORD || Math.abs(z) > MAX_COORD) {
            return JelloText.t("ai.tell.refuse.outside", "Those coordinates are outside the world");
        }
        return null;
    }

    private @Nullable String checkY(long y) {
        if (y < this.world.minY() || y >= this.world.maxY()) {
            return JelloText.t("ai.tell.refuse.y", "Y {0} is outside this world ({1} to {2})",
                    y, this.world.minY(), this.world.maxY() - 1);
        }
        return null;
    }

    private static String coords(@Nullable Long x, @Nullable Long y, @Nullable Long z) {
        return (x == null ? "?" : x.toString()) + " " + (y == null ? "~" : y.toString()) + " " + (z == null ? "?" : z.toString());
    }

    static String directionName(Direction direction) {
        return switch (direction) {
            case NORTH -> JelloText.t("ai.tell.dir.north", "north");
            case EAST -> JelloText.t("ai.tell.dir.east", "east");
            case SOUTH -> JelloText.t("ai.tell.dir.south", "south");
            case WEST -> JelloText.t("ai.tell.dir.west", "west");
            case UP -> JelloText.t("ai.tell.dir.up", "up");
            case DOWN -> JelloText.t("ai.tell.dir.down", "down");
        };
    }

    static String dimensionName(ResourceKey<Level> dimension) {
        if (dimension == Level.OVERWORLD) {
            return JelloText.t("ai.tell.dim.overworld", "the Overworld");
        } else if (dimension == Level.NETHER) {
            return JelloText.t("ai.tell.dim.nether", "the Nether");
        } else if (dimension == Level.END) {
            return JelloText.t("ai.tell.dim.end", "the End");
        }
        return JelloText.t("ai.tell.dim.other", "another dimension");
    }

    private static String number(long value) {
        return NumberFormat.getIntegerInstance(Locale.ROOT).format(value);
    }

    private static String firstLine(@Nullable String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String line = text.strip();
        int end = line.indexOf('\n');
        return TellText.oneLine(end < 0 ? line : line.substring(0, end), MESSAGE_MAX);
    }

    private static Draft ready(String tool, String title, JobSpec spec, List<String> notes) {
        return new Draft(tool, title, spec, null, notes);
    }

    private static Draft refused(String tool, String title, String reason) {
        return new Draft(tool, title, null, reason, List.of());
    }

    /** A string, or null when it is missing or not a string. */
    private static @Nullable String loose(JsonObject in, String name) {
        JsonElement value = in.get(name);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : null;
    }

    /** A required string; a missing or non-string value is bad input. */
    private static String text(JsonObject in, String name) throws BadInput {
        String value = optText(in, name);
        if (value == null) {
            throw new BadInput();
        }
        return value;
    }

    private static @Nullable String optText(JsonObject in, String name) throws BadInput {
        JsonElement value = in.get(name);
        if (value == null || value.isJsonNull()) {
            return null;
        }
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new BadInput();
        }
        return value.getAsString();
    }

    private static @Nullable Long optLong(JsonObject in, String name) throws BadInput {
        JsonElement value = in.get(name);
        if (value == null || value.isJsonNull()) {
            return null;
        }
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new BadInput();
        }
        JsonPrimitive number = value.getAsJsonPrimitive();
        double d = number.getAsDouble();
        if (d != Math.rint(d) || Math.abs(d) > 1e12) {
            throw new BadInput();
        }
        return number.getAsLong();
    }

    private static boolean optBool(JsonObject in, String name) throws BadInput {
        JsonElement value = in.get(name);
        if (value == null || value.isJsonNull()) {
            return false;
        }
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            throw new BadInput();
        }
        return value.getAsBoolean();
    }

    private static @Nullable BlockPos optPoint(JsonObject in, String name) throws BadInput {
        JsonElement value = in.get(name);
        if (value == null || value.isJsonNull()) {
            return null;
        }
        if (!value.isJsonObject()) {
            throw new BadInput();
        }
        JsonObject point = value.getAsJsonObject();
        Long x = optLong(point, "x");
        Long y = optLong(point, "y");
        Long z = optLong(point, "z");
        if (x == null || y == null || z == null) {
            throw new BadInput();
        }
        if (Math.abs(x) > Integer.MAX_VALUE || Math.abs(y) > Integer.MAX_VALUE || Math.abs(z) > Integer.MAX_VALUE) {
            throw new BadInput();
        }
        return new BlockPos(x.intValue(), y.intValue(), z.intValue());
    }
}
