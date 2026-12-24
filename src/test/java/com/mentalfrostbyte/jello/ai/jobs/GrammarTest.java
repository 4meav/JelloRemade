package com.mentalfrostbyte.jello.ai.jobs;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The {@code .ai} grammar (boards 14, 27) and the settings file, without a game. */
class GrammarTest {
    @BeforeAll
    static void boot() {
        MinecraftBootstrap.init();
    }

    private static final class FakeWorld implements AiGrammar.World {
        final AiSettings settings = new AiSettings();
        List<AiGrammar.Place> places = List.of(
                new AiGrammar.Place("Home", new BlockPos(120, 64, -30), Level.OVERWORLD, true, true),
                new AiGrammar.Place("Old Mine", new BlockPos(10, 20, 30), Level.OVERWORLD, true, false),
                new AiGrammar.Place("Village", new BlockPos(500, 70, 500), Level.OVERWORLD, false, false),
                new AiGrammar.Place("Fortress", new BlockPos(40, 70, 40), Level.NETHER, true, false));
        JobSpec.@Nullable Area selection;
        @Nullable BlockPos look = new BlockPos(5, 63, 5);

        @Override
        public List<AiGrammar.Place> places() {
            return this.places;
        }

        @Override
        public BlockPos feet() {
            return new BlockPos(100, 70, 100);
        }

        @Override
        public ResourceKey<Level> dimension() {
            return Level.OVERWORLD;
        }

        @Override
        public List<String> players() {
            return List.of("KaitoDev", "Kara", "Steve");
        }

        @Override
        public List<String> mobs() {
            return List.of("cow", "zombie");
        }

        @Override
        public boolean isBlock(String id) {
            return Set.of("minecraft:diamond_ore", "minecraft:deepslate_diamond_ore", "minecraft:oak_log",
                    "minecraft:tin_ore", "minecraft:oak_planks", "minecraft:stone", "minecraft:dirt", "minecraft:glass").contains(id);
        }

        @Override
        public boolean isEntity(String id) {
            return Set.of("minecraft:zombie", "minecraft:cow").contains(id);
        }

        @Override
        public @Nullable BlockPos look() {
            return this.look;
        }

        @Override
        public JobSpec.@Nullable Area selection() {
            return this.selection;
        }

        @Override
        public AiSettings settings() {
            return this.settings;
        }

        JobSpec.@Nullable Place chest = new JobSpec.Place("Chest", new BlockPos(102, 70, 100), Level.OVERWORLD);

        @Override
        public JobSpec.@Nullable Place chest(boolean take, List<String> items) {
            return this.chest;
        }
    }

    private final FakeWorld world = new FakeWorld();
    private final AiGrammar grammar = new AiGrammar(this.world);

    private JobSpec job(String line) {
        List<AiGrammar.Piece> pieces = this.grammar.parse(line);
        assertEquals(1, pieces.size(), line);
        return assertInstanceOf(AiGrammar.Job.class, pieces.getFirst(), line).spec();
    }

    private String error(String line) {
        return assertInstanceOf(AiGrammar.Error.class, this.grammar.parse(line).getFirst(), line).why();
    }

    private String action(String line) {
        AiGrammar.Action a = assertInstanceOf(AiGrammar.Action.class, this.grammar.parse(line).getFirst(), line);
        return a.verb() + (a.arg() == null ? "" : " " + a.arg());
    }

