package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tool calls → job drafts, with every check in PLAN.md section 6. */
class TellParserTest {
    private final FakeTellWorld world = new FakeTellWorld();
    private final FakeJelloAi ai = new FakeJelloAi();

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    /** A reply with calls given as name, JSON input, name, JSON input, ... */
    static ModelReply reply(String... calls) {
        List<ModelReply.ToolCall> list = new ArrayList<>();
        for (int i = 0; i < calls.length; i += 2) {
            list.add(new ModelReply.ToolCall("t" + i, calls[i], JsonParser.parseString(calls[i + 1]).getAsJsonObject()));
        }
        return new ModelReply("tool_use", list, "", ModelReply.Usage.NONE, "claude-opus-5-5");
    }

    private TellParser.Result parse(String... calls) {
        return new TellParser(this.world, this.ai).parse(reply(calls));
    }

    private TellParser.Draft one(String... calls) {
        TellParser.Result result = this.parse(calls);
        assertEquals(1, result.drafts().size());
        return result.drafts().get(0);
    }

    // ---- design ------------------------------------------------------------------------------------------------

    @Test
    void designShowsAndOnlyBuildsWhatIsThere() {
        TellParser.Draft made = this.one("design", "{\"action\":\"new\",\"description\":\"a small oak cabin\"}");
        assertEquals(new JobSpec.Design(JobSpec.Design.Action.NEW, "a small oak cabin"), made.spec());
        assertTrue(this.one("design", "{\"action\":\"change\",\"description\":\"taller\"}").refused(), "nothing to change");
        assertTrue(this.one("design", "{\"action\":\"build\",\"description\":\"x\"}").refused());
        assertTrue(this.one("design", "{\"action\":\"explode\",\"description\":\"x\"}").refused());
        this.world.design = "Oak cabin";
        assertEquals(new JobSpec.Design(JobSpec.Design.Action.BUILD, "Oak cabin"),
                this.one("design", "{\"action\":\"build\",\"description\":\"it\"}").spec());
        TellParser.Result both = this.parse("design", "{\"action\":\"new\",\"description\":\"a tower\"}", "design",
                "{\"action\":\"build\",\"description\":\"tower\"}");
        assertTrue(both.drafts().get(1).refused(), "looked at first");
    }

    // ---- go_to -------------------------------------------------------------------------------------------------

    @Test
    void goToAPlaceByNameAnyCase() {
        TellParser.Draft draft = this.one("go_to", "{\"place\":\"village\"}");
        JobSpec.GoTo goTo = assertInstanceOf(JobSpec.GoTo.class, draft.spec());
        assertEquals(new BlockPos(-340, 68, 512), goTo.pos());
        assertEquals("Village", goTo.label());
        assertEquals(JobSpec.Precision.NEAR, goTo.precision());
        assertEquals(2, goTo.radius());
        assertEquals("Go to Village", draft.title());
    }

    @Test
    void goHomeFindsTheHomePlace() {
        this.world.places.removeIf(p -> p.name().equals("Home"));
        this.world.places.add(new TellWorld.Place("Base", new BlockPos(5, 70, 5), true, Level.OVERWORLD, true));
        JobSpec.GoTo goTo = assertInstanceOf(JobSpec.GoTo.class, this.one("go_to", "{\"place\":\"my home\"}").spec());
        assertEquals("Base", goTo.label());
    }

    @Test
    void goToAUniquePartialMatch() {
        JobSpec.GoTo goTo = assertInstanceOf(JobSpec.GoTo.class, this.one("go_to", "{\"place\":\"mine\"}").spec());
        assertEquals("Old Mine", goTo.label());
    }

    @Test
    void unknownPlaceIsRefusedWithTheName() {
        TellParser.Draft draft = this.one("go_to", "{\"place\":\"Base\"}");
        assertTrue(draft.refused());
        assertEquals("No saved place called “Base”", draft.refusal());
        assertEquals("Go to Base", draft.title());
    }

    @Test
    void aPlaceInAnotherDimensionIsRefused() {
        TellParser.Draft draft = this.one("go_to", "{\"place\":\"Nether Hub\"}");
        assertTrue(draft.refused());
        assertEquals("Nether Hub is in the Nether", draft.refusal());
    }

