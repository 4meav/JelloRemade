package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.world.Nav;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * One crossing by boat (CR-B5-AI-BOATS): puts the boat on the water, gets in, rows along the planned cells, gets out at
 * the bank and takes the boat along. Keys, looks and clicks only, as a player does it. Started in a boat it begins with
 * rowing; without cells it only gets out, or picks up the boat it left. When the boat can't be placed, breaks or gets
 * stuck it fails, and the trip swims. Only a boat Jello AI placed is broken. Client thread only.
 */
final class BoatRide {
    enum State {
        RUNNING, DONE,
        /** No way by boat: {@link Executor.Problem#BOAT}. */
        FAILED
    }

    private enum Step {
        PLACE, BOARD, ROW, OUT, BREAK, COLLECT
    }

    /** A boat this near is worth going back for. */
    static final double NEAR = 5;
    /** Where the boat goes into the water: this far from the player, so it is clear of the bank and within reach. */
    private static final double PLACE_NEAR = 1.15;
    private static final double PLACE_FAR = 2.9;
    private static final double REACH = 4.3;
    private static final double BOARD_FROM = 3.5;
    /** Beside the way, when another boat floats on it. */
    private static final double[] ASIDE = {0, 1.6, -1.6};
    /** Half a boat, and a little. */
    private static final double HALF = 0.72;
    /** Ticks one step may take. */
    private static final int PLACE_TICKS = 100;
    private static final int BOARD_TICKS = 60;
    private static final int OUT_TICKS = 60;
    private static final int BREAK_TICKS = 140;
    private static final int COLLECT_TICKS = 100;
    /** Rowing without getting closer. */
    private static final int STUCK_TICKS = 80;
    private static final int TRIES = 3;
    /** Cells looked ahead for the farthest one in a straight line over open water. */
    private static final int AHEAD = 24;

    private final Executor ai;
    private final List<PathStep> steps;
    private final int from;
    private final int to;
    private final boolean legit;
    private final Helm helm;
    private final Intent intent = new Intent();
    /** The hotbar slot held before the crossing. */
    private final int slot;

    private Step step;
    private int ticks;
    private int tries;
    private int wait;
    private int at;
    private double best = Double.MAX_VALUE;
    private int idle;
    private float lastYaw = Float.NaN;
    private @Nullable Vec3 where;
    private boolean armed;
    private boolean failing;
    /** Where the last click put the boat, and the boats that were there before it: never Jello AI's. */
    private @Nullable Vec3 clicked;
    private final IntOpenHashSet before = new IntOpenHashSet();

    /** @param from first step by boat, {@code to} the one after the last; the same to only get out or pick the boat up */
    BoatRide(Executor ai, List<PathStep> steps, int from, int to, boolean legit, LocalPlayer player) {
        this.ai = ai;
        this.steps = steps;
        this.from = from;
        this.to = to;
        this.at = from;
        this.legit = legit;
        this.helm = new Helm(legit);
        this.slot = player.getInventory().getSelectedSlot();
        boolean in = boat(player) != null;
        this.step = from < to ? in ? Step.ROW : Step.PLACE : in ? Step.OUT : Step.BREAK;
    }

    /** The boat {@code player} steers, or null. */
    static @Nullable AbstractBoat boat(LocalPlayer player) {
        return player.getVehicle() instanceof AbstractBoat boat && boat.getControllingPassenger() == player ? boat : null;
    }

    /** The step the boat is at. */
    int at() {
        return this.at;
    }

    /** On the way over water, not only getting out or fetching the boat. */
    boolean crossing() {
        return this.from < this.to && !this.failing;
    }

    State tick(Minecraft mc, LocalPlayer player, ClientLevel level) {
        this.intent.clear();
        this.ticks++;
        return switch (this.step) {
            case PLACE -> this.place(mc, player, level);
            case BOARD -> this.board(mc, player);
            case ROW -> this.row(player);
            case OUT -> this.out(player);
            case BREAK -> this.breakBoat(mc, player);
            case COLLECT -> this.collect(player, level);
        };
    }

    private State next(Step step) {
        this.step = step;
        this.ticks = 0;
        this.wait = 0;
        return State.RUNNING;
    }

