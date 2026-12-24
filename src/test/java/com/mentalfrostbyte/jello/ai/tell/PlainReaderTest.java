package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Plain English → the same tool calls a model makes, without one; read through the real parser to the cards' titles. */
class PlainReaderTest {
    private final FakeTellWorld world = new FakeTellWorld();

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    private ModelReply reply(String typed) {
        return new PlainReader(this.world, true).read(typed);
    }

    /** The cards' titles, or "? reason". */
    private String cards(String typed) {
        TellParser.Result result = new TellParser(this.world, new FakeJelloAi()).parse(this.reply(typed));
        return !result.understood() ? "? " + result.notUnderstood()
                : result.drafts().stream().map(d -> d.refused() ? "refused: " + d.title() : d.title()).collect(Collectors.joining(" | "));
    }

    private void all(String... typedThenCards) {
        assertAll(java.util.stream.IntStream.range(0, typedThenCards.length / 2)
                .mapToObj(i -> () -> assertEquals(typedThenCards[2 * i + 1], this.cards(typedThenCards[2 * i]), typedThenCards[2 * i])));
    }

    @Test
    void mining() {
        this.all("mine 20 iron then go home", "Mine 20 Iron Ore | Go to Home",
                "Go To Village, Then Mine 20 Iron!", "Go to Village | Mine 20 Iron Ore",
                "mine 20 iron at Old Mine", "Go to Old Mine | Mine 20 Iron Ore",
                "walk to the village, mine 20 iron there, then come back home", "Go to Village | Mine 20 Iron Ore | Go to Home",
                "mine 20 iron, 30 coal and 5 diamonds", "Mine 20 Iron Ore | Mine 30 Coal Ore | Mine 5 Diamond Ore",
                "mine 20 iron and coal", "Mine 20 Iron Ore, Coal Ore",
                "mine diamonds until I'm full", "Mine Diamond Ore",
                "mine two stacks of sand and half a stack of dirt", "Mine 128 Sand | Mine 32 Dirt",
                "mine twenty-five coal", "Mine 25 Coal Ore",
                "chop some trees", "Mine Oak Log",
                "go mining for diamonds", "Mine Diamond Ore",
                "get 64 sand", "Mine 64 Sand");
        assertEquals("{\"blocks\":[\"diamond\"],\"pattern\":\"branch\",\"y\":-58}", this.input("branch mine for diamonds at y -58"));
        assertEquals("{\"blocks\":[\"minecraft:stone\"],\"y\":11,\"keep_other_ores\":true}", this.input("mine stone at y 11 and keep other ores"));
    }

    @Test
    void designs() {
        this.all("make a small oak cabin with a porch", "Design: make a small oak cabin with a porch",
                "Design me a watchtower, 12 blocks high", "Design: me a watchtower, 12 blocks high",
                "I want a birch house with a flat roof", "Design: make a birch house with a flat roof",
                "mine 20 oak logs, then build a bridge", "Mine 20 Oak Log | Design: build a bridge",
                "build a wall of oak planks 10 long and 4 high", "Fill 10×4×1");
        this.world.design = "Oak cabin";
        this.all("make it taller and use spruce", "Change the design: make it taller and use spruce",
                "make it wider and use spruce instead of oak", "Change the design: make it wider and use spruce instead of oak",
                "change the walls to spruce", "Change the design: change the walls to spruce",
                "build it", "Build Oak cabin",
                "design a tower and build it", "Design: a tower | refused: Build Oak cabin");
    }

    private String input(String typed) {
        List<ModelReply.ToolCall> calls = this.reply(typed).calls();
        assertEquals(1, calls.size(), typed);
        return String.valueOf(calls.getFirst().input());
    }

    @Test
    void storage() {
        this.all("sort my storage", "Sort Storage",
                "please organize the chests", "Sort Storage",
                "tidy up my storage room then go home", "Sort Storage | Go to Home",
                "restock", "Restock",
                "keep 64 torches on me", "Restock",
                "mine 20 iron and keep 64 torches on me", "Mine 20 Iron Ore | Restock",
                "sort my inventory", "? “sort my inventory” isn't clear.",
                "keep 3 blorps on me", "? “keep 3 blorps on” isn't clear.");
        assertEquals("{\"items\":[{\"item\":\"torches\",\"count\":64},{\"item\":\"steak\",\"count\":32}]}",
                this.input("keep a stack of torches and 32 steak on me"));
        TellParser.Draft d = new TellParser(this.world, new FakeJelloAi()).parse(this.reply("keep 64 torches and 32 steak on me")).drafts().getFirst();
        assertEquals(new com.mentalfrostbyte.jello.ai.api.JobSpec.Restock(List.of(
                new com.mentalfrostbyte.jello.ai.api.JobSpec.Restock.Keep("minecraft:torch", 64),
                new com.mentalfrostbyte.jello.ai.api.JobSpec.Restock.Keep("minecraft:cooked_beef", 32)), false), d.spec());
    }