    @Test
    void coordinatesWinAndYIsOptional() {
        TellParser.Draft draft = this.one("go_to", "{\"x\":120,\"z\":-30,\"how_close\":\"exact\",\"walk_only\":true}");
        JobSpec.GoTo goTo = assertInstanceOf(JobSpec.GoTo.class, draft.spec());
        assertFalse(goTo.yKnown());
        assertEquals(120, goTo.pos().getX());
        assertEquals(-30, goTo.pos().getZ());
        assertEquals(JobSpec.Precision.EXACT, goTo.precision());
        assertTrue(goTo.walkOnly());
        assertEquals("120 ~ -30", goTo.label());

        JobSpec.GoTo named = assertInstanceOf(JobSpec.GoTo.class,
                this.one("go_to", "{\"place\":\"Base\",\"x\":1,\"y\":70,\"z\":2}").spec());
        assertTrue(named.yKnown());
        assertEquals("Base", named.label());
    }

    @Test
    void badCoordinatesAreRefused() {
        assertEquals("Give both X and Z", this.one("go_to", "{\"x\":1}").refusal());
        assertEquals("Those coordinates are outside the world", this.one("go_to", "{\"x\":30000000,\"z\":0}").refusal());
        assertEquals("Y 400 is outside this world (-64 to 319)", this.one("go_to", "{\"x\":0,\"y\":400,\"z\":0}").refusal());
        assertNotNull(this.one("go_to", "{}").refusal());
    }

    @Test
    void aGoalsStopTimeWithoutDigitsIsNoTime() {
        for (String none : List.of("", "none", "null", "when done")) {
            TellParser.Draft draft = this.one("goal", "{\"item\":\"diamond\",\"count\":5,\"when_done\":\"log_off\",\"stop_by\":\"" + none + "\"}");
            assertNull(draft.refusal(), none);
            assertNull(assertInstanceOf(JobSpec.Goal.class, draft.spec()).away().stopBy());
        }
        assertEquals("Give the time as HH:MM", this.one("goal", "{\"item\":\"diamond\",\"count\":5,\"stop_by\":\"9 pm\"}").refusal());
    }

    // ---- go_to_block, follow, explore --------------------------------------------------------------------------

    @Test
    void goToBlockPicksTheOreTwinJelloKnowsMoreOf() {
        this.ai.known.put("minecraft:deepslate_diamond_ore", 4);
        JobSpec.GoToBlock block = assertInstanceOf(JobSpec.GoToBlock.class,
                this.one("go_to_block", "{\"block\":\"diamond\"}").spec());
        assertEquals("minecraft:deepslate_diamond_ore", block.blockId());
        assertEquals("Nearest Diamond Ore", block.label());

        JobSpec.GoToBlock log = assertInstanceOf(JobSpec.GoToBlock.class,
                this.one("go_to_block", "{\"block\":\"Oak Log\"}").spec());
        assertEquals("minecraft:oak_log", log.blockId());
    }

    @Test
    void goToBlockRefusesAirLiquidsAndUnknownBlocks() {
        assertEquals("Jello can't walk to Water", this.one("go_to_block", "{\"block\":\"minecraft:water\"}").refusal());
        assertEquals("Jello can't walk to Bedrock", this.one("go_to_block", "{\"block\":\"bedrock\"}").refusal());
        assertEquals("Jello doesn't know a block called “unobtainium”",
                this.one("go_to_block", "{\"block\":\"unobtainium\"}").refusal());
    }

    @Test
    void followAPlayerOnlineButNotYourself() {
        JobSpec.Follow follow = assertInstanceOf(JobSpec.Follow.class,
                this.one("follow", "{\"target\":\"steve\",\"kind\":\"player\"}").spec());
        assertEquals("Steve", follow.target());
        assertFalse(follow.mob());
        assertEquals(3, follow.distance());

        assertEquals("Notch isn't on this server now",
                this.one("follow", "{\"target\":\"Notch\",\"kind\":\"player\"}").refusal());
        assertEquals("You can't follow yourself",
                this.one("follow", "{\"target\":\"" + FakeTellWorld.SELF.toLowerCase() + "\",\"kind\":\"player\"}").refusal());
    }

