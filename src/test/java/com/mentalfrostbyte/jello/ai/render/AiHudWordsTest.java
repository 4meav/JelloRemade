package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The in-game card's and toasts' words, as HUD boards 20 to 26 write them. */
class AiHudWordsTest {
    private static final long NOW = 1_800_000_000_000L;
    // built after the bootstrap: Level and the registries must not load before it
    private static JobSpec.GoTo VILLAGE;
    private static JobSpec.Mine DIAMONDS;

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
        VILLAGE = JobSpec.GoTo.near(new BlockPos(412, 64, -180), Level.OVERWORLD, "Village");
        DIAMONDS = new JobSpec.Mine(List.of("minecraft:deepslate_diamond_ore"), 32, JobSpec.Pattern.BRANCH, -58, 3, 24, 1, 2, null, true,
                MineRules.DEFAULTS, "32 diamonds");
    }

    private static AiStatus status(AiStatus.Phase phase, JobSpec job, double eta, double left, int toBreak, AiStatus.Mining mining,
                                   AiStatus.SafetyStop stop, AiStatus.Stuck stuck, List<AiChoice> choices) {
        return new AiStatus(phase, 7, job, "Jello AI 1.0", job instanceof JobSpec.Mine ? AiStatus.StepKind.BRANCH : AiStatus.StepKind.SEGMENT,
                job instanceof JobSpec.Mine ? 5 : 2, job instanceof JobSpec.Mine ? 12 : 4, eta, left, toBreak, 0, NOW - 60_000L, null,
                mining, null, stop, stuck, null, false, choices);
    }

    private static RouteView route(double distance, String note) {
        return new RouteView(RouteView.State.READY, Level.OVERWORLD, List.of(BlockPos.ZERO, BlockPos.ZERO.east()), List.of(), 0, List.of(),
                List.of(), null, List.of(), List.of(), null, List.of(), distance, -1, 0, 0, false, false, 40, note, null);
    }

    private static AiStatus.Mining mining(int gained) {
        Map<String, Integer> kept = new LinkedHashMap<>();
        kept.put("minecraft:raw_iron", 23);
        kept.put("minecraft:raw_gold", 6);
        kept.put("minecraft:redstone", 41);
        kept.put("minecraft:coal", 12);
        return new AiStatus.Mining("minecraft:diamond", gained, 32, kept, 512, 14, 0, 0, 0, -58);
    }

    @Test
    void goingSomewhere() {
        AiStatus s = status(AiStatus.Phase.RUNNING, VILLAGE, 1440, 287, 2, null, null, null, List.of());
        AiHudWords.Card card = AiHudWords.card(s, route(412, "Crosses the river at the ford; no drops over 3."), false, Permission.ALLOWED, NOW);
        assertEquals("Going to Village", card.title());
        assertEquals("Walking", card.status());
        assertEquals("Segment 2 of 4 · crosses the river at the ford", card.sub());
        assertEquals("287 m · 1:12 left · 2 to break", card.facts());
        assertEquals(1.0F - 287.0F / 412.0F, card.fraction(), 1.0E-4);
        assertEquals(AiHudWords.Tone.ACCENT, card.tone());
        assertTrue(card.keys());
        assertFalse(card.miningBlock());
    }

    @Test
    void miningShowsTheCountsBlock() {
        AiStatus s = status(AiStatus.Phase.RUNNING, DIAMONDS, -1, -1, 0, mining(14), null, null, List.of());
        AiHudWords.Card card = AiHudWords.card(s, RouteView.NONE, false, Permission.ALLOWED, NOW);
        assertEquals("Mine 32 diamonds", card.title());
        assertEquals("Mining", card.status());
        assertEquals("Branch mine · keeps iron, gold, redstone", card.sub());
        assertEquals(14 / 32.0F, card.fraction(), 1.0E-4);
        assertTrue(card.miningBlock());
        assertEquals("", card.facts());
    }

    private static AiStatus building(AiStatus.Phase phase, AiStatus.Building.Stage stage, AiStatus.SafetyStop stop,
                                     List<AiChoice> choices, AiStatus.Building.Missing... missing) {
        AiStatus.Building b = new AiStatus.Building(stage, "minecraft:oak_planks", 18, 46, 3, 4, 75, 121, null, List.of(missing));
        return new AiStatus(phase, 7, new JobSpec.Build(false, "Starter house"), "Jello AI 1.0", AiStatus.StepKind.LAYER, 3, 4, 1900, -1,
                0, 0, NOW - 161_000L, null, null, null, stop, null, null, false, choices, null, null, b);
    }

    @Test
    void aBuildShowsItsLayerTheBlocksAndTheBag() {
        AiStatus s = building(AiStatus.Phase.RUNNING, AiStatus.Building.Stage.PLACING, null, List.of());
        AiHudWords.Card card = AiHudWords.card(s, RouteView.NONE, false, Permission.ALLOWED, NOW);
        assertEquals("Building Starter house", card.title());
        assertEquals("2:41", card.status());
        assertTrue(card.sub().toLowerCase(java.util.Locale.ROOT).equals("layer 3 of 4 · oak planks"), card.sub());
        assertEquals("75 of 121 blocks · about 1:35 left", card.facts());
        assertEquals(75 / 121.0F, card.fraction(), 1.0E-4);
        assertEquals("18 in the bag · 46 to place", AiHudWords.bagWords(card.bag()));
        AiHudWords.Card clearing = AiHudWords.card(building(AiStatus.Phase.RUNNING, AiStatus.Building.Stage.CLEARING, null, List.of()),
                RouteView.NONE, false, Permission.ALLOWED, NOW);
        assertEquals("Taking away what is in the way", clearing.sub());
    }

    @Test
    void aBuildOutOfBlocksSaysWhichAndOffersThePauseKey() {
        AiStatus s = building(AiStatus.Phase.SAFETY_STOP, AiStatus.Building.Stage.PLACING,
                new AiStatus.SafetyStop(AiStatus.SafetyStop.Reason.NO_MATERIALS, null, "28 Oak Planks"),
                List.of(AiChoice.RESUME, AiChoice.SKIP_THEM, AiChoice.STOP), new AiStatus.Building.Missing("minecraft:oak_planks", 28));
        assertEquals("28 more for Starter house. Nothing in the chests Jello AI knows. Put some in your bag and it goes on.",
                AiHudWords.safetyBody(s));
        List<AiHudWords.Action> actions = AiHudWords.actions(s);
        assertEquals(List.of("Go on", "Skip them", "Stop"), actions.stream().map(AiHudWords.Action::label).toList());
        assertEquals(List.of("N", "", "Alt N"), actions.stream().map(AiHudWords.Action::key).toList());
    }

    private static AiStatus saying(AiStatus.Phase phase, JobSpec job, AiStatus.Mining mining, String message) {
        return new AiStatus(phase, 7, job, "Jello AI 1.0", AiStatus.StepKind.BRANCH, 5, 12, -1, -1, 0, 0, NOW - 60_000L, message, mining,
                null, null, null, null, false, List.of());
    }

    @Test
    void aMobThatHoldsTheJobUpTakesTheStatusWordsPlace() {
        for (String said : List.of("Fighting: Husk", "Going around a mob", "Getting away: Zombified Piglin", "Low health: getting away first",
                "Creeper: walking away")) {
            AiHudWords.Card card = AiHudWords.card(saying(AiStatus.Phase.RUNNING, DIAMONDS, mining(14), said), RouteView.NONE, false,
                    Permission.ALLOWED, NOW);
            assertEquals(said, card.status());
            assertEquals("Branch mine · keeps iron, gold, redstone", card.sub());
        }

        AiHudWords.Card planning = AiHudWords.card(saying(AiStatus.Phase.PLANNING, VILLAGE, null, "Going around a mob"), RouteView.NONE, false,
                Permission.ALLOWED, NOW);
        assertEquals("Going around a mob", planning.status());
        assertEquals("Planning the route", planning.sub());
    }

    @Test
    void aCrossingByBoatTakesTheStatusWordsPlace() {
        assertEquals("Crossing by boat", AiHudWords.card(saying(AiStatus.Phase.RUNNING, VILLAGE, null, "Crossing by boat"), RouteView.NONE, false,
                Permission.ALLOWED, NOW).status());
    }

    /** The engine says it only until the new plan is there, too short to read. */
    @Test
    void aBoatThatFailedStaysOnTheCardForAFewSeconds() {
        String failed = "The boat didn't work, swimming instead";
        assertEquals(failed, AiHudWords.note(saying(AiStatus.Phase.PLANNING, VILLAGE, null, failed), NOW));
        AiStatus planned = saying(AiStatus.Phase.RUNNING, VILLAGE, null, "Planned 41 m in 0.02 s");
        assertEquals(failed, AiHudWords.note(planned, NOW + 2_000L));
        assertNull(AiHudWords.note(planned, NOW + 5_000L));

        // a pause or something newer to say ends it
        AiHudWords.note(saying(AiStatus.Phase.PLANNING, VILLAGE, null, failed), NOW);
        assertNull(AiHudWords.note(saying(AiStatus.Phase.PAUSED, VILLAGE, null, null), NOW + 500L));
        assertNull(AiHudWords.note(planned, NOW + 1_000L));
        AiHudWords.note(saying(AiStatus.Phase.PLANNING, VILLAGE, null, failed), NOW);
        assertEquals("Going around a mob", AiHudWords.note(saying(AiStatus.Phase.RUNNING, VILLAGE, null, "Going around a mob"), NOW + 1_000L));
        assertNull(AiHudWords.note(planned, NOW + 2_000L));

        // the same for one that keeps out of water
        String round = "The boat didn't work, looking for a way round";
        assertEquals(round, AiHudWords.note(saying(AiStatus.Phase.PLANNING, VILLAGE, null, round), NOW));
        assertEquals(round, AiHudWords.note(planned, NOW + 2_000L));
        assertNull(AiHudWords.note(planned, NOW + 5_000L));
    }

    @Test
    void whatTheJobDoesInsteadOrWhyTakesTheStatusWordsPlace() {
        for (String said : List.of("Some blocks came back: digging them again", "Out of blocks to place", "Inventory full: taking it to Storage",
                "Stash failed", "Can't reach the stash", "The stash didn't open", "The stash closed", "Lava: going around",
                "Water: going around", "A block keeps coming back: trying again", "Eating", "Dropping junk",
                "Can't pause a flight: Stop ends it", "Can't reach the high spot: taking off here")) {
            assertEquals(said, AiHudWords.card(saying(AiStatus.Phase.RUNNING, DIAMONDS, mining(14), said), RouteView.NONE, false,
                    Permission.ALLOWED, NOW).status());
        }
    }

    /** Digging on replaces the engine's message at once; what goes on only now isn't kept. */
    @Test
    void blocksThatCameBackStayOnTheCardForAFewSecondsAndEatingDoesNot() {
        String back = "Some blocks came back: digging them again";
        AiStatus digging = saying(AiStatus.Phase.RUNNING, DIAMONDS, mining(14), "Planned 4 m in 0.00 s");
        AiHudWords.note(saying(AiStatus.Phase.RUNNING, DIAMONDS, mining(14), back), NOW);
        assertEquals(back, AiHudWords.note(digging, NOW + 2_000L));
        assertNull(AiHudWords.note(digging, NOW + 5_000L));
        AiHudWords.note(saying(AiStatus.Phase.RUNNING, DIAMONDS, mining(14), "Eating"), NOW);
        assertNull(AiHudWords.note(digging, NOW + 500L));
    }

    @Test
    void anAreaThatEndedShortSaysSoOnTheLastLine() {
        JobSpec.Area area = new JobSpec.Area(new BlockPos(0, 60, 0), new BlockPos(4, 63, 4), JobSpec.AreaOrder.LAYERS,
                JobSpec.Keep.EVERYTHING, false, false, com.mentalfrostbyte.jello.ai.api.MineRules.DEFAULTS, "5 × 4 × 5");
        JobRecord r = new JobRecord(5, area, JobRecord.Outcome.DONE, "1 block left", "Jello AI 1.0", NOW - 600_000L, NOW - 1000L, Level.OVERWORLD, 64,
                Map.of(), mining(99), List.of());
        AiStatus done = new AiStatus(AiStatus.Phase.DONE, 5, area, "Jello AI 1.0", AiStatus.StepKind.NONE, 0, 0, -1, -1, 0, 0, NOW - 600_000L,
                null, null, null, null, null, r, false, List.of());
        assertTrue(AiHudWords.card(done, RouteView.NONE, false, Permission.ALLOWED, NOW).sub().endsWith(" · 1 block left"));
    }

    @Test
    void aTripThatFailedSaysWhyOnTheLastLine() {
        JobRecord r = ended(VILLAGE, JobRecord.Outcome.FAILED, "No way down: stopped 86 blocks above");
        AiStatus done = new AiStatus(AiStatus.Phase.DONE, 7, VILLAGE, "Jello AI 1.0", AiStatus.StepKind.NONE, 0, 0, -1, -1, 0, 0, NOW - 1000L,
                null, null, null, null, null, r, false, List.of());
        String line = AiHudWords.card(done, RouteView.NONE, false, Permission.ALLOWED, NOW).sub();
        assertTrue(line.startsWith("Last: Go to Village · failed ") && line.endsWith(" · No way down: stopped 86 blocks above"), line);
    }

    @Test
    void otherMessagesAndAPausedJobKeepTheStatusWord() {
        for (String said : List.of("Planned 412 m in 0.3 s", "Recalculating", "Waiting for crops to grow")) {
            assertEquals("Mining", AiHudWords.card(saying(AiStatus.Phase.RUNNING, DIAMONDS, mining(14), said), RouteView.NONE, false,
                    Permission.ALLOWED, NOW).status());
        }

        assertEquals("Paused", AiHudWords.card(saying(AiStatus.Phase.PAUSED, DIAMONDS, mining(14), "Fighting: Husk"), RouteView.NONE, false,
                Permission.ALLOWED, NOW).status());
    }

    @Test
    void safetyStopIsPausedAndOrange() {
        AiStatus.SafetyStop stop = new AiStatus.SafetyStop(AiStatus.SafetyStop.Reason.LAVA, null, "Lava in the next block");
        AiStatus s = status(AiStatus.Phase.SAFETY_STOP, DIAMONDS, -1, -1, 0, mining(15), stop, null,
                List.of(AiChoice.SEAL_AND_GO, AiChoice.DIG_AROUND, AiChoice.GO_HOME, AiChoice.STOP));
        AiHudWords.Card card = AiHudWords.card(s, RouteView.NONE, false, Permission.ALLOWED, NOW);
        assertEquals("Paused", card.status());
        assertEquals("Safety stop · lava in the next block", card.sub());
        assertEquals("15 / 32 · branch 5 of 12", card.facts());
        assertEquals(AiHudWords.Tone.WARN, card.tone());

        List<AiHudWords.Action> actions = AiHudWords.actions(s);
        assertEquals(3, actions.size());
        assertEquals("R", actions.get(0).key());
        assertEquals("Seal and go on", actions.get(0).label());
        assertEquals("H", actions.get(1).key());
        assertEquals("Go home", actions.get(1).label());
        assertEquals("X", actions.get(2).key());
        assertEquals(AiChoice.STOP, actions.get(2).choice());
        assertTrue(AiHudWords.safetyBody(s).startsWith("Jello AI stopped before breaking into lava."));
    }

    @Test
    void aFarmWithNoSeedsOffersTheChestLeavingBareAndStop() {
        JobSpec.Farm farm = JobSpec.Farm.around(BlockPos.ZERO, 16, List.of(JobSpec.Crop.CARROTS), true, null, false, true, "carrots");
        AiStatus.SafetyStop stop = new AiStatus.SafetyStop(AiStatus.SafetyStop.Reason.NO_SEEDS, null, null);
        AiStatus s = status(AiStatus.Phase.SAFETY_STOP, farm, -1, -1, 0, null, stop, null,
                List.of(AiChoice.TAKE_FROM_CHEST, AiChoice.LEAVE_BARE, AiChoice.STOP));
        List<AiHudWords.Action> actions = AiHudWords.actions(s);
        assertEquals(List.of("C", "L", "X"), actions.stream().map(AiHudWords.Action::key).toList());
        assertEquals(List.of("Take from chest", "Leave bare", "Stop"), actions.stream().map(AiHudWords.Action::label).toList());
        assertEquals("Jello AI paused the farm: no seeds left to plant back.", AiHudWords.safetyBody(s));
    }

    // ---- farms (boards f03 to f05)

    private static AiStatus farm(AiStatus.Phase phase, long job, AiStatus.Farming farming, AiStatus.Supplies supplies, boolean keep) {
        JobSpec.Farm farm = JobSpec.Farm.around(BlockPos.ZERO, 20, List.of(), true, null, false, keep, "all crops");
        return new AiStatus(phase, job, farm, "Jello AI 1.0", AiStatus.StepKind.NONE, 0, 0, -1, -1, 0, 0, NOW - 128_000L, null, null,
                supplies, null, null, null, false, List.of(), farming);
    }

    private static AiStatus.Farming farming(AiStatus.Farming.Stage stage, int harvested, int replanted, int ripe, int left, JobSpec.Crop crop,
                                            BlockPos chest, double away) {
        return new AiStatus.Farming(stage, harvested, replanted, ripe, left, crop, 1, 4800, JobSpec.Crop.WHEAT, chest, away,
                Map.of(JobSpec.Crop.CARROTS, 52, JobSpec.Crop.WHEAT, 28), null, 0);
    }

    private static AiHudWords.Card card(AiStatus s) {
        return AiHudWords.card(s, RouteView.NONE, false, Permission.ALLOWED, NOW);
    }

    @Test
    void harvestingCountsTheRipeCrops() {
        AiStatus s = farm(AiStatus.Phase.RUNNING, 8001, farming(AiStatus.Farming.Stage.HARVESTING, 62, 44, 170, 4, JobSpec.Crop.CARROTS, null, -1),
                null, false);
        AiHudWords.Card card = card(s);
        assertEquals("Farm all crops", card.title());
        assertEquals("Harvesting", card.status());
        assertEquals("Around you · 20 blocks · once", card.sub());
        assertEquals(62 / 170.0F, card.fraction(), 1.0E-4);
        assertTrue(card.farmBlock());
        assertEquals(new AiHudWords.FarmRow("minecraft:carrot", "62", "/ 170 ripe", "carrots", "2:08"), AiHudWords.farmRow(s, NOW));
    }

    /** Where the rules ban bots, Jello Legit marks the crops and the player does the work (board f07). */
    @Test
    void aGuidedFarmSaysWhoHarvests() {
        Permission ban = new Permission(Permission.Value.GUIDE_ONLY, "hypixel.net", null);
        AiStatus cut = farm(AiStatus.Phase.GUIDING, 8010, farming(AiStatus.Farming.Stage.HARVESTING, 3, 0, 18, 3, JobSpec.Crop.CARROTS, null, -1),
                null, false);
        AiHudWords.Card card = AiHudWords.card(cut, RouteView.NONE, true, ban, NOW);
        assertEquals("Guide", card.status());
        assertEquals("Farm all crops", card.title());
        assertEquals("You harvest · Jello AI marks the ripe crops", card.sub());
        assertEquals(3 / 18.0F, card.fraction(), 1.0E-4);
        assertTrue(card.farmBlock());
        assertEquals("Jello Legit · this server bans bots", card.footnote());

        AiStatus plant = farm(AiStatus.Phase.GUIDING, 8011, farming(AiStatus.Farming.Stage.REPLANTING, 18, 12, 18, 6, JobSpec.Crop.CARROTS, null, -1),
                null, false);
        assertEquals("You plant · mint marks show where", AiHudWords.card(plant, RouteView.NONE, true, ban, NOW).sub());
        assertEquals(12 / 18.0F, AiHudWords.card(plant, RouteView.NONE, true, ban, NOW).fraction(), 1.0E-4);

        AiStatus wait = farm(AiStatus.Phase.GUIDING, 8012, farming(AiStatus.Farming.Stage.WAITING, 18, 18, 0, 0, null, null, -1), null, true);
        assertEquals("Nothing ripe yet · round 1 done · keeps farming", AiHudWords.card(wait, RouteView.NONE, true, ban, NOW).sub());
    }

    @Test
    void replantingStoringAndWaiting() {
        AiStatus plant = farm(AiStatus.Phase.RUNNING, 8002, farming(AiStatus.Farming.Stage.REPLANTING, 80, 18, 170, 6, JobSpec.Crop.CARROTS, null, -1),
                null, false);
        assertEquals("Replanting", card(plant).status());
        assertEquals("Planting what it cut · mint marks show where", card(plant).sub());
        assertEquals(0.75F, card(plant).fraction(), 1.0E-4);
        assertEquals(new AiHudWords.FarmRow("minecraft:carrot", "18", "/ 24 replanted", "carrots", "6 left"), AiHudWords.farmRow(plant, NOW));

        AiStatus.Supplies full = new AiStatus.Supplies(35, 36, null, -1, -1, null, 0, "minecraft:bread", 9, null, 0);
        AiStatus store = farm(AiStatus.Phase.RUNNING, 8003, farming(AiStatus.Farming.Stage.STORING, 104, 98, 170, 0, null, new BlockPos(5, 64, 5), 13),
                full, false);
        assertEquals("Inventory full · taking the harvest to the chest", card(store).sub());
        assertEquals(new AiHudWords.FarmRow("minecraft:chest", "13 m", "to the chest", "then farms on", "2:08"), AiHudWords.farmRow(store, NOW));

        // the engine's phase is PLANNING while nothing is ripe
        AiStatus wait = farm(AiStatus.Phase.PLANNING, 8004, farming(AiStatus.Farming.Stage.WAITING, 170, 138, 0, 0, null, null, -1), null, true);
        assertEquals("Waiting", card(wait).status());
        assertEquals("Nothing ripe yet · round 1 done · keeps farming", card(wait).sub());
        assertEquals(new AiHudWords.FarmRow(null, "about 4 min", "", "Next: wheat", "170 harvested"), AiHudWords.farmRow(wait, NOW));
        AiStatus look = farm(AiStatus.Phase.PLANNING, 8005, farming(AiStatus.Farming.Stage.HARVESTING, 0, 0, 0, 0, null, null, -1), null, true);
        assertEquals("Looking over the farm", card(look).sub());
        assertFalse(card(look).farmBlock());
    }

    @Test
    void aFinishedFarmSaysWhatItBroughtInThenLeaves() {
        JobSpec.Farm farm = JobSpec.Farm.around(BlockPos.ZERO, 20, List.of(), true, null, false, false, "all crops");
        JobRecord r = new JobRecord(8006, farm, JobRecord.Outcome.DONE, "Harvested 80, replanted 62", "Jello AI 1.0", NOW - 372_000L, NOW, Level.OVERWORLD,
                640, Map.of(), null, List.of());
        AiStatus.Farming f = farming(AiStatus.Farming.Stage.HARVESTING, 80, 62, 80, 0, null, null, -1);
        AiStatus done = new AiStatus(AiStatus.Phase.DONE, 8006, farm, "Jello AI 1.0", AiStatus.StepKind.NONE, 0, 0, -1, -1, 0, 0, NOW - 372_000L,
                null, null, null, null, null, r, false, List.of(), f);
        AiHudWords.Card card = card(done);
        assertEquals("Harvested 80 crops", card.title());
        assertEquals("Replanted 62 · 1 round · 6:12", card.sub());
        assertEquals("52 carrots · 28 wheat", card.facts());
        assertEquals(AiHudWords.Tone.GOOD, card.tone());
        assertFalse(card.keys());
        assertEquals("Nothing running", AiHudWords.card(done, RouteView.NONE, false, Permission.ALLOWED, NOW + AiHudWords.FARM_DONE_MS).title());

        assertEquals("Replanted 62 · 52 carrots and 28 wheat · some are in Farm chest.", AiHudWords.farmBody(r, f, "Farm chest"));
        JobRecord cut = new JobRecord(8007, farm, JobRecord.Outcome.DONE, "The chest is full · Harvested 80, replanted 62", "Jello AI 1.0",
                NOW - 372_000L, NOW, Level.OVERWORLD, 640, Map.of(), null, List.of());
        assertEquals("The chest is full · Replanted 62 · 52 carrots and 28 wheat.", AiHudWords.farmBody(cut, f, null));
    }

    @Test
    void aStuckFarmCanSkipTryAgainOrStop() {
        AiStatus s = status(AiStatus.Phase.STUCK, JobSpec.Farm.around(BlockPos.ZERO, 16, List.of(), true, null, false, true, "all crops"), -1, -1, 0,
                null, null, new AiStatus.Stuck("A fence closes off the last row.", false, List.of(), null, 8),
                List.of(AiChoice.SKIP_THEM, AiChoice.RETRY, AiChoice.STOP));
        assertEquals(List.of("K", "R", "X"), AiHudWords.actions(s).stream().map(AiHudWords.Action::key).toList());
        assertEquals("Skip them", AiHudWords.actions(s).getFirst().label());
    }

    @Test
    void aGoToWithJobsBehindItCanGoOnToTheNext() {
        JobSpec.GoTo camp = new JobSpec.GoTo(new BlockPos(40, 64, 30), Level.OVERWORLD, true, "Camp", JobSpec.Precision.NEAR, 2, false, false);
        AiStatus s = status(AiStatus.Phase.STUCK, camp, -1, -1, 0, null, null,
                new AiStatus.Stuck("No way down: stopped 86 blocks above", false, List.of(), null, 86),
                List.of(AiChoice.RETRY, AiChoice.NEXT_JOB, AiChoice.STOP));
        assertEquals(List.of("R", "J", "X"), AiHudWords.actions(s).stream().map(AiHudWords.Action::key).toList());
        assertEquals(List.of("Try again", "Next job", "Stop"), AiHudWords.actions(s).stream().map(AiHudWords.Action::label).toList());
        assertEquals("No way down: stopped 86 blocks above", AiHudWords.stuckBody(s));
    }

    @Test
    void skippingByItselfSaysSo() {
        assertEquals("Skipped crops it can't reach", AiHudWords.autoTitle(AiChoice.SKIP_THEM));
    }

    @Test
    void stuckOnAWalkOnlyTrip() {
        JobSpec.GoTo oldMine = new JobSpec.GoTo(new BlockPos(-640, 23, 410), Level.OVERWORLD, true, "Old Mine", JobSpec.Precision.NEAR, 2,
                true, false);
        AiStatus.Stuck stuck = new AiStatus.Stuck("The cave mouth is fenced in.", true,
                List.of(new AiStatus.Stuck.Attempt(AiStatus.Stuck.Attempt.Kind.AGAIN, 2), new AiStatus.Stuck.Attempt(AiStatus.Stuck.Attempt.Kind.WIDER, 4),
                        new AiStatus.Stuck.Attempt(AiStatus.Stuck.Attempt.Kind.COLUMN, 0)), null, 1204);
        AiStatus s = status(AiStatus.Phase.STUCK, oldMine, -1, -1, 0, null, null, stuck,
                List.of(AiChoice.ALLOW_BREAKING, AiChoice.GUIDE_ME, AiChoice.STOP));
        AiHudWords.Card card = AiHudWords.card(s, RouteView.NONE, false, Permission.ALLOWED, NOW);
        assertEquals("Can’t reach Old Mine", card.title());
        assertEquals("Stuck", card.status());
        assertEquals("Tried 3 ways · the cave mouth is fenced in", card.sub());
        assertEquals("1.2 km left", card.facts());
        assertTrue(card.fraction() < 0);
        assertEquals(AiHudWords.Tone.BAD, card.tone());
        assertEquals("No way to Old Mine without breaking blocks, and Walk only is on.", AiHudWords.stuckBody(s));

        List<AiHudWords.Action> actions = AiHudWords.actions(s);
        assertEquals(List.of("R", "G", "X"), actions.stream().map(AiHudWords.Action::key).toList());
        assertEquals("Allow breaking", actions.get(0).label());
    }

    @Test
    void guidingWhereBotsAreBanned() {
        AiStatus s = status(AiStatus.Phase.GUIDING, VILLAGE, 2600, 412, 0, null, null, null, List.of());
        Permission ban = new Permission(Permission.Value.GUIDE_ONLY, "hypixel.net", null);
        AiHudWords.Card card = AiHudWords.card(s, route(468, null), true, ban, NOW);
        assertEquals("Guiding to Village", card.title());
        assertEquals("Guide", card.status());
        assertEquals("412 m · about 2:10 on foot", card.facts());
        assertEquals("Jello Legit · this server bans bots", card.footnote());
    }

    @Test
    void finishedJobLingersThenGoes() {
        JobRecord r = new JobRecord(5, DIAMONDS, JobRecord.Outcome.DONE, null, "Jello AI 1.0", NOW - 600_000L, NOW - 1000L, Level.OVERWORLD, 640,
                Map.of(), mining(32), List.of());
        AiStatus done = new AiStatus(AiStatus.Phase.DONE, 5, DIAMONDS, "Jello AI 1.0", AiStatus.StepKind.NONE, 0, 0, -1, -1, 0, 0, NOW - 600_000L,
                null, null, null, null, null, r, false, List.of());
        AiHudWords.Card card = AiHudWords.card(done, RouteView.NONE, false, Permission.ALLOWED, NOW);
        assertEquals("Nothing running", card.title());
        assertEquals("Idle", card.status());
        assertTrue(card.sub().startsWith("Last: Mine 32 diamonds · done "));
        assertFalse(card.keys());
        assertNull(AiHudWords.card(done, RouteView.NONE, false, Permission.ALLOWED, NOW + AiHudWords.LINGER_MS));
        assertNull(AiHudWords.card(AiStatus.IDLE, RouteView.NONE, false, Permission.ALLOWED, NOW));
    }

    @Test
    void doneToastWords() {
        Map<String, Integer> loot = new LinkedHashMap<>();
        loot.put("minecraft:diamond", 32);
        loot.put("minecraft:raw_iron", 41);
        loot.put("minecraft:raw_gold", 12);
        loot.put("minecraft:redstone", 30);
        loot.put("minecraft:coal", 9);
        assertEquals("also 41 iron, 12 gold, 30 redstone.", AiHudWords.also(loot, DIAMONDS.blocks(), mining(32)));
        JobRecord home = new JobRecord(6, JobSpec.GoTo.near(BlockPos.ZERO, Level.OVERWORLD, "Home"), JobRecord.Outcome.DONE, null, "Jello AI 1.0",
                NOW - 1000L, NOW, Level.OVERWORLD, 30, Map.of(), null, List.of());
        assertEquals("Arrived at Home", AiHudWords.doneTitle(home));
        assertEquals("Within 2 blocks", AiHudWords.doneBody(home));
        assertEquals("Stashed 1,652 items", AiHudWords.stashTitle(1652));
    }

    @Test
    void onlyAGoToThatFailedSaysItDidntGetThere() {
        JobSpec village = JobSpec.GoTo.near(BlockPos.ZERO, Level.OVERWORLD, "Village");
        assertEquals("Didn't get to Village", AiHudWords.missedTitle(ended(village, JobRecord.Outcome.FAILED)));
        assertEquals("Didn't get to Iron ore", AiHudWords.missedTitle(ended(new JobSpec.GoToBlock("minecraft:iron_ore", "Iron ore", false),
                JobRecord.Outcome.FAILED)));
        assertNull(AiHudWords.missedTitle(ended(village, JobRecord.Outcome.DONE)));
        assertNull(AiHudWords.missedTitle(ended(village, JobRecord.Outcome.STOPPED)));
        assertNull(AiHudWords.missedTitle(ended(DIAMONDS, JobRecord.Outcome.FAILED)));
    }

    private static JobRecord ended(JobSpec spec, JobRecord.Outcome outcome) {
        return ended(spec, outcome, null);
    }

    private static JobRecord ended(JobSpec spec, JobRecord.Outcome outcome, String reason) {
        return new JobRecord(7, spec, outcome, reason, "Jello AI 1.0", NOW - 1000L, NOW, Level.OVERWORLD, 30, Map.of(), null, List.of());
    }

    @Test
    void helpers() {
        assertEquals("Crosses the river at the ford", AiHudWords.firstClause("Crosses the river at the ford; no drops over 3."));
        // the full-width marks of Chinese and Japanese
        assertEquals("下りる道がありません", AiHudWords.firstClause("下りる道がありません：86 ブロック上で停止"));
        assertEquals("1 周完了", AiHudWords.firstClause("1 周完了。収穫物をしまいます"));
        assertEquals("没有路", AiHudWords.firstClause("没有路；正在重试"));
        assertEquals("a · c", AiHudWords.join("a", "", "c"));
    }
}
