package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.exec.Executor;
import com.mentalfrostbyte.jello.ai.mine.AreaPattern;
import com.mentalfrostbyte.jello.ai.mine.BranchPattern;
import com.mentalfrostbyte.jello.ai.mine.DigLeg;
import com.mentalfrostbyte.jello.ai.mine.DigPattern;
import com.mentalfrostbyte.jello.ai.mine.Drops;
import com.mentalfrostbyte.jello.ai.mine.Recheck;
import com.mentalfrostbyte.jello.ai.mine.Targets;
import com.mentalfrostbyte.jello.ai.mine.TunnelPattern;
import com.mentalfrostbyte.jello.ai.mine.Veins;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.ai.plan.MoveKind;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.world.Nav;
import com.mentalfrostbyte.jello.ai.world.NavBlocks;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Mining and area jobs (plan 4.1): a dig pattern's legs, or the nearest known (Legit: seen) target blocks; ores that a
 * break uncovers are mined next (vein follow); counts what was gained; when the bag fills up, the job's rule (stash,
 * drop junk or stop).
 */
final class DigJob extends Job {
    private enum Step {
        START, NEXT, TO_LEG, LEG, TO_ORE, AT_ORE, DROPPING, STASH, BACK, LOOK
    }

    /** Ticks between scans for known targets. */
    static final int RESCAN_TICKS = 100;
    /** Longest wait for the first scan of the loaded chunks before "no more known" (a pass takes a few seconds). */
    static final int FIRST_SCAN_TICKS = 600;
    /** Tries of one leg (changed world, pushed off) before giving it up. */
    static final int LEG_TRIES = 5;
    /** An area is looked at again this long after its last block broke: 1 s, for the server to put back what it will. */
    static final int RECHECK_TICKS = 20;

    private final JobSpec.@Nullable Mine mine;
    private final JobSpec.@Nullable Area area;
    private final MineRules rules;
    private final List<String> blocks;
    private final Set<String> blockSet;
    private final Set<String> counted;
    private final String target;
    private final Targets targets = new Targets();
    private @Nullable DigPattern pattern;
    private Bag.@Nullable Tally tally;

    private Step step = Step.START;
    private @Nullable DigLeg leg;
    private int legTries;
    private @Nullable Trip trip;
    private long ore = Long.MIN_VALUE;
    private boolean oreFromBeside;
    private long resumeAt = Long.MIN_VALUE;
    private @Nullable ChestTrip stash;
    private int waited;
    private int sinceScan = RESCAN_TICKS;
    private int sinceBagCheck;
    /** Known blocks given up on in a row (no way there) since the last block broken. */
    private int unreachable;
    static final int UNREACHABLE = 5;
    /** Junk slots to throw once it faces {@link #throwAt}; when the last junk drop started. */
    private int @Nullable [] toThrow;
    private net.minecraft.world.phys.@Nullable Vec3 throwAt;
    private AgentSteps.@Nullable Looker looker;
    private long lastJunkDrop;
    private int broken;
    private int trips;
    private boolean sealNext;
    private @Nullable String endReason;
    /** Area jobs: what they broke, looked at again at the end (CR-B5-AI-RECHECK). */
    private final Recheck recheck = new Recheck();
    private long lastBroken;
    /** Nothing stays gone in this area: it ends and says what is left. */
    private boolean areaProtected;

    DigJob(JelloAiEngine ai, JobSpec.Mine mine) {
        super(ai, mine);
        this.mine = mine;
        this.area = null;
        this.rules = mine.rules();
        this.blocks = mine.blocks();
        this.blockSet = Set.copyOf(mine.blocks());
        this.counted = Drops.counted(mine.blocks(), mine.rules().silkTouch());
        this.target = Drops.target(mine.blocks(), mine.rules().silkTouch());
        if (this.targetMode()) {
            ai.known().want(this.blocks);
        }
    }

    DigJob(JelloAiEngine ai, JobSpec.Area area) {
        super(ai, area);
        this.mine = null;
        this.area = area;
        this.rules = area.rules();
        this.blocks = List.of();
        this.blockSet = Set.of();
        this.counted = Set.of();
        this.target = "";
    }

    private int sinceToolCheck;

