package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.exec.Aim;
import com.mentalfrostbyte.jello.ai.exec.Executor;
import com.mentalfrostbyte.jello.ai.exec.Intent;
import com.mentalfrostbyte.jello.ai.exec.MoveSteer;
import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import com.mentalfrostbyte.jello.ai.exec.Turner;
import com.mentalfrostbyte.jello.ai.mine.AreaPattern;
import com.mentalfrostbyte.jello.ai.plan.Goal;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.ai.plan.MoveKind;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.world.Nav;
import com.mentalfrostbyte.jello.containersearch.ContainerCache;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.schematic.BlockMatch;
import com.mentalfrostbyte.jello.schematic.Materials;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.schematic.build.KnownStock;
import com.mentalfrostbyte.jello.schematic.print.PlacementSolver;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.LongPredicate;

/**
 * Builds the loaded schematic, or a box ({@link FillPlan}: fill, walls, shell, replace) (the user: "allow Jello AI to build schematics or litematics"): blocks in the way go first,
 * then layer by layer from the bottom, standing within reach and placing what can be clicked, facing the right way
 * ({@link PlacementSolver}). Items come from the bag, then from chests it knows; what is in neither, it asks for. Blocks
 * it put down to climb on are taken away at the end, and then it looks everything over once more.
 */
final class BuildJob extends Job {
    private enum Step {
        NEXT, TO_BREAK, BREAK, TO_PLACE, PLACE, CHEST
    }

    private enum Phase {
        /** Taking away what is in the way. */
        CLEAR,
        PLACE,
        /** Taking away the blocks it climbed on. */
        TIDY
    }

    /** Tries of one block (placing it, breaking it, getting to it) before it is left. */
    static final int TRIES = 3;
    /** Rounds over the whole thing: the first builds it, the others put right what changed meanwhile. */
    static final int ROUNDS = 3;
    /** Placements worked out in one tick. */
    static final int SOLVES = 16;
    /** Ticks to aim and click one block, and for the server to show it. */
    static final int PLACE_TICKS = 40;
    static final int SETTLE_TICKS = 6;
    /** Ticks one block takes, before it knows its own pace. */
    static final int TICKS_EACH = 8;

    /** A goal runs it: what is missing is told, not asked. */
    private final boolean child;
    private @Nullable BuildPlan view;
    private AreaPattern box = new AreaPattern(0, 0, 0, false, false);
    private Step step = Step.NEXT;
    private Phase phase = Phase.CLEAR;
    private @Nullable Trip trip;
    private int layer;
    /** Which of {@link BuildPlan#parts()} it is at. */
    private int part;
    private int round = 1;
    private int changedThisRound;
    private boolean anyUnsupported;
    private long target;
    private final Long2IntOpenHashMap tries = new Long2IntOpenHashMap();
    private final LongOpenHashSet left = new LongOpenHashSet();
    /** Items the player said to build without. */
    private final Set<Item> without = new HashSet<>();
    /** Items it may run out of: built as far as they go, then left out. */
    private final Set<Item> mayLack = new HashSet<>();
    private final Map<Item, Integer> missing = new LinkedHashMap<>();
    /** The missing items' counts in the bag when it asked, and at the last look since. */
    private Map<Item, Integer> askedWith = Map.of();
    private Map<Item, Integer> lookedAt = Map.of();
    /** What it placed last or places next. */
    private @Nullable Item placing;
    private final LongOpenHashSet scaffold = new LongOpenHashSet();
    private PlacementSolver.@Nullable Plan plan;
    private @Nullable BlockState before;
    private int waited;
    private int clicked;
    private int placed;
    private int broken;
    private @Nullable ChestTrip chest;
    private @Nullable BlockPos chestAt;
    /** What a chest it looked into turned out not to have (any more). */
    private final Map<BlockPos, Set<Item>> chestLacks = new HashMap<>();
    /** Ticks at work, for the time left. */
    private int worked;
    private final Turner turner;
    private final Intent still = new Intent();

    /** @param spec a {@link JobSpec.Build} or {@link JobSpec.Fill} */
    BuildJob(JelloAiEngine ai, JobSpec spec, boolean child) {
        super(ai, spec);
        this.child = child;
        this.turner = new Turner(ai.turning(), new Random());
    }

    /** Builds without {@code item} once there is none left, and doesn't end for it. */
    void mayLack(Item item) {
        this.mayLack.add(item);
    }

    /** It ended because the bag and the chests have no more of something. */
    boolean ranOut() {
        return !this.missing.isEmpty();
    }

    int placed() {
        return this.placed;
    }

    // ---- tick ----

