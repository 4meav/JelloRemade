package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import java.util.Random;
import java.util.function.IntBinaryOperator;

/**
 * Flies a {@link FlightPilot} over made-up terrain with vanilla's maths: the glide and rocket from {@link GlideModel},
 * a jump, falling, the fall distance clamp while gliding, fall damage, and wall damage when a glide hits the side of
 * the ground. Chunks count as loaded within {@link #loadRadius} of where the player was {@link #loadLag} ticks ago.
 */
final class FlightSim implements TerrainView {
    /** Ground height (feet) per column; {@link TerrainView#VOID} for no ground. */
    final IntBinaryOperator ground;
    /** Columns whose top is a hazard (lava). */
    IntBinaryOperator hazard = (x, z) -> 0;
    /** Columns whose top is leaves. */
    IntBinaryOperator leaves = (x, z) -> 0;
    /** Columns whose top is water. */
    IntBinaryOperator water = (x, z) -> 0;
    int loadRadius = 192;
    int loadLag = 0;

    double x;
    double y;
    double z;
    double vx;
    double vy;
    double vz;
    float yaw;
    float pitch;
    boolean onGround;
    boolean gliding;
    int rocketTicks;
    int rockets;
    int uses = 400;
    double fallDistance;
    double damage;
    double wallDamage;
    double touchdownSink;
    boolean inWater;
    int ticks;
    int heldTicks;
    double lowestClearance = Double.MAX_VALUE;
    private boolean wasJump;
    private int glideTicks;
    private final double[] trailX = new double[4096];
    private final double[] trailZ = new double[4096];
    private final Random random = new Random(7);

    FlightSim(IntBinaryOperator ground) {
        this.ground = ground;
    }

    FlightSim at(double x, double z) {
        this.x = x;
        this.z = z;
        int g = this.ground.applyAsInt((int) Math.floor(x), (int) Math.floor(z));
        this.y = g;
        this.onGround = true;
        this.trailX[0] = x;
        this.trailZ[0] = z;
        return this;
    }

