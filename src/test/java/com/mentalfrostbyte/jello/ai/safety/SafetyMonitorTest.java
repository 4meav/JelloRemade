package com.mentalfrostbyte.jello.ai.safety;

import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.AiStatus.SafetyStop.Reason;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Plan 3.6's rules: what fires, in which order, and only once per episode. */
class SafetyMonitorTest {

    /** {@link Senses#CALM} with some fields changed. */
    private static final class S {
        boolean dead;
        boolean dimension;
        float health = 20;
        int food = 20;
        boolean hurt;
        boolean fall;
        boolean unplanned;
        double hostile = Senses.NONE;
        double creeper = Senses.NONE;
        boolean input;
        int tool = Integer.MAX_VALUE;
        boolean spare;
        boolean full;
        boolean autoEat;
        boolean hasFood = true;
        boolean drowning;
        boolean mob;
        boolean bush;

        Senses get() {
            return new Senses(this.dead, this.dimension, this.health, this.food, this.hurt, this.fall, this.unplanned,
                    this.hostile, this.creeper, this.input, this.tool, this.spare, this.full, this.autoEat, this.hasFood, this.drowning,
                    this.mob, this.bush);
        }
    }

    private static void assertVerdict(Verdict.Kind kind, Reason reason, Verdict verdict) {
        assertEquals(kind, verdict.kind());
        assertEquals(reason, verdict.reason());
    }

    @Test
    void calmIsQuiet() {
        SafetyMonitor monitor = new SafetyMonitor();
        assertTrue(monitor.tick(Senses.CALM, new AiSettings()).none());
        assertTrue(monitor.tick(new S().get(), new AiSettings()).none());
    }

    @Test
    void firesOncePerEpisode() {
        SafetyMonitor monitor = new SafetyMonitor();
        AiSettings settings = new AiSettings();
        S s = new S();
        s.health = settings.lowHealthHearts() * 2;
        assertVerdict(Verdict.Kind.STOP, Reason.LOW_HEALTH, monitor.tick(s.get(), settings));
        assertTrue(monitor.tick(s.get(), settings).none());
        s.health = 20;
        assertTrue(monitor.tick(s.get(), settings).none());
        s.health = 5;
        assertVerdict(Verdict.Kind.STOP, Reason.LOW_HEALTH, monitor.tick(s.get(), settings));
    }

    @Test
    void mostUrgentFirst() {
        SafetyMonitor monitor = new SafetyMonitor();
        AiSettings settings = new AiSettings();
        S s = new S();
        s.health = 4;
        s.creeper = 3;
        s.full = true;
        assertVerdict(Verdict.Kind.FLEE, Reason.CREEPER, monitor.tick(s.get(), settings));
        assertVerdict(Verdict.Kind.STOP, Reason.LOW_HEALTH, monitor.tick(s.get(), settings));
        assertVerdict(Verdict.Kind.INVENTORY_FULL, Reason.INVENTORY_FULL, monitor.tick(s.get(), settings));
        assertTrue(monitor.tick(s.get(), settings).none());
    }

    @Test
    void outOfAirStopsBeforeLowHealth() {
        SafetyMonitor monitor = new SafetyMonitor();
        AiSettings settings = new AiSettings();
        S s = new S();
        s.drowning = true;
        s.health = 4;
        assertVerdict(Verdict.Kind.STOP, Reason.WATER, monitor.tick(s.get(), settings));
        assertVerdict(Verdict.Kind.STOP, Reason.LOW_HEALTH, monitor.tick(s.get(), settings));
        assertTrue(monitor.tick(s.get(), settings).none());
        s.drowning = false;
        assertTrue(monitor.tick(s.get(), settings).none());
        s.drowning = true;
        assertVerdict(Verdict.Kind.STOP, Reason.WATER, monitor.tick(s.get(), settings));
    }

