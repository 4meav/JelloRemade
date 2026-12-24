package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.exec.Executor;
import com.mentalfrostbyte.jello.ai.exec.MoveSteer;
import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import com.mentalfrostbyte.jello.ai.mine.AreaPattern;
import com.mentalfrostbyte.jello.ai.mine.BranchPattern;
import com.mentalfrostbyte.jello.ai.mine.DigLeg;
import com.mentalfrostbyte.jello.ai.mine.DigPattern;
import com.mentalfrostbyte.jello.ai.mine.Drops;
import com.mentalfrostbyte.jello.ai.mine.Recheck;
import com.mentalfrostbyte.jello.ai.mine.Targets;
import com.mentalfrostbyte.jello.ai.mine.TunnelPattern;
import com.mentalfrostbyte.jello.ai.mine.Veins;
import com.mentalfrostbyte.jello.ai.plan.Goal;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.ai.plan.MoveKind;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.world.Nav;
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
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.level.block.Block;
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
        START, NEXT, TO_LEG, LEG, TO_ORE, AT_ORE, TO_DIG, DIG, PICKUP, DROPPING, STASH, BACK, LOOK
    }

    /** Ticks between scans for known targets. */
    static final int RESCAN_TICKS = 100;
    /** Longest wait for the first scan of the loaded chunks before "no more known" (a pass takes a few seconds). */
    static final int FIRST_SCAN_TICKS = 600;
    /** Tries of one leg (changed world, pushed off) before giving it up. */
    static final int LEG_TRIES = 5;
    /** An area is looked at again this long after its last block broke: 1 s, for the server to put back what it will. */
    static final int RECHECK_TICKS = 20;
    /** Blocks of an area it finds no way to, one after another, before it leaves the rest. */
    static final int AREA_UNREACHABLE = 12;
    /** Digs from one spot that broke nothing before what it aimed at is left. */
    static final int IDLE_DIGS = 3;
    /** An area's drops are picked up at the end, and this often before it: they are gone after 6000 ticks. */
    static final int PICKUP_TICKS = 3600;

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
    /** Where {@link #stash} goes; and chests that were full, gone or out of reach. */
    private JobSpec.@Nullable Place stashPlace;
    private final Set<BlockPos> noRoom = new HashSet<>();
    private int waited;
    private long nextScan;
    private int sinceBagCheck;
    /** The look around that has to come back empty before "no more known"; 0 while there is something to go for. */
    private long lastLook;
    /** Known blocks given up on in a row (no way there) since the last block broken. */
    private int unreachable;
    static final int UNREACHABLE = 5;
    /** Junk slots to throw once it faces {@link #throwAt}; when the last junk drop started. */
    private int @Nullable [] toThrow;
    private net.minecraft.world.phys.@Nullable Vec3 throwAt;
    private AgentSteps.@Nullable Looker looker;
    private long lastJunkDrop;
    /** The bag at the start (the goal's, for a goal's dig): that much of each item is the player's and stays. */
    private Bag.@Nullable Had had;
    private int broken;
    private int trips;
    private boolean sealNext;
    private @Nullable String endReason;
    /** Area jobs: what they broke, looked at again at the end (CR-B5-AI-RECHECK). */
    private final Recheck recheck = new Recheck();
    private long lastBroken;
    /** Nothing stays gone in this area: it ends and says what is left. */
    private boolean areaProtected;
    /** Area jobs: what it digs from where it stands. */
    private long[] batch = {};
    private int batchBroken;
    private int idleDigs;
    /** It goes right next to {@link #ore}: from a few blocks away something hid it. */
    private boolean close;
    /** Until when the drop of the ore it broke last may still turn up; 0 with none to wait for. */
    private long dropsUntil;
    /** Ticks a drop takes to turn up at most (the server's answer), and how much longer one may be falling. */
    static final int DROP_TICKS = 12;
    static final int DROP_FALL_TICKS = 40;
    /** Drops this far from the player are the ore's; and an ore this near is dug first, the drops of both picked up after. */
    static final int DROP_RANGE = 8;
    static final int VEIN_RANGE = 3;
    /** The last block was out of its way, so the next one is the nearest left and not the highest. */
    private boolean anyLayer;
    private int areaBlocks;
    private net.minecraft.world.entity.item.@Nullable ItemEntity drop;
    private final it.unimi.dsi.fastutil.ints.IntOpenHashSet skippedDrops = new it.unimi.dsi.fastutil.ints.IntOpenHashSet();
    private long lastPickup;
    private boolean pickingUp;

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

    /** A goal's dig: what counts as the player's own is what the bag held when the goal began. */
    void had(Bag.Had had) {
        this.had = had;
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
        int floor = this.ai.execOptions().toolFloor();
        if (this.canMineSome(inventory, floor)) {
            return null;
        }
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
            if (first == null) {
                first = block.getName().getString();
            }
        }
        return first;
    }

    /** One of the tools carried gets a target block's drop and has more than {@code floor} uses left. */
    private boolean canMineSome(Inventory inventory, int floor) {
        for (int i = 0; i < ToolPicker.slots(this.ai.legit() || this.rules.hotbarOnly()); i++) {
            net.minecraft.world.item.ItemStack stack = inventory.getItem(i);
            if (ToolPicker.usable(stack, floor) && this.minesTarget(stack)) {
                return true;
            }
        }
        return false;
    }

    private boolean minesTarget(net.minecraft.world.item.ItemStack stack) {
        for (String id : this.blocks) {
            Block block = KnownBlocks.block(id);
            if (block != null && !stack.isEmpty() && stack.isCorrectToolForDrops(block.defaultBlockState())) {
                return true;
            }
        }
        return false;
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
            if (this.had == null) {
                this.had = new Bag.Had(inventory);
            }
            this.ai.executor().takeBroken(); // a goal's walk here broke those
        }
        this.noteBroken();
        if (this.step == Step.START || this.sinceBagCheck == 0 && ++this.sinceToolCheck % 10 == 0) {
            String cant = this.cantHarvest(inventory);
            if (cant != null && (this.canMineSome(inventory, 0) || KnownChests.holding(player, this::minesTarget, p -> false) != null)) {
                // It has one that would break, or a chest does: that one, or the player says what to do.
                Tick ask = this.askTool(this::minesTarget);
                if (ask != null) {
                    return ask;
                }
            } else if (cant != null) {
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
            case LEG -> this.checkTool(this.leg());
            case TO_ORE -> this.toOre();
            case AT_ORE -> this.checkTool(this.atOre());
            case DROPPING -> this.dropping();
            case STASH -> this.stashing(inventory);
            case BACK -> this.back();
            case LOOK -> this.look();
            case TO_DIG -> this.toDig();
            case DIG -> this.checkTool(this.dig());
            case PICKUP -> this.pickup();
        };
    }

    private Tick begin(LocalPlayer player) {
        long feet = this.ai.feet();
        if (this.area != null) {
            BlockPos a = this.area.corner1();
            BlockPos b = this.area.corner2();
            AreaPattern box = new AreaPattern(Pos.pack(a.getX(), a.getY(), a.getZ()), Pos.pack(b.getX(), b.getY(), b.getZ()), feet,
                    this.area.staircase(), this.area.order() == JobSpec.AreaOrder.COLUMNS);
            this.pattern = box;
            this.areaBlocks = box.count(this::toClear);
            this.lastPickup = this.ai.ticks();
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
        if (this.pattern instanceof AreaPattern box) {
            return this.nextInArea(box, feet);
        }
        boolean known = this.targetMode() && this.ai.known().ready(this.blocks.get(0));
        if (known && (this.ai.ticks() >= this.nextScan || this.targets.isEmpty())) {
            this.nextScan = this.ai.ticks() + RESCAN_TICKS;
            this.targets.scanned(java.util.Arrays.stream(this.ai.known().positions(this.blocks, this.ai.seenOrNull()))
                    .filter(pos -> !this.ai.protects(pos)).toArray());
        }
        long[] next = this.targets.next(feet, 1);
        if (this.dropsUntil != 0 && (next.length == 0 || Pos.dist(feet, next[0]) > VEIN_RANGE) && this.oreDrops()) {
            return Tick.RUNNING;
        }
        if (next.length > 0) {
            this.lastLook = 0;
            this.waited = 0;
            this.goToOre(next[0], false);
            return Tick.RUNNING;
        }
        if (this.pattern != null) {
            DigLeg leg = this.pattern.next();
            if (leg == null) {
                return Tick.DONE;
            }
            this.startLeg(leg);
            return Tick.RUNNING;
        }
        // Target mode with nothing known: ends only after a look at the loaded chunks from here and now.
        if (this.lastLook == 0) {
            this.lastLook = this.ai.known().again();
        }
        if ((!known || !this.ai.known().published(this.lastLook)) && ++this.waited <= FIRST_SCAN_TICKS) {
            return Tick.RUNNING;
        }
        return this.noMore();
    }

    /** The area is dug: a second after its last block, digs what came back, or ends and says what is left. */
    private Tick look() {
        if (this.ai.ticks() - this.lastBroken < RECHECK_TICKS) {
            return Tick.RUNNING;
        }
        if (!this.areaProtected && this.recheck.look(this::solid)) {
            if (this.recheck.cameBack()) {
                this.ai.message(JelloText.t("ai.area.cameBack", "Some blocks came back: digging them again"));
            }
            this.ai.executor().forgetBreaks();
            this.unreachable = 0;
            this.anyLayer = false;
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        if (!this.pickingUp && this.startPickup()) {
            this.pickingUp = true; // until none is left, and then it looks again
            return Tick.RUNNING;
        }
        int left = this.left();
        return left == 0 ? Tick.DONE : Tick.done(left == 1 ? JelloText.t("ai.area.left_one", "1 block left")
                : JelloText.t("ai.area.left", "{0} blocks left", left));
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

    /** Something is there: not air, a plant, water or lava. */
    private boolean solid(long pos) {
        net.minecraft.client.multiplayer.ClientLevel level = Minecraft.getInstance().level;
        return level != null && Pos.y(pos) >= level.getMinY() && Pos.y(pos) <= level.getMaxY()
                && !MoveSteer.gone(this.ai.liveEntry(pos));
    }

    /** Something this area job is to break; what is too far away to see counts, it finds out when it gets there. */
    private boolean toClear(long pos) {
        if (!this.solid(pos) || this.pattern != null && this.pattern.keep(pos)) {
            return false;
        }
        int entry = this.ai.liveEntry(pos);
        return Nav.unknown(entry) || Nav.breakable(entry);
    }

    /** {@link #toClear} and its turn now: not dug or given up before, or up again in this round. */
    private boolean todo(long pos) {
        return (this.recheck.open(pos) || !this.recheck.known(pos)) && this.toClear(pos);
    }

    // ---- an area ----

    /** The next block of the area: dug from here when it can be, else the job walks to where it can. */
    private Tick nextInArea(AreaPattern box, long feet) {
        if (this.ai.ticks() - this.lastPickup > PICKUP_TICKS) {
            this.pickingUp = true;
        }
        if (this.pickingUp && this.startPickup()) {
            return Tick.RUNNING;
        }
        this.pickingUp = false;
        long target = this.areaProtected || this.unreachable >= AREA_UNREACHABLE ? Long.MIN_VALUE
                : this.anyLayer ? box.nearest(feet, this::todo) : box.pick(feet, this::todo);
        if (target == Long.MIN_VALUE) {
            this.step = Step.LOOK;
            return Tick.RUNNING;
        }
        this.ore = target;
        this.close = false;
        if (!this.startDig(box)) {
            this.goToDig();
        }
        return Tick.RUNNING;
    }

    /** Digs all it can hit from here, when that is {@link #ore} too or, right next to it, at least what hides it. */
    private boolean startDig(AreaPattern box) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !player.onGround()) {
            return false;
        }
        long[] found = box.batch(player.getX(), player.getY(), player.getEyeY(), player.getZ(), this.ore, this::todo,
                (x, y, z) -> this.ai.liveEntry(Pos.pack(x, y, z)));
        if (found.length == 0 || !this.close && java.util.Arrays.stream(found).noneMatch(p -> p == this.ore)) {
            return false;
        }
        this.trip = null;
        this.batch = found;
        this.batchBroken = 0;
        long feet = this.ai.feet();
        this.ai.executor().start(List.of(new PathStep(feet, feet, MoveKind.WALK, found, new long[0], 8)),
                this.ai.execOptions(this.sealNext));
        this.sealNext = false;
        this.step = Step.DIG;
        return true;
    }

    private void goToDig() {
        int x = Pos.x(this.ore);
        int y = Pos.y(this.ore);
        int z = Pos.z(this.ore);
        Goal goal = this.close ? Goals.anyOf(List.of(Goals.block(x, y, z), Goals.block(x + 1, y, z), Goals.block(x - 1, y, z),
                Goals.block(x, y, z + 1), Goals.block(x, y, z - 1), Goals.block(x + 1, y - 1, z), Goals.block(x - 1, y - 1, z),
                Goals.block(x, y - 1, z + 1), Goals.block(x, y - 1, z - 1))) : Goals.reach(x, y, z, 4.0);
        this.trip = new Trip(this.ai, (radius, column) -> goal, false, false, false, false);
        this.aroundStubborn(this.trip, Long.MIN_VALUE);
        this.step = Step.TO_DIG;
    }

    private Tick toDig() {
        Trip trip = this.trip;
        if (trip == null || !(this.pattern instanceof AreaPattern box) || !this.todo(this.ore)) {
            // Dug on the way there, or by someone else.
            this.stopTrip();
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        Trip.State state = trip.tick();
        if (this.cameBackOnTheWay()) {
            long at = this.ai.executor().blockedAt();
            this.stopTrip();
            this.cameBack(at);
            this.step = Step.NEXT; // around that block, when the one it goes to is another
            return Tick.RUNNING;
        }
        return switch (state) {
            case ARRIVED -> {
                LocalPlayer player = Minecraft.getInstance().player;
                if (player != null && !player.onGround() && !player.isInWater() && ++this.waited < 20) {
                    yield Tick.RUNNING; // it lands first
                }
                this.waited = 0;
                if (!this.startDig(box)) {
                    this.noDigFromHere();
                }
                yield Tick.RUNNING;
            }
            case FAILED -> {
                this.noDigFromHere();
                yield Tick.RUNNING;
            }
            case SAFETY -> Tick.SAFETY;
            default -> Tick.RUNNING;
        };
    }

    /** No way to {@link #ore}, or it can't be seen from where that led: from right beside it, else not at all. */
    private void noDigFromHere() {
        this.stopTrip();
        if (!this.close) {
            this.close = true;
            this.goToDig();
            return;
        }
        this.leave(this.ore);
        this.unreachable++;
        this.anyLayer = true;
        this.step = Step.NEXT;
    }

    private Tick dig() {
        Executor executor = this.ai.executor();
        Executor.State state = executor.tick();
        switch (state) {
            case SAFETY -> {
                return Tick.SAFETY;
            }
            case DONE, CHANGED, OFF_PATH, IDLE, STUCK -> {
                this.noteBroken();
                long at = executor.blockedAt();
                if (state == Executor.State.STUCK && executor.problem() == Executor.Problem.COMES_BACK) {
                    executor.forgetProblem();
                    this.cameBack(at);
                } else if (state == Executor.State.STUCK) {
                    this.leave(at);
                } else if (this.batchBroken > 0) {
                    this.idleDigs = 0;
                } else if (++this.idleDigs >= IDLE_DIGS) {
                    this.idleDigs = 0;
                    this.leave(this.ore);
                }
                executor.stop();
                this.step = Step.NEXT;
            }
            default -> {
            }
        }
        return Tick.RUNNING;
    }

    /** The job goes on without {@code pos}; the look at the end gives it another try. */
    private void leave(long pos) {
        if (this.pattern instanceof AreaPattern box && box.inside(pos)) {
            this.recheck.skipped(pos);
            this.recheck.drop(pos);
        }
    }

    private void stopTrip() {
        if (this.trip != null) {
            this.trip.stop();
            this.trip = null;
        }
    }

    /** Goes to the area's nearest drop the job keeps; false when there is none (left) that fits into the bag. */
    private boolean startPickup() {
        Minecraft mc = Minecraft.getInstance();
        this.lastPickup = this.ai.ticks();
        if (this.area == null || this.area.keep() == JobSpec.Keep.NOTHING || mc.player == null || mc.level == null) {
            return false;
        }
        BlockPos a = this.area.corner1();
        BlockPos b = this.area.corner2();
        net.minecraft.world.phys.AABB around = net.minecraft.world.phys.AABB.encapsulatingFullBlocks(a, b).inflate(3, 3, 3);
        Inventory bag = mc.player.getInventory();
        net.minecraft.world.entity.item.ItemEntity best = null;
        for (var item : mc.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, around)) {
            net.minecraft.world.item.ItemStack stack = item.getItem();
            if (this.skippedDrops.contains(item.getId()) || !item.onGround()
                    || this.area.keep() == JobSpec.Keep.ORES && this.rules.junk().contains(Bag.id(stack))
                    || bag.getFreeSlot() < 0 && bag.getSlotWithRemainingSpace(stack) < 0) {
                continue;
            }
            if (best == null || item.distanceToSqr(mc.player) < best.distanceToSqr(mc.player)) {
                best = item;
            }
        }
        if (best == null) {
            return false;
        }
        this.goToDrop(best, true);
        return true;
    }

    private void goToDrop(net.minecraft.world.entity.item.ItemEntity item, boolean walkOnly) {
        this.drop = item;
        BlockPos at = item.blockPosition();
        this.trip = new Trip(this.ai, (radius, column) -> Goals.near(at.getX(), at.getY(), at.getZ(), radius), walkOnly, true, true,
                false).quiet();
        this.waited = 0;
        this.step = Step.PICKUP;
    }

    /**
     * After an ore broke: goes to what it dropped, which often lies a step from where the breaking ended. True while there
     * is one to get or to wait for.
     */
    private boolean oreDrops() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return false;
        }
        Inventory bag = mc.player.getInventory();
        net.minecraft.world.entity.item.ItemEntity best = null;
        boolean falling = false;
        for (var item : mc.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                mc.player.getBoundingBox().inflate(DROP_RANGE))) {
            net.minecraft.world.item.ItemStack stack = item.getItem();
            if (this.skippedDrops.contains(item.getId()) || !this.counted.contains(Bag.id(stack))
                    || bag.getFreeSlot() < 0 && bag.getSlotWithRemainingSpace(stack) < 0) {
                continue;
            }
            if (!item.onGround() && !item.isInWater()) {
                falling = true;
            } else if (best == null || item.distanceToSqr(mc.player) < best.distanceToSqr(mc.player)) {
                best = item;
            }
        }
        if (best != null) {
            this.goToDrop(best, false);
            return true;
        }
        if (this.ai.ticks() < this.dropsUntil + (falling ? DROP_FALL_TICKS : 0)) {
            return true;
        }
        this.dropsUntil = 0;
        return false;
    }

    private Tick pickup() {
        if (this.trip == null || this.drop == null || this.drop.isRemoved()) {
            this.stopTrip();
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        return switch (this.trip.tick()) {
            case ARRIVED, FAILED -> {
                if (++this.waited > 10) {
                    this.skippedDrops.add(this.drop.getId());
                    this.stopTrip();
                    this.step = Step.NEXT;
                }
                yield Tick.RUNNING;
            }
            case SAFETY -> Tick.SAFETY;
            default -> Tick.RUNNING;
        };
    }

    /** Done with the block it went for, broken or not. */
    private void dropOre() {
        this.targets.drop(this.ore);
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
        return switch (trip.tick()) {
            case ARRIVED -> {
                this.runLeg(leg);
                yield Tick.RUNNING;
            }
            case FAILED -> {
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
                }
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

    /** {@code at} came back each time: the job goes on past it, or ends when the whole area is protected. */
    private void cameBack(long at) {
        this.recheck.stubborn(at);
        this.recheck.drop(at);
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
        return switch (trip.tick()) {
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
            this.anyLayer = false;
        }
        for (long p : gone) {
            if (this.targetMode() && (p == this.ore || this.targets.contains(p))) {
                this.dropsUntil = this.ai.ticks() + DROP_TICKS;
            }
            this.targets.drop(p);
        }
        if (this.area != null) {
            this.lastBroken = this.ai.ticks();
            this.batchBroken += gone.length;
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
        if (rule == MineRules.FullRule.STASH && this.stashSomewhere() || this.dropJunk(inventory) || this.stashSomewhere()) {
            return null;
        }
        if (this.area != null && this.area.keep() == JobSpec.Keep.NOTHING) {
            return null; // nothing of its own to throw out: what it digs stays on the ground
        }
        this.noRoom.clear(); // the player may empty one before going on
        return Tick.ask(AiStatus.SafetyStop.Reason.INVENTORY_FULL);
    }

    /** Takes the bag to the rules' stash, else to a chest it knows with room; false when there is none (left). */
    private boolean stashSomewhere() {
        LocalPlayer player = Minecraft.getInstance().player;
        JobSpec.Place place = player == null || !this.anyToStash(player.getInventory()) ? null : this.stashAt();
        if (place == null) {
            return false;
        }
        this.startStash(place);
        return true;
    }

    private JobSpec.@Nullable Place stashAt() {
        JobSpec.Place place = this.rules.stash();
        if (place != null && place.dimension().equals(this.ai.dimension()) && !this.noRoom.contains(place.pos())) {
            return place;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        // An area that keeps nothing drops it all: no chest gets filled with that.
        return player == null || this.area != null && this.area.keep() == JobSpec.Keep.NOTHING ? null
                : KnownChests.withRoom(player, this.noRoom::contains);
    }

    private boolean anyToStash(Inventory inventory) {
        for (int i = 0; i < Bag.SLOTS; i++) {
            if (!inventory.getItem(i).isEmpty() && !this.keepsOnTrip(inventory.getItem(i))) {
                return true;
            }
        }
        return false;
    }

    /** Stays in the bag on a stash trip: what a job needs, and one stack to build with where everything is to be kept. */
    private boolean keepsOnTrip(net.minecraft.world.item.ItemStack stack) {
        if (!Bag.keeps(stack) || this.counted.contains(Bag.id(stack))) {
            return false;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        return this.area == null || this.area.keep() != JobSpec.Keep.EVERYTHING || !ToolPicker.throwaway(stack) || player == null
                || ToolPicker.throwaways(player.getInventory(), false) - stack.getCount() < 64;
    }

    /** Stacks of junk past the one kept for bridging before they are thrown out without waiting for a full bag. */
    static final int JUNK_STACKS = 2;

    /** Junk to throw out now: the rule is to drop it, the job keeps the usual things, and stacks of it have piled up. */
    private boolean tooMuchJunk(Inventory inventory) {
        if (this.rules.whenFull() != MineRules.FullRule.DROP_JUNK || this.area != null && this.area.keep() != JobSpec.Keep.ORES) {
            return false;
        }
        // A minute between these, so stacks walked over again on the way back can't keep it throwing.
        return this.had != null && System.currentTimeMillis() - this.lastJunkDrop > 60_000L
                && Bag.droppable(inventory, new HashSet<>(this.rules.junk()), this.counted, this.had).length >= JUNK_STACKS;
    }

    private boolean dropJunk(Inventory inventory) {
        Set<String> junk = this.area != null && this.area.keep() == JobSpec.Keep.NOTHING ? null
                : new HashSet<>(this.rules.junk());
        if (junk != null && this.area != null && this.area.keep() == JobSpec.Keep.EVERYTHING) {
            return false;
        }
        int[] slots = this.had == null ? new int[0] : Bag.droppable(inventory, junk, this.counted, this.had);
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
        if (this.step != Step.STASH) {
            this.resumeAt = this.ai.feet();
        }
        this.stashPlace = place;
        this.stash = new ChestTrip(this.ai, place, this::keepsOnTrip);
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
            if (this.had != null) {
                this.had.lower(inventory);
            }
            JobSpec.Place place = this.stashPlace;
            if (place != null && (stash.moved() == 0 || stash.full())) {
                this.noRoom.add(place.pos());
            }
            if (s == ChestTrip.State.DONE && stash.moved() > 0) {
                this.ai.stashed(stash.moved(), place);
            } else {
                this.ai.message(stash.failure() != null ? stash.failure() : JelloText.t("ai.stash.failed", "Stash failed"));
            }
            if (Bag.SLOTS - Bag.used(inventory) <= this.rules.slotsLeft()) {
                if (this.stashSomewhere() || this.dropJunk(inventory)) {
                    return Tick.RUNNING;
                }
                if (stash.moved() == 0) {
                    this.noRoom.clear();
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
            case DIG -> {
                this.ai.executor().stop();
                this.step = Step.NEXT;
            }
            case STASH -> {
                if (this.stash != null) {
                    this.stash.stop();
                }
                if (this.stashPlace != null) {
                    this.startStash(this.stashPlace);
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
            case TO_DIG, DIG -> {
                this.leave(at);
                this.leave(this.ore);
                this.stopTrip();
                this.step = Step.NEXT;
            }
            default -> super.digAround();
        }
    }

    @Override
    boolean stashNow() {
        this.noRoom.clear();
        return this.step != Step.STASH && this.stashSomewhere();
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
        long wanted = this.area != null ? Math.max(this.areaBlocks, gained)
                : this.mine != null ? this.mine.quantity() : 0;
        return new AiStatus.Mining(this.area != null ? null : this.target, gained, (int) Math.min(Integer.MAX_VALUE, wanted),
                tally != null ? tally.alsoKept() : java.util.Map.of(), this.broken, 0, this.ai.toolSwaps(),
                this.ai.safetyStops(), this.trips, Pos.y(this.ai.feet()));
    }

    @Override
    @Nullable Long goal() {
        if (this.step == Step.STASH && this.stashPlace != null) {
            BlockPos p = this.stashPlace.pos();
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
        if (this.step == Step.DIG) {
            for (int i = 0; i < this.batch.length && nextDig.size() < 8; i++) {
                if (this.solid(this.batch[i])) {
                    nextDig.add(RouteBuild.pos(this.batch[i]));
                }
            }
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
        return this.blockSet.contains(this.ai.blockId(pos));
    }

    /** A block worth mining when a break uncovers it: a target, or with "keep other ores" any ore. */
    private boolean isVeinBlock(long pos) {
        if (this.ai.protects(pos)) {
            return false;
        }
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
