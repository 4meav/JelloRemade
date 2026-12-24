package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.plan.MoveKind;
import com.mentalfrostbyte.jello.ai.plan.NavReader;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.safety.SafetyMonitor;
import com.mentalfrostbyte.jello.ai.safety.Verdict;
import com.mentalfrostbyte.jello.ai.world.McNavWorld;
import com.mentalfrostbyte.jello.ai.world.Nav;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.List;
import java.util.function.LongPredicate;
import java.util.Random;

/**
 * Runs a planned path in the game (plan 3.5): each tick it asks the {@link PathRunner} what to do, turns with the
 * {@link Turner}, presses keys with the {@link InputDriver}, and breaks, places and opens only the block the crosshair
 * really hits, within vanilla reach. Tools come from {@link ToolPicker} (hotbar only in Jello Legit; from the
 * inventory through {@link InvOps} in Jello mode). Before each break it looks for lava next to the block (plan 3.6)
 * and seals it, or stops with a {@link Verdict}. The job calls {@link #tick()} from the client tick; nothing here runs
 * on another thread.
 */
public final class Executor {

    public enum State {
        IDLE,
        RUNNING,
        /** Standing still while an inventory move happens, or (Jello Legit) the player has a container open. */
        WAITING,
        DONE,
        /** Can't go on: {@link #problem()} at {@link #blockedAt()}. Replan around it. */
        STUCK,
        /** The next steps changed: replan from here. */
        CHANGED,
        /** Pushed or fell off the path: replan from here. */
        OFF_PATH,
        /** Lava, or water a dig job can't seal, next to the next block: carry out {@link #verdict()} (go around or ask). */
        SAFETY
    }

    public enum Problem {
        NONE, NO_PROGRESS, CANT_ACT, COMES_BACK, OBSTRUCTED, NO_BLOCKS, CHANGED, OFF_PATH, LAVA, WATER,
        /** The crossing by boat didn't work out: swim. */
        BOAT
    }

    /** Ticks a hand may aim at its block without the crosshair reaching it. */
    static final int OBSTRUCTED_TICKS = 40;
    /** Degrees from the target look that count as aimed. */
    static final float AIMED = 3f;

    private final Random random = new Random();
    private final Turner turner = new Turner(Turner.Mode.HUMAN, this.random);
    private final InputDriver input = new InputDriver();
    private final InvOps inv = new InvOps(this.random);
    private final McProbe live = new McProbe();
    private final Intent intent = new Intent();
    private @Nullable PathRunner runner;
    private ExecOptions options = new ExecOptions(true, Turner.Mode.HUMAN, true, true, 10, false, AiSettings.LavaAction.SEAL, false);
    private MoveSteer steer = new MoveSteer(true, Aim.REACH);

    private boolean hasTarget;
    private long target;
    private boolean breaking;
    /** The block it last broke by hand though only a pickaxe gets its drop: nothing usable is carried. */
    private @Nullable BlockState bare;
    /** What it last broke with was a tool. */
    private boolean tooled;
    private int obstructed;
    private int placeWait;
    private int useWait;
    private long blockedAt;
    private Problem problem = Problem.NONE;
    private Verdict verdict = Verdict.NONE;
    /** Blocks this executor broke since {@link #takeBroken()} was last called. */
    private final LongArrayList broken = new LongArrayList();
    private final SameBlock breaks = new SameBlock();
    private int clock;
    /** Crossing by boat, getting out of one or picking it up; null when walking. */
    private @Nullable BoatRide ride;
    /** The boat this executor put on the water: the only one it breaks and takes along. */
    private @Nullable AbstractBoat ownBoat;
    private boolean pickUp;
    /** A long drop into poured water; null when there is none. */
    private @Nullable BucketFall fall;
    private boolean bucketFailed;

    /** Starts walking {@code steps}; whatever ran before stops. */
    public void start(List<PathStep> steps, ExecOptions options) {
        this.stop();
        this.options = options;
        this.steer = new MoveSteer(options.sprint(), Aim.REACH);
        this.runner = new PathRunner(steps, this.steer, options.doors());
        this.turner.setMode(options.turning());
        this.problem = Problem.NONE;
        this.verdict = Verdict.NONE;
        this.pickUp = true;
    }

