package com.mentalfrostbyte.jello.pathing.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.pathing.PathingSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * Guide mode, the backend when Baritone is absent (MIGRATION_PLAN §8 item 7, research 07 §D.2 (7)).
 * <p>
 * Always: a target for the HUD arrow, compass strip, distance and an ETA from the current speed.
 * Optional ({@code sigma5/pathing.json} {@code guideAutoWalk}, off by default): straight-line auto-walk that holds
 * forward and sprint, turns toward the target, jumps single steps, and stops at the arrival radius, before a drop
 * deeper than 3, before liquid, lava or fire, at a wall 2 or more high, and on damage or manual input (the last two
 * via {@link GotoSession}). It never breaks or places blocks and never crosses dimensions.
 */
public final class FallbackPathing implements PathingBackend {
    private static final int MAX_SAFE_DROP = 3;
    /** Degrees per tick the yaw may turn while auto-walking, so the camera does not snap. */
    private static final float MAX_TURN = 12.0F;
    /** Speed samples (blocks/tick), about 2 seconds. */
    private static final int SPEED_SAMPLES = 40;

    private final String reason;
    private final PathingConfig config;
    private Events events = new Events() {
        @Override
        public void onPathStarted() {
        }

        @Override
        public void onCalcFailed() {
        }

        @Override
        public void onAtGoal() {
        }

        @Override
        public void onCancelledExternally() {
        }
    };
    private @Nullable GoalSpec goal;
    private boolean paused;
    private boolean walking;
    private @Nullable String stopReason;
    private final Deque<Double> speeds = new ArrayDeque<>();
    private @Nullable Vec3 lastPosition;

    /** False in Jello Legit: the arrow only, whatever {@code guideAutoWalk} says. */
    private final boolean allowAutoWalk;

    public FallbackPathing(String reason, PathingConfig config) {
        this(reason, config, true);
    }

    public FallbackPathing(String reason, PathingConfig config, boolean allowAutoWalk) {
        this.reason = reason;
        this.config = config;
        this.allowAutoWalk = allowAutoWalk;
    }

    @Override
    public boolean isAvailable() {
        return false;
    }

    @Override
    public String name() {
        return JelloText.t("pathing.router.guide", "Guide");
    }

    @Override
    public String unavailableReason() {
        return this.reason;
    }

    @Override
    public void setEvents(Events events) {
        this.events = events;
    }

    /** Why auto-walk stopped short ("Drop ahead"), for the status message; null when it did not. */
    @Override
    public @Nullable String stopReason() {
        return this.stopReason;
    }

    @Override
    public void pathTo(GoalSpec goal, boolean walkOnly) {
        this.goal = goal;
        this.stopReason = null;
        this.walking = this.allowAutoWalk && this.config.guideAutoWalk();
        this.events.onPathStarted();
    }

    @Override
    public boolean pathToBlock(Block block) {
        return false;
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        this.sampleSpeed(player.position());
        if (this.goal == null) {
            return;
        }
        if (this.goal.isReached(player.blockPosition()) || this.goal.distanceFrom(player.position()) < 1.5) {
            this.releaseKeys();
            this.walking = false;
            this.events.onAtGoal();
            return;
        }
        if (!this.walking || this.paused) {
            return;
        }
        String hazard = this.hazardAhead(player);
        if (hazard != null) {
            this.stopReason = hazard;
            this.walking = false;
            this.releaseKeys();
            this.events.onCalcFailed();
            return;
        }
        this.steer(player);
    }

    private void steer(LocalPlayer player) {
        Minecraft mc = Minecraft.getInstance();
        BlockPos target = this.goal.pos();
        double dx = target.getX() + 0.5 - player.getX();
        double dz = target.getZ() + 0.5 - player.getZ();
        float wanted = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
        float delta = Mth.wrapDegrees(wanted - player.getYRot());
        player.setYRot(player.getYRot() + MthCompat.clamp(delta, -MAX_TURN, MAX_TURN));
        mc.options.keyUp.setDown(true);
        mc.options.keySprint.setDown(true);
        // Single steps: jump when blocked by exactly one block (hazardAhead already rejected taller walls).
        boolean jump = player.horizontalCollision && player.onGround();
        mc.options.keyJump.setDown(jump);
    }