    @Test
    void followAMob() {
        JobSpec.Follow follow = assertInstanceOf(JobSpec.Follow.class,
                this.one("follow", "{\"target\":\"zombie\",\"kind\":\"mob\"}").spec());
        assertEquals("minecraft:zombie", follow.target());
        assertTrue(follow.mob());
        assertEquals("Boat isn't a mob", this.one("follow", "{\"target\":\"minecraft:boat\",\"kind\":\"mob\"}").refusal());
        assertNotNull(this.one("follow", "{\"target\":\"dragonfly\",\"kind\":\"mob\"}").refusal());
    }

    @Test
    void exploreDirections() {
        JobSpec.Explore north = assertInstanceOf(JobSpec.Explore.class,
                this.one("explore", "{\"direction\":\"north\",\"blocks\":500}").spec());
        assertEquals(Direction.NORTH, north.direction());
        assertEquals(500, north.limit());

        this.world.facing = Direction.WEST;
        JobSpec.Explore ahead = assertInstanceOf(JobSpec.Explore.class, this.one("explore", "{\"direction\":\"ahead\"}").spec());
        assertEquals(Direction.WEST, ahead.direction());
        assertEquals(0, ahead.limit());

        JobSpec.Explore outward = assertInstanceOf(JobSpec.Explore.class, this.one("explore", "{\"direction\":\"outward\"}").spec());
        assertNull(outward.direction());

        assertEquals("Explore at most 10,000 blocks at a time",
                this.one("explore", "{\"direction\":\"east\",\"blocks\":20000}").refusal());
    }

    // ---- mine --------------------------------------------------------------------------------------------------

    @Test
    void mineOresWithTheirDeepslateTwinsAndTheScreenDefaults() {
        TellParser.Draft draft = this.one("mine", "{\"blocks\":[\"iron\"],\"count\":20}");
        JobSpec.Mine mine = assertInstanceOf(JobSpec.Mine.class, draft.spec());
        assertEquals(List.of("minecraft:iron_ore", "minecraft:deepslate_iron_ore"), mine.blocks());
        assertEquals(20, mine.quantity());
        assertEquals(JobSpec.Pattern.NEAREST_KNOWN, mine.pattern());
        assertEquals(Integer.MIN_VALUE, mine.y());
        assertEquals(3, mine.branchEvery());
        assertEquals(32, mine.branchLength());
        assertEquals(1, mine.width());
        assertEquals(2, mine.height());
        assertNull(mine.facing());
        assertEquals(this.ai.settings().mineRules(), mine.rules());
        assertEquals("20 Iron Ore", mine.label());
        assertEquals("Mine 20 Iron Ore", draft.title());
    }

    @Test
    void minePatternsAndY() {
        JobSpec.Mine tunnel = assertInstanceOf(JobSpec.Mine.class,
                this.one("mine", "{\"blocks\":[\"diamond\"],\"pattern\":\"tunnel\",\"y\":-58,\"keep_other_ores\":true}").spec());
        assertEquals(JobSpec.Pattern.TUNNEL, tunnel.pattern());
        assertEquals(-58, tunnel.y());
        assertEquals(3, tunnel.width());
        assertEquals(3, tunnel.height());
        assertTrue(tunnel.keepOtherOres());
        assertEquals(0, tunnel.quantity());
        assertEquals(JobSpec.Pattern.BRANCH, ((JobSpec.Mine) this.one("mine", "{\"blocks\":[\"coal\"],\"pattern\":\"branch\"}").spec()).pattern());
    }

    @Test
    void mineInTheNetherAndPlainBlocks() {
        this.world.dimension = Level.NETHER;
        JobSpec.Mine gold = assertInstanceOf(JobSpec.Mine.class, this.one("mine", "{\"blocks\":[\"gold\",\"quartz\"]}").spec());
        assertEquals(List.of("minecraft:nether_gold_ore", "minecraft:nether_quartz_ore"), gold.blocks());

        this.world.dimension = Level.OVERWORLD;
        JobSpec.Mine logs = assertInstanceOf(JobSpec.Mine.class,
                this.one("mine", "{\"blocks\":[\"minecraft:oak_log\",\"minecraft:deepslate_iron_ore\"],\"count\":64}").spec());
        assertEquals(List.of("minecraft:oak_log", "minecraft:iron_ore", "minecraft:deepslate_iron_ore"), logs.blocks());
    }