    @Test
    void storage() {
        assertEquals(new JobSpec.Sort("Storage"), this.job("sort"));
        assertEquals(new JobSpec.Sort("Storage"), this.job("sort my storage"));
        assertEquals("sort plan", this.action("sort plan"));
        assertTrue(this.error("sort potatoes").contains("sort plan"));
        assertEquals(new JobSpec.Restock(List.of(), false), this.job("restock"));
        assertEquals(new JobSpec.Restock(List.of(), true), this.job("restock away"));
        assertEquals("restock on", this.action("restock auto on"));
        assertEquals("restock during on", this.action("restock during on"));
        assertEquals("restock during off", this.action("restock during off"));
        assertTrue(this.error("restock during").contains("during"));
        assertEquals(List.of("restock during"), this.grammar.complete("restock d"));
        assertEquals(List.of("restock during on", "restock during off"), this.grammar.complete("restock during "));
        assertEquals(new JobSpec.Sort("Storage", true), this.job("storage look"));
        assertEquals("keep", this.action("keep"));
        assertEquals("keep minecraft:torch=64,minecraft:cooked_beef=32", this.action("keep 64 torches and 32 steak"));
        assertEquals("keep minecraft:torch=0", this.action("keep 0 torches"));
        assertTrue(this.error("keep torches").contains("keep 64 torches"));
        assertTrue(this.error("keep 64 logs").contains("one kind"));
        assertEquals("Not an item: blorps", this.error("keep 3 blorps"));
        assertEquals("storage", this.action("storage"));
        assertEquals("storage around 12", this.action("storage set 12"));
        assertTrue(this.error("storage set 100").contains("48"));
        assertEquals("Choose an area first", this.error("storage set sel"));
        assertEquals("storage name The Vault", this.action("storage name The Vault"));
        assertEquals("storage skip 5 63 5", this.action("storage skip"));
        assertEquals("storage rule ores 5 63 5", this.action("storage rule ores"));
        assertEquals("storage rule minecraft:cobblestone", this.action("storage rule cobble off"));
        this.world.look = null;
        assertTrue(this.error("storage use").startsWith("Look at"));
        assertEquals(List.of("storage set"), this.grammar.complete("storage se"));
        assertEquals(List.of("sort plan"), this.grammar.complete("sort p"));
    }

    @Test
    void buyAndSell() {
        JobSpec.Trade buy = assertInstanceOf(JobSpec.Trade.class, this.job("buy mending book max 20 reroll"));
        assertEquals("minecraft:mending", buy.enchantment());
        assertEquals(20, buy.maxPrice());
        assertTrue(buy.reroll());
        JobSpec.Trade sell = assertInstanceOf(JobSpec.Trade.class, this.job("sell all stick"));
        assertFalse(sell.buy());
        assertEquals(0, sell.count());
        assertEquals(2, this.grammar.parse("sell 64 paper then buy 16 ender_pearl").size());
        assertInstanceOf(AiGrammar.Error.class, this.grammar.parse("buy").getFirst());
    }

    @Test
    void puttingAndTaking() {
        JobSpec.Stash put = assertInstanceOf(JobSpec.Stash.class, this.job("put 32 cobble in Old Mine"));
        assertFalse(put.take());
        assertEquals(List.of("minecraft:cobblestone"), put.items());
        assertEquals(32, put.count());
        assertEquals("Old Mine", put.label());

        JobSpec.Stash take = assertInstanceOf(JobSpec.Stash.class, this.job("take torches and iron ingots 5"));
        assertTrue(take.take());
        assertEquals(List.of("minecraft:torch", "minecraft:iron_ingot"), take.items());
        assertEquals(5, take.count());
        assertEquals("Chest", take.label());

        JobSpec.Stash all = assertInstanceOf(JobSpec.Stash.class, this.job("store everything in the chest"));
        assertTrue(all.items().isEmpty() && all.count() == 0 && !all.take());

        assertTrue(this.error("take 5 gizmos").contains("gizmos"));
        assertTrue(this.error("put").contains("put 32 cobblestone"));
        assertTrue(this.error("put dirt in Fortress").contains("another dimension"));
        assertTrue(this.error("put dirt in Nowhere").contains("Nowhere"));
        this.world.chest = null;
        assertTrue(this.error("take dirt").contains("No chest"));
        assertEquals(List.of("put dirt in", "put dirt then"), this.grammar.complete("put dirt "));
        assertTrue(this.grammar.complete("take dirt from O").contains("take dirt from Old Mine"));
    }