    /** Null when safe to keep walking, else a short reason. Looks one and two blocks ahead along the facing. */
    private @Nullable String hazardAhead(LocalPlayer player) {
        Level level = player.level();
        Direction facing = Direction.fromYRot(player.getYRot());
        BlockPos feet = player.blockPosition();
        for (int step = 1; step <= 2; step++) {
            BlockPos ahead = feet.relative(facing, step);
            if (isDanger(level.getBlockState(ahead)) || isDanger(level.getBlockState(ahead.below()))) {
                return JelloText.t("pathing.goto.liquid", "Liquid or fire ahead");
            }
            boolean wall1 = !level.getBlockState(ahead).getCollisionShape(level, ahead).isEmpty();
            boolean wall2 = !level.getBlockState(ahead.above()).getCollisionShape(level, ahead.above()).isEmpty();
            if (step == 1 && wall1 && wall2) {
                return JelloText.t("pathing.goto.wall", "Wall ahead");
            }
            if (!wall1) {
                int drop = 0;
                BlockPos below = ahead.below();
                while (drop <= MAX_SAFE_DROP && level.getBlockState(below).getCollisionShape(level, below).isEmpty()
                        && below.getY() > level.getMinY()) {
                    if (isDanger(level.getBlockState(below))) {
                        return JelloText.t("pathing.goto.liquid", "Liquid or fire ahead");
                    }
                    drop++;
                    below = below.below();
                }
                if (drop > MAX_SAFE_DROP) {
                    return JelloText.t("pathing.goto.drop", "Drop ahead");
                }
            }
        }
        return null;
    }

    private static boolean isDanger(BlockState state) {
        return state.getBlock() instanceof BaseFireBlock || !state.getFluidState().isEmpty();
    }

    private void sampleSpeed(Vec3 position) {
        if (this.lastPosition != null) {
            double dx = position.x - this.lastPosition.x;
            double dz = position.z - this.lastPosition.z;
            this.speeds.addLast(Math.sqrt(dx * dx + dz * dz));
            if (this.speeds.size() > SPEED_SAMPLES) {
                this.speeds.removeFirst();
            }
        }
        this.lastPosition = position;
    }

    private void releaseKeys() {
        Minecraft mc = Minecraft.getInstance();
        mc.options.keyUp.setDown(false);
        mc.options.keySprint.setDown(false);
        mc.options.keyJump.setDown(false);
    }

    @Override
    public boolean isBusy() {
        return this.goal != null;
    }

    @Override
    public boolean isCalculating() {
        return false;
    }

    @Override
    public void cancel() {
        if (this.walking) {
            this.releaseKeys();
        }
        this.walking = false;
        this.goal = null;
    }

    @Override
    public void forceCancel() {
        this.cancel();
    }

    @Override
    public void setPaused(boolean paused) {
        if (paused && this.walking) {
            this.releaseKeys();
        }
        this.paused = paused;
    }

    @Override
    public String processName() {
        return this.goal == null ? "" : this.walking ? "Guide (auto-walk)" : "Guide";
    }

    /** From the average horizontal speed of the last ~2 s; -1 while standing still. */
    @Override
    public double etaTicks() {
        Minecraft mc = Minecraft.getInstance();
        if (this.goal == null || mc.player == null || this.speeds.isEmpty()) {
            return -1;
        }
        double average = this.speeds.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        return average < 0.02 ? -1 : this.goal.distanceFrom(mc.player.position()) / average;
    }

    @Override
    public double segmentTicks() {
        return -1;
    }

    @Override
    public int pathLength() {
        return 0;
    }

    @Override
    public int pathIndex() {
        return 0;
    }

    @Override
    public List<BlockPos> currentPath() {
        return List.of();
    }

    @Override
    public List<BlockPos> knownPortals(BlockPos center, int radius) {
        return List.of();
    }

    @Override
    public boolean mine(List<Block> blocks, int quantity) {
        return false;
    }

    @Override
    public boolean follow(Predicate<Entity> target) {
        return false;
    }

    @Override
    public boolean explore() {
        return false;
    }

    @Override
    public boolean farm(int range) {
        return false;
    }

    @Override
    public boolean clearArea(BlockPos a, BlockPos b) {
        return false;
    }

    @Override
    public boolean executeCommand(String command) {
        return false;
    }

    @Override
    public List<String> tabComplete(String partialCommand) {
        return List.of();
    }

    @Override
    public @Nullable PathingSettings settings() {
        return null;
    }

    @Override
    public void setOwnRendering(boolean ownRendering) {
    }
}