    @Test
    void mineRefusals() {
        assertEquals("Bedrock can't be mined", this.one("mine", "{\"blocks\":[\"bedrock\"]}").refusal());
        assertEquals("Jello doesn't know a block called “mithril”", this.one("mine", "{\"blocks\":[\"iron\",\"mithril\"]}").refusal());
        assertEquals("Mine at most 2,304 at a time (a full inventory)", this.one("mine", "{\"blocks\":[\"iron\"],\"count\":5000}").refusal());
        assertEquals("Y -100 is outside this world (-64 to 319)", this.one("mine", "{\"blocks\":[\"iron\"],\"y\":-100}").refusal());
        assertEquals("Say what to mine", this.one("mine", "{\"blocks\":[]}").refusal());
    }

    @Test
    void legitMinesSeenOresOnlyAndWarnsWhenNoneSeen() {
        this.ai.legit = true;
        TellParser.Draft draft = this.one("mine", "{\"blocks\":[\"diamond\"]}");
        JobSpec.Mine mine = assertInstanceOf(JobSpec.Mine.class, draft.spec());
        assertEquals(JobSpec.Pattern.SEEN, mine.pattern());
        assertEquals(List.of("Ores you have seen only", "You haven't seen any Diamond Ore yet"), draft.notes());

        this.ai.known.put("minecraft:diamond_ore", 3);
        assertEquals(List.of("Ores you have seen only"), this.one("mine", "{\"blocks\":[\"diamond\"]}").notes());
    }

    // ---- clear_area, stash -------------------------------------------------------------------------------------

    @Test
    void clearASizeInFrontOfThePlayer() {
        this.world.feet = new BlockPos(10, 64, 20);
        this.world.facing = Direction.NORTH;
        TellParser.Draft draft = this.one("clear_area", "{\"width\":5,\"length\":4,\"depth\":3}");
        JobSpec.Area area = assertInstanceOf(JobSpec.Area.class, draft.spec());
        assertEquals(new BlockPos(8, 64, 19), area.corner1());
        assertEquals(new BlockPos(12, 62, 16), area.corner2());
        assertEquals(5, area.sizeX());
        assertEquals(3, area.sizeY());
        assertEquals(4, area.sizeZ());
        assertEquals(JobSpec.Keep.ORES, area.keep());
        assertEquals(JobSpec.AreaOrder.LAYERS, area.order());
        assertFalse(area.staircase());
        assertTrue(area.seal());
        assertEquals("5 × 3 × 4", area.label());
    }

    @Test
    void clearBetweenTwoCorners() {
        JobSpec.Area area = assertInstanceOf(JobSpec.Area.class, this.one("clear_area",
                "{\"from\":{\"x\":0,\"y\":60,\"z\":0},\"to\":{\"x\":9,\"y\":50,\"z\":9},\"keep\":\"everything\"}").spec());
        assertEquals(1100, area.volume());
        assertEquals(JobSpec.Keep.EVERYTHING, area.keep());
    }

    @Test
    void areaRefusals() {
        assertEquals("Give both corners", this.one("clear_area", "{\"from\":{\"x\":0,\"y\":60,\"z\":0}}").refusal());
        assertEquals("Give two corners, or the width, length and depth", this.one("clear_area", "{\"width\":5,\"length\":5}").refusal());
        assertEquals("Each side can be 1 to 64 blocks", this.one("clear_area", "{\"width\":65,\"length\":5,\"depth\":2}").refusal());
        assertEquals("That's 1,000,000 blocks; an area can be at most 400,000", this.one("clear_area",
                "{\"from\":{\"x\":0,\"y\":0,\"z\":0},\"to\":{\"x\":99,\"y\":99,\"z\":99}}").refusal());
        this.world.feet = new BlockPos(0, -60, 0);
        assertEquals("That goes below the bottom of the world",
                this.one("clear_area", "{\"width\":2,\"length\":2,\"depth\":10}").refusal());
    }