    @Test
    void itemWords() {
        assertEquals(List.of("minecraft:iron_ingot", "minecraft:raw_iron"), AiItems.ids("iron"));
        assertEquals(List.of("minecraft:diamond_block"), AiItems.ids("blocks of diamond"));
        assertEquals("logs", AiItems.groupName(AiItems.ids("wood")));
        assertTrue(AiItems.ids("pickaxes").contains("minecraft:diamond_pickaxe"));
        assertEquals(List.of(), AiItems.ids("air"));
    }

    /** Shift-click for whole stacks, halves and ones for the rest: exactly what was asked for moves. */
    @Test
    void anExactCountOutOfOneStack() {
        for (int has = 1; has <= 64; has++) {
            for (int want = 1; want <= has; want++) {
                int cursor = 0;
                int from = has;
                int to = 0;
                for (int[] click : ChestTrip.partClicks(0, 1, has, want)) {
                    if (click[0] == 0 && cursor == 0) { // pick up: all, or the bigger half
                        cursor = click[1] == 0 ? from : (from + 1) / 2;
                        from -= cursor;
                    } else if (click[0] == 0) {
                        int put = click[1] == 0 ? cursor : 1;
                        from += put;
                        cursor -= put;
                    } else {
                        int put = click[1] == 0 ? cursor : 1;
                        to += put;
                        cursor -= put;
                    }
                }
                assertEquals(want, to, want + " of " + has);
                assertEquals(has - want, from, want + " of " + has);
                assertEquals(0, cursor);
            }
        }
    }

    @Test
    void boxesToFill() {
        JobSpec.Fill fill = assertInstanceOf(JobSpec.Fill.class, this.job("fill oak planks ~1 ~ ~1 ~7 ~3 ~5"));
        assertEquals(JobSpec.Fill.Shape.FILL, fill.shape());
        assertEquals("minecraft:oak_planks", fill.block());
        assertEquals(new BlockPos(101, 70, 101), fill.corner1());
        assertEquals(new BlockPos(107, 73, 105), fill.corner2());
        assertEquals("7×4×5", fill.label());
        assertTrue(fill.chests() && !fill.swap() && !fill.clearInside());

        JobSpec.Fill walls = assertInstanceOf(JobSpec.Fill.class, this.job("walls 0 60 0 6 63 4 glass swap empty nochest"));
        assertEquals(JobSpec.Fill.Shape.WALLS, walls.shape());
        assertEquals("minecraft:glass", walls.block());
        assertTrue(walls.swap() && walls.clearInside() && !walls.chests());

        assertTrue(this.error("shell glass").contains("Mark a box"));
        this.world.selection = (JobSpec.Area) this.job("area 0 60 0 6 63 4");
        assertEquals(new BlockPos(6, 63, 4), assertInstanceOf(JobSpec.Fill.class, this.job("shell glass sel")).corner2());

        for (String line : List.of("replace stone, dirt with oak planks", "replace stone and dirt with oak_planks sel")) {
            JobSpec.Fill replace = assertInstanceOf(JobSpec.Fill.class, this.job(line), line);
            assertEquals(List.of("minecraft:stone", "minecraft:dirt"), replace.replace(), line);
            assertEquals("minecraft:oak_planks", replace.block(), line);
        }
        assertTrue(this.error("replace stone").contains("with glass"));
        assertTrue(this.error("fill").contains("oak_planks"));
        assertTrue(this.error("fill marble sel").contains("marble"));
        assertTrue(this.error("fill stone 1 2 3").contains("two corners"));
    }

