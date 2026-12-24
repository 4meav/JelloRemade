package com.mentalfrostbyte.jello.ai.api;

/**
 * Elytra Autopilot's six flight settings ({@link ElytraFlight#settings()}), for the Elytra section of Jello AI
 * Settings. These are the module's own settings, which its panel shows too: a change in either place shows in the
 * other and is saved with the module, like any panel change. A change mid-flight may only apply from the next flight.
 * Setters clamp to the range and round to the step. Client thread only.
 *
 * <p>{@link #NONE} when there is no autopilot (Classic mode, or the module isn't there): {@link #available()} is false,
 * the getters give the defaults and the setters do nothing.
 */
public interface ElytraSettings {
    /** Cruise height: blocks above the highest ground ahead. */
    Range CRUISE_HEIGHT = new Range(20, 120, 5, 40);
    /** Keep spare: rockets kept back for pulling up and emergencies. */
    Range KEEP_SPARE = new Range(0, 16, 1, 4);
    /** Land below: it lands when the elytra has this many seconds of gliding left. */
    Range LAND_BELOW = new Range(5, 100, 1, 20);
    /** Allow fireworks, by default. */
    boolean ALLOW_FIREWORKS = true;
    /** Swap spare elytra, by default. */
    boolean SWAP_SPARE_ELYTRA = true;
    /** Nether, by default. */
    Nether NETHER = Nether.ABOVE_ROOF_ONLY;

    /** No autopilot: the defaults, and nothing to change. */
    ElytraSettings NONE = new Defaults();

    /** False only for {@link #NONE}: there is no autopilot to set. */
    boolean available();

    /** Blocks above the highest ground ahead, in {@link #CRUISE_HEIGHT}. */
    int cruiseHeight();

    void setCruiseHeight(int blocks);

    /** Climb and keep speed with plain rockets from the offhand or hotbar. */
    boolean allowFireworks();

    void setAllowFireworks(boolean on);

    /** Rockets kept back for pulling up and emergencies, in {@link #KEEP_SPARE}. */
    int keepSpare();

    void setKeepSpare(int rockets);

    /** Put on a fresher elytra from the inventory before landing for wear. */
    boolean swapSpareElytra();

    void setSwapSpareElytra(boolean on);

    /** Land when the elytra has this many seconds of gliding left, in {@link #LAND_BELOW}. */
    int landBelow();

    void setLandBelow(int seconds);

    /** What to do in the Nether, where there is no open sky under the roof. */
    Nether nether();

    void setNether(Nether nether);

    enum Nether {
        /** No flights in the Nether. */
        REFUSE,
        /** Fly only above the Nether roof. */
        ABOVE_ROOF_ONLY,
        /** Above the roof, and under it between the rocks (CR-B5-ELYTRA-NETHER). */
        INSIDE_TOO
    }

    /**
     * A number setting's range: whole numbers from {@code min} to {@code max} in steps of {@code step}, starting at
     * {@code byDefault}.
     */
    record Range(int min, int max, int step, int byDefault) {
        /** {@code value} clamped to the range and rounded to the nearest step. */
        public int snap(int value) {
            int steps = Math.round((Math.clamp(value, this.min, this.max) - this.min) / (float) this.step);
            return Math.min(this.max, this.min + steps * this.step);
        }
    }

    /** {@link #NONE}. */
    final class Defaults implements ElytraSettings {
        private Defaults() {
        }

        @Override
        public boolean available() {
            return false;
        }

        @Override
        public int cruiseHeight() {
            return CRUISE_HEIGHT.byDefault();
        }

        @Override
        public void setCruiseHeight(int blocks) {
        }

        @Override
        public boolean allowFireworks() {
            return ALLOW_FIREWORKS;
        }

        @Override
        public void setAllowFireworks(boolean on) {
        }

        @Override
        public int keepSpare() {
            return KEEP_SPARE.byDefault();
        }

        @Override
        public void setKeepSpare(int rockets) {
        }

        @Override
        public boolean swapSpareElytra() {
            return SWAP_SPARE_ELYTRA;
        }

        @Override
        public void setSwapSpareElytra(boolean on) {
        }

        @Override
        public int landBelow() {
            return LAND_BELOW.byDefault();
        }

        @Override
        public void setLandBelow(int seconds) {
        }

        @Override
        public Nether nether() {
            return NETHER;
        }

        @Override
        public void setNether(Nether nether) {
        }
    }
}