    @Override
    Tick tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.gameMode == null) {
            return Tick.RUNNING;
        }
        if (this.view == null) {
            BuildPlan now = this.plan(level);
            if (now == null) {
                return Tick.failed(this.spec instanceof JobSpec.Fill
                        ? JelloText.t("ai.fill.farAway", "Part of that box isn't loaded: go closer first")
                        : JelloText.t("ai.build.none", "Load a schematic first"));
            }
            if (this.spec instanceof JobSpec.Fill fill && now.total() == 0 && !fill.clearInside()) {
                return Tick.failed(fill.shape() == JobSpec.Fill.Shape.REPLACE ? JelloText.t("ai.fill.noneThere", "None of those blocks are in the box")
                        : JelloText.t("ai.fill.full", "There is nothing to fill there"));
            }
            this.view = now;
            this.layer = now.min().getY();
            this.box = new AreaPattern(pack(now.min()), pack(now.max()), this.ai.feet(), false, false);
        } else if (!this.view.isCurrent()) {
            return Tick.stopped(JelloText.t("ai.build.moved", "The schematic was moved or changed"));
        }
        this.worked++;
        return switch (this.step) {
            case NEXT -> this.next(player, level, this.view);
            case TO_BREAK, TO_PLACE -> this.walk();
            case BREAK -> this.checkTool(this.breaking(level));
            case PLACE -> this.place(mc, player, level);
            case CHEST -> this.fetching();
        };
    }

    private @Nullable BuildPlan plan(ClientLevel level) {
        if (this.spec instanceof JobSpec.Fill fill) {
            return FillPlan.of(fill, level, this.ai::liveEntry);
        }
        PlacementView view = SchematicManager.get().activeView();
        return view == null ? null : new BuildPlan.OfSchematic(view, this.spec instanceof JobSpec.Build b && b.clearAir());
    }

    private Tick next(LocalPlayer player, ClientLevel level, BuildPlan view) {
        this.ai.executor().input().release();
        if (this.phase == Phase.CLEAR || this.phase == Phase.TIDY) {
            AreaPattern where = this.phase == Phase.CLEAR ? this.box : this.around(this.scaffold);
            LongPredicate todo = this.phase == Phase.CLEAR ? this::toClear : this::scaffolding;
            long pos = where.pick(this.ai.feet(), todo);
            if (pos != Long.MIN_VALUE) {
                this.target = pos;
                if (this.pillarToLeave(pos)) {
                    // Up here with it: onto it and down with it, or there is no way down.
                    this.goTo(Step.TO_BREAK, (radius, column) -> Goals.block(Pos.x(pos), Pos.y(pos) + 1, Pos.z(pos)));
                } else if (!this.startBreaking(player)) {
                    this.goTo(Step.TO_BREAK);
                }
                return Tick.RUNNING;
            }
            if (this.phase == Phase.TIDY) {
                return this.roundOver(level, view);
            }
            this.phase = Phase.PLACE;
            this.toPart(view, 0);
        }
        List<BoundingBox> parts = view.parts();
        while (this.part < parts.size()) {
            for (; this.layer <= parts.get(this.part).maxY(); this.layer++) {
                Tick did = this.workOnLayer(player, level, view, parts.get(this.part));
                if (did != null) {
                    return did;
                }
            }
            if (this.anyUnsupported && this.changedThisRound > 0) {
                // What had nothing to hold on to may have now.
                this.changedThisRound = 0;
                this.toPart(view, this.part);
                return Tick.RUNNING;
            }
            this.toPart(view, this.part + 1);
        }
        this.phase = Phase.TIDY;
        return Tick.RUNNING;
    }

    private void toPart(BuildPlan view, int part) {
        this.part = part;
        this.layer = part < view.parts().size() ? view.parts().get(part).minY() : view.max().getY() + 1;
        this.anyUnsupported = false;
    }

    /** Everything was gone over once: again while there is something to put right, else done. */
    private Tick roundOver(ClientLevel level, BuildPlan view) {
        int open = this.open(level, view);
        // A climbing block it gave up on this round is tried again in the next, never forgotten.
        this.scaffold.removeIf((long p) -> !this.standing(p));
        if (open == 0 && this.scaffold.isEmpty()) {
            return Tick.DONE;
        }
        if (this.round < ROUNDS) {
            this.round++;
            this.left.clear();
            this.tries.clear();
            this.changedThisRound = 0;
            this.phase = Phase.CLEAR;
            return Tick.RUNNING;
        }
        if (open == 0) {
            return Tick.done(JelloText.t("ai.build.climbing", "Built, but some climbing blocks are still there"));
        }
        return Tick.done(open == 1 ? JelloText.t("ai.build.left_one", "1 block isn't built")
                : JelloText.t("ai.build.left", "{0} blocks aren't built", open));
    }

    /** What still differs from the schematic, but for what the player said to build without. */
    private int open(ClientLevel level, BuildPlan view) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(view.min(), view.max())) {
            BlockState want = view.desiredAt(p);
            if (want == null || BlockMatch.matches(level.getBlockState(p), want)) {
                continue;
            }
            if (want.isAir() ? this.inTheWay(pack(p)) : Materials.itemCount(want) > 0 && !this.without.contains(Materials.itemFor(want))) {
                n++;
            }
        }
        return n;
    }

    /** Places the next block of this layer or goes to where it can; null when the layer has nothing (more) to do now. */
    private @Nullable Tick workOnLayer(LocalPlayer player, ClientLevel level, BuildPlan view, BoundingBox part) {
        List<BlockPos> ready = new ArrayList<>();
        this.missing.clear();
        Map<Item, Integer> bag = new HashMap<>();
        for (BlockPos p : BlockPos.betweenClosed(part.minX(), this.layer, part.minZ(), part.maxX(), this.layer, part.maxZ())) {
            BlockState want = view.desiredAt(p);
            if (want == null || want.isAir() || Materials.itemCount(want) == 0 || this.left.contains(pack(p))) {
                continue;
            }
            BlockState world = level.getBlockState(p);
            if (BlockMatch.matches(world, want)) {
                continue;
            }
            boolean grows = BlockMatch.grows(world, want);
            boolean swap = !grows && solid(world);
            if (swap && !(view.oneByOne() && this.inTheWay(pack(p)))) {
                if (this.inTheWay(pack(p))) {
                    this.phase = Phase.CLEAR; // something was put there since
                    return Tick.RUNNING;
                }
                continue;
            }
            Item item = Materials.itemFor(want);
            if (!(item instanceof BlockItem) || this.without.contains(item)) {
                continue;
            }
            if (!grows && !supported(level, p, want)) {
                this.anyUnsupported = true;
                continue;
            }
            if (!player.hasInfiniteMaterials() && bag.computeIfAbsent(item, i -> Materials.countInInventory(player, i)) == 0) {
                this.missing.merge(item, 1, Integer::sum);
                continue;
            }
            ready.add(p.immutable());
        }
        if (!ready.isEmpty()) {
            Vec3 eye = player.getEyePosition();
            // A gap first: one by one, what came out has its new block before the next comes out.
            ready.sort(Comparator.comparing((BlockPos p) -> this.toSwap(level, p)).thenComparingDouble(p -> Vec3.atCenterOf(p).distanceToSqr(eye)));
            if (player.onGround() || player.isInWater() || player.getAbilities().flying) {
                int solves = 0;
                BlockPos feet = player.blockPosition();
                boolean in = view.inside(feet.getX(), feet.getY(), feet.getZ());
                for (BlockPos p : ready) {
                    if (in && this.fromOutside(p)) {
                        continue;
                    }
                    if (Vec3.atCenterOf(p).distanceToSqr(eye) > 5 * 5 || ++solves > SOLVES) {
                        break;
                    }
                    if (this.toSwap(level, p)) {
                        if (this.startSwap(player, pack(p))) {
                            return Tick.RUNNING;
                        }
                    } else if (this.solve(player, level, view, p)) {
                        this.step = Step.PLACE;
                        return Tick.RUNNING;
                    }
                }
            }
            this.target = pack(ready.getFirst());
            this.goTo(this.toSwap(level, ready.getFirst()) ? Step.TO_BREAK : Step.TO_PLACE);
            return Tick.RUNNING;
        }
        return this.missing.isEmpty() ? null : this.fetch(player, level, view);
    }

    // ---- what is where ----

    private static long pack(BlockPos p) {
        return Pos.pack(p.getX(), p.getY(), p.getZ());
    }

    private static boolean solid(BlockState world) {
        return !world.isAir() && !world.canBeReplaced();
    }

    /** One by one, there is still another block to take out before {@code pos} gets its own. */
    private boolean toSwap(ClientLevel level, BlockPos pos) {
        BuildPlan view = this.view;
        BlockState want = view == null || !view.oneByOne() ? null : view.desiredAt(pos);
        BlockState world = level.getBlockState(pos);
        return want != null && !want.isAir() && solid(world) && !BlockMatch.grows(world, want);
    }

    /** In the way, and not one that comes out just before its new block goes in. */
    private boolean toClear(long pos) {
        BlockState want = this.view == null || !this.view.oneByOne() ? null : this.view.desiredAt(Pos.x(pos), Pos.y(pos), Pos.z(pos));
        return (want == null || want.isAir()) && this.inTheWay(pos);
    }

    /** A block the schematic wants gone or something else in place of; what can't be broken stays. */
    private boolean inTheWay(long pos) {
        BuildPlan view = this.view;
        ClientLevel level = Minecraft.getInstance().level;
        BlockState want = view == null ? null : view.desiredAt(Pos.x(pos), Pos.y(pos), Pos.z(pos));
        if (want == null || level == null || this.left.contains(pos) || want.isAir() && !view.clearsAir()) {
            return false;
        }
        int entry = this.ai.liveEntry(pos);
        if (MoveSteer.gone(entry) || !Nav.breakable(entry)) {
            return false;
        }
        BlockState world = level.getBlockState(RouteBuild.pos(pos));
        return want.isAir() || !world.canBeReplaced() && !BlockMatch.matches(world, want) && !BlockMatch.grows(world, want)
                && !this.without.contains(Materials.itemFor(want));
    }

    /** A block it put down to climb on, still there and not one the schematic wants. */
    private boolean scaffolding(long pos) {
        return this.scaffold.contains(pos) && !this.left.contains(pos) && this.standing(pos);
    }

    private boolean standing(long pos) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || this.view == null) {
            return false;
        }
        BlockPos at = RouteBuild.pos(pos);
        BlockState world = level.getBlockState(at);
        BlockState want = this.view.desiredAt(at);
        return ToolPicker.throwaway(new ItemStack(world.getBlock().asItem())) && (want == null || !BlockMatch.matches(world, want));
    }

    private AreaPattern around(LongOpenHashSet blocks) {
        int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] hi = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (LongIterator it = blocks.iterator(); it.hasNext(); ) {
            long p = it.nextLong();
            int[] at = {Pos.x(p), Pos.y(p), Pos.z(p)};
            for (int i = 0; i < 3; i++) {
                lo[i] = Math.min(lo[i], at[i]);
                hi[i] = Math.max(hi[i], at[i]);
            }
        }
        long feet = this.ai.feet();
        return blocks.isEmpty() ? new AreaPattern(feet, feet, feet, false, false)
                : new AreaPattern(Pos.pack(lo[0], lo[1], lo[2]), Pos.pack(hi[0], hi[1], hi[2]), feet, false, false);
    }

    /** It would stay where it is put, and there is a block beside it to click. */
    private static boolean supported(ClientLevel level, BlockPos pos, BlockState want) {
        if (!want.canSurvive(level, pos) || want.getBlock() instanceof FallingBlock && FallingBlock.isFree(level.getBlockState(pos.below()))) {
            return false;
        }
        for (Direction d : Direction.values()) {
            BlockState beside = level.getBlockState(pos.relative(d));
            if (!beside.isAir() && !beside.canBeReplaced()) {
                return true;
            }
        }
        return false;
    }

    // ---- walking ----

    private void goTo(Step step) {
        int x = Pos.x(this.target);
        int y = Pos.y(this.target);
        int z = Pos.z(this.target);
        int again = this.tries.get(this.target);
        // Each try stands somewhere else: nearer, and the last may break its way out of what it built (built again after).
        double reach = again == 0 ? 4.0 : again == 1 ? 2.8 : 3.4;
        // What it puts right or tidies up may be behind a wall it built: near is not enough once that has failed.
        LongOpenHashSet seen = step == Step.TO_BREAK && (this.phase == Phase.PLACE || again > 0) ? this.standsToSee(this.target) : null;
        if (seen != null && !seen.isEmpty()) {
            Goal near = Goals.reach(x, y, z, reach);
            this.goTo(step, (radius, column) -> new Goal() {
                @Override
                public boolean isAt(int px, int py, int pz) {
                    return seen.contains(Pos.pack(px, py, pz));
                }

                @Override
                public double heuristic(int px, int py, int pz) {
                    return near.heuristic(px, py, pz);
                }

                @Override
                public long anchor() {
                    return near.anchor();
                }
            });
            return;
        }
        this.goTo(step, (radius, column) -> Goals.reach(x, y, z, reach));
    }

    /** Feet a block couldn't be taken out from: its next try stands somewhere else. */
    private final Map<Long, LongOpenHashSet> badStands = new HashMap<>();

    private boolean badStand(long pos, long feet) {
        LongOpenHashSet bad = this.badStands.get(pos);
        return bad != null && bad.contains(feet);
    }

    private void standFailed() {
        this.badStands.computeIfAbsent(this.target, p -> new LongOpenHashSet()).add(this.ai.feet());
    }

    /** Where to stand to hit the block at {@code pos}: others may be in front of it. */
    private LongOpenHashSet standsToSee(long pos) {
        LongOpenHashSet stands = new LongOpenHashSet();
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return stands;
        }
        AreaPattern only = new AreaPattern(pos, pos, pos, false, false);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dy = -5; dy <= 2; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    int x = Pos.x(pos) + dx;
                    int y = Pos.y(pos) + dy;
                    int z = Pos.z(pos) + dz;
                    double up = dy + 1.62 - 0.5;
                    if (dx * dx + dz * dz + up * up > 4.2 * 4.2 || this.badStand(pos, Pos.pack(x, y, z)) || !open(level, at.set(x, y, z)) || !open(level, at.set(x, y + 1, z))
                            || open(level, at.set(x, y - 1, z))) {
                        continue;
                    }
                    if (only.batch(x + 0.5, y, y + 1.62, z + 0.5, pos, p -> true,
                            (px, py, pz) -> this.ai.liveEntry(Pos.pack(px, py, pz))).length > 0) {
                        stands.add(Pos.pack(x, y, z));
                    }
                }
            }
        }
        return stands;
    }

    private static boolean open(ClientLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    /** This block of a wall is placed from the other side, so that it doesn't shut itself in; unless there is no getting there. */
    private boolean fromOutside(BlockPos pos) {
        return this.view != null && this.outsideFailed < 2 && this.view.encloses(pos);
    }

    /** Broken, it is gone: glass, ice, glowstone. No way out goes through it, there would be none left to put back. */
    static boolean shatters(BlockState state) {
        return state.getSounds().map(key -> key.identifier().getPath().equals("glass")).orElse(false);
    }

    private static Goal notInside(Goal goal, BuildPlan view) {
        return new Goal() {
            @Override
            public boolean isAt(int x, int y, int z) {
                return goal.isAt(x, y, z) && !view.inside(x, y, z);
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return goal.heuristic(x, y, z);
            }

            @Override
            public long anchor() {
                return goal.anchor();
            }
        };
    }

    private void goTo(Step step, Trip.Goals goals) {
        int again = this.tries.get(this.target);
        BuildPlan view = this.view;
        this.outside = step == Step.TO_PLACE && this.fromOutside(new BlockPos(Pos.x(this.target), Pos.y(this.target), Pos.z(this.target)));
        if (this.outside && view != null) {
            Trip.Goals all = goals;
            goals = (radius, column) -> notInside(all.goal(radius, column), view);
        }
        Trip next = new Trip(this.ai, goals, false, false, false, false);
        if (view != null) {
            // Asked on the planner's thread: the schematic only, never the world.
            boolean all = again < TRIES - 1;
            next.keep(p -> {
                BlockState want = view.desiredAt(Pos.x(p), Pos.y(p), Pos.z(p));
                return want != null && !want.isAir() && (all || shatters(want));
            });
        }
        if (again == 0) {
            next.noBreaking();
        }
        this.trip = next;
        this.step = step;
    }

    private Tick walk() {
        Trip trip = this.trip;
        if (trip == null) {
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        this.track(trip);
        Trip.State state = trip.tick();
        this.track(trip);
        switch (state) {
            case SAFETY -> {
                return Tick.SAFETY;
            }
            case ARRIVED -> {
                LocalPlayer player = Minecraft.getInstance().player;
                BuildPlan view = this.view;
                ClientLevel level = Minecraft.getInstance().level;
                if (player == null || level == null || view == null || !player.onGround() && !player.isInWater() && ++this.waited < 20) {
                    return Tick.RUNNING; // it lands first
                }
                this.waited = 0;
                this.outsideFailed = this.outside ? 0 : this.outsideFailed;
                this.outside = false;
                boolean breaks = this.step == Step.TO_BREAK;
                this.stopTrip();
                if (breaks ? this.startBreaking(player) : this.solve(player, level, view, RouteBuild.pos(this.target))) {
                    this.step = breaks ? Step.BREAK : Step.PLACE;
                } else {
                    if (breaks) {
                        this.standFailed();
                    }
                    this.failed(this.target);
                }
            }
            case FAILED -> {
                this.stopTrip();
                this.failed(this.target);
            }
            default -> {
            }
        }
        return Tick.RUNNING;
    }

    /** Remembers what a walk put down, to take it away at the end. */
    private void track(@Nullable Trip trip) {
        if (trip == null) {
            return;
        }
        List<PathStep> steps = trip.steps();
        for (int i = Math.min(trip.index(), steps.size() - 1); i >= 0; i--) {
            for (long p : steps.get(i).places()) {
                this.scaffold.add(p);
            }
        }
    }

    /** Didn't work: again from elsewhere, or left out for this round. */
    /** The trip on its way must end outside of walls; how many such trips found no way. */
    private boolean outside;
    private int outsideFailed;

    private void failed(long pos) {
        if (this.outside) {
            this.outside = false;
            this.outsideFailed++;
            this.step = Step.NEXT;
            return;
        }
        if (this.tries.addTo(pos, 1) + 1 >= TRIES) {
            this.left.add(pos);
        }
        this.step = Step.NEXT;
    }

    private void stopTrip() {
        if (this.trip != null) {
            this.trip.stop();
            this.trip = null;
        }
    }

    // ---- breaking ----

    private boolean startBreaking(LocalPlayer player) {
        if (this.phase == Phase.PLACE) {
            return this.startSwap(player, this.target);
        }
        if (!player.onGround()) {
            return false;
        }
        long stand = this.ai.feet();
        long below = Pos.pack(Pos.x(stand), Pos.y(stand) - 1, Pos.z(stand));
        if (this.phase == Phase.TIDY && this.scaffolding(below)
                && !MoveSteer.gone(this.ai.liveEntry(Pos.pack(Pos.x(stand), Pos.y(stand) - 2, Pos.z(stand))))) {
            this.target = below;
            this.dig(new PathStep(stand, below, MoveKind.DIG_DOWN, new long[]{below}, new long[0], 8));
            return true;
        }
        AreaPattern where = this.phase == Phase.TIDY ? this.around(this.scaffold) : this.box;
        LongPredicate todo = this.phase == Phase.TIDY ? this::scaffolding : this::toClear;
        long[] found = where.batch(player.getX(), player.getY(), player.getEyeY(), player.getZ(), this.target, todo,
                (x, y, z) -> this.ai.liveEntry(Pos.pack(x, y, z)));
        if (found.length == 0) {
            return false;
        }
        this.dig(new PathStep(stand, stand, MoveKind.WALK, found, new long[0], 8));
        return true;
    }

    /** Takes out the one block at {@code pos} from here; the gap is the next thing it places. */
    private boolean startSwap(LocalPlayer player, long pos) {
        if (this.badStand(pos, this.ai.feet())) {
            return false;
        }
        long[] found = !player.onGround() ? new long[0] : this.box.batch(player.getX(), player.getY(), player.getEyeY(), player.getZ(), pos,
                p -> p == pos && this.inTheWay(p), (x, y, z) -> this.ai.liveEntry(Pos.pack(x, y, z)));
        if (found.length == 0) {
            return false;
        }
        this.target = pos;
        long stand = this.ai.feet();
        this.dig(new PathStep(stand, stand, MoveKind.WALK, found, new long[0], 8));
        return true;
    }

    private void dig(PathStep step) {
        this.broken = 0;
        this.ai.executor().start(List.of(step), this.ai.execOptions(false));
        this.step = Step.BREAK;
    }

    /** {@code top} is the top of a pillar it climbed, two or more high, and the player is still up there beside it. */
    private boolean pillarToLeave(long top) {
        long feet = this.ai.feet();
        int x = Pos.x(top);
        int z = Pos.z(top);
        return this.phase == Phase.TIDY && this.tries.get(top) == 0 && Pos.y(feet) >= Pos.y(top) && (Pos.x(feet) != x || Pos.z(feet) != z)
                && this.scaffolding(Pos.pack(x, Pos.y(top) - 1, z)) && Pos.y(feet) - Pos.y(top) < 4;
    }

    private Tick breaking(ClientLevel level) {
        Executor executor = this.ai.executor();
        Executor.State state = executor.tick();
        this.broken += executor.takeBroken().length;
        switch (state) {
            case SAFETY -> {
                return Tick.SAFETY;
            }
            case DONE, CHANGED, OFF_PATH, IDLE, STUCK -> {
                long at = executor.blockedAt();
                executor.stop();
                this.changedThisRound += this.broken;
                this.step = Step.NEXT;
                if (state == Executor.State.STUCK) {
                    executor.forgetProblem();
                    this.standFailed();
                    this.failed(at != Long.MIN_VALUE ? at : this.target);
                } else if (this.broken == 0) {
                    this.standFailed();
                    this.failed(this.target);
                }
            }
            default -> {
            }
        }
        return Tick.RUNNING;
    }

    // ---- placing ----

    /** Works out the click for {@code pos} from here; false when there is none. */
    private boolean solve(LocalPlayer player, ClientLevel level, BuildPlan view, BlockPos pos) {
        BlockState want = view.desiredAt(pos);
        Item item = want == null ? null : Materials.itemFor(want);
        if (!(item instanceof BlockItem)) {
            return false;
        }
        ItemStack stack = new ItemStack(item);
        PlacementSolver.Plan found = PlacementSolver.solveSeen(player, level, pos, want, stack, InteractionHand.MAIN_HAND);
        if (found == null && !this.ai.legit()) {
            // No click that also looks the right way from here: look that way first, then click.
            found = PlacementSolver.solve(player, level, pos, want, stack, InteractionHand.MAIN_HAND,
                    PlacementSolver.searchRotations(null, want), false);
        }
        if (found == null) {
            return false;
        }
        this.plan = found;
        this.target = pack(pos);
        this.before = level.getBlockState(pos);
        this.waited = 0;
        this.clicked = 0;
        return true;
    }

    private Tick place(Minecraft mc, LocalPlayer player, ClientLevel level) {
        PlacementSolver.Plan plan = this.plan;
        BuildPlan view = this.view;
        BlockState want = plan == null || view == null ? null : view.desiredAt(plan.pos());
        if (plan == null || want == null) {
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        BlockState world = level.getBlockState(plan.pos());
        if (this.clicked > 0 && world != this.before) {
            this.placed++;
            this.changedThisRound++;
            if (!BlockMatch.matches(world, want) && !BlockMatch.grows(world, want)) {
                this.failed(this.target); // it came out wrong: taken away and tried again
                this.phase = Phase.CLEAR;
            }
            this.plan = null;
            this.step = Step.NEXT;
            return this.next(player, level, view);
        }
        if (++this.waited > PLACE_TICKS || this.clicked > 0 && this.waited > this.clicked + SETTLE_TICKS) {
            this.plan = null;
            this.failed(this.target);
            return Tick.RUNNING;
        }
        if (this.clicked > 0) {
            return Tick.RUNNING;
        }
        Item item = Materials.itemFor(want);
        if (item == null || !this.inHand(mc, player, item)) {
            return Tick.RUNNING;
        }
        this.turner.setMode(this.ai.turning());
        this.still.clear();
        this.still.sneak = plan.sneak();
        this.turner.turn(player.getYRot(), player.getXRot(), plan.yaw(), plan.pitch());
        boolean there = Aim.off(player.getYRot(), player.getXRot(), plan.yaw(), plan.pitch()) < 1.0F; // sent last tick
        this.ai.executor().input().drive(player, this.still, this.turner.yaw(), this.turner.pitch());
        if (!there || plan.sneak() && !player.isShiftKeyDown()) {
            return Tick.RUNNING;
        }
        BlockHitResult hit = plan.hit();
        if (this.ai.legit()) {
            if (!(mc.hitResult instanceof BlockHitResult seen) || seen.getType() != HitResult.Type.BLOCK
                    || !seen.getBlockPos().equals(hit.getBlockPos()) || seen.getDirection() != hit.getDirection()) {
                return Tick.RUNNING;
            }
            hit = seen;
        }
        if (mc.gameMode != null && mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit).consumesAction()) {
            player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getInteractAnimation(), false);
        }
        this.clicked = this.waited;
        return Tick.RUNNING;
    }

    /** {@code item} is in the hand, or on its way there. */
    private boolean inHand(Minecraft mc, LocalPlayer player, Item item) {
        if (this.ai.executor().inventory().busy()) {
            this.ai.executor().inventory().tick();
            return false;
        }
        if (player.getMainHandItem().is(item)) {
            return true;
        }
        Inventory inventory = player.getInventory();
        int index = GoalSteps.find(inventory, id(item));
        if (index < 0 && player.hasInfiniteMaterials() && mc.gameMode != null) {
            int slot = inventory.getFreeSlot();
            slot = slot >= 0 && slot < Inventory.getSelectionSize() ? slot : inventory.getSelectedSlot();
            ItemStack stack = new ItemStack(item, item.getDefaultMaxStackSize());
            inventory.setItem(slot, stack);
            mc.gameMode.handleCreativeModeItemAdd(stack, 36 + slot);
            inventory.setSelectedSlot(slot);
            return true;
        }
        if (index < 0) {
            this.plan = null;
            this.step = Step.NEXT; // used up: the layer looks what is missing
            return false;
        }
        if (index < Inventory.getSelectionSize()) {
            inventory.setSelectedSlot(index);
            return true;
        }
        int hotbar = ItemModuleUtil.leastValuableHotbarSlot();
        this.ai.executor().inventory().swapToHotbar(index, hotbar, this.ai.legit());
        inventory.setSelectedSlot(hotbar);
        return false;
    }

    private static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    // ---- materials ----

    /** This layer needs items the bag has none of: from a chest it knows, else it asks. */
    private Tick fetch(LocalPlayer player, ClientLevel level, BuildPlan view) {
        this.missing.clear();
        this.missing.putAll(this.stillNeeded(player, level, view));
        BlockPos from = view.chests() ? this.chestWith(player, this.missing.keySet()) : null;
        if (from != null) {
            Map<Item, Integer> need = Map.copyOf(this.missing);
            Map<Item, Integer> had = new HashMap<>();
            need.keySet().forEach(i -> had.put(i, Materials.countInInventory(player, i)));
            this.chestAt = from;
            this.chest = ChestTrip.take(this.ai, new JobSpec.Place(GoalSight.xyz(from), from, level.dimension()), stack -> {
                Integer n = need.get(stack.getItem());
                return n != null && Materials.countInInventory(player, stack.getItem()) - had.get(stack.getItem()) < n;
            });
            this.ai.message(JelloText.t("ai.build.fetching", "Getting blocks from a chest"));
            this.step = Step.CHEST;
            return Tick.RUNNING;
        }
        if (this.child && this.mayLack.containsAll(this.missing.keySet())) {
            this.without.addAll(this.missing.keySet());
            this.missing.clear();
            return Tick.RUNNING;
        }
        if (this.child) {
            return Tick.failed(JelloText.t("ai.build.missing", "Not in the bag: {0}", this.missingWords(8)));
        }
        this.askedWith = this.lookedAt = this.missingInBag(player);
        return Tick.ask(AiStatus.SafetyStop.Reason.NO_MATERIALS);
    }

    private Map<Item, Integer> missingInBag(LocalPlayer player) {
        Map<Item, Integer> has = new HashMap<>();
        this.missing.keySet().forEach(i -> has.put(i, Materials.countInInventory(player, i)));
        return has;
    }

    /** Some of what it asked for is in the bag now, and the player is done putting it there. */
    @Override
    boolean materialsBack() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null) {
            return false;
        }
        Map<Item, Integer> has = this.missingInBag(mc.player);
        boolean still = has.equals(this.lookedAt);
        this.lookedAt = has;
        return still && has.entrySet().stream().anyMatch(e -> e.getValue() > this.askedWith.getOrDefault(e.getKey(), 0));
    }

    /** All the building still takes past what the bag holds, what goes in next first. */
    private Map<Item, Integer> stillNeeded(LocalPlayer player, ClientLevel level, BuildPlan view) {
        Map<Item, Integer> need = new LinkedHashMap<>();
        for (int i = this.part; i < view.parts().size(); i++) {
            BoundingBox box = view.parts().get(i);
            for (BlockPos p : BlockPos.betweenClosed(box.minX(), i == this.part ? this.layer : box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
                BlockState want = view.desiredAt(p);
                Item item = want == null || want.isAir() ? null : Materials.itemFor(want);
                if (item instanceof BlockItem && !this.without.contains(item) && Materials.itemCount(want) > 0
                        && !BlockMatch.matches(level.getBlockState(p), want)) {
                    need.merge(item, Materials.itemCount(want), Integer::sum);
                }
            }
        }
        need.replaceAll((item, n) -> n - Materials.countInInventory(player, item));
        need.values().removeIf(n -> n <= 0);
        return need;
    }

    /** The nearest chest it may hold one of {@code items}: remembered with one inside, or a stash it hasn't looked into. */
    private @Nullable BlockPos chestWith(LocalPlayer player, Set<Item> items) {
        Set<BlockPos> chests = new LinkedHashSet<>();
        for (ContainerCache.Entry e : ContainerCache.all()) {
            if (e.dimension().equals(player.level().dimension()) && e.items().stream().anyMatch(s -> items.contains(s.getItem()))) {
                chests.add(e.pos());
            }
        }
        for (Waypoint w : WaypointStore.current().all()) {
            if (w.type() == Waypoint.Type.STASH && w.yKnown() && w.dim().equals(player.level().dimension()) && ContainerCache.at(w.pos()) == null) {
                chests.add(w.pos());
            }
        }
        BlockPos best = null;
        for (BlockPos p : chests) {
            if (!this.chestLacks.getOrDefault(p, Set.of()).containsAll(items) && p.closerThan(player.blockPosition(), KnownStock.RANGE)
                    && (best == null || p.distSqr(player.blockPosition()) < best.distSqr(player.blockPosition()))) {
                best = p;
            }
        }
        return best;
    }

    private Tick fetching() {
        ChestTrip chest = this.chest;
        if (chest == null) {
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        this.track(chest.trip());
        ChestTrip.State state = chest.tick();
        this.track(chest.trip());
        if (state == ChestTrip.State.DONE || state == ChestTrip.State.FAILED) {
            LocalPlayer player = Minecraft.getInstance().player;
            ClientLevel level = Minecraft.getInstance().level;
            if (this.chestAt != null && this.view != null && player != null && level != null
                    && (chest.moved() == 0 || player.getInventory().getFreeSlot() >= 0)) {
                // There was room and it is still short of these: the chest has none of them.
                this.chestLacks.computeIfAbsent(this.chestAt, p -> new HashSet<>()).addAll(this.stillNeeded(player, level, this.view).keySet());
            }
            chest.stop();
            this.chest = null;
            this.step = Step.NEXT;
        }
        return Tick.RUNNING;
    }

    /** "46 Oak Planks, 4 Torch". */
    private String missingWords(int most) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<Item, Integer> e : this.missing.entrySet()) {
            if (out.size() == most) {
                out.add("…");
                break;
            }
            out.add(e.getValue() + " " + new ItemStack(e.getKey()).getHoverName().getString());
        }
        return String.join(", ", out);
    }

    // ---- what the engine asks ----

    @Override
    @Nullable String stopDetail() {
        return this.missing.isEmpty() ? null : this.missingWords(3);
    }

    @Override
    List<AiChoice> materialChoices() {
        return List.of(AiChoice.RESUME, AiChoice.SKIP_THEM);
    }

    @Override
    List<AiChoice> stuckChoices() {
        return List.of(AiChoice.RETRY, AiChoice.STOP);
    }

    @Override
    boolean choose(AiChoice choice) {
        if (choice == AiChoice.SKIP_THEM) {
            this.without.addAll(this.missing.keySet());
            this.missing.clear();
            this.resume();
            return true;
        }
        return super.choose(choice);
    }

    @Override
    void pause() {
        super.pause();
        this.stopTrip();
        if (this.chest != null) {
            this.chest.stop();
        }
    }

    /** From where the player is now, with what is in the bag and the chests now. */
    @Override
    void resume() {
        this.ai.executor().stop();
        this.stopTrip();
        if (this.chest != null) {
            this.chest.stop();
            this.chest = null;
        }
        this.chestLacks.clear();
        this.plan = null;
        this.step = Step.NEXT;
    }

    @Override
    void digAround() {
        long at = this.ai.executor().blockedAt();
        if (at != Long.MIN_VALUE) {
            this.left.add(at);
        }
        this.resume();
    }

    @Override
    void end() {
        super.end();
        if (this.chest != null) {
            this.chest.stop();
        }
        this.ai.executor().inventory().cancel();
    }

    @Override
    @Nullable Trip trip() {
        return this.step == Step.CHEST && this.chest != null ? this.chest.trip() : this.trip;
    }

    @Override
    boolean planning() {
        return this.view == null;
    }

    @Override
    boolean usesSupplies() {
        return true;
    }

    @Override
    AiStatus.StepKind stepKind() {
        return this.step == Step.CHEST ? AiStatus.StepKind.TRIP : AiStatus.StepKind.LAYER;
    }

    @Override
    int step() {
        BuildPlan view = this.view;
        return this.step == Step.CHEST ? 1 : view == null ? 0 : Math.min(this.layer, view.max().getY()) - view.min().getY() + 1;
    }

    @Override
    int steps() {
        BuildPlan view = this.view;
        return this.step == Step.CHEST || view == null ? 0 : view.max().getY() - view.min().getY() + 1;
    }

    @Override
    @Nullable Long goal() {
        return this.step == Step.TO_PLACE || this.step == Step.TO_BREAK || this.step == Step.PLACE ? (Long) this.target : null;
    }

    @Override
    AiStatus.@Nullable Building building() {
        BuildPlan view = this.view;
        LocalPlayer player = Minecraft.getInstance().player;
        ClientLevel level = Minecraft.getInstance().level;
        if (view == null || player == null || level == null) {
            return null;
        }
        boolean atBlock = this.step == Step.TO_PLACE || this.step == Step.PLACE;
        if (atBlock) {
            BlockState want = view.desiredAt(RouteBuild.pos(this.target));
            Item item = want == null ? null : Materials.itemFor(want);
            this.placing = item != null ? item : this.placing;
        }
        List<AiStatus.Building.Missing> lacks = new ArrayList<>();
        this.missing.forEach((item, n) -> lacks.add(new AiStatus.Building.Missing(id(item), n)));
        Item item = !this.missing.isEmpty() ? this.missing.keySet().iterator().next() : this.placing;
        int need = item == null ? 0 : (int) Math.min(Integer.MAX_VALUE, view.need(level, item));
        AiStatus.Building.Stage stage = this.step == Step.CHEST ? AiStatus.Building.Stage.FETCHING : switch (this.phase) {
            case CLEAR -> AiStatus.Building.Stage.CLEARING;
            case PLACE -> AiStatus.Building.Stage.PLACING;
            case TIDY -> AiStatus.Building.Stage.TIDYING;
        };
        int layers = view.max().getY() - view.min().getY() + 1;
        return new AiStatus.Building(stage, item == null ? null : id(item),
                item == null || player.hasInfiniteMaterials() ? -1 : Materials.countInInventory(player, item), need,
                Math.min(this.layer - view.min().getY() + 1, layers), layers, view.correct(level), view.total(),
                atBlock ? RouteBuild.pos(this.target) : null, lacks);
    }

    /** Blocks to go at the pace so far. */
    @Override
    int etaTicks() {
        ClientLevel level = Minecraft.getInstance().level;
        if (this.view == null || level == null) {
            return -1;
        }
        double each = this.placed >= 4 ? (double) this.worked / this.placed : TICKS_EACH;
        return (int) Math.min(Integer.MAX_VALUE, (this.view.total() - this.view.correct(level)) * each);
    }

    @Override
    double remaining() {
        return -1;
    }

    @Override
    RouteView route() {
        Trip trip = this.trip();
        Long goal = this.goal();
        // The block it places next has its own mark (AiStatus.Building.next).
        List<BlockPos> next = goal != null && this.step == Step.TO_BREAK ? List.of(RouteBuild.pos(goal)) : List.of();
        if (trip == null) {
            return RouteBuild.view(RouteView.State.PLANNING, this.ai.dimension(), this.ai.feet(), List.of(), 0, null, null, null,
                    List.of(), null, next, List.of(), null, 0, null, null);
        }
        BlockPos goalPos = goal != null ? RouteBuild.pos(goal) : null;
        return RouteBuild.view(trip.steps().isEmpty() ? RouteView.State.PLANNING : RouteView.State.READY, this.ai.dimension(),
                trip.start(), trip.steps(), trip.index(), this.ai::liveEntry, goalPos, trip.finalSegment() ? null : goalPos,
                trip.hazards(), null, next, List.of(), null, trip.planMillis(), null, null);
    }
}