    @Test
    void gotoPlacesAndCoordinates() {
        JobSpec.GoTo home = assertInstanceOf(JobSpec.GoTo.class, this.job("goto home"));
        assertEquals(new BlockPos(120, 64, -30), home.pos());
        assertEquals("Home", home.label());

        JobSpec.GoTo partial = assertInstanceOf(JobSpec.GoTo.class, this.job("goto old"));
        assertEquals("Old Mine", partial.label());

        JobSpec.GoTo village = assertInstanceOf(JobSpec.GoTo.class, this.job("goto Village"));
        assertFalse(village.yKnown());
        assertEquals(JobSpec.Precision.COLUMN, village.precision());

        JobSpec.GoTo xz = assertInstanceOf(JobSpec.GoTo.class, this.job("goto 300 -40"));
        assertEquals(300, xz.pos().getX());
        assertEquals(-40, xz.pos().getZ());
        assertFalse(xz.yKnown());

        JobSpec.GoTo xyz = assertInstanceOf(JobSpec.GoTo.class, this.job("goto ~10 64 ~-5"));
        assertEquals(new BlockPos(110, 64, 95), xyz.pos());
        assertTrue(xyz.yKnown());

        JobSpec.GoTo here = assertInstanceOf(JobSpec.GoTo.class, this.job("goto here"));
        assertEquals(new BlockPos(5, 64, 5), here.pos());

        assertInstanceOf(AiGrammar.Travel.class, this.grammar.parse("goto fortress").getFirst());
        assertTrue(this.error("goto Atlantis").contains("Atlantis"));
    }

    @Test
    void mineWordsCountsAndPatterns() {
        JobSpec.Mine diamonds = assertInstanceOf(JobSpec.Mine.class, this.job("mine diamond 32 branch"));
        assertEquals(List.of("minecraft:diamond_ore", "minecraft:deepslate_diamond_ore"), diamonds.blocks());
        assertEquals(32, diamonds.quantity());
        assertEquals(JobSpec.Pattern.BRANCH, diamonds.pattern());
        assertEquals(-58, diamonds.y());
        assertEquals("32 diamonds", diamonds.label());

        JobSpec.Mine plural = assertInstanceOf(JobSpec.Mine.class, this.job("mine diamonds"));
        assertEquals(JobSpec.Pattern.BRANCH, plural.pattern());
        assertEquals(0, plural.quantity());

        assertEquals(JobSpec.Pattern.NEAREST_KNOWN, ((JobSpec.Mine) this.job("mine iron 64 nearest")).pattern());
        assertEquals(JobSpec.Pattern.STRIP, ((JobSpec.Mine) this.job("mine iron 64 strip")).pattern());
        JobSpec.Mine tunnel = (JobSpec.Mine) this.job("mine iron 64 tunnel");
        assertEquals(3, tunnel.width());
        assertEquals(10, ((JobSpec.Mine) this.job("mine diamond 5 branch y 10")).y());

        // Any block: "tin" finds tin_ore (no deepslate twin here), "oak log" the block itself; nearest first.
        JobSpec.Mine tin = (JobSpec.Mine) this.job("mine tin 8");
        assertEquals(List.of("minecraft:tin_ore"), tin.blocks());
        assertEquals(JobSpec.Pattern.NEAREST_KNOWN, tin.pattern());
        assertEquals(List.of("minecraft:oak_log"), ((JobSpec.Mine) this.job("mine oak log 10")).blocks());

        assertTrue(this.error("mine unobtainium").contains("unobtainium"));
        this.error("mine");
    }

    @Test
    void tunnelAreaFollowExplore() {
        JobSpec.Mine tunnel = (JobSpec.Mine) this.job("tunnel");
        assertTrue(tunnel.blocks().isEmpty());
        assertEquals(1, tunnel.width());
        assertEquals(2, tunnel.height());
        assertEquals(0, tunnel.length());
        JobSpec.Mine big = (JobSpec.Mine) this.job("tunnel 3 4 100");
        assertEquals(3, big.height());
        assertEquals(4, big.width());
        assertEquals(100, big.length());
        assertEquals(0, ((JobSpec.Mine) this.job("tunnel 3 4")).length());

        JobSpec.Area area = (JobSpec.Area) this.job("area 100 60 -200 112 49 -188");
        assertEquals(13 * 12 * 13, area.volume());
        assertEquals("13×12×13", area.label());
        this.error("area sel");
        this.world.selection = area;
        assertEquals(area, this.job("area sel"));

        JobSpec.Follow kaito = (JobSpec.Follow) this.job("follow kaito");
        assertEquals("KaitoDev", kaito.target());
        assertFalse(kaito.mob());
        assertTrue(this.error("follow ka").contains("ka")); // KaitoDev and Kara
        JobSpec.Follow zombie = (JobSpec.Follow) this.job("follow mob zombie");
        assertEquals("minecraft:zombie", zombie.target());
        assertTrue(zombie.mob());

        assertEquals(Direction.NORTH, ((JobSpec.Explore) this.job("explore north")).direction());
        assertNull(((JobSpec.Explore) this.job("explore")).direction());
    }