    /**
     * The name of a target block no tool in the bag can mine for its drop (diamond ore with a stone pickaxe), when that is
     * true of every target; null when one of them can be mined. Mining those would only break them.
     */
    private @Nullable String cantHarvest(Inventory inventory) {
        if (this.mine == null || this.blocks.isEmpty()) {
            return null;
        }
        boolean hotbarOnly = this.ai.legit() || this.rules.hotbarOnly();
        String first = null;
        for (String id : this.blocks) {
            net.minecraft.world.level.block.Block block = KnownBlocks.block(id);
            if (block == null) {
                continue;
            }
            net.minecraft.world.level.block.state.BlockState state = block.defaultBlockState();
            if (!state.requiresCorrectToolForDrops()) {
                return null;
            }
            for (int i = 0; i < com.mentalfrostbyte.jello.ai.exec.ToolPicker.slots(hotbarOnly); i++) {
                net.minecraft.world.item.ItemStack stack = inventory.getItem(i);
                if (!stack.isEmpty() && stack.isCorrectToolForDrops(state)) {
                    return null;
                }
            }
            if (first == null) {
                first = block.getName().getString();
            }
        }
        return first;
    }

    private boolean targetMode() {
        return this.mine != null && (this.mine.pattern() == JobSpec.Pattern.NEAREST_KNOWN
                || this.mine.pattern() == JobSpec.Pattern.SEEN);
    }

    @Override
    boolean usesKnown() {
        return this.targetMode();
    }

    @Override
    boolean usesSupplies() {
        return true;
    }

    @Override
    @Nullable Trip trip() {
        if (this.step == Step.STASH && this.stash != null) {
            return this.stash.trip();
        }
        return this.trip;
    }

    @Override
    boolean planning() {
        return this.step == Step.START || this.step == Step.NEXT && this.broken == 0 && this.trip == null;
    }

    // ---- tick ----