    FlightSim gliding(double x, double y, double z, double speed) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.vz = speed;
        this.gliding = true;
        this.onGround = false;
        this.trailX[0] = x;
        this.trailZ[0] = z;
        return this;
    }

    @Override
    public int ground(int x, int z) {
        // trail[k] is where the player was after k steps
        boolean lagging = this.loadLag > 0 && this.ticks > this.loadLag;
        int index = (this.ticks - this.loadLag) % this.trailX.length;
        double px = lagging ? this.trailX[index] : this.loadLag > 0 ? this.trailX[0] : this.x;
        double pz = lagging ? this.trailZ[index] : this.loadLag > 0 ? this.trailZ[0] : this.z;
        double dx = x - px;
        double dz = z - pz;
        if (dx * dx + dz * dz > (double) this.loadRadius * this.loadRadius) {
            return UNKNOWN;
        }
        return this.ground.applyAsInt(x, z);
    }

    @Override
    public Surface surface(int x, int z) {
        int g = this.ground(x, z);
        if (g == UNKNOWN || g == VOID) {
            return Surface.NONE;
        }
        if (this.hazard.applyAsInt(x, z) != 0) {
            return Surface.HAZARD;
        }
        if (this.leaves.applyAsInt(x, z) != 0) {
            return Surface.LEAVES;
        }
        return this.water.applyAsInt(x, z) != 0 ? Surface.WATER : Surface.SOLID;
    }

    FlightPilot.Input input() {
        return new FlightPilot.Input(this.x, this.y, this.z, this.vx, this.vy, this.vz, this.yaw, this.pitch, this.onGround,
                this.gliding, this.inWater, this.rocketTicks > 0, this.rockets, this.uses - 1);
    }

    /** Runs the pilot until it is done or {@code maxTicks} pass. */
    FlightSim fly(FlightPilot pilot, int maxTicks) {
        while (this.ticks < maxTicks && pilot.phase() != FlightPilot.Phase.DONE) {
            this.step(pilot.tick(this.input(), this));
            if (pilot.phase() == FlightPilot.Phase.HOLD) {
                this.heldTicks++;
            }
        }
        return this;
    }

    void step(FlightPilot.Output out) {
        this.trailX[this.ticks % this.trailX.length] = this.x;
        this.trailZ[this.ticks % this.trailZ.length] = this.z;
        this.ticks++;
        this.yaw = out.yaw();
        this.pitch = out.pitch();
        if (out.jump() && !this.wasJump) {
            if (this.onGround) {
                this.vy = 0.42;
                this.onGround = false;
            } else if (!this.gliding && this.uses > 1) {
                this.gliding = true;
            }
        }
        this.wasJump = out.jump();
        if (out.fireRocket() && this.gliding && this.rockets > 0) {
            this.rockets--;
            this.rocketTicks = 10 + this.random.nextInt(6) + this.random.nextInt(7);
        }

        GlideModel.Motion v = new GlideModel.Motion(this.vx, this.vy, this.vz);
        double lastSpeed = v.horizontal();
        if (this.gliding) {
            if (this.rocketTicks > 0) {
                v = GlideModel.rocket(v, this.yaw, this.pitch);
                this.rocketTicks--;
            }
            v = GlideModel.glide(v, this.yaw, this.pitch);
            if (++this.glideTicks % 20 == 0) {
                this.uses--;
                if (this.uses <= 1) {
                    this.gliding = false;
                }
            }
            if (v.y() > -GlideModel.SAFE_SINK && this.fallDistance > 1.0) {
                this.fallDistance = 1.0;
            }
        } else if (!this.onGround) {
            this.rocketTicks = 0;
            v = new GlideModel.Motion(v.x() * 0.91, (v.y() - 0.08) * 0.98, v.z() * 0.91);
        } else {
            v = new GlideModel.Motion(v.x() * 0.546, 0.0, v.z() * 0.546);
        }
        this.vx = v.x();
        this.vy = v.y();
        this.vz = v.z();

        // vanilla moves the larger horizontal axis first and stops each axis on its own at the side of the ground
        double nx = this.x;
        double nz = this.z;
        boolean hit = false;
        boolean xFirst = Math.abs(this.vx) >= Math.abs(this.vz);
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 0 == xFirst) {
                if (this.blocks(nx + this.vx, nz)) {
                    this.vx = 0.0;
                    hit = true;
                } else {
                    nx += this.vx;
                }
            } else if (this.blocks(nx, nz + this.vz)) {
                this.vz = 0.0;
                hit = true;
            } else {
                nz += this.vz;
            }
        }
        if (hit && this.gliding) {
            this.wallDamage += Math.max(0.0, (lastSpeed - Math.hypot(this.vx, this.vz)) * 10.0 - 3.0);
        }
        double ny = this.y + this.vy;
        if (this.vy < 0.0) {
            this.fallDistance -= this.vy;
        }
        int under = this.ground.applyAsInt((int) Math.floor(nx), (int) Math.floor(nz));
        this.x = nx;
        this.z = nz;
        if (TerrainView.known(under)) {
            this.lowestClearance = Math.min(this.lowestClearance, this.gliding ? ny - under : Double.MAX_VALUE);
        }
        if (TerrainView.known(under) && ny <= under && !this.onGround) {
            this.y = under;
            this.touchdownSink = -this.vy;
            boolean water = this.water.applyAsInt((int) Math.floor(nx), (int) Math.floor(nz)) != 0;
            if (!water) {
                this.damage += Math.max(0.0, Math.ceil(this.fallDistance - 3.0));
            }
            this.inWater = water;
            this.fallDistance = 0.0;
            this.onGround = !water;
            this.gliding = false;
            this.vy = 0.0;
        } else if (!this.onGround) {
            this.y = ny;
        }
        if (this.y < -64.0) {
            // fell into the void
            this.damage += 1000.0;
            this.onGround = true;
        }
    }

    private boolean blocks(double x, double z) {
        int g = this.ground.applyAsInt((int) Math.floor(x), (int) Math.floor(z));
        return TerrainView.known(g) && g > this.y + 0.6;
    }

    double distanceTo(double tx, double tz) {
        return Math.hypot(tx - this.x, tz - this.z);
    }

    /** A cheap, fixed hash for scattered trees. */
    static int hash(int x, int z) {
        int h = x * 73856093 ^ z * 19349663;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        return h ^ h >>> 15;
    }
}