    @Test
    void fillABox() {
        JobSpec.Fill walls = assertInstanceOf(JobSpec.Fill.class, this.one("fill_box",
                "{\"mode\":\"walls\",\"block\":\"minecraft:oak_log\",\"width\":7,\"length\":5,\"height\":4}").spec());
        assertEquals(JobSpec.Fill.Shape.WALLS, walls.shape());
        assertEquals("minecraft:oak_log", walls.block());
        assertEquals(140, walls.volume());
        assertEquals(4, walls.sizeY());
        assertFalse(walls.swap() || walls.clearInside());
        JobSpec.Fill swap = assertInstanceOf(JobSpec.Fill.class, this.one("fill_box",
                "{\"mode\":\"replace\",\"block\":\"oak_log\",\"replace\":[\"iron\"],\"from\":{\"x\":0,\"y\":60,\"z\":0},\"to\":{\"x\":4,\"y\":62,\"z\":4}}").spec());
        assertEquals(List.of("minecraft:iron_ore", "minecraft:deepslate_iron_ore"), swap.replace());
        assertTrue(this.one("fill_box", "{\"mode\":\"replace\",\"block\":\"oak_log\",\"width\":3,\"length\":3,\"height\":3}").refused());
        assertTrue(this.one("fill_box", "{\"mode\":\"fill\",\"block\":\"marble\",\"width\":3,\"length\":3,\"height\":3}").refused());
        assertTrue(this.one("fill_box", "{\"mode\":\"fill\",\"block\":\"oak_log\"}").refused());
    }

    @Test
    void puttingAndTakingItems() {
        TellParser.Draft take = this.one("stash", "{\"action\":\"take\",\"items\":[\"cobble\",\"minecraft:torch\"],\"count\":32}");
        JobSpec.Stash stash = assertInstanceOf(JobSpec.Stash.class, take.spec());
        assertTrue(stash.take());
        assertEquals(List.of("minecraft:cobblestone", "minecraft:torch"), stash.items());
        assertEquals(32, stash.count());
        assertEquals(new BlockPos(12, 64, 22), stash.place().pos());
        assertEquals("Take 32 × cobblestone and torch from Chest", take.title());

        assertEquals("Village", assertInstanceOf(JobSpec.Stash.class,
                this.one("stash", "{\"action\":\"put\",\"place\":\"Village\",\"items\":[\"dirt\"]}").spec()).label());
        assertTrue(this.one("stash", "{\"action\":\"take\",\"items\":[\"gizmo\"]}").refusal().contains("gizmo"));
        assertTrue(this.one("stash", "{\"action\":\"take\",\"items\":[\"dirt\"],\"count\":9999}").refused());
        this.world.chest = null;
        assertTrue(this.one("stash", "{\"action\":\"put\"}").refusal().contains("No chest"));
    }

    @Test
    void trading() {
        JobSpec.Trade buy = assertInstanceOf(JobSpec.Trade.class, this.one("trade",
                "{\"action\":\"buy\",\"item\":\"minecraft:enchanted_book\",\"enchantment\":\"minecraft:mending\",\"max_price\":20,\"reroll\":true}").spec());
        assertEquals("minecraft:mending", buy.enchantment());
        assertEquals(1, buy.count());
        assertEquals(20, buy.maxPrice());
        assertTrue(buy.buy() && buy.reroll() && !buy.each());
        JobSpec.Trade sell = assertInstanceOf(JobSpec.Trade.class, this.one("trade", "{\"action\":\"sell\",\"item\":\"minecraft:stick\"}").spec());
        assertTrue(!sell.buy() && sell.count() == 0);
        assertTrue(this.one("trade", "{\"action\":\"buy\",\"item\":\"minecraft:bread\",\"max_price\":0}").refused(), "0 is no missing price");
        assertTrue(this.one("trade", "{\"action\":\"steal\",\"item\":\"minecraft:bread\"}").refused());
        assertTrue(this.one("trade", "{\"action\":\"buy\",\"item\":\"minecraft:gizmo\"}").refused());
        this.ai.legit = true;
        assertTrue(this.one("trade", "{\"action\":\"buy\",\"item\":\"minecraft:bread\"}").refused());
    }

