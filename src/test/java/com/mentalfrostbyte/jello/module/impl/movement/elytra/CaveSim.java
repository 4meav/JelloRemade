package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.Random;

/**
 * Flies a {@link CavePilot} through a made-up Nether with vanilla's maths ({@link GlideModel}): rock, a lava sea, and
 * chunks that load only within {@link #loadRadius}. Counts the damage of hard touchdowns and walls.
 */
final class CaveSim implements CaveView {
    interface Blocks {
        /** {@link CaveView}'s answers, never UNKNOWN. */
        int at(int x, int y, int z);
    }

    final Blocks blocks;
    int loadRadius = 128;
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
    boolean inLava;
    int rocketTicks;
    private int rocketIn;
    private int burn;
    int rockets = 64;
    int uses = 400;
    double fall;
    double damage;
    double wallDamage;
    int ticks;
    int glideTicks;
    private boolean wasJump;
    private final Random random = new Random(3);

    CaveSim(Blocks blocks) {
        this.blocks = blocks;
    }

    CaveSim standing(int x, int y, int z) {
        this.x = x + 0.5;
        this.y = y;
        this.z = z + 0.5;
        this.onGround = true;
        return this;
    }

    @Override
    public int cell(int x, int y, int z) {
        double cx = (x >> 4) * 16 + 8 - this.x;
        double cz = (z >> 4) * 16 + 8 - this.z;
        return Math.max(Math.abs(cx), Math.abs(cz)) > this.loadRadius ? UNKNOWN : this.blocks.at(x, y, z);
    }

    FlightPilot.Input input() {
        return new FlightPilot.Input(this.x, this.y, this.z, this.vx, this.vy, this.vz, this.yaw, this.pitch, this.onGround,
                this.gliding, this.inLava, this.rocketTicks > 0, this.rockets, this.uses - 1);
    }

    CaveSim fly(FlightPilot pilot, int maxTicks) {
        while (this.ticks < maxTicks && pilot.phase() != FlightPilot.Phase.DONE) {
            this.step(pilot.tick(this.input(), null));
        }
        return this;
    }