    @Test
    void deathAndDimensionsAlwaysCancel() {
        SafetyMonitor monitor = new SafetyMonitor();
        S s = new S();
        s.dead = true;
        assertEquals(Verdict.Kind.CANCEL, monitor.tick(s.get(), new AiSettings()).kind());
        assertEquals(Verdict.Kind.CANCEL, monitor.tick(s.get(), new AiSettings()).kind());
        s.dead = false;
        s.dimension = true;
        assertEquals(Verdict.Kind.CANCEL, monitor.tick(s.get(), new AiSettings()).kind());
    }

    @Test
    void settingsTurnRulesOff() {
        AiSettings settings = new AiSettings();
        settings.setPauseOnInput(false);
        settings.setPauseOnDamage(false);
        settings.setHostiles(AiSettings.HostileAction.KEEP_GOING);
        settings.setNeverBreakTool(false);
        settings.setEat(false);
        S s = new S();
        s.input = true;
        s.hurt = true;
        s.hostile = 2;
        s.tool = 1;
        s.food = 2;
        assertTrue(new SafetyMonitor().tick(s.get(), settings).none());
    }

    @Test
    void inputPausesAndDamageStops() {
        AiSettings settings = new AiSettings();
        S s = new S();
        s.input = true;
        assertVerdict(Verdict.Kind.PAUSE, null, new SafetyMonitor().tick(s.get(), settings));
        s = new S();
        s.hurt = true;
        s.fall = true;
        assertTrue(new SafetyMonitor().tick(s.get(), settings).none(), "fall damage is no stop");
        s.fall = false;
        assertVerdict(Verdict.Kind.STOP, Reason.DAMAGE, new SafetyMonitor().tick(s.get(), settings));
        s = new S();
        s.unplanned = true;
        assertVerdict(Verdict.Kind.STOP, Reason.FALL, new SafetyMonitor().tick(s.get(), settings));
        s = new S();
        s.hostile = settings.hostileRange();
        assertTrue(new SafetyMonitor().tick(s.get(), settings).none(), "goes on by default");
        settings.setHostiles(AiSettings.HostileAction.PAUSE);
        assertVerdict(Verdict.Kind.STOP, Reason.HOSTILE, new SafetyMonitor().tick(s.get(), settings));
    }

    @Test
    void aMobsHitIsNoReasonToStopButLowHealthIs() {
        AiSettings settings = new AiSettings();
        S s = new S();
        s.hurt = true;
        s.mob = true;
        assertTrue(new SafetyMonitor().tick(s.get(), settings).none());
        s.health = settings.lowHealthHearts() * 2;
        for (SafetyMonitor.Busy busy : new SafetyMonitor.Busy[]{SafetyMonitor.Busy.NO, SafetyMonitor.Busy.FIGHTING}) {
            assertVerdict(Verdict.Kind.STOP, Reason.LOW_HEALTH, new SafetyMonitor().tick(s.get(), settings, busy));
        }
    }

    @Test
    void theMealAndTheBagWaitForTheEndOfAFight() {
        AiSettings settings = new AiSettings();
        SafetyMonitor monitor = new SafetyMonitor();
        S s = new S();
        s.food = settings.eatBelow() - 1;
        s.full = true;
        assertTrue(monitor.tick(s.get(), settings, SafetyMonitor.Busy.FIGHTING).none());
        assertVerdict(Verdict.Kind.EAT, null, monitor.tick(s.get(), settings));
        // what already fired stays quiet through a fight and after it
        assertVerdict(Verdict.Kind.INVENTORY_FULL, Reason.INVENTORY_FULL, monitor.tick(s.get(), settings));
        assertTrue(monitor.tick(s.get(), settings, SafetyMonitor.Busy.FIGHTING).none());
        assertTrue(monitor.tick(s.get(), settings).none());
    }

    @Test
    void getsAwayFirstAndStopsAfter() {
        AiSettings settings = new AiSettings();
        SafetyMonitor monitor = new SafetyMonitor();
        S s = new S();
        s.creeper = 3;
        assertVerdict(Verdict.Kind.FLEE, Reason.CREEPER, monitor.tick(s.get(), settings));
        s.health = 1;
        assertTrue(monitor.tick(s.get(), settings, SafetyMonitor.Busy.FLEEING).none(), "keeps running");
        s.input = true;
        assertVerdict(Verdict.Kind.PAUSE, null, monitor.tick(s.get(), settings, SafetyMonitor.Busy.FLEEING));
        s.creeper = Senses.NONE;
        assertVerdict(Verdict.Kind.STOP, Reason.LOW_HEALTH, monitor.tick(s.get(), settings));
    }