    @Test
    void farmAroundABoxCropsAndHow() {
        JobSpec.Farm around = assertInstanceOf(JobSpec.Farm.class, this.job("farm"));
        assertEquals(new BlockPos(100 - AiGrammar.FARM_RADIUS, 70 - JobSpec.Farm.AROUND_HEIGHT, 100 - AiGrammar.FARM_RADIUS),
                around.corner1());
        assertEquals(new BlockPos(100 + AiGrammar.FARM_RADIUS, 70 + JobSpec.Farm.AROUND_HEIGHT, 100 + AiGrammar.FARM_RADIUS),
                around.corner2());
        assertTrue(around.crops().isEmpty());
        assertTrue(around.farms(JobSpec.Crop.COCOA), "no crops named: every crop");
        assertTrue(around.store());
        assertFalse(around.keep());
        assertFalse(around.boneMeal());
        assertEquals(Permission.Activity.FARM, around.activity());

        JobSpec.Farm small = assertInstanceOf(JobSpec.Farm.class, this.job("farm 4 wheat carrot keep bonemeal nochest"));
        assertEquals(9, small.sizeX());
        assertEquals(List.of(JobSpec.Crop.WHEAT, JobSpec.Crop.CARROTS), small.crops());
        assertFalse(small.farms(JobSpec.Crop.POTATOES));
        assertTrue(small.keep());
        assertTrue(small.boneMeal());
        assertFalse(small.store());
        assertEquals("wheat, carrots", small.label());

        JobSpec.Farm box = assertInstanceOf(JobSpec.Farm.class, this.job("farm 0 64 0 8 66 4 cane"));
        assertEquals(new BlockPos(0, 64, 0), box.corner1());
        assertEquals(new BlockPos(8, 66, 4), box.corner2());
        assertEquals(List.of(JobSpec.Crop.SUGAR_CANE), box.crops());

        assertFalse(this.error("farm sel").isEmpty(), "no Atlas box yet");
        this.world.selection = new JobSpec.Area(new BlockPos(1, 60, 1), new BlockPos(5, 62, 9), JobSpec.AreaOrder.LAYERS,
                JobSpec.Keep.ORES, true, true, this.world.settings.mineRules(), "sel");
        JobSpec.Farm sel = assertInstanceOf(JobSpec.Farm.class, this.job("farm sel"));
        assertEquals(new BlockPos(1, 60, 1), sel.corner1());
        assertEquals("5×9", sel.label());

        assertFalse(this.error("farm 4 bananas").isEmpty());
    }