    private void step(FlightPilot.Output out) {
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
            this.burn = 20 + this.random.nextInt(6) + this.random.nextInt(7);
            // The server's rocket shows up a tick or two later.
            this.rocketIn = 2 + this.random.nextInt(2);
        }
        if (this.rocketIn > 0 && --this.rocketIn == 0) {
            this.rocketTicks = this.burn;
        }
        GlideModel.Motion v = new GlideModel.Motion(this.vx, this.vy, this.vz);
        double speed = v.horizontal();
        if (this.gliding) {
            if (this.rocketTicks > 0) {
                v = GlideModel.rocket(v, this.yaw, this.pitch);
                this.rocketTicks--;
            }
            v = GlideModel.glide(v, this.yaw, this.pitch);
            if (++this.glideTicks % 20 == 0) {
                this.uses--;
            }
            if (v.y() > -GlideModel.SAFE_SINK && this.fall > 1) {
                this.fall = 1;
            }
        } else if (this.onGround) {
            v = new GlideModel.Motion(v.x() * 0.546, -0.08, v.z() * 0.546);
        } else {
            v = new GlideModel.Motion(v.x() * 0.91, (v.y() - 0.08) * 0.98, v.z() * 0.91);
        }
        double height = this.gliding ? 0.6 : 1.8;
        // Vanilla moves up and down first, then along the longer side, then the shorter; in small steps here.
        double dy = this.move(1, v.y(), height);
        boolean landed = dy != v.y() && v.y() < 0;
        boolean zFirst = Math.abs(v.x()) < Math.abs(v.z());
        double dz = zFirst ? this.move(2, v.z(), height) : 0;
        double dx = this.move(0, v.x(), height);
        dz = zFirst ? dz : this.move(2, v.z(), height);
        if (dy < 0) {
            this.fall -= dy;
        }
        if ((dx != v.x() || dz != v.z()) && this.gliding) {
            this.wallDamage += Math.max(0, (speed - Math.hypot(dx == v.x() ? dx : 0, dz == v.z() ? dz : 0)) * 10 - 3);
        }
        this.vx = dx == v.x() ? dx : 0;
        this.vy = dy == v.y() ? dy : 0;
        this.vz = dz == v.z() ? dz : 0;
        if (landed) {
            this.damage += Math.max(0, Math.ceil(this.fall - 3));
            this.fall = 0;
            this.gliding = false;
        }
        this.onGround = landed;
        this.inLava |= this.blocks.at((int) Math.floor(this.x), (int) Math.floor(this.y), (int) Math.floor(this.z)) == HAZARD;
    }

    private double move(int axis, double by, double height) {
        double done = 0;
        int parts = (int) Math.ceil(Math.abs(by) / 0.05);
        for (int i = 0; i < parts; i++) {
            double step = by / parts;
            double nx = this.x + (axis == 0 ? step : 0);
            double ny = this.y + (axis == 1 ? step : 0);
            double nz = this.z + (axis == 2 ? step : 0);
            if (this.solid(nx, ny, nz, height)) {
                if (axis == 1 && by < 0) {
                    this.y = Math.floor(this.y + 1.0E-6);
                }
                return done == 0 ? 0 : done;
            }
            this.x = nx;
            this.y = ny;
            this.z = nz;
            done += step;
        }
        return by;
    }

    private boolean solid(double x, double y, double z, double height) {
        for (int bx = (int) Math.floor(x - 0.3); bx <= (int) Math.floor(x + 0.3); bx++) {
            for (int bz = (int) Math.floor(z - 0.3); bz <= (int) Math.floor(z + 0.3); bz++) {
                for (int by = (int) Math.floor(y); by <= (int) Math.floor(y + height); by++) {
                    int c = this.blocks.at(bx, by, bz);
                    if (c == FLOOR || c == ROCK) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    double distanceTo(double tx, double tz) {
        return Math.hypot(tx - this.x, tz - this.z);
    }

    // ---- a made-up Nether ----------------------------------------------------------------------------------------

    /** Caverns, pillars, ceilings and ledges over a lava sea at 31, from smooth noise. */
    static Blocks nether(long seed) {
        return nether(seed, 0.12);
    }

    /** {@code open}: how much of it is air; lower is tighter. */
    static Blocks nether(long seed, double open) {
        Blocks made = (x, y, z) -> {
            if (y <= 0 || y >= 127) {
                return ROCK;
            }
            double n = noise(seed, x / 38.0, y / 22.0, z / 38.0) + 0.45 * noise(seed + 9, x / 15.0, y / 10.0, z / 15.0);
            double rock = n - open;
            // Thicker near the roof and the bottom, as the Nether's is.
            rock += y > 108 ? (y - 108) / 12.0 : 0;
            rock += y < 34 ? (34 - y) / 26.0 : 0;
            return rock > 0 ? FLOOR : y <= 31 ? HAZARD : OPEN;
        };
        // Kept by chunk, so the pilot's own time can be told from the noise's.
        Long2ObjectOpenHashMap<byte[]> chunks = new Long2ObjectOpenHashMap<>();
        return (x, y, z) -> {
            if (y < 0 || y > 127) {
                return ROCK;
            }
            byte[] chunk = chunks.computeIfAbsent((long) (x >> 4) << 32 ^ z >> 4 & 0xFFFFFFFFL, k -> {
                byte[] b = new byte[16 * 16 * 128];
                java.util.Arrays.fill(b, (byte) -1);
                return b;
            });
            int i = y << 8 | (z & 15) << 4 | x & 15;
            if (chunk[i] < 0) {
                chunk[i] = (byte) made.at(x, y, z);
            }
            return chunk[i];
        };
    }

    private static double noise(long seed, double x, double y, double z) {
        int ix = (int) Math.floor(x);
        int iy = (int) Math.floor(y);
        int iz = (int) Math.floor(z);
        double fx = fade(x - ix);
        double fy = fade(y - iy);
        double fz = fade(z - iz);
        double sum = 0;
        for (int c = 0; c < 8; c++) {
            int dx = c & 1;
            int dy = c >> 1 & 1;
            int dz = c >> 2;
            sum += value(seed, ix + dx, iy + dy, iz + dz) * (dx == 1 ? fx : 1 - fx) * (dy == 1 ? fy : 1 - fy) * (dz == 1 ? fz : 1 - fz);
        }
        return sum;
    }

    private static double fade(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double value(long seed, int x, int y, int z) {
        long h = seed * 0x9E3779B97F4A7C15L ^ x * 0xC2B2AE3D27D4EB4FL ^ y * 0x165667B19E3779F9L ^ z * 0x27D4EB2F165667C5L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53 * 2 - 1;
    }

    /** Stands on the first floor with room to take off, going out from (x, z). */
    CaveSim onAFloorNear(int x, int z) {
        for (int r = 0; r < 200; r += 3) {
            for (int a = 0; a < 16; a++) {
                int px = x + (int) (r * Math.cos(a * Math.PI / 8));
                int pz = z + (int) (r * Math.sin(a * Math.PI / 8));
                for (int y = 34; y < 100; y++) {
                    if (this.blocks.at(px, y - 1, pz) == FLOOR && this.blocks.at(px, y, pz) == OPEN) {
                        this.standing(px, y, pz);
                        if (CavePilot.canTakeOff(this, this.x, y, this.z, this.x + 500, this.z)) {
                            return this;
                        }
                    }
                }
            }
        }
        throw new IllegalStateException("no floor");
    }
}