    @Test
    void chests() {
        this.all("mine 20 iron and 10 coal, put it in the chest, then go home",
                "Mine 20 Iron Ore | Mine 10 Coal Ore | Put raw iron and coal in Chest | Go to Home",
                "take a stack of torches from the chest", "Take 64 × torch from Chest",
                "take 32 cobblestone and 5 iron ingots out of the chest", "Take 32 × cobblestone from Chest | Take 5 × iron ingot from Chest",
                "take the iron out of the chest and put it in Village", "Take iron ingot and raw iron from Chest | Put iron ingot and raw iron in Village",
                "take 10 torches and 5 iron ingots from the chest, then mine 6 stone and put it in the chest",
                "Take 10 × torch from Chest | Take 5 × iron ingot from Chest | Mine 6 Stone | Put cobblestone and stone in Chest",
                "put all my cobblestone away", "Put cobblestone in Chest",
                "put everything in the chest", "Stash at Chest",
                "stash my stuff at home", "Stash at Home",
                "store the logs in Village", "Put logs in Village",
                "mine 64 stone then bring it home", "Mine 64 Stone | Put cobblestone and stone in Home",
                "take everything from Village and go home", "Take everything from Village | Go to Home");
        this.world.chest = null;
        assertEquals("refused: Stash at a chest", this.cards("put everything in the chest"));
    }

    @Test
    void trading() {
        this.all("get me a Mending book", "Buy Mending book",
                "buy 16 ender pearls", "Buy 16 × ender pearl",
                "sell all my sticks", "Sell every stick",
                "please sell 64 paper to the librarian, then go home", "Sell 64 × paper | Go to Home",
                "could you buy an efficiency 5 book for at most 40 emeralds", "Buy Efficiency V book",
                "buy 16 ender pearls and a clock", "Buy 16 × ender pearl | Buy clock",
                "sell my rotten flesh and buy 4 bread", "Sell every rotten flesh | Buy 4 × bread");
        assertEquals("{\"action\":\"buy\",\"item\":\"minecraft:enchanted_book\",\"enchantment\":\"minecraft:mending\",\"count\":1,"
                + "\"max_price\":20,\"price_each\":false,\"reroll\":true}", this.input("get me a mending book for 20 emeralds, reroll if needed"));
        assertTrue(this.input("buy 16 ender pearls for no more than 5 emeralds each").contains("\"max_price\":5,\"price_each\":true"));
        // Not guessed at: which of the two is the price for?
        assertTrue(this.cards("buy 16 ender pearls and a clock for 20 emeralds").startsWith("? "));
        assertTrue(this.cards("sell everything but my sticks").startsWith("? "));
        assertTrue(this.cards("buy 5 emeralds").startsWith("? "));
        assertTrue(this.cards("sell all my logs").startsWith("? "));
    }

    @Test
    void schematics() {
        this.all("use spruce instead of oak", "Use spruce instead of oak",
                "please use stone bricks instead of the cobblestone, then build it", "Use stone bricks instead of cobblestone | Build House",
                "change the oak stairs to birch stairs", "Use birch stairs instead of oak stairs",
                "replace oak with spruce in the schematic", "Use spruce instead of oak",
                "use the original blocks again", "Use the schematic’s own blocks",
                "repeat it 5 times to the east", "5 in a row, east",
                "repeat the build three times north with 2 blocks between them", "3 in a row, north, 2 blocks apart",
                "repeat it 3 by 2 to the east and south", "3 × 2, east and south",
                "repeat it 4 times to the right", "4 in a row, east",
                "build the schematic once", "Build it once",
                "get what the build needs", "Build House",
                "use spruce instead of oak and repeat it 2 times up and get the materials for the build and then build it",
                "Use spruce instead of oak | 2 in a row, up | Build House",
                "repeat it 5 times", "? Say how often and which way, like “repeat it 5 times to the east”.",
                "repeat it 500 times east", "refused: Repeat the schematic",
                "repeat it 5 times east but not yet", "? “repeat it 5 times east but not yet” isn't clear.");
        assertEquals("{\"action\":\"gather_and_build\"}", this.input("gather everything the schematic needs"));
        assertEquals("{\"action\":\"swap\",\"from\":\"oak planks\",\"to\":\"spruce planks\",\"all\":true}",
                this.input("use spruce planks instead of everything made of oak planks"));
        assertEquals("fill_box", this.reply("replace the dirt with stone from 0 60 0 to 4 60 4").calls().getFirst().name());
        this.world.schematic = null;
        assertEquals("refused: Use spruce instead of oak", this.cards("use spruce instead of oak"));
    }