    @Test
    void aCreeperThatFollowsIsFledFromAgain() {
        AiSettings settings = new AiSettings();
        SafetyMonitor monitor = new SafetyMonitor();
        S s = new S();
        s.creeper = 3;
        assertVerdict(Verdict.Kind.FLEE, Reason.CREEPER, monitor.tick(s.get(), settings));
        assertTrue(monitor.tick(s.get(), settings).none(), "nowhere to go: the job goes on");
        monitor.fled();
        assertVerdict(Verdict.Kind.FLEE, Reason.CREEPER, monitor.tick(s.get(), settings));
    }

    @Test
    void hungerAndTools() {
        AiSettings settings = new AiSettings();
        S s = new S();
        s.food = settings.eatBelow() - 1;
        assertVerdict(Verdict.Kind.EAT, null, new SafetyMonitor().tick(s.get(), settings));
        s.autoEat = true;
        assertTrue(new SafetyMonitor().tick(s.get(), settings).none(), "AutoEat eats");
        s.autoEat = false;
        s.hasFood = false;
        assertVerdict(Verdict.Kind.STOP, Reason.NO_FOOD, new SafetyMonitor().tick(s.get(), settings));

        s = new S();
        s.tool = settings.toolFloor();
        s.spare = true;
        assertVerdict(Verdict.Kind.SWAP_TOOL, null, new SafetyMonitor().tick(s.get(), settings));
        s.spare = false;
        assertVerdict(Verdict.Kind.STOP, Reason.TOOL_WORN, new SafetyMonitor().tick(s.get(), settings));
    }

    @Test
    void lavaFollowsTheSetting() {
        assertVerdict(Verdict.Kind.SEAL, Reason.LAVA, SafetyMonitor.lava(AiSettings.LavaAction.SEAL));
        assertVerdict(Verdict.Kind.GO_AROUND, Reason.LAVA, SafetyMonitor.lava(AiSettings.LavaAction.GO_AROUND));
        Verdict ask = SafetyMonitor.lava(AiSettings.LavaAction.ASK);
        assertVerdict(Verdict.Kind.STOP, Reason.LAVA, ask);
        assertTrue(ask.message().startsWith("Safety stop:"), ask.message());
        assertNull(SafetyMonitor.lava(AiSettings.LavaAction.SEAL).message());
    }

    @Test
    void eatsAgainWhenOneMealWasNotEnough() {
        AiSettings settings = new AiSettings();
        S s = new S();
        SafetyMonitor monitor = new SafetyMonitor();
        s.hasFood = true;
        s.food = 0;
        assertEquals(Verdict.Kind.EAT, monitor.tick(s.get(), settings).kind());
        assertTrue(monitor.tick(s.get(), settings).none(), "the meal didn't work: not over and over");
        s.food = settings.eatBelow() - 1;
        assertEquals(Verdict.Kind.EAT, monitor.tick(s.get(), settings).kind());
        s.food = settings.eatBelow() + 4;
        assertTrue(monitor.tick(s.get(), settings).none());
        s.food = settings.eatBelow() - 1;
        assertEquals(Verdict.Kind.EAT, monitor.tick(s.get(), settings).kind(), "hungry again later");
    }

    @Test
    void aFarmsOwnBushesDontStopIt() {
        AiSettings settings = new AiSettings();
        S s = new S();
        s.hurt = true;
        s.bush = true;
        assertTrue(new SafetyMonitor().tick(s.get(), settings).none());
        s.health = settings.lowHealthHearts() * 2;
        assertVerdict(Verdict.Kind.STOP, Reason.LOW_HEALTH, new SafetyMonitor().tick(s.get(), settings));
        s.health = 20;
        s.bush = false;
        assertVerdict(Verdict.Kind.STOP, Reason.DAMAGE, new SafetyMonitor().tick(s.get(), settings));
    }
}
