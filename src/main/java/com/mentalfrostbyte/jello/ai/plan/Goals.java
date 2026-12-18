package com.mentalfrostbyte.jello.ai.plan;

import java.util.List;

/**
 * The goal kinds (plan 3.3): Block, Near, Column, YLevel, Box, AnyOf, Reach, Flee. Follow is a Near goal re-made
 * every few ticks around the moving target; Explore is a Column goal on the frontier.
 */
public final class Goals {
    private Goals() {
    }

    /** Vertical blocks count half: climbing is mostly done along the way. */
    static double dist3(double dx, double dy, double dz) {
        return Math.sqrt(dx * dx + dz * dz) + Math.abs(dy) * 0.5;
    }

    /** Feet exactly on a block. */
    public static Goal block(int gx, int gy, int gz) {
        return new Goal() {
            @Override
            public boolean isAt(int x, int y, int z) {
                return x == gx && y == gy && z == gz;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return dist3(gx - x, gy - y, gz - z);
            }

            @Override
            public long anchor() {
                return Pos.pack(gx, gy, gz);
            }

            @Override
            public String toString() {
                return "Block " + gx + " " + gy + " " + gz;
            }
        };
    }

    /** Within {@code radius} blocks (3D) of a block. */
    public static Goal near(int gx, int gy, int gz, int radius) {
        double r2 = (double) radius * radius;
        return new Goal() {
            @Override
            public boolean isAt(int x, int y, int z) {
                double dx = x - gx;
                double dy = y - gy;
                double dz = z - gz;
                return dx * dx + dy * dy + dz * dz <= r2;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return Math.max(0, dist3(gx - x, gy - y, gz - z) - radius);
            }

            @Override
            public long anchor() {
                return Pos.pack(gx, gy, gz);
            }

            @Override
            public String toString() {
                return "Near " + gx + " " + gy + " " + gz + " r" + radius;
            }
        };
    }

    /** The X/Z column, any height. */
    public static Goal column(int gx, int gz) {
        return columnNear(gx, gz, 0);
    }

    /** Within {@code radius} blocks of a column, horizontally, any height (coarse corridor points, Explore). */
    public static Goal columnNear(int gx, int gz, int radius) {
        double r2 = (double) radius * radius;
        return new Goal() {
            @Override
            public boolean isAt(int x, int y, int z) {
                double dx = x - gx;
                double dz = z - gz;
                return dx * dx + dz * dz <= r2;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                double dx = x - gx;
                double dz = z - gz;
                return Math.max(0, Math.sqrt(dx * dx + dz * dz) - radius);
            }

            @Override
            public long anchor() {
                return Pos.pack(gx, 0, gz);
            }

            @Override
            public String toString() {
                return "Column " + gx + " " + gz + " r" + radius;
            }
        };
    }

    /** Feet at a Y level. */
    public static Goal yLevel(int gy) {
        return new Goal() {
            @Override
            public boolean isAt(int x, int y, int z) {
                return y == gy;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return Math.abs(y - gy) * 1.5;
            }

            @Override
            public String toString() {
                return "Y " + gy;
            }
        };
    }

    /** Feet anywhere in a box (inclusive). */
    public static Goal box(int x1, int y1, int z1, int x2, int y2, int z2) {
        int minX = Math.min(x1, x2);
        int minY = Math.min(y1, y2);
        int minZ = Math.min(z1, z2);
        int maxX = Math.max(x1, x2);
        int maxY = Math.max(y1, y2);
        int maxZ = Math.max(z1, z2);
        return new Goal() {
            @Override
            public boolean isAt(int x, int y, int z) {
                return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                int dx = x < minX ? minX - x : Math.max(0, x - maxX);
                int dy = y < minY ? minY - y : Math.max(0, y - maxY);
                int dz = z < minZ ? minZ - z : Math.max(0, z - maxZ);
                return dist3(dx, dy, dz);
            }

            @Override
            public long anchor() {
                return Pos.pack((minX + maxX) / 2, (minY + maxY) / 2, (minZ + maxZ) / 2);
            }
        };
    }

    /** Any of several goals (the nearest counts). */
    public static Goal anyOf(List<Goal> goals) {
        List<Goal> copy = List.copyOf(goals);
        return new Goal() {
            @Override
            public boolean isAt(int x, int y, int z) {
                for (Goal goal : copy) {
                    if (goal.isAt(x, y, z)) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                double best = Double.MAX_VALUE;
                for (Goal goal : copy) {
                    best = Math.min(best, goal.heuristic(x, y, z));
                }
                return copy.isEmpty() ? 0 : best;
            }

            @Override
            public long anchor() {
                return copy.isEmpty() ? Long.MIN_VALUE : copy.getFirst().anchor();
            }
        };
    }

    /**
     * Stand where a block can be hit: eyes (feet + 1.62, block centre) within {@code reach} of the block's centre,
     * not inside it, not under it with it as the head block, and not standing on it (that one is mined from beside).
     * Vanilla survival reach is 4.5.
     */
    public static Goal reach(int bx, int by, int bz, double reach) {
        double r2 = reach * reach;
        return new Goal() {
            @Override
            public boolean isAt(int x, int y, int z) {
                if (x == bx && z == bz && y >= by - 1 && y <= by + 1) {
                    // inside it, with it as the head block, or standing on it (it is mined from beside)
                    return false;
                }
                double dx = bx + 0.5 - (x + 0.5);
                double dy = by + 0.5 - (y + 1.62);
                double dz = bz + 0.5 - (z + 0.5);
                return dx * dx + dy * dy + dz * dz <= r2;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return Math.max(0, dist3(bx - x, by - y, bz - z) - reach + 0.5);
            }

            @Override
            public long anchor() {
                return Pos.pack(bx, by, bz);
            }

            @Override
            public String toString() {
                return "Reach " + bx + " " + by + " " + bz;
            }
        };
    }

    /** Get at least {@code distance} blocks (horizontally) away from a point (safety: creeper, lava). */
    public static Goal flee(int fx, int fz, double distance) {
        return new Goal() {
            @Override
            public boolean isAt(int x, int y, int z) {
                double dx = x - fx;
                double dz = z - fz;
                return dx * dx + dz * dz >= distance * distance;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                double dx = x - fx;
                double dz = z - fz;
                return Math.max(0, distance - Math.sqrt(dx * dx + dz * dz));
            }
        };
    }
}
