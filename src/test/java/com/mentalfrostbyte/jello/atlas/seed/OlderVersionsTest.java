package com.mentalfrostbyte.jello.atlas.seed;

import com.mentalfrostbyte.jello.module.impl.world.seed.SeedWorld;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Land of worlds made by 1.18 to 26.2, against what those games themselves made. */
class OlderVersionsTest {
    /** The columns of {@link #SPOTS}, as the real 1.18.2, 1.19.2, 1.19.4, 1.21.3, 1.21.4, 26.1 and 26.2 made them. */
    private static final SeedVersion[] MADE = {SeedVersion.V1_18, SeedVersion.V1_19, SeedVersion.V1_19_3, SeedVersion.V1_20,
            SeedVersion.V1_21_4, SeedVersion.V1_21_5, SeedVersion.V26_2};
    /**
     * Seed, x, z, the ground's height (the same in all of them) and each one's biome. These are biomes a version really moved:
     * the same two changed places at five or more of 40,000 spots. Where two are equally near, a spot can flip by itself.
     */
    private static final String[] SPOTS = {
            "4242 2015 1365 97 dark_forest dark_forest dark_forest dark_forest dark_forest pale_garden pale_garden",
            "4242 5047 -199 124 meadow meadow meadow cherry_grove cherry_grove cherry_grove cherry_grove",
            "4242 -87 -7075 100 meadow meadow meadow cherry_grove cherry_grove cherry_grove cherry_grove",
            "4242 835 -4514 57 eroded_badlands badlands badlands badlands badlands badlands badlands",
            "4242 974 -5182 93 badlands eroded_badlands eroded_badlands eroded_badlands eroded_badlands eroded_badlands eroded_badlands",
            "4242 -7924 6862 109 dark_forest dark_forest dark_forest dark_forest pale_garden pale_garden pale_garden",
            "4242 1295 -476 100 dark_forest dark_forest dark_forest dark_forest dark_forest pale_garden pale_garden",
            "4242 2216 1858 110 dark_forest dark_forest dark_forest dark_forest pale_garden pale_garden pale_garden",
            "4242 5177 4391 63 swamp mangrove_swamp mangrove_swamp mangrove_swamp mangrove_swamp mangrove_swamp mangrove_swamp",
            "4242 -715 -4546 62 swamp mangrove_swamp mangrove_swamp mangrove_swamp mangrove_swamp mangrove_swamp mangrove_swamp",
            "20261219 -3020 -1779 87 eroded_badlands badlands badlands badlands badlands badlands badlands",
            "20261219 -3371 -4277 62 swamp mangrove_swamp mangrove_swamp mangrove_swamp mangrove_swamp mangrove_swamp mangrove_swamp",
            "20261219 -3135 -1700 87 badlands eroded_badlands eroded_badlands eroded_badlands eroded_badlands eroded_badlands eroded_badlands",
            "20261219 1588 -1981 118 dark_forest dark_forest dark_forest dark_forest dark_forest pale_garden pale_garden",
            "20261219 -3906 -4254 67 swamp mangrove_swamp mangrove_swamp mangrove_swamp mangrove_swamp mangrove_swamp mangrove_swamp",
            "20261219 -5883 -3157 93 meadow meadow meadow cherry_grove cherry_grove cherry_grove cherry_grove",
            "20261219 -3316 -102 101 dark_forest dark_forest dark_forest dark_forest pale_garden pale_garden pale_garden",
            "20261219 -5618 5056 125 meadow meadow meadow cherry_grove cherry_grove cherry_grove cherry_grove",
            "20261219 -4820 2100 115 dark_forest dark_forest dark_forest dark_forest dark_forest pale_garden pale_garden",
            "20261219 -4367 3552 116 dark_forest dark_forest dark_forest dark_forest pale_garden pale_garden pale_garden"
    };

    @BeforeAll
    static void load() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        SeedWorld.preload().join();
    }

    private static LandPredictor land(long seed, SeedVersion version) {
        LandPredictor land = LandPredictor.of(SeedWorld.dimension(seed, Level.OVERWORLD).orElseThrow(), version);
        assertNotNull(land);
        return land;
    }

    @Test
    void biomesAndGroundAreTheOldGamesOwn() {
        for (int i = 0; i < MADE.length; i++) {
            LandPredictor land = null;
            String seed = "";
            for (String spot : SPOTS) {
                String[] s = spot.split(" ");
                if (!s[0].equals(seed)) {
                    seed = s[0];
                    land = land(Long.parseLong(seed), MADE[i]);
                }
                int x = Integer.parseInt(s[1]);
                int z = Integer.parseInt(s[2]);
                String where = MADE[i] + ", seed " + seed + " at " + x + " " + z;
                assertEquals("minecraft:" + s[4 + i], land.biomeName(land.biomeId(land.surfaceBiome(land.resolver(), x, z))), where);
                assertEquals(Integer.parseInt(s[3]), land.grid(x, z, 1, 1, 1).ground[0], where);
            }
        }
    }

    @Test
    void everyVersionHasATable() {
        var biomes = SeedWorld.dimension(4242, Level.OVERWORLD).orElseThrow().biomes();
        for (SeedVersion version : MADE) {
            assertTrue(OlderBiomes.table(version, biomes).values().size() > 7000, version.toString());
        }
        // the Nether and the End never changed
        SeedWorld.Dimension nether = SeedWorld.dimension(4242, Level.NETHER).orElseThrow();
        assertEquals(LandPredictor.of(nether, SeedVersion.V26_3).chunk(3, 5).biome[0], LandPredictor.of(nether, SeedVersion.V1_18).chunk(3, 5).biome[0]);
    }
}