    @Override
    Tick tick() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return Tick.RUNNING;
        }
        Inventory inventory = player.getInventory();
        if (this.tally == null) {
            this.tally = new Bag.Tally(inventory, this.counted, this.rules.junk());
        }
        this.noteBroken();
        if (this.step == Step.START || this.sinceBagCheck == 0 && ++this.sinceToolCheck % 10 == 0) {
            String cant = this.cantHarvest(inventory);
            if (cant != null) {
                return Tick.failed(JelloText.t("ai.mine.needsPickaxe", "Its tools can't mine {0}: it needs a better pickaxe", cant));
            }
        }
        if (++this.sinceBagCheck >= 10) {
            this.sinceBagCheck = 0;
            this.tally.update(inventory);
            if (this.mine != null && this.mine.quantity() > 0 && this.tally.gained() >= this.mine.quantity()) {
                return Tick.DONE;
            }
            if (this.step != Step.STASH && this.step != Step.DROPPING && this.step != Step.BACK
                    && Bag.SLOTS - Bag.used(inventory) <= this.rules.slotsLeft()) {
                Tick full = this.full(inventory);
                if (full != null) {
                    return full;
                }
            } else if (this.step != Step.STASH && this.step != Step.DROPPING && this.step != Step.BACK
                    && this.tooMuchJunk(inventory)) {
                // Netherrack and cobblestone pile up long before the bag is full: they go a few stacks at a time.
                this.dropJunk(inventory);
            }
        }
        return switch (this.step) {
            case START -> this.begin(player);
            case NEXT -> this.next();
            case TO_LEG -> this.toLeg();
            case LEG -> this.leg();
            case TO_ORE -> this.toOre();
            case AT_ORE -> this.atOre();
            case DROPPING -> this.dropping();
            case STASH -> this.stashing(inventory);
            case BACK -> this.back();
            case LOOK -> this.look();
        };
    }

    private Tick begin(LocalPlayer player) {
        long feet = this.ai.feet();
        if (this.area != null) {
            BlockPos a = this.area.corner1();
            BlockPos b = this.area.corner2();
            this.pattern = new AreaPattern(Pos.pack(a.getX(), a.getY(), a.getZ()), Pos.pack(b.getX(), b.getY(), b.getZ()), feet,
                    this.area.staircase(), this.area.order() == JobSpec.AreaOrder.COLUMNS);
        } else if (this.mine != null && !this.targetMode()) {
            Direction facing = this.mine.facing() != null ? this.mine.facing() : player.getDirection();
            int fx = facing.getStepX();
            int fz = facing.getStepZ();
            this.pattern = switch (this.mine.pattern()) {
                case BRANCH -> new BranchPattern(feet, fx, fz, this.mine.y() == Integer.MIN_VALUE ? Pos.y(feet) : this.mine.y(),
                        Math.max(2, this.mine.branchEvery()),
                        Math.max(1, this.mine.branchLength()));
                case TUNNEL -> new TunnelPattern(feet, fx, fz, Math.max(1, this.mine.width()), Math.max(2, this.mine.height()), true,
                        this.mine.length());
                default -> TunnelPattern.strip(feet, fx, fz);
            };
        }
        this.step = Step.NEXT;
        return Tick.RUNNING;
    }

    /** Picks what to do next: an uncovered ore, a known target, or the pattern's next leg. */
    private Tick next() {
        long feet = this.ai.feet();
        boolean known = this.targetMode() && this.ai.known().ready(this.blocks.get(0));
        if (known && (++this.sinceScan >= RESCAN_TICKS || this.targets.isEmpty())) {
            this.sinceScan = 0;
            this.targets.scanned(this.ai.known().positions(this.blocks, this.ai.seenOrNull()));
        }
        long[] next = this.targets.next(feet, 1);
        if (next.length > 0) {
            this.goToOre(next[0], false);
            return Tick.RUNNING;
        }
        long back = this.recheck.next(feet);
        if (back != Long.MIN_VALUE) {
            // From beside and once a round: a block the server keeps putting back must not hold the job up.
            this.goToOre(back, true);
            return Tick.RUNNING;
        }
        if (this.pattern != null) {
            DigLeg leg = this.areaProtected ? null : this.pattern.next();
            if (leg == null) {
                if (this.area != null) {
                    this.step = Step.LOOK;
                    return Tick.RUNNING;
                }
                return Tick.DONE;
            }
            this.startLeg(leg);
            return Tick.RUNNING;
        }
        // Target mode with nothing known: wait for the first scan of the loaded chunks, then end.
        if (!known && ++this.waited <= FIRST_SCAN_TICKS) {
            return Tick.RUNNING;
        }
        return this.noMore();
    }

    /** The area is dug: a second after its last block, digs what came back, or ends and says what is left. */
    private Tick look() {
        if (this.ai.ticks() - this.lastBroken < RECHECK_TICKS) {
            return Tick.RUNNING;
        }
        this.stairsToClear();
        if (!this.areaProtected && this.recheck.look(this::solid)) {
            if (this.recheck.cameBack()) {
                this.ai.message(JelloText.t("ai.area.cameBack", "Some blocks came back: digging them again"));
            }
            this.ai.executor().forgetBreaks();
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        int left = this.left();
        return left == 0 ? Tick.DONE : Tick.done(left == 1 ? JelloText.t("ai.area.left_one", "1 block left")
                : JelloText.t("ai.area.left", "{0} blocks left", left));
    }

    /** What still lies on the staircase's steps is for this look too. */
    private void stairsToClear() {
        if (this.area == null || !(this.pattern instanceof AreaPattern stairs)) {
            return;
        }
        for (BlockPos p : BlockPos.betweenClosed(this.area.corner1(), this.area.corner2())) {
            long pos = Pos.pack(p.getX(), p.getY(), p.getZ());
            if (stairs.onStair(pos)) {
                this.skipped(pos);
            }
        }
    }

    /** Blocks still in the area, but for the staircase. */
    private int left() {
        if (this.area == null) {
            return 0;
        }
        int left = 0;
        for (BlockPos p : BlockPos.betweenClosed(this.area.corner1(), this.area.corner2())) {
            long pos = Pos.pack(p.getX(), p.getY(), p.getZ());
            if (this.solid(pos) && (this.pattern == null || !this.pattern.keep(pos))) {
                left++;
            }
        }
        return left;
    }

    /** Something to dig: not air, water or lava. */
    private boolean solid(long pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return false;
        }
        BlockState state = mc.level.getBlockState(RouteBuild.pos(pos));
        return !state.isAir() && !(state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock);
    }

    /** Done with the block it went for, broken or not. */
    private void dropOre() {
        this.targets.drop(this.ore);
        this.recheck.drop(this.ore);
    }

    private Tick noMore() {
        this.endReason = this.ai.legit() || this.mine != null && this.mine.pattern() == JobSpec.Pattern.SEEN
                ? JelloText.t("ai.mine.noMoreSeen", "No more seen {0} nearby", this.blockName())
                : JelloText.t("ai.mine.noMoreKnown", "No more known {0} nearby", this.blockName());
        return Tick.done(this.endReason);
    }

    /** The first wanted block's name in lower case ("iron ore"), for the end reason; the label has a count in it. */
    private String blockName() {
        Block block = this.blocks.isEmpty() ? null : KnownBlocks.block(this.blocks.getFirst());
        return block != null ? AiWords.lowerName(block.getName().getString()) : "";
    }

    private void startLeg(DigLeg leg) {
        if (this.leg != leg) {
            this.legTries = 0;
        }
        this.leg = leg;
        long stand = leg.stand();
        if (this.ai.feet() == stand) {
            this.runLeg(leg);
            return;
        }
        this.trip = new Trip(this.ai, (radius, column) -> Goals.block(Pos.x(stand), Pos.y(stand), Pos.z(stand)),
                false, false, false, false);
        this.aroundStubborn(this.trip, stand);
        this.step = Step.TO_LEG;
    }

    private void runLeg(DigLeg leg) {
        this.trip = null;
        if (leg.steps().isEmpty()) {
            this.step = Step.NEXT;
            return;
        }
        this.ai.executor().start(leg.steps(), this.ai.execOptions(this.sealNext));
        this.sealNext = false;
        this.step = Step.LEG;
    }

    private Tick toLeg() {
        Trip trip = this.trip;
        DigLeg leg = this.leg;
        if (trip == null || leg == null) {
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        Trip.State state = trip.tick();
        if (this.cameBackOnTheWay()) {
            // Dug on the way there: another way or another try won't keep it gone.
            this.cameBack(leg, this.ai.executor().blockedAt());
            trip.stop();
            this.giveUpLeg(leg.stand());
            return Tick.RUNNING;
        }
        return switch (state) {
            case ARRIVED -> {
                this.runLeg(leg);
                yield Tick.RUNNING;
            }
            case FAILED -> {
                this.skipped(leg);
                this.giveUpLeg(leg.stand());
                yield Tick.RUNNING;
            }
            case SAFETY -> Tick.SAFETY;
            default -> Tick.RUNNING;
        };
    }

    private Tick leg() {
        Executor executor = this.ai.executor();
        DigLeg leg = this.leg;
        if (leg == null) {
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        return switch (executor.tick()) {
            case DONE -> {
                this.step = Step.NEXT;
                yield Tick.RUNNING;
            }
            case CHANGED, OFF_PATH, IDLE -> {
                this.retryLeg(executor.blockedAt());
                yield Tick.RUNNING;
            }
            case STUCK -> {
                if (executor.problem() == Executor.Problem.NO_BLOCKS) {
                    this.ai.message(JelloText.t("ai.mine.noBlocks", "Out of blocks to place"));
                } else if (executor.problem() == Executor.Problem.COMES_BACK) {
                    this.cameBack(leg, executor.blockedAt());
                }
                this.skipped(leg);
                this.giveUpLeg(executor.blockedAt());
                yield Tick.RUNNING;
            }
            case SAFETY -> Tick.SAFETY;
            default -> Tick.RUNNING;
        };
    }

    /** A walk of this area job just gave up on a block that keeps coming back; says so once. */
    private boolean cameBackOnTheWay() {
        Executor executor = this.ai.executor();
        if (this.area == null || executor.problem() != Executor.Problem.COMES_BACK) {
            return false;
        }
        executor.forgetProblem();
        return true;
    }

    /** {@code leg} is given up: what it didn't dig, its first column included, gets a try at the end. */
    private void skipped(DigLeg leg) {
        if (!(this.pattern instanceof AreaPattern box)) {
            return;
        }
        for (int dy = 0; dy <= 1; dy++) {
            long p = Pos.offset(leg.stand(), 0, dy, 0);
            if (box.inside(p) && !box.keep(p)) {
                this.skipped(p);
            }
        }
        for (PathStep step : leg.steps()) {
            for (long p : step.breaks()) {
                this.skipped(p);
            }
        }
    }

    private void skipped(long pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && Nav.breakable(NavBlocks.TABLE.entry(NavBlocks.id(mc.level.getBlockState(RouteBuild.pos(pos)))))) {
            this.recheck.skipped(pos);
        }
    }

    /** {@code at} came back each time: the job goes on past it, or ends when the whole area is protected. */
    private void cameBack(DigLeg leg, long at) {
        if (this.area == null) {
            return;
        }
        this.recheck.stubborn(at);
        this.skipped(leg);
        this.areaProtected = this.recheck.hopeless(this::solid);
    }

    /** Blocks that keep coming back are no way through, but for where the walk itself ends. */
    private void aroundStubborn(Trip trip, long end) {
        for (long p : this.recheck.stubborn()) {
            if (p != end && Pos.offset(p, 0, -1, 0) != end) {
                trip.avoid(p);
            }
        }
    }

    private void retryLeg(long at) {
        DigLeg again = this.pattern != null ? this.pattern.again() : null;
        if (again == null || ++this.legTries > LEG_TRIES) {
            if (this.leg != null) {
                this.skipped(this.leg);
            }
            this.giveUpLeg(at);
            return;
        }
        this.startLeg(again);
    }

    private void giveUpLeg(long at) {
        if (this.pattern != null) {
            this.pattern.blocked(at);
        }
        this.ai.executor().stop();
        this.leg = null;
        this.trip = null;
        this.step = Step.NEXT;
    }

    private void goToOre(long ore, boolean fromBeside) {
        this.ore = ore;
        this.oreFromBeside = fromBeside;
        int x = Pos.x(ore);
        int y = Pos.y(ore);
        int z = Pos.z(ore);
        // Into the ore's own space (it is broken on the way and its drop picked up), else within reach of it.
        this.trip = new Trip(this.ai, (radius, column) -> fromBeside ? Goals.reach(x, y, z, 4.0) : Goals.block(x, y, z),
                false, false, false, false);
        this.aroundStubborn(this.trip, Long.MIN_VALUE);
        this.step = Step.TO_ORE;
    }

    private Tick toOre() {
        Trip trip = this.trip;
        if (trip == null) {
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        if (!this.isTarget(this.ore)) {
            // Already gone (broken on the way, or by someone else).
            trip.stop();
            this.dropOre();
            this.trip = null;
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        Trip.State state = trip.tick();
        if (this.cameBackOnTheWay()) {
            trip.stop();
            long at = this.ai.executor().blockedAt();
            if (this.recheck.stubborn(at) && at != this.ore) {
                // Another way to it, around that block.
                this.goToOre(this.ore, this.oreFromBeside);
                return Tick.RUNNING;
            }
            this.dropOre();
            this.trip = null;
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        return switch (state) {
            case ARRIVED -> {
                this.trip = null;
                long feet = this.ai.feet();
                PathStep stand = new PathStep(feet, feet, MoveKind.WALK, new long[]{this.ore}, new long[0], 8);
                this.ai.executor().start(List.of(stand), this.ai.execOptions(this.sealNext));
                this.sealNext = false;
                this.step = Step.AT_ORE;
                yield Tick.RUNNING;
            }
            case FAILED -> {
                if (!this.oreFromBeside) {
                    this.goToOre(this.ore, true);
                } else {
                    this.dropOre();
                    this.trip = null;
                    this.step = Step.NEXT;
                    if (++this.unreachable >= UNREACHABLE) {
                        // Known blocks it can't get to, one after another: say so instead of trying the next for hours.
                        yield Tick.failed(JelloText.t("ai.mine.noWayToAny", "No way to the {0} nearby", this.blockName()));
                    }
                }
                yield Tick.RUNNING;
            }
            case SAFETY -> Tick.SAFETY;
            default -> Tick.RUNNING;
        };
    }

    private Tick atOre() {
        Executor executor = this.ai.executor();
        return switch (executor.tick()) {
            case DONE, IDLE, CHANGED, OFF_PATH, STUCK -> {
                this.dropOre();
                this.step = Step.NEXT;
                yield Tick.RUNNING;
            }
            case SAFETY -> Tick.SAFETY;
            default -> Tick.RUNNING;
        };
    }

    /** Blocks the executor broke: counted, and their uncovered neighbours checked for ore. */
    private void noteBroken() {
        long[] gone = this.ai.executor().takeBroken();
        if (gone.length == 0) {
            return;
        }
        this.broken += gone.length;
        if (gone.length > 0) {
            this.unreachable = 0;
        }
        for (long p : gone) {
            this.targets.drop(p);
        }
        if (this.area != null) {
            this.lastBroken = this.ai.ticks();
            for (long p : gone) {
                this.recheck.dug(p);
            }
        }
        if (this.mine == null) {
            return;
        }
        LongArrayList found = Veins.exposed(gone, this::isVeinBlock);
        for (int i = 0; i < found.size(); i++) {
            long p = found.getLong(i);
            if (this.pattern == null || !this.pattern.keep(p)) {
                this.targets.vein(p);
            }
        }
    }

    // ---- the bag ----

    /** The bag is full: the job's rule. Null to go on (a stash trip or junk drop started). */
    private @Nullable Tick full(Inventory inventory) {
        MineRules.FullRule rule = this.rules.whenFull();
        if (rule == MineRules.FullRule.STOP) {
            return Tick.done(JelloText.t("ai.end.inventoryFull", "Inventory full"));
        }
        JobSpec.Place place = this.rules.stash();
        if (rule == MineRules.FullRule.STASH && place != null && place.dimension().equals(this.ai.dimension())) {
            this.startStash(place);
            return null;
        }
        if (this.dropJunk(inventory)) {
            return null;
        }
        return Tick.ask(AiStatus.SafetyStop.Reason.INVENTORY_FULL);
    }

    /** Stacks of junk past the one kept for bridging before they are thrown out without waiting for a full bag. */
    static final int JUNK_STACKS = 2;

    /** Junk to throw out now: the rule is to drop it, the job keeps the usual things, and stacks of it have piled up. */
    private boolean tooMuchJunk(Inventory inventory) {
        if (this.rules.whenFull() != MineRules.FullRule.DROP_JUNK || this.area != null && this.area.keep() != JobSpec.Keep.ORES) {
            return false;
        }
        // A minute between these, so stacks walked over again on the way back can't keep it throwing.
        return System.currentTimeMillis() - this.lastJunkDrop > 60_000L
                && Bag.droppable(inventory, new HashSet<>(this.rules.junk()), this.counted).length >= JUNK_STACKS;
    }

    private boolean dropJunk(Inventory inventory) {
        Set<String> junk = this.area != null && this.area.keep() == JobSpec.Keep.NOTHING ? null
                : new HashSet<>(this.rules.junk());
        if (junk != null && this.area != null && this.area.keep() == JobSpec.Keep.EVERYTHING) {
            return false;
        }
        int[] slots = Bag.droppable(inventory, junk, this.counted);
        if (slots.length == 0) {
            return false;
        }
        this.ai.executor().stop();
        // Thrown the way it came, not into the tunnel ahead it is about to walk through and pick it all up again.
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            double yaw = Math.toRadians(player.getYRot());
            this.throwAt = player.getEyePosition().add(Math.sin(yaw) * 3.0, -1.2, -Math.cos(yaw) * 3.0);
        }
        this.toThrow = slots;
        this.lastJunkDrop = System.currentTimeMillis();
        this.ai.message(JelloText.t("ai.mine.droppingJunk", "Dropping junk"));
        this.step = Step.DROPPING;
        return true;
    }

    private Tick dropping() {
        int[] slots = this.toThrow;
        if (slots != null) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null && this.throwAt != null) {
                if (this.looker == null) {
                    this.looker = new AgentSteps.Looker(this.ai);
                }
                if (!this.looker.at(player, this.throwAt)) {
                    return Tick.RUNNING;
                }
                this.looker.reset();
            }
            this.toThrow = null;
            this.throwAt = null;
            for (int index : slots) {
                this.ai.executor().inventory().click(ItemModuleUtil.inventoryIndexToMenuSlot(index), 1, ContainerInput.THROW,
                        this.ai.legit());
            }
            return Tick.RUNNING;
        }
        if (this.ai.executor().inventory().busy()) {
            this.ai.executor().inventory().tick();
            return Tick.RUNNING;
        }
        this.resumeLeg();
        return Tick.RUNNING;
    }

    private void startStash(JobSpec.Place place) {
        this.ai.executor().stop();
        if (this.trip != null) {
            this.trip.stop();
            this.trip = null;
        }
        this.resumeAt = this.ai.feet();
        this.stash = new ChestTrip(this.ai, place, stack -> Bag.keeps(stack) && !this.counted.contains(Bag.id(stack)));
        this.trips++;
        this.step = Step.STASH;
        this.ai.message(JelloText.t("ai.mine.stashTrip", "Inventory full: taking it to {0}", place.name()));
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && this.tally != null) {
            this.tally.stashing(player.getInventory());
        }
    }

    private Tick stashing(Inventory inventory) {
        ChestTrip stash = this.stash;
        if (stash == null) {
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        ChestTrip.State s = stash.tick();
        if (s == ChestTrip.State.DONE || s == ChestTrip.State.FAILED) {
            this.stash = null;
            if (this.tally != null) {
                this.tally.stashed(inventory);
            }
            if (s == ChestTrip.State.DONE && stash.moved() > 0) {
                this.ai.stashed(stash.moved(), this.rules.stash());
            } else {
                this.ai.message(stash.failure() != null ? stash.failure() : JelloText.t("ai.stash.failed", "Stash failed"));
                if (Bag.SLOTS - Bag.used(inventory) <= this.rules.slotsLeft() && !this.dropJunk(inventory)) {
                    return Tick.ask(AiStatus.SafetyStop.Reason.INVENTORY_FULL);
                }
            }
            long back = this.resumeAt;
            this.trip = new Trip(this.ai, (radius, column) -> radius == 0 ? Goals.block(Pos.x(back), Pos.y(back), Pos.z(back))
                    : Goals.near(Pos.x(back), Pos.y(back), Pos.z(back), radius), false, false, true, false);
            this.step = Step.BACK;
        }
        return Tick.RUNNING;
    }

    private Tick back() {
        Trip trip = this.trip;
        if (trip == null) {
            this.resumeLeg();
            return Tick.RUNNING;
        }
        return switch (trip.tick()) {
            case ARRIVED, FAILED -> {
                this.trip = null;
                this.resumeLeg();
                yield Tick.RUNNING;
            }
            case SAFETY -> Tick.SAFETY;
            default -> Tick.RUNNING;
        };
    }

    /** After a pause, a stash trip or a junk drop: the leg it was on again, from its start. */
    private void resumeLeg() {
        DigLeg again = this.leg != null && this.pattern != null ? this.pattern.again() : null;
        if (again != null && this.step != Step.TO_ORE && this.step != Step.AT_ORE) {
            this.startLeg(again);
        } else {
            this.step = Step.NEXT;
        }
    }

    // ---- what the engine asks ----

    @Override
    void pause() {
        super.pause();
        if (this.stash != null) {
            this.stash.stop();
        }
        if (this.trip != null) {
            this.trip.stop();
        }
    }

    @Override
    void resume() {
        switch (this.step) {
            case LEG -> {
                this.ai.executor().stop();
                this.resumeLeg();
            }
            case AT_ORE -> this.goToOre(this.ore, this.oreFromBeside);
            case STASH -> {
                if (this.stash != null) {
                    this.stash.stop();
                }
                if (this.rules.stash() != null) {
                    this.startStash(this.rules.stash());
                } else {
                    this.step = Step.NEXT;
                }
            }
            case DROPPING -> {
            }
            default -> {
                if (this.trip != null) {
                    this.trip.replan();
                }
            }
        }
    }

    @Override
    boolean choose(AiChoice choice) {
        if (choice == AiChoice.SEAL_AND_GO) {
            this.sealNext = true;
            Trip trip = this.trip();
            if (trip != null) {
                trip.sealNext();
            }
            this.resume();
            return true;
        }
        return super.choose(choice);
    }

    @Override
    void digAround() {
        long at = this.ai.executor().blockedAt();
        this.ai.executor().stop();
        switch (this.step) {
            case LEG -> this.giveUpLeg(at);
            case TO_ORE, AT_ORE -> {
                this.dropOre();
                this.trip = null;
                this.step = Step.NEXT;
            }
            default -> super.digAround();
        }
    }

    @Override
    boolean stashNow() {
        JobSpec.Place place = this.rules.stash();
        if (place == null || this.step == Step.STASH || !place.dimension().equals(this.ai.dimension())) {
            return false;
        }
        this.startStash(place);
        return true;
    }

    @Override
    void end() {
        super.end();
        if (this.stash != null) {
            this.stash.stop();
        }
        if (this.trip != null) {
            this.trip.stop();
        }
        this.ai.executor().inventory().cancel();
    }

    @Override
    AiStatus.StepKind stepKind() {
        if (this.step == Step.STASH || this.step == Step.BACK) {
            return AiStatus.StepKind.TRIP;
        }
        if (this.pattern instanceof BranchPattern) {
            return AiStatus.StepKind.BRANCH;
        }
        if (this.pattern instanceof AreaPattern) {
            return AiStatus.StepKind.LAYER;
        }
        return AiStatus.StepKind.NONE;
    }

    @Override
    int step() {
        if (this.step == Step.STASH || this.step == Step.BACK) {
            return this.trips;
        }
        return this.pattern != null ? this.pattern.step() : 0;
    }

    @Override
    int steps() {
        if (this.step == Step.STASH || this.step == Step.BACK) {
            return 0;
        }
        return this.pattern != null ? this.pattern.steps() : 0;
    }

    @Override
    java.util.Map<String, Integer> loot() {
        Bag.Tally tally = this.tally;
        if (tally == null) {
            return java.util.Map.of();
        }
        java.util.Map<String, Integer> out = new java.util.LinkedHashMap<>();
        if (!this.target.isEmpty() && tally.gained() > 0) {
            out.put(this.target, tally.gained());
        }
        tally.alsoKept().forEach((id, n) -> out.merge(id, n, Integer::sum));
        return out;
    }

    @Override
    AiStatus.@Nullable Mining mining() {
        Bag.Tally tally = this.tally;
        int gained = this.area != null ? this.recheck.count() : tally != null ? tally.gained() : 0;
        long wanted = this.area != null && this.pattern instanceof AreaPattern a ? a.blocks()
                : this.mine != null ? this.mine.quantity() : 0;
        return new AiStatus.Mining(this.area != null ? null : this.target, gained, (int) Math.min(Integer.MAX_VALUE, wanted),
                tally != null ? tally.alsoKept() : java.util.Map.of(), this.broken, 0, this.ai.toolSwaps(),
                this.ai.safetyStops(), this.trips, Pos.y(this.ai.feet()));
    }

    @Override
    @Nullable Long goal() {
        if (this.step == Step.STASH && this.rules.stash() != null) {
            BlockPos p = this.rules.stash().pos();
            return Pos.pack(p.getX(), p.getY(), p.getZ());
        }
        if ((this.step == Step.TO_ORE || this.step == Step.AT_ORE) && this.ore != Long.MIN_VALUE) {
            return this.ore;
        }
        return null;
    }

    @Override
    double remaining() {
        return -1;
    }

    @Override
    List<AiChoice> stuckChoices() {
        return List.of(AiChoice.RETRY, AiChoice.STOP);
    }

    @Override
    RouteView route() {
        long feet = this.ai.feet();
        List<BlockPos> nextDig = new ArrayList<>();
        for (long p : this.targets.next(feet, 8)) {
            nextDig.add(RouteBuild.pos(p));
        }
        List<BlockPos> ores = this.targetMode() ? nextDig : List.of();
        Trip trip = this.trip();
        if (this.step == Step.LEG && this.leg != null) {
            Executor executor = this.ai.executor();
            int index = executor.runner() != null ? executor.runner().index() : 0;
            return RouteBuild.view(RouteView.State.READY, this.ai.dimension(), this.leg.stand(), this.leg.steps(), index,
                    this.ai::liveEntry, null, null, List.of(), this.pattern, nextDig, ores, null, 0, null, null);
        }
        if (trip != null) {
            Long goal = this.goal();
            BlockPos goalPos = goal != null ? RouteBuild.pos(goal) : null;
            RouteView.State state = trip.steps().isEmpty() ? RouteView.State.PLANNING : RouteView.State.READY;
            return RouteBuild.view(state, this.ai.dimension(), trip.start(), trip.steps(), trip.index(), this.ai::liveEntry,
                    goalPos, trip.finalSegment() ? null : goalPos, trip.hazards(), this.pattern, nextDig, ores, null,
                    trip.planMillis(), null, null);
        }
        return RouteBuild.view(RouteView.State.PLANNING, this.ai.dimension(), feet, List.of(), 0, null, null, null,
                List.of(), this.pattern, nextDig, ores, null, 0, null, null);
    }

    // ---- blocks ----

    private boolean isTarget(long pos) {
        if (this.area != null) {
            return this.solid(pos);
        }
        return this.blockSet.contains(this.ai.blockId(pos));
    }

    /** A block worth mining when a break uncovers it: a target, or with "keep other ores" any ore. */
    private boolean isVeinBlock(long pos) {
        String id = this.ai.blockId(pos);
        if (this.blockSet.contains(id)) {
            return true;
        }
        return this.mine != null && this.mine.keepOtherOres() && isOre(id);
    }

    static boolean isOre(String id) {
        return id.endsWith("_ore") || id.equals("minecraft:ancient_debris");
    }

    static String id(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }
}