    @Test
    void farmWordsComeInAnyOrder() {
        JobSpec.Farm a = assertInstanceOf(JobSpec.Farm.class, this.job("farm wheat here 32 keep"));
        assertEquals(65, a.sizeX());
        assertEquals(List.of(JobSpec.Crop.WHEAT), a.crops());
        assertTrue(a.keep());
        assertEquals(a, this.job("farm keep farming wheat 32"));
        assertTrue(assertInstanceOf(JobSpec.Farm.class, this.job("farm all crops here")).crops().isEmpty());
        assertEquals(List.of(JobSpec.Crop.CARROTS, JobSpec.Crop.POTATOES, JobSpec.Crop.NETHER_WART, JobSpec.Crop.SWEET_BERRIES),
                assertInstanceOf(JobSpec.Farm.class, this.job("farm carrots, potatoes, nether wart and sweet berries")).crops());

        JobSpec.Farm box = assertInstanceOf(JobSpec.Farm.class, this.job("farm cane box 5 10 32 26 bone meal"));
        assertEquals(28, box.sizeX());
        assertEquals(17, box.sizeZ());
        assertTrue(box.corner1().getY() <= 70 && box.corner2().getY() >= 70, "the player's floor");
        assertTrue(box.boneMeal());
        assertEquals(new BlockPos(0, 64, 0), assertInstanceOf(JobSpec.Farm.class, this.job("farm keep box 0 64 0 8 66 4")).corner1());

        assertFalse(this.error("farm 5 10 32 26").isEmpty(), "four numbers need the word box");
        assertFalse(this.error("farm nether").isEmpty());
        assertEquals(2, this.grammar.parse("farm then goto Home").size());
    }

    @Test
    void farmOffersWholeLines() {
        assertEquals(List.of("farm", "farm here 32", "farm wheat carrots", "farm box 92 92 108 108", "farm keep"), this.grammar.complete("farm"));
        List<String> next = this.grammar.complete("farm wheat ");
        assertTrue(next.contains("farm wheat carrots") && next.contains("farm wheat keep") && next.contains("farm wheat then"));
        assertFalse(next.contains("farm wheat wheat"));
        assertEquals(List.of("farm wheat potatoes"), this.grammar.complete("farm wheat pot"));
    }

    @Test
    void thenActionsAndErrors() {
        List<AiGrammar.Piece> pieces = this.grammar.parse("mine iron 64 then goto Home");
        assertEquals(2, pieces.size());
        assertInstanceOf(JobSpec.Mine.class, ((AiGrammar.Job) pieces.get(0)).spec());
        assertInstanceOf(JobSpec.GoTo.class, ((AiGrammar.Job) pieces.get(1)).spec());

        assertEquals(new AiGrammar.Action("stop", null), this.grammar.parse("stop").getFirst());
        assertEquals(new AiGrammar.Action("queue", "list"), this.grammar.parse("queue").getFirst());
        assertEquals(new AiGrammar.Action("engine", "baritone"), this.grammar.parse("engine Baritone").getFirst());
        this.error("engine fast");
        assertTrue(this.error("dance").contains("dance"));
        assertTrue(this.grammar.parse("   ").isEmpty());
    }

    @Test
    void thenChainsDigJobsToTheNextJob() {
        List<JobSpec> started = new java.util.ArrayList<>();
        com.mentalfrostbyte.jello.ai.api.JelloAi ai = (com.mentalfrostbyte.jello.ai.api.JelloAi) java.lang.reflect.Proxy.newProxyInstance(
                com.mentalfrostbyte.jello.ai.api.JelloAi.class.getClassLoader(), new Class<?>[]{com.mentalfrostbyte.jello.ai.api.JelloAi.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "start", "enqueue" -> {
                        started.add((JobSpec) args[0]);
                        yield new com.mentalfrostbyte.jello.ai.api.StartResult(method.getName().equals("start")
                                ? com.mentalfrostbyte.jello.ai.api.StartResult.Outcome.STARTED
                                : com.mentalfrostbyte.jello.ai.api.StartResult.Outcome.QUEUED, started.size(), null, null);
                    }
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> null;
                });
        assertTrue(AiChat.run(ai, this.grammar, "mine iron 4 strip then area 0 60 0 2 61 2 then mine coal", 64, line -> {
        }));
        assertEquals(3, started.size());
        assertEquals(MineRules.WhenDone.NEXT_IN_QUEUE, ((JobSpec.Mine) started.get(0)).rules().whenDone());
        assertEquals(MineRules.WhenDone.NEXT_IN_QUEUE, ((JobSpec.Area) started.get(1)).rules().whenDone());
        assertEquals(this.world.settings().mineRules().whenDone(), ((JobSpec.Mine) started.get(2)).rules().whenDone());
    }