    /** This run climbs out of water gently onto floors {@code soft} says yes to (farmland). */
    public void soft(LongPredicate soft) {
        this.steer.soft(soft);
    }

    /** Ends the run and lets go of every key. */
    public void stop() {
        this.pause();
        this.runner = null;
        this.ride = null;
        this.bare = null;
        this.tooled = false;
    }

    /** The block it digs by hand because no usable pickaxe is carried, or null. */
    public @Nullable BlockState bareHands() {
        return this.bare;
    }

    /** It breaks with a tool. */
    public boolean tooled() {
        return this.tooled;
    }

    /** Lets go of every key and the block being broken; {@link #tick()} carries on where it was. */
    public void pause() {
        this.noteBroken();
        this.stopBreaking();
        this.inv.cancel();
        this.input.release();
        this.hasTarget = false;
        if (!this.falling()) {
            this.fall = null;
        }
    }

    public boolean running() {
        return this.runner != null;
    }

    public State tick() {
        PathRunner run = this.runner;
        if (run == null) {
            return State.IDLE;
        }
        this.clock++;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.gameMode == null) {
            this.stop();
            return State.IDLE;
        }
        if (this.inv.busy()) {
            this.input.release();
            this.inv.tick();
            return State.WAITING;
        }
        // Screens don't stop a job: the map, chat, the game menu. A person can't walk off with a chest open, so Legit waits.
        if (this.options.legit() && AiMenu.playersOwn(player)) {
            this.stopBreaking();
            this.input.release();
            return State.WAITING;
        }
        if (this.intent.act == Intent.Act.BREAK && player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            // Eating or drinking (AutoEat, the player): with that in hand it would dig bare-handed.
            this.stopBreaking();
            this.input.release();
            return State.WAITING;
        }
        this.live.level(level);
        State boat = this.boat(mc, player, level, run);
        if (boat != null) {
            return boat;
        }
        PathStep now = run.current();
        if (now != null && now.kind() == MoveKind.BUCKET_FALL && MoveSteer.broken(now, this.live)) {
            return this.bucket(mc, player, run, now);
        }
        NavReader planned = new NavReader(McNavWorld.get().world(this.options.legit()));
        Body body = body(player);
        PathRunner.State state = run.tick(body, this.live, planned::entry, this.intent);
        if (state != PathRunner.State.RUNNING) {
            this.pause();
            this.blockedAt = run.blockedAt();
            return switch (state) {
                case DONE -> State.DONE;
                case CHANGED -> this.fail(State.CHANGED, Problem.CHANGED);
                case OFF_PATH -> this.fail(State.OFF_PATH, Problem.OFF_PATH);
                default -> this.fail(State.STUCK, run.why() == PathRunner.Why.CANT_ACT ? Problem.CANT_ACT : Problem.NO_PROGRESS);
            };
        }
        State hands = this.hands(mc, player, level, body);
        if (hands != null) {
            return hands;
        }
        PathStep step = run.current();
        if (step != null && step.kind() == MoveKind.TOWER && step.places().length > 0 && opens(level, below(step.places()[0]))) {
            this.intent.sneak = true; // before the jump: at the top of it there is no time left to start
        }
        float lookYaw = this.intent.lookYaw;
        float lookPitch = this.intent.lookPitch;
        if (Float.isNaN(lookYaw)) {
            lookYaw = this.intent.moving() ? this.intent.moveYaw : player.getYRot();
        }
        if (Float.isNaN(lookPitch)) {
            lookPitch = player.getXRot();
        }
        this.turner.turn(player.getYRot(), player.getXRot(), lookYaw, lookPitch);
        this.input.drive(player, this.intent, this.turner.yaw(), this.turner.pitch());
        return State.RUNNING;
    }

    /**
     * Crosses water by boat where the path says so; where it doesn't, gets out of a boat and picks up the one it left.
     * Null to walk on.
     */
    private @Nullable State boat(Minecraft mc, LocalPlayer player, ClientLevel level, PathRunner run) {
        if (this.ride == null) {
            PathStep now = run.current();
            if (now == null) {
                return null;
            }
            int from = run.index();
            int to = from;
            while (to < run.size() && run.steps().get(to).kind() == MoveKind.BOAT) {
                to++;
            }
            if (to == from && BoatRide.boat(player) == null && !(this.pickUp && this.hasBoat())) {
                return null;
            }
            this.pause();
            this.ride = new BoatRide(this, run.steps(), from, to, this.options.legit(), player);
        }
        BoatRide.State state = this.ride.tick(mc, player, level);
        int at = this.ride.at();
        run.skipTo(at);
        if (state == BoatRide.State.RUNNING) {
            return State.RUNNING;
        }
        this.ride = null;
        this.input.release();
        if (state == BoatRide.State.FAILED) {
            return this.fail(State.STUCK, Problem.BOAT, run.steps().get(Math.min(at, run.size() - 1)).to());
        }
        return run.current() == null ? State.DONE : State.RUNNING;
    }

    /** Gets ready for a long drop into poured water; {@link #tickFall()} carries on once over the edge. */
    private State bucket(Minecraft mc, LocalPlayer player, PathRunner run, PathStep step) {
        if (this.fall == null) {
            this.pause();
            this.fall = new BucketFall(this, step, player);
        }
        if (this.fall.tick(mc) == BucketFall.State.FAILED) {
            this.fall = null;
            this.bucketFailed = true;
            this.pause();
            this.blockedAt = step.to();
            return this.fail(State.OFF_PATH, Problem.OFF_PATH);
        }
        return State.RUNNING;
    }

    /** Falling toward water it pours, or scooping it up: {@link #tickFall()} drives the player, whatever the job does. */
    public boolean falling() {
        return this.fall != null && this.fall.committed();
    }

    /** One tick of such a drop. */
    public void tickFall() {
        BucketFall fall = this.fall;
        Minecraft mc = Minecraft.getInstance();
        if (fall == null) {
            return;
        }
        if (mc.player != fall.player || mc.gameMode == null || fall.player.isDeadOrDying()) {
            this.fall = null;
            this.input.release();
            return;
        }
        if (fall.tick(mc) == BucketFall.State.RUNNING) {
            return;
        }
        this.fall = null;
        this.bucketFailed |= fall.hurt();
        this.input.release();
        PathRunner run = this.runner;
        if (run != null && run.current() == fall.step && body(fall.player).flatDistance(fall.step.to()) < 1
                && Math.abs(fall.player.getY() - Pos.y(fall.step.to())) < 1) {
            run.skipTo(run.index() + 1);
        }
    }

    /** A drop into poured water hurt or never started, since {@link #forgetBucket()}. */
    public boolean bucketFailed() {
        return this.bucketFailed;
    }

    public void forgetBucket() {
        this.bucketFailed = false;
    }

    /** On the way over water by boat, getting in and out included. */
    public boolean boating() {
        return this.ride != null && this.ride.crossing();
    }

    /** This run doesn't stop to pick its boat up (getting away from a mob). */
    public void leaveBoat() {
        this.pickUp = false;
    }

    /** {@code player} steers a boat. */
    public static boolean inBoat(LocalPlayer player) {
        return BoatRide.boat(player) != null;
    }

    /** A boat it put on the water is still there, empty and close by. */
    public boolean hasBoat() {
        AbstractBoat boat = this.ownBoat();
        LocalPlayer player = Minecraft.getInstance().player;
        return boat != null && player != null && boat.getPassengers().isEmpty() && boat.distanceTo(player) < BoatRide.NEAR;
    }

    /** The boat this executor put on the water, while it is there. */
    @Nullable AbstractBoat ownBoat() {
        if (this.ownBoat != null && (this.ownBoat.isRemoved() || this.ownBoat.level() != Minecraft.getInstance().level)) {
            this.ownBoat = null;
        }
        return this.ownBoat;
    }

    void ownBoat(@Nullable AbstractBoat boat) {
        this.ownBoat = boat;
    }

    McProbe live() {
        return this.live;
    }

    Turner turner() {
        return this.turner;
    }

    private static BlockPos below(long pos) {
        return new BlockPos(Pos.x(pos), Pos.y(pos) - 1, Pos.z(pos));
    }

    /** A click on it without sneaking opens a screen: a chest, a crafting table. */
    private static boolean opens(ClientLevel level, BlockPos pos) {
        return level.getBlockState(pos).getMenuProvider(level, pos) != null;
    }

    /** Carries out the intent's hand action. Null to go on moving, or a state to stop or wait with. */
    private @Nullable State hands(Minecraft mc, LocalPlayer player, ClientLevel level, Body body) {
        if (this.intent.act == Intent.Act.BREAK) {
            State lava = this.lava(body, player.getInventory());
            if (lava != null) {
                return lava;
            }
        }
        if (this.intent.act == Intent.Act.NONE) {
            this.noteBroken();
            this.stopBreaking();
            this.hasTarget = false;
            return null;
        }
        long pos = this.intent.actPos;
        if (this.intent.act == Intent.Act.BREAK && this.breaks.tooOften(pos, this.clock)
                && !(level.getBlockState(new BlockPos(Pos.x(pos), Pos.y(pos), Pos.z(pos))).getBlock() instanceof Fallable)) {
            // Gravel and sand slide in again and again: that is the rest of the pile, not the same block.
            this.pause();
            return this.fail(State.STUCK, Problem.COMES_BACK, pos);
        }
        if (!this.hasTarget || this.target != pos) {
            this.noteBroken();
            this.stopBreaking();
            this.hasTarget = true;
            this.target = pos;
            this.obstructed = 0;
        }
        BlockPos at = new BlockPos(Pos.x(pos), Pos.y(pos), Pos.z(pos));
        BlockHitResult hit = mc.hitResult instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK ? b : null;
        boolean onTarget = hit != null && hit.getBlockPos().equals(at);
        boolean aimed = Aim.off(player.getYRot(), player.getXRot(), this.intent.lookYaw, this.intent.lookPitch) < AIMED;
        Inventory inventory = player.getInventory();
        boolean hotbarOnly = this.options.legit();
        switch (this.intent.act) {
            case BREAK -> {
                // Every tick, not once a block: eating, a fight or the player may have put something else in the hand.
                if (!this.pickTool(player, level.getBlockState(at), hotbarOnly)) {
                    return State.WAITING;
                }
                if (onTarget) {
                    // Opening a screen aborts the break (vanilla): then it starts again.
                    if (this.breaking && mc.gameMode.isDestroying()) {
                        mc.gameMode.continueDestroyBlock(at, hit.getDirection());
                    } else {
                        mc.gameMode.startDestroyBlock(at, hit.getDirection());
                        this.breaking = true;
                    }
                    swing(player, true);
                    this.obstructed = 0;
                    if (MoveSteer.gone(this.live.entry(pos))) {
                        // Counted at once: the server may have put it back before the next tick.
                        this.noteBroken();
                        this.breaking = false;
                        this.hasTarget = false;
                    }
                } else {
                    this.stopBreaking();
                    if (hit != null && aimed && plantInTheWay(level, hit.getBlockPos())) {
                        mc.gameMode.startDestroyBlock(hit.getBlockPos(), hit.getDirection());
                        swing(player, true);
                    } else if (aimed && ++this.obstructed > OBSTRUCTED_TICKS) {
                        return this.fail(State.STUCK, Problem.OBSTRUCTED, pos);
                    }
                }
            }
            case PLACE -> {
                int slot = ToolPicker.throwaway(inventory, hotbarOnly);
                if (slot < 0) {
                    return this.fail(State.STUCK, Problem.NO_BLOCKS, pos);
                }
                if (!this.select(inventory, slot)) {
                    return State.WAITING;
                }
                if (this.placeWait > 0) {
                    this.placeWait--;
                } else if (onTarget && !player.isShiftKeyDown() && opens(level, hit.getBlockPos())) {
                    // A chest underfoot opens instead, unless the server knows of the sneaking already: the next tick.
                    this.obstructed = 0;
                } else if (onTarget && hit.getDirection().get3DDataValue() == this.intent.actFace) {
                    if (mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit).consumesAction()) {
                        swing(player, false);
                        this.breaks.placed(pos);
                    }
                    this.placeWait = this.options.legit() ? 4 + this.random.nextInt(3) : 4;
                    this.obstructed = 0;
                } else if (aimed && ++this.obstructed > OBSTRUCTED_TICKS) {
                    return this.fail(State.STUCK, Problem.OBSTRUCTED, pos);
                }
            }
            case USE -> {
                if (this.useWait > 0) {
                    this.useWait--;
                } else if (onTarget) {
                    if (mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit).consumesAction()) {
                        swing(player, false);
                    }
                    // A door takes a moment to show open; never click it shut again.
                    this.useWait = 10;
                    this.obstructed = 0;
                } else if (aimed && ++this.obstructed > OBSTRUCTED_TICKS) {
                    return this.fail(State.STUCK, Problem.OBSTRUCTED, pos);
                }
            }
            default -> {
            }
        }
        return null;
    }

    /**
     * Lava next to the block about to be broken (above or beside it: what would flow in). Seal: fill a lava block that
     * can be reached, which turns this tick's intent into that placement; no reachable one means going around.
     * Otherwise the setting's verdict. When the job seals water (dig jobs), water there is filled the same way, and
     * where it can't be the block is left and dug around, so tunnels stay dry. Water in the player's own space is
     * already in.
     */
    private @Nullable State lava(Body body, Inventory inventory) {
        long pos = this.intent.actPos;
        boolean found = false;
        boolean water = false;
        for (int face = 1; face < 6; face++) {
            long cell = Pos.offset(pos, Aim.DX[face], Aim.DY[face], Aim.DZ[face]);
            int entry = this.live.entry(cell);
            if (this.options.sealWater() && Nav.has(entry, Nav.F_WATER) && !touches(body, cell)) {
                if (ToolPicker.throwaway(inventory, this.options.legit()) >= 0
                        && Aim.placeSide(this.live, body.x(), body.eyeY(), body.z(), Pos.x(cell), Pos.y(cell), Pos.z(cell), Aim.REACH) >= 0) {
                    this.steer.placeInto(body, cell, this.live, this.intent);
                    return null;
                }
                water = true;
                continue;
            }
            if (!Nav.has(entry, Nav.F_LAVA)) {
                continue;
            }
            found = true;
            if (this.options.lava() == AiSettings.LavaAction.SEAL
                    && Aim.placeSide(this.live, body.x(), body.eyeY(), body.z(), Pos.x(cell), Pos.y(cell), Pos.z(cell), Aim.REACH) >= 0) {
                this.steer.placeInto(body, cell, this.live, this.intent);
                return null;
            }
        }
        if (!found && water) {
            this.verdict = new Verdict(Verdict.Kind.GO_AROUND, AiStatus.SafetyStop.Reason.WATER);
            this.pause();
            return this.fail(State.SAFETY, Problem.WATER, pos);
        }
        if (!found) {
            return null;
        }
        this.verdict = this.options.lava() == AiSettings.LavaAction.SEAL
                ? new Verdict(Verdict.Kind.GO_AROUND, AiStatus.SafetyStop.Reason.LAVA)
                : SafetyMonitor.lava(this.options.lava());
        this.pause();
        return this.fail(State.SAFETY, Problem.LAVA, pos);
    }

    /** The player's box takes up part of {@code cell} (a block can't be placed there). */
    private static boolean touches(Body body, long cell) {
        int x = Pos.x(cell);
        int y = Pos.y(cell);
        int z = Pos.z(cell);
        return x >= Math.floor(body.x() - 0.3) && x <= Math.floor(body.x() + 0.3)
                && z >= Math.floor(body.z() - 0.3) && z <= Math.floor(body.z() + 0.3)
                && y >= Math.floor(body.y()) && y <= Math.floor(body.y() + 1.8);
    }

    /** The block being broken is gone now: count it. */
    private void noteBroken() {
        if (this.hasTarget && this.breaking && MoveSteer.gone(this.live.entry(this.target))) {
            this.broken.add(this.target);
            this.breaks.broke(this.target, this.clock);
        }
    }

    /** Blocks that came back are worth a new try. */
    public void forgetBreaks() {
        this.breaks.forget();
    }

    /** Blocks broken since the last call, oldest first; the list is cleared. */
    public long[] takeBroken() {
        long[] out = this.broken.toLongArray();
        this.broken.clear();
        return out;
    }

    /** Picks the tool for {@code state}; false while it is being moved into the hotbar. */
    private boolean pickTool(LocalPlayer player, BlockState state, boolean hotbarOnly) {
        Inventory inventory = player.getInventory();
        int slot = ToolPicker.best(inventory, state, hotbarOnly, this.options.toolFloor(), this.options.fortune());
        this.tooled = slot >= 0;
        this.bare = slot < 0 && !player.hasInfiniteMaterials() && ToolPicker.needsPickaxe(state) ? state : null;
        if (slot >= 0) {
            return this.select(inventory, slot);
        }
        // Bare hands: never wear a tool down past the floor.
        if (!ToolPicker.usable(inventory.getSelectedItem(), this.options.toolFloor())) {
            int hands = ToolPicker.hands(inventory);
            if (hands >= 0) {
                inventory.setSelectedSlot(hands);
            }
        }
        return true;
    }

    /** Holds inventory index {@code slot}; false while it is being swapped in from the main inventory. */
    boolean select(Inventory inventory, int slot) {
        if (slot < Inventory.getSelectionSize()) {
            inventory.setSelectedSlot(slot);
            return true;
        }
        int hotbar = ItemModuleUtil.leastValuableHotbarSlot();
        this.inv.swapToHotbar(slot, hotbar, this.options.legit());
        inventory.setSelectedSlot(hotbar);
        return false;
    }

    /** Short grass, a flower or the like where the crosshair meets it first: it breaks at once. */
    private static boolean plantInTheWay(ClientLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.canBeReplaced() && state.getFluidState().isEmpty() && state.getDestroySpeed(level, pos) == 0;
    }

    private void stopBreaking() {
        if (this.breaking) {
            this.breaking = false;
            Minecraft mc = Minecraft.getInstance();
            if (mc.gameMode != null && mc.gameMode.isDestroying()) {
                mc.gameMode.stopDestroyBlock();
            }
        }
    }

    private State fail(State state, Problem problem) {
        this.problem = problem;
        return state;
    }

    private State fail(State state, Problem problem, long at) {
        this.pause();
        this.blockedAt = at;
        this.problem = problem;
        return state;
    }

    /** The hand swing vanilla shows for an attack (breaking) or an interaction (placing, opening). */
    static void swing(LocalPlayer player, boolean attack) {
        ItemStack held = player.getMainHandItem();
        player.swing(InteractionHand.MAIN_HAND, attack ? held.getAttackAnimation() : held.getInteractAnimation(), false);
    }

    public static Body body(LocalPlayer player) {
        return new Body(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot(),
                player.getEyeHeight(), player.onGround(), player.isInWater(), player.onClimbable(),
                player.horizontalCollision, player.isUnderWater(), player.isSwimming(),
                (player.getFoodData().getFoodLevel() > 6 || player.getAbilities().mayfly)
                        && !player.hasEffect(MobEffects.BLINDNESS),
                player.getAirSupply(), player.getMaxAirSupply());
    }

    /** The runner, or null when idle (for the route view: index, steps). */
    public @Nullable PathRunner runner() {
        return this.runner;
    }

    public Problem problem() {
        return this.problem;
    }

    /** The caller dealt with {@link #problem()}. */
    public void forgetProblem() {
        this.problem = Problem.NONE;
    }

    /** For STUCK, CHANGED, OFF_PATH and SAFETY: where (packed). */
    public long blockedAt() {
        return this.blockedAt;
    }

    /** For SAFETY: what the lava rule wants. */
    public Verdict verdict() {
        return this.verdict;
    }

    /** A block is being broken now (the tool in hand counts for safety). */
    public boolean breaking() {
        return this.breaking;
    }

    /** Blocks the current step drops on purpose (safety tells planned falls from unplanned ones). */
    public int plannedDrop() {
        PathRunner run = this.runner;
        return run == null ? 0 : run.plannedDrop();
    }

    /** The inventory mover, shared with eating and the mining job's stash and junk moves. */
    public InvOps inventory() {
        return this.inv;
    }

    public InputDriver input() {
        return this.input;
    }
}
