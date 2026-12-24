package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.world.Nav;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * One long drop landed in water (CR-B5-AI-BUCKET): takes a water bucket in hand, sneaks to the edge, steps off, pours the
 * water on the landing block once it is in reach, and scoops it up again. Keys, looks and clicks only. From the step off
 * the edge until the water is back in the bucket nothing else drives the player ({@link #committed()}): a job paused in
 * mid-air still lands. Client thread only.
 */
final class BucketFall {
    enum State {
        RUNNING, DONE,
        /** Never stepped off: the way or the bucket is gone. */
        FAILED
    }

    private enum Step {
        HOLD, EDGE, FALL, SCOOP
    }

    /** Ticks to get the bucket and stand at the edge. */
    private static final int READY_TICKS = 120;
    private static final int FALL_TICKS = 200;
    private static final int SCOOP_TICKS = 60;
    /** From the middle of the block to its edge, sneaking: from here a step without sneaking goes over. */
    private static final double EDGE = 0.7;
    /** How far a push carries on: in the air, and on the ground or in water. */
    private static final double AIR_COAST = 10;
    private static final double COAST = 3;
    private static final double MIDDLE = 0.12;

    private final Executor ai;
    final PathStep step;
    final LocalPlayer player;
    private final int slot;
    private final BlockPos water;
    private final double x;
    private final double z;
    private final Intent intent = new Intent();
    private Step now = Step.HOLD;
    private int ticks;
    private int wait;
    private float health;
    private boolean poured;
    private boolean hurt;

    BucketFall(Executor ai, PathStep step, LocalPlayer player) {
        this.ai = ai;
        this.step = step;
        this.player = player;
        this.slot = player.getInventory().getSelectedSlot();
        this.water = new BlockPos(Pos.x(step.to()), Pos.y(step.to()), Pos.z(step.to()));
        this.x = this.water.getX() + 0.5;
        this.z = this.water.getZ() + 0.5;
    }

    /** Over the edge, or down and fetching the water back. */
    boolean committed() {
        return this.now == Step.FALL || this.now == Step.SCOOP;
    }

    /** The fall hurt, or no water was poured: this doesn't work here. */
    boolean hurt() {
        return this.hurt;
    }

    State tick(Minecraft mc) {
        this.intent.clear();
        this.ticks++;
        return switch (this.now) {
            case HOLD, EDGE -> this.ready();
            case FALL -> this.fall(mc);
            case SCOOP -> this.scoop(mc);
        };
    }

    private void next(Step step) {
        this.now = step;
        this.ticks = 0;
        this.wait = 0;
    }

    private State done() {
        this.player.getInventory().setSelectedSlot(this.slot);
        return State.DONE;
    }

    /** Bucket in hand, looking down, up to the edge. */
    private State ready() {
        int bucket = ToolPicker.waterBucket(this.player.getInventory(), false);
        if (this.ticks > READY_TICKS || bucket < 0 || !this.clear()) {
            this.player.getInventory().setSelectedSlot(this.slot);
            return State.FAILED;
        }
        if (this.now == Step.HOLD) {
            if (!this.ai.select(this.player.getInventory(), bucket)) {
                this.ai.input().release();
                return State.RUNNING;
            }
            this.now = Step.EDGE;
        }
        double fx = Pos.x(this.step.from()) + 0.5;
        double fz = Pos.z(this.step.from()) + 0.5;
        double dx = this.x - fx;
        double dz = this.z - fz;
        double along = (this.player.getX() - fx) * dx + (this.player.getZ() - fz) * dz;
        double aside = Math.abs((this.player.getX() - fx) * dz - (this.player.getZ() - fz) * dx);
        this.intent.lookYaw = Aim.yaw(dx, dz);
        this.intent.lookPitch = 90;
        this.intent.sneak = true;
        boolean aimed = Aim.off(this.player.getYRot(), this.player.getXRot(), this.intent.lookYaw, 90) < Executor.AIMED;
        if (aside > 0.15) {
            // In line with the landing block first.
            this.intent.moveYaw = Aim.yaw(fx + dx * Math.min(along, 0.3) - this.player.getX(), fz + dz * Math.min(along, 0.3) - this.player.getZ());
        } else if (along < EDGE || aimed) {
            this.intent.moveYaw = Aim.yaw(dx, dz);
            if (along >= EDGE && this.player.onGround()) {
                this.intent.sneak = false;
                this.health = this.player.getHealth();
                this.next(Step.FALL);
            }
        }
        this.drive();
        return State.RUNNING;
    }

    /** The way down is open and the landing block still holds water on top. */
    private boolean clear() {
        McProbe live = this.ai.live();
        int bx = this.water.getX();
        int bz = this.water.getZ();
        if (live.entry(bx, this.water.getY(), bz) != Nav.AIR || !Nav.holdsWater(live.entry(bx, this.water.getY() - 1, bz))) {
            return false;
        }
        for (int y = this.water.getY() + 1; y <= Pos.y(this.step.from()) + 1; y++) {
            int e = live.entry(bx, y, bz);
            if (!Nav.passable(e, false) || Nav.liquid(e)) {
                return false;
            }
        }
        return true;
    }

    private State fall(Minecraft mc) {
        double above = this.player.getY() - this.water.getY();
        this.intent.lookYaw = this.player.getYRot();
        this.intent.lookPitch = 90;
        if (this.player.onGround() && Math.abs(this.player.getY() - Pos.y(this.step.from())) < 0.6) {
            // Still on top.
            if (this.ticks > 20) {
                this.next(Step.EDGE);
                this.ticks = READY_TICKS / 2;
                return State.RUNNING;
            }
            this.intent.moveYaw = Aim.yaw(this.x - this.player.getX(), this.z - this.player.getZ());
            this.drive();
            return State.RUNNING;
        }
        this.middle(this.player.onGround() ? COAST : AIR_COAST);
        this.drive();
        if (!this.poured && this.player.getMainHandItem().is(Items.WATER_BUCKET) && this.landingInReach()) {
            mc.gameMode.useItem(this.player, InteractionHand.MAIN_HAND);
            Executor.swing(this.player, false);
            this.poured = this.player.getMainHandItem().is(Items.BUCKET);
        }
        if (this.player.onGround() || this.player.isInWater() && above < 0.6 || this.ticks > FALL_TICKS) {
            this.hurt = !this.poured;
            this.next(Step.SCOOP);
            this.wait = 1;
        }
        return State.RUNNING;
    }

    /** Looking at the top of the landing block, near enough to click. */
    private boolean landingInReach() {
        return this.player.pick(this.player.blockInteractionRange(), 1f, false) instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == Direction.UP
                && hit.getBlockPos().equals(this.water.below());
    }

    private State scoop(Minecraft mc) {
        this.hurt |= this.player.getHealth() < this.health - 0.5f;
        if (!this.player.getMainHandItem().is(Items.BUCKET) && this.wait == 0 || this.ticks > SCOOP_TICKS) {
            return this.done();
        }
        double dx = this.x - this.player.getX();
        double dz = this.z - this.player.getZ();
        double flat = Math.hypot(dx, dz);
        double down = this.player.getEyeY() - this.water.getY() - 0.8;
        this.intent.lookYaw = flat < 0.35 ? this.player.getYRot() : Aim.yaw(dx, dz);
        this.intent.lookPitch = flat < 0.35 ? 90 : (float) Math.toDegrees(Math.atan2(down, flat));
        this.middle(COAST);
        this.drive();
        if (this.wait > 0) {
            this.wait--;
        } else if (Aim.off(this.player.getYRot(), this.player.getXRot(), this.intent.lookYaw, this.intent.lookPitch) < Executor.AIMED) {
            mc.gameMode.useItem(this.player, InteractionHand.MAIN_HAND);
            Executor.swing(this.player, false);
            this.wait = 6;
        }
        return State.RUNNING;
    }

    /** Keys toward the middle of the landing block, counting how far the player drifts on by itself. */
    private void middle(double coast) {
        Vec3 v = this.player.getDeltaMovement();
        double dx = this.x - this.player.getX() - v.x * coast;
        double dz = this.z - this.player.getZ() - v.z * coast;
        if (Math.hypot(dx, dz) > MIDDLE) {
            this.intent.moveYaw = Aim.yaw(dx, dz);
        }
    }

    private void drive() {
        Turner turner = this.ai.turner();
        turner.turn(this.player.getYRot(), this.player.getXRot(), this.intent.lookYaw, this.intent.lookPitch);
        this.ai.input().drive(this.player, this.intent, turner.yaw(), turner.pitch());
    }
}
