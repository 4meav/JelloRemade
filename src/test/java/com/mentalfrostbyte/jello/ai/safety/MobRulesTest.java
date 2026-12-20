package com.mentalfrostbyte.jello.ai.safety;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Who Jello AI stays away from and who it may hit (CR-B5-AI-MOBS). */
class MobRulesTest {
    private static final class F {
        boolean enemy;
        boolean neutral;
        boolean attacking;
        boolean hit;
        boolean offLimits;
        boolean named;
        boolean creeper;
        boolean strong;

        MobRules.Facts get() {
            return new MobRules.Facts(this.enemy, this.neutral, this.attacking, this.hit, this.offLimits, this.named,
                    this.creeper, this.strong);
        }
    }

    private static void check(F f, boolean avoid, boolean fight) {
        org.junit.jupiter.api.Assertions.assertEquals(avoid, MobRules.avoid(f.get()), "avoid " + f.get());
        org.junit.jupiter.api.Assertions.assertEquals(fight, MobRules.fight(f.get()), "fight " + f.get());
    }

    @Test
    void hostileMobs() {
        F zombie = new F();
        zombie.enemy = true;
        check(zombie, true, true);
        zombie.named = true;
        check(zombie, true, false);
        zombie.hit = true;
        check(zombie, true, true);
    }

    @Test
    void creepersAndStrongMobsAreOnlyAvoided() {
        F creeper = new F();
        creeper.enemy = creeper.creeper = creeper.hit = true;
        check(creeper, true, false);
        F warden = new F();
        warden.enemy = warden.strong = warden.hit = true;
        check(warden, true, false);
    }

    @Test
    void neutralMobsOnlyOnceTheyHitThePlayer() {
        F piglin = new F();
        piglin.enemy = piglin.neutral = true;
        check(piglin, false, false);
        piglin.attacking = true;
        check(piglin, true, false);
        piglin.hit = true;
        check(piglin, true, true);
        F wolf = new F();
        wolf.neutral = true;
        check(wolf, false, false);
        wolf.hit = true;
        check(wolf, true, true);
    }

    @Test
    void neverPlayersPetsOrVillagersWhateverTheyDo() {
        F pet = new F();
        pet.offLimits = pet.hit = pet.attacking = pet.enemy = true;
        check(pet, false, false);
    }

    @Test
    void harmlessMobsAreLeftAlone() {
        assertFalse(MobRules.avoid(new F().get()));
        assertFalse(MobRules.fight(new F().get()));
        F cow = new F();
        cow.hit = true;
        assertTrue(MobRules.fight(cow.get()), "anything that hits the player may be hit back");
    }

    @Test
    void aMobThatShootsIsTooNearFromFurtherAway() {
        assertTrue(MobRules.tooNear(false, 7.5, 8));
        assertFalse(MobRules.tooNear(false, 12, 8), "a zombie has to walk over first");
        assertTrue(MobRules.tooNear(true, 12, 8));
        assertFalse(MobRules.tooNear(true, 17, 8), "out of its sight");
    }
}
