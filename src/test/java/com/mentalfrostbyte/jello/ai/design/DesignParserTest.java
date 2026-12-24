package com.mentalfrostbyte.jello.ai.design;

import com.mentalfrostbyte.jello.ai.design.Design.Problem;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.DoorBlock;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The building language: what is taken, and that nothing else is. */
class DesignParserTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    static DesignParser.Result ops(String ops) {
        return DesignParser.parse("{\"name\":\"Test\",\"ops\":[" + ops + "]}");
    }

    private static Problem bad(String ops) {
        DesignParser.Result result = ops(ops);
        assertNull(result.design(), ops);
        assertFalse(result.problems().isEmpty());
        return result.problems().getFirst();
    }

    private static void block(Problem.Kind kind, String id) {
        Problem problem = bad("{\"op\":\"block\",\"at\":[0,0,0],\"block\":\"" + id + "\"}");
        assertEquals(kind, problem.kind(), id + ": " + problem.message());
        assertEquals("ops[0]", problem.where());
    }

    @Test
    void readsAFencedAnswerWithAPalette() {
        DesignParser.Result result = DesignParser.parse("""
                Here it is:
                ```json
                {"name": "Hut", "palette": {"wall": "spruce_planks", "post": "oak_log[axis=x]"},
                 "ops": [{"op": "walls", "from": [4,1,4], "to": [0,3,0], "block": "wall"}, {"op": "pillar", "at": [0,0,0], "height": 3, "block": "post"}]}
                ```""");
        assertEquals(List.of(), result.problems());
        Design.Box walls = assertInstanceOf(Design.Box.class, result.design().ops().getFirst());
        assertEquals(0, walls.min().getX(), "corners in any order");
        assertEquals("minecraft:spruce_planks", DesignBlocks.id(walls.block()));
        assertEquals("Hut", result.design().name());
    }

    @Test
    void unknownBlocksAreReportedNotGuessed() {
        block(Problem.Kind.UNKNOWN_BLOCK, "oak_plank");
        block(Problem.Kind.UNKNOWN_BLOCK, "some_mod:thing");
        block(Problem.Kind.FORM, "oak_log[axis=w]");
        block(Problem.Kind.FORM, "oak_log[color=red]");
        block(Problem.Kind.FORM, "oak_stairs[waterlogged=true]");
        block(Problem.Kind.FORM, "Oak planks");
    }

    @Test
    void noOperatorOrUnobtainableBlocks() {
        for (String id : List.of("command_block", "chain_command_block", "repeating_command_block", "structure_block", "jigsaw", "barrier", "light",
                "bedrock", "structure_void", "spawner", "trial_spawner", "vault", "end_portal_frame", "end_portal", "nether_portal", "water", "lava",
                "fire", "reinforced_deepslate", "budding_amethyst", "infested_stone", "moving_piston", "test_block")) {
            block(Problem.Kind.NOT_ALLOWED, id);
        }
        assertNotNull(ops("{\"op\":\"block\",\"at\":[0,0,0],\"block\":\"chest\"}").design());
    }

    @Test
    void strictAboutFieldsNumbersAndOperations() {
        bad("{\"op\":\"block\",\"at\":[0,0,0],\"block\":\"stone\",\"glow\":true}");
        bad("{\"op\":\"block\",\"at\":[0,0.5,0],\"block\":\"stone\"}");
        bad("{\"op\":\"block\",\"at\":[0,0],\"block\":\"stone\"}");
        bad("{\"op\":\"block\",\"at\":[0,0,999999999],\"block\":\"stone\"}");
        bad("{\"op\":\"block\",\"at\":[0,0,0]}");
        bad("{\"op\":\"sphere\",\"at\":[0,0,0],\"block\":\"stone\"}");
        bad("{\"op\":\"floor\",\"from\":[0,0,0],\"to\":[3,1,3],\"block\":\"stone\"}");
        bad("{\"op\":\"window\",\"from\":[0,1,0],\"to\":[2,2,2]}");
        bad("{\"op\":\"door\",\"at\":[0,1,0],\"outside\":\"south\",\"block\":\"stone\"}");
        bad("{\"op\":\"stairs\",\"at\":[0,1,0],\"climb\":\"up\",\"steps\":2,\"block\":\"oak_stairs\"}");
        bad("{\"op\":\"roof\",\"style\":\"hip\",\"from\":[0,4,0],\"to\":[4,4,4],\"block\":\"oak_stairs\",\"gable\":\"stone\"}");
        assertNull(DesignParser.parse("I can't do that").design());
        assertNull(DesignParser.parse("{\"name\":\"x\",\"ops\":[],\"size\":3}").design());
        assertNull(DesignParser.parse("{\"name\":\"x\",\"ops\":[{\"op\":").design());
        assertNull(DesignParser.parse("[]").design());
    }

    @Test
    void everyBadOperationIsNamed() {
        DesignParser.Result result = ops("{\"op\":\"repeat\",\"times\":2,\"step\":[2,0,0],\"ops\":[{\"op\":\"block\",\"at\":[0,0,0],\"block\":\"nope\"}]},"
                + "{\"op\":\"block\",\"at\":[0,0,0],\"block\":\"barrier\"}");
        assertEquals(List.of("ops[0].ops[0]", "ops[1]"), result.problems().stream().map(Problem::where).toList());
    }

    @Test
    void paletteNamesDontHideBlocks() {
        assertNull(DesignParser.parse("{\"name\":\"x\",\"palette\":{\"stone\":\"dirt\"},\"ops\":[]}").design());
        DesignParser.Result bad = DesignParser.parse("{\"name\":\"x\",\"palette\":{\"wall\":\"nope\"},\"ops\":[{\"op\":\"block\",\"at\":[0,0,0],\"block\":\"wall\"}]}");
        assertEquals(1, bad.problems().size(), "one mistake, one problem");
    }

    @Test
    void limits() {
        assertEquals(Problem.Kind.TOO_BIG, bad("{\"op\":\"box\",\"from\":[0,0,0],\"to\":[48,0,0],\"block\":\"stone\"}").kind());
        assertNotNull(ops("{\"op\":\"box\",\"from\":[0,0,0],\"to\":[47,0,0],\"block\":\"stone\"}").design());
        bad("{\"op\":\"pillar\",\"at\":[0,0,0],\"height\":49,\"block\":\"stone\"}");
        String one = "{\"op\":\"block\",\"at\":[0,0,0],\"block\":\"stone\"}";
        assertNull(ops(String.join(",", java.util.Collections.nCopies(DesignParser.MAX_OPS + 1, one))).design());
        String deep = one;
        for (int i = 0; i <= DesignParser.MAX_DEPTH; i++) {
            deep = "{\"op\":\"repeat\",\"times\":2,\"step\":[1,0,0],\"ops\":[" + deep + "]}";
        }
        assertNull(ops(deep).design());
    }

    @Test
    void aDoorFacesAwayFromTheOutside() {
        Design.Box door = assertInstanceOf(Design.Box.class,
                ops("{\"op\":\"door\",\"at\":[1,1,4],\"outside\":\"south\",\"block\":\"oak_door\"}").design().ops().getFirst());
        assertEquals(Direction.NORTH, door.block().getValue(DoorBlock.FACING));
        assertTrue(door.block().toString().contains("half=lower"));
    }
}