    /** No crossing after all: out of the boat first, and the boat comes along. */
    private State giveUp(LocalPlayer player) {
        this.failing = true;
        if (player.isPassenger()) {
            return this.next(Step.OUT);
        }
        return this.ai.ownBoat() != null ? this.next(Step.BREAK) : this.where != null ? this.next(Step.COLLECT) : this.done(player);
    }

    private State done(LocalPlayer player) {
        player.getInventory().setSelectedSlot(this.slot);
        if (this.failing) {
            return State.FAILED;
        }
        this.at = this.to;
        return State.DONE;
    }

    // ---- in ----

    private State place(Minecraft mc, LocalPlayer player, ClientLevel level) {
        AbstractBoat own = this.ai.ownBoat();
        if (own != null && own.getPassengers().isEmpty() && own.distanceTo(player) < BOARD_FROM) {
            return this.next(Step.BOARD);
        }
        List<PlacedBoat.Afloat> there = afloat(level, player);
        if (this.clicked != null) {
            int id = PlacedBoat.find(this.before, there, this.clicked.x, this.clicked.y, this.clicked.z);
            if (id >= 0 && level.getEntity(id) instanceof AbstractBoat placed) {
                this.ai.ownBoat(placed);
                return this.next(Step.BOARD);
            }
            if (this.wait > 0) {
                // The server's boat takes a moment to show up.
                this.wait--;
                this.look(player, this.clicked);
                return State.RUNNING;
            }
        }
        Vec3 spot = this.spot(player, there);
        if (spot == null || this.ticks > PLACE_TICKS) {
            return this.giveUp(player);
        }
        int boat = ToolPicker.boat(player.getInventory(), this.legit);
        if (boat < 0) {
            return this.giveUp(player);
        }
        if (!this.ai.select(player.getInventory(), boat)) {
            this.ai.input().release();
            return State.RUNNING;
        }
        if (this.look(player, spot) && !player.isUnderWater() && player.getMainHandItem().is(ItemTags.BOATS)
                && !(mc.hitResult instanceof EntityHitResult)) {
            if (++this.tries > TRIES) {
                return this.giveUp(player);
            }
            for (PlacedBoat.Afloat b : there) {
                this.before.add(b.id());
            }
            this.clicked = spot;
            if (mc.gameMode.useItem(player, InteractionHand.MAIN_HAND).consumesAction()) {
                Executor.swing(player, false);
            }
            this.wait = 12;
        }
        return State.RUNNING;
    }

    /** Water on the way (or beside it) where the boat fits, near enough to click and far enough from the bank. */
    private @Nullable Vec3 spot(LocalPlayer player, List<PlacedBoat.Afloat> there) {
        for (double aside : ASIDE) {
            Vec3 spot = this.spot(player, there, aside);
            if (spot != null) {
                return spot;
            }
        }
        return null;
    }

    private @Nullable Vec3 spot(LocalPlayer player, List<PlacedBoat.Afloat> there, double aside) {
        Vec3 eye = player.getEyePosition();
        Vec3 last = null;
        for (int i = this.from; i < Math.min(this.to, this.from + 6); i++) {
            long cell = this.steps.get(i).to();
            Vec3 here = new Vec3(Pos.x(cell) + 0.5, Pos.y(cell) + 0.88, Pos.z(cell) + 0.5);
            for (int k = last == null ? 2 : 1; k <= 2; k++) {
                Vec3 p = last == null ? here : last.lerp(here, k / 2.0);
                if (aside != 0) {
                    Vec3 way = new Vec3(p.x - player.getX(), 0, p.z - player.getZ()).normalize();
                    p = p.add(-way.z * aside, 0, way.x * aside);
                }
                double d = Math.hypot(p.x - player.getX(), p.z - player.getZ());
                if (d >= PLACE_NEAR && d <= PLACE_FAR && p.distanceTo(eye) <= REACH && this.fits(p.x, Pos.y(cell), p.z)
                        && !PlacedBoat.taken(there, p.x, p.y, p.z)) {
                    return p;
                }
            }
            last = here;
        }
        return null;
    }