    @Test
    void suggestionsAreWholeLines() {
        assertEquals(List.of("goto"), this.grammar.complete("go"));
        assertEquals(List.of("mine diamond"), this.grammar.complete("mine dia"));
        assertEquals(List.of("mine diamond 32 branch"), this.grammar.complete("mine diamond 32 bra"));
        assertEquals(List.of("mine diamond 32 branch", "mine diamond 32 strip", "mine diamond 32 nearest", "mine diamond 32 tunnel"),
                this.grammar.complete("mine diamond 32 "));
        assertEquals(List.of("goto Old Mine"), this.grammar.complete("goto Old M"));
        assertTrue(this.grammar.complete("goto ").containsAll(List.of("goto here", "goto Home", "goto Village", "goto Fortress")));
        assertEquals(List.of("mine iron 64 then goto Home"), this.grammar.complete("mine iron 64 then goto Ho"));
        assertEquals(List.of("follow KaitoDev", "follow Kara"), this.grammar.complete("follow ka"));
        assertEquals(List.of("follow mob zombie"), this.grammar.complete("follow mob z"));
        assertEquals(List.of("area 100 70 100"), this.grammar.complete("area 1"));
    }

    @Test
    void settingsFileRoundTrip(@org.junit.jupiter.api.io.TempDir Path dir) throws Exception {
        Path file = dir.resolve("ai").resolve("settings.json");
        AiSettings a = AiSettingsFile.load(file);
        a.setEngine(AiSettings.Engine.BARITONE);
        a.setLava(AiSettings.LavaAction.GO_AROUND);
        a.setMaxDrop(5);
        a.setServerAnswer("play.example.net", false);
        a.setMineRules(MineRules.DEFAULTS.withStash(new JobSpec.Place("Storage", new BlockPos(1, 2, 3), Level.NETHER)));
        assertTrue(Files.isRegularFile(file));

        AiSettings b = AiSettingsFile.load(file);
        assertEquals(AiSettings.Engine.BARITONE, b.engine());
        assertEquals(AiSettings.LavaAction.GO_AROUND, b.lava());
        assertEquals(5, b.maxDrop());
        assertEquals(Boolean.FALSE, b.serverAnswers().get("play.example.net"));
        assertEquals(a.mineRules(), b.mineRules());
        assertEquals(true, b.useBoats(), "on by default");
        a.setUseBoats(false);
        AiSettingsFile.read(b, AiSettingsFile.write(a));
        assertEquals(false, b.useBoats());

        // Bad values keep their defaults; the rest still loads.
        JsonObject bad = AiSettingsFile.write(b);
        bad.addProperty("lava", "BOIL");
        bad.addProperty("maxDrop", "lots");
        AiSettings c = new AiSettings();
        AiSettingsFile.read(c, bad);
        assertEquals(new AiSettings().lava(), c.lava());
        assertEquals(new AiSettings().maxDrop(), c.maxDrop());
        assertEquals(AiSettings.Engine.BARITONE, c.engine());
    }

    @Test
    void oldSettingsFilesGetTheNewMobDefault() {
        AiSettings a = new AiSettings();
        a.setHostiles(AiSettings.HostileAction.PAUSE);
        a.setFightMobs(false);
        JsonObject now = AiSettingsFile.write(a);
        AiSettings same = new AiSettings();
        AiSettingsFile.read(same, now);
        assertEquals(AiSettings.HostileAction.PAUSE, same.hostiles(), "chosen: kept");
        assertEquals(false, same.fightMobs());
        assertEquals(true, same.goAroundMobs());

        // Written before the mob settings: Pause there was only the default.
        now.remove("goAroundMobs");
        now.remove("fightMobs");
        AiSettings old = new AiSettings();
        AiSettingsFile.read(old, now);
        assertEquals(AiSettings.HostileAction.KEEP_GOING, old.hostiles());
        assertEquals(true, old.fightMobs());
    }
}