    @Test
    void goals() {
        this.all("Mine 128 diamonds and put in the chest and log off when done", "128 diamonds, into the chest, then log off",
                "Hey Jello, could you please get me a hundred and twenty eight diamonds?", "128 diamonds",
                "i need 64 iron", "64 iron ingots",
                "Get 40 diamonds. Put them in the chest. Then go home.", "40 diamonds, into the chest, then go home",
                "get 40 diamonds and 64 iron, put them in Village, log off",
                "40 diamonds, into the chest | 64 iron ingots, into the chest, then log off",
                "mine 20 iron and then log out of the game", "20 iron ingots, then log off",
                "get 1,000 stone", "1,000 cobblestone");
        assertEquals("{\"item\":\"iron\",\"count\":64,\"chest\":\"Village\",\"stop_by\":\"07:30\"}",
                this.input("get 64 iron, put it in Village and stop by 7:30am"));
        assertEquals("{\"item\":\"iron\",\"count\":20,\"stop_by\":\"19:00\"}", this.input("mine 20 iron until 7pm"));
        // Goals don't run in Jello Legit: there it is a mining job.
        assertEquals("mine", new PlainReader(this.world, false).read("get 64 iron").calls().getFirst().name());
    }

    @Test
    void going() {
        this.all("go to x=100 z=-200", "Go to 100 ~ -200",
                "go to 100, 64, -200", "Go to 100 64 -200",
                "go to 100,200", "Go to 100 ~ 200",
                "go 200 blocks north", "Go to 10 ~ -180",
                "walk forward 50 blocks", "Go to 10 ~ -30",
                "dig down to y -58", "Go to 10 -58 20",
                "go up 20 blocks", "Go to 10 84 20",
                "take me to Village", "Go to Village",
                "go to the nearest diamond ore", "Go to the nearest Diamond Ore",
                "could you find me some diamonds", "Go to the nearest Diamond Ore",
                "follow Steve", "Follow Steve",
                "follow zombies", "Follow the nearest Zombie",
                "explore north for five hundred blocks", "Explore north for 500 blocks",
                "explore the map", "Explore outward");
        assertTrue(this.input("walk to Old Mine without digging").contains("\"walk_only\":true"));
        assertTrue(this.input("go to 10 64 10 exactly").contains("\"how_close\":\"exact\""));
    }

    @Test
    void diggingAndBuilding() {
        this.all("dig a 3 by 3 tunnel 50 long north", "Clear 3 × 3 × 50",
                "could you dig me a tunnel that is 2 wide 3 high and 40 long to the east", "Clear 40 × 3 × 2",
                "clear a 10 by 10 by 5 area", "Clear 10 × 5 × 10",
                "clear the area from 10 64 10 to 20 70 20", "Clear 11 × 7 × 11",
                "dig a hole 5 wide 5 long and 10 deep and keep nothing", "Clear 5 × 10 × 5",
                "fill a 5x5x3 box with stone", "Fill 5×3×5",
                "build stone brick walls 7 by 7 by 4", "Walls round 7×4×7",
                "build a wall of oak planks 10 long and 4 high", "Fill 10×4×1",
                "build a 7 x 7 x 5 house out of oak planks", "Shell round 7×5×7",
                "place stone at 10 64 10", "Fill 1×1×1",
                "fill the hole with dirt", "refused: Place Dirt");
        assertTrue(this.input("replace dirt and stone with glass from 10 64 10 to 14 66 14")
                .endsWith("\"mode\":\"replace\",\"replace\":[\"minecraft:dirt\",\"minecraft:stone\"],\"block\":\"minecraft:glass\"}"));
        assertTrue(this.input("build gold walls 5x5x5").contains("minecraft:gold_block"));
    }

    @Test
    void afterTheRunningJob() {
        for (String typed : List.of("after this, mine 20 iron", "mine 20 iron after this job", "queue mine 20 iron", "when you're done mine 20 iron")) {
            assertEquals(List.of("queue_options", "mine"), this.reply(typed).calls().stream().map(ModelReply.ToolCall::name).toList(), typed);
        }
    }

    /** Never half a request, never a guess: one part that isn't clear and nothing is made. */
    @Test
    void whatIsNotClearMakesNoJob() {
        for (String typed : Arrays.asList("", "hello", "mine", "take", "go to", "go north", "asdf qwer", "don't mine iron", "mine 20 iron but not near lava",
                "if it's night go home", "mine 5 iron or coal", "mine 0 iron", "mine unobtainium", "mine 20 iron then dance", "put torches in the chest except 10",
                "chop down a tree", "craft a diamond pickaxe", "build a dragon", "tunnel", "farm wheat", "stop", "kill all zombies", "log off",
                "go home then log off", "mine 8 ancient debris and log off", "log off then mine 20 iron", "ve a mi casa", "mine 20 iron by 7:75")) {
            List<ModelReply.ToolCall> calls = this.reply(typed).calls();
            assertEquals(1, calls.size(), typed);
            assertEquals(TellPrompt.CANNOT_DO, calls.getFirst().name(), typed);
            assertFalse(calls.getFirst().input().get("message").getAsString().isBlank(), typed);
        }
        assertEquals("? Jello doesn't know a block called “unobtainium”", this.cards("mine unobtainium"));
    }
}