    /** A boat floats at (x, z) without touching a bank. */
    private boolean fits(double px, int y, double pz) {
        for (int cx = -1; cx <= 1; cx++) {
            for (int cz = -1; cz <= 1; cz++) {
                int x = (int) Math.floor(px + cx * HALF);
                int z = (int) Math.floor(pz + cz * HALF);
                if (!Nav.has(this.ai.live().entry(x, y, z), Nav.F_WATER) || !Nav.passable(this.ai.live().entry(x, y + 1, z), false)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static List<PlacedBoat.Afloat> afloat(ClientLevel level, LocalPlayer player) {
        List<PlacedBoat.Afloat> out = new ArrayList<>();
        for (AbstractBoat b : level.getEntitiesOfClass(AbstractBoat.class, player.getBoundingBox().inflate(8))) {
            if (b.isAlive()) {
                out.add(new PlacedBoat.Afloat(b.getId(), b.getX(), b.getY(), b.getZ(), b.getPassengers().isEmpty()));
            }
        }
        return out;
    }

    private State board(Minecraft mc, LocalPlayer player) {
        if (boat(player) != null) {
            return this.next(Step.ROW);
        }
        AbstractBoat boat = this.ai.ownBoat();
        if (boat == null || this.ticks > BOARD_TICKS) {
            return this.giveUp(player);
        }
        this.where = boat.position();
        boolean aimed = this.look(player, boat.getBoundingBox().getCenter());
        if (this.wait > 0) {
            this.wait--;
        } else if (aimed && mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == boat) {
            if (mc.gameMode.interact(player, boat, hit, InteractionHand.MAIN_HAND).consumesAction()) {
                Executor.swing(player, false);
            }
            this.wait = 10;
        }
        return State.RUNNING;
    }

    // ---- across ----

    private State row(LocalPlayer player) {
        AbstractBoat boat = boat(player);
        if (boat == null) {
            return this.giveUp(player);
        }
        this.where = boat.position();
        double x = boat.getX();
        double z = boat.getZ();
        int before = this.at;
        this.at = this.nearest(x, z);
        long last = this.steps.get(this.to - 1).to();
        double rest = flat(last, x, z);
        double speed = Math.hypot(boat.getDeltaMovement().x, boat.getDeltaMovement().z);
        if (rest < 0.8 || rest < 3 && this.to < this.steps.size() && (boat.horizontalCollision || this.idle > 15 && speed < 0.03)) {
            // A way that ends on the water (the next part of a long trip, or the goal itself): stay in.
            return this.to >= this.steps.size() ? this.done(player) : this.next(Step.OUT);
        }
        if (this.at > before || rest < this.best - 0.1) {
            this.best = rest;
            this.idle = 0;
        } else if (++this.idle > STUCK_TICKS) {
            return this.giveUp(player);
        }
        long aim = this.ahead(x, Pos.y(last), z);
        float want = Aim.yaw(Pos.x(aim) + 0.5 - x, Pos.z(aim) + 0.5 - z);
        float yaw = boat.getYRot();
        double spin = Float.isNaN(this.lastYaw) ? 0 : Aim.wrap(yaw - this.lastYaw);
        this.lastYaw = yaw;
        this.helm.tick(Aim.wrap(want - yaw), spin);
        this.ai.turner().turn(player.getYRot(), player.getXRot(), want, 10);
        this.ai.input().row(player, this.ai.turner().yaw(), this.ai.turner().pitch(), this.helm.row(), this.helm.left(), this.helm.right());
        return State.RUNNING;
    }

    /** The step whose end is nearest, from the one it was at on. */
    private int nearest(double x, double z) {
        int best = this.at;
        double nearest = Double.MAX_VALUE;
        for (int i = this.at; i < Math.min(this.to, this.at + 16); i++) {
            double d = flat(this.steps.get(i).to(), x, z);
            if (d < nearest) {
                best = i;
                nearest = d;
            }
        }
        return best;
    }

    /** The farthest cell ahead with nothing but open water in between; the next one when the way bends at once. */
    private long ahead(double x, int y, double z) {
        int next = Math.min(this.at + 1, this.to - 1);
        for (int i = Math.min(this.to - 1, this.at + AHEAD); i > next; i--) {
            long cell = this.steps.get(i).to();
            if (this.clear(x, y, z, Pos.x(cell) + 0.5, Pos.z(cell) + 0.5)) {
                return cell;
            }
        }
        return this.steps.get(next).to();
    }

    private boolean clear(double x, int y, double z, double tx, double tz) {
        double length = Math.hypot(tx - x, tz - z);
        // The last block may be narrower: that is the bank it gets out at.
        for (double d = 0.5; d < length - 1; d += 0.5) {
            if (!this.fits(x + (tx - x) * d / length, y, z + (tz - z) * d / length)) {
                return false;
            }
        }
        return true;
    }

    // ---- out ----

    private State out(LocalPlayer player) {
        AbstractBoat boat = boat(player);
        if (boat == null) {
            return this.next(Step.BREAK);
        }
        if (this.ticks > OUT_TICKS) {
            this.failing = true;
            return this.done(player);
        }
        this.where = boat.position();
        // Out on the side it looks at: the way on.
        float yaw = player.getYRot();
        int on = this.failing ? this.at : this.to;
        if (on < this.steps.size()) {
            long way = this.steps.get(on).to();
            yaw = Aim.yaw(Pos.x(way) + 0.5 - boat.getX(), Pos.z(way) + 0.5 - boat.getZ());
        }
        this.ai.turner().turn(player.getYRot(), player.getXRot(), yaw, 20);
        this.intent.sneak = Math.abs(Aim.wrap(yaw - player.getYRot())) < 15 || this.ticks > 30;
        this.ai.input().drive(player, this.intent, this.ai.turner().yaw(), this.ai.turner().pitch());
        return State.RUNNING;
    }

    private State breakBoat(Minecraft mc, LocalPlayer player) {
        AbstractBoat boat = this.ai.ownBoat();
        if (boat == null) {
            // Broken now, or never ours: somebody else's boat stays where it is.
            return this.armed ? this.next(Step.COLLECT) : this.done(player);
        }
        if (this.ticks > BREAK_TICKS || !boat.getPassengers().isEmpty() || boat.distanceTo(player) > NEAR + 1) {
            this.ai.ownBoat(null);
            return this.done(player);
        }
        if (!this.armed) {
            this.armed = true;
            player.getInventory().setSelectedSlot(Fighter.weapon(player, 4, 0, true));
        }
        this.where = boat.position();
        Vec3 middle = boat.getBoundingBox().getCenter();
        if (player.getEyePosition().distanceTo(middle) > 2.8) {
            this.intent.moveYaw = Aim.yaw(middle.x - player.getX(), middle.z - player.getZ());
        }
        if (this.look(player, middle) && mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == boat
                && player.getAttackStrengthScale(0.5f) >= Fighter.CHARGED) {
            mc.gameMode.attack(player, boat);
            Executor.swing(player, true);
        }
        return State.RUNNING;
    }

    /** Walks or swims onto the boat's item; leaves it after a while. */
    private State collect(LocalPlayer player, ClientLevel level) {
        ItemEntity item = null;
        if (this.where != null) {
            for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(this.where, 8, 6, 8))) {
                if (e.isAlive() && e.getItem().is(ItemTags.BOATS)) {
                    item = e;
                }
            }
        }
        if (this.ticks > COLLECT_TICKS || item == null && this.ticks > 15) {
            return this.done(player);
        }
        float yaw = player.getYRot();
        if (item != null) {
            double dx = item.getX() - player.getX();
            double dz = item.getZ() - player.getZ();
            if (dx * dx + dz * dz > 0.1) {
                yaw = Aim.yaw(dx, dz);
                this.intent.moveYaw = yaw;
            }
        }
        this.intent.jump = player.isInWater();
        this.ai.turner().turn(player.getYRot(), player.getXRot(), yaw, 25);
        this.ai.input().drive(player, this.intent, this.ai.turner().yaw(), this.ai.turner().pitch());
        return State.RUNNING;
    }

    /** Turns to {@code p}, moving where the intent says; true once it points there. */
    private boolean look(LocalPlayer player, Vec3 p) {
        Vec3 eye = player.getEyePosition();
        float yaw = Aim.yaw(p.x - eye.x, p.z - eye.z);
        float pitch = Aim.pitch(p.x - eye.x, p.y - eye.y, p.z - eye.z);
        boolean aimed = Aim.off(player.getYRot(), player.getXRot(), yaw, pitch) < Executor.AIMED;
        this.ai.turner().turn(player.getYRot(), player.getXRot(), yaw, pitch);
        // Afloat while swimming.
        this.intent.jump = player.isInWater();
        this.ai.input().drive(player, this.intent, this.ai.turner().yaw(), this.ai.turner().pitch());
        return aimed;
    }

    private static double flat(long cell, double x, double z) {
        return Math.hypot(Pos.x(cell) + 0.5 - x, Pos.z(cell) + 0.5 - z);
    }
}