    @Test
    void stashAtAPlace() {
        TellParser.Draft draft = this.one("stash", "{\"place\":\"home\"}");
        JobSpec.Stash stash = assertInstanceOf(JobSpec.Stash.class, draft.spec());
        assertEquals("Home", stash.place().name());
        assertEquals(new BlockPos(100, 70, -200), stash.place().pos());
        assertEquals(Level.OVERWORLD, stash.place().dimension());
        assertEquals("Stash at Home", draft.title());
        assertTrue(this.one("stash", "{\"place\":\"Shed\"}").refused());
    }

    // ---- The whole answer --------------------------------------------------------------------------------------

    @Test
    void miningFollowedByMoreJobsGoesOnToTheNext() {
        TellParser.Result result = this.parse("mine", "{\"blocks\":[\"iron\"],\"count\":20}", "go_to", "{\"place\":\"Home\"}");
        assertEquals(2, result.drafts().size());
        JobSpec.Mine mine = assertInstanceOf(JobSpec.Mine.class, result.drafts().get(0).spec());
        assertEquals(MineRules.WhenDone.NEXT_IN_QUEUE, mine.rules().whenDone());
        assertEquals(List.of("When done: next job"), result.drafts().get(0).notes());
        assertEquals(TellParser.StartMode.NOW, result.mode());

        TellParser.Draft alone = this.one("mine", "{\"blocks\":[\"iron\"]}");
        assertEquals(this.ai.settings().mineRules().whenDone(), ((JobSpec.Mine) alone.spec()).rules().whenDone());
        assertTrue(alone.notes().isEmpty());
    }

    @Test
    void queueOptionsAndCannotDo() {
        TellParser.Result queued = this.parse("queue_options", "{\"start\":\"after_current_job\"}", "explore", "{\"direction\":\"south\"}");
        assertEquals(TellParser.StartMode.AFTER_CURRENT_JOB, queued.mode());
        assertEquals(1, queued.drafts().size());

        TellParser.Result nothing = this.parse("cannot_do", "{\"reason\":\"not_a_job\",\"message\":\"Jello AI can't chat.\\nSorry.\"}");
        assertFalse(nothing.understood());
        assertEquals("Jello AI can't chat. Sorry.", nothing.notUnderstood());
    }

    @Test
    void textOnlyAnswerIsNotUnderstoodWithItsFirstLine() {
        ModelReply reply = new ModelReply("end_turn", List.of(), "Which ore?\nIron or gold?", ModelReply.Usage.NONE, "x");
        TellParser.Result result = new TellParser(this.world, this.ai).parse(reply);
        assertFalse(result.understood());
        assertEquals("Which ore?", result.notUnderstood());
    }

    @Test
    void atMostEightJobs() {
        List<String> calls = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            calls.add("explore");
            calls.add("{\"direction\":\"north\",\"blocks\":" + (i + 1) + "}");
        }
        TellParser.Result result = this.parse(calls.toArray(String[]::new));
        assertEquals(8, result.drafts().size());
        assertEquals(2, result.leftOut());
    }

    @Test
    void wrongTypesAndUnknownToolsAreRefusedNotThrown() {
        assertEquals("Jello couldn't read this job", this.one("go_to", "{\"x\":\"far\",\"z\":1}").refusal());
        assertEquals("Jello couldn't read this job", this.one("mine", "{\"blocks\":\"iron\"}").refusal());
        assertEquals("Jello couldn't read this job", this.one("explore", "{\"direction\":\"up\"}").refusal());
        assertEquals("Jello AI has no job like that", this.one("send_chat", "{\"text\":\"hi\"}").refusal());
    }

    @Test
    void oreNames() {
        assertEquals("iron", TellParser.oreName("Iron"));
        assertEquals("iron", TellParser.oreName("minecraft:deepslate_iron_ore"));
        assertEquals("quartz", TellParser.oreName("nether_quartz_ore"));
        assertEquals("ancient_debris", TellParser.oreName("ancient debris"));
        assertNull(TellParser.oreName("oak_log"));
        assertEquals("minecraft:oak_log", TellParser.blockOrEntityId("Oak Log"));
        assertNull(TellParser.blockOrEntityId("bad!id"));
        assertNull(TellParser.blockOrEntityId("a:b:c"));
    }
}
