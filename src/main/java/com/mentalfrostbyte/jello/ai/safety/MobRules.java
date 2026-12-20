package com.mentalfrostbyte.jello.ai.safety;

/**
 * Which mobs Jello AI walks around and which it may hit (CR-B5-AI-MOBS), from plain facts so it can be tested.
 * {@link MobWatch} gathers them.
 */
public final class MobRules {
    private MobRules() {
    }

    /**
     * @param enemy     a hostile mob by kind (vanilla's {@code Enemy})
     * @param neutral   a kind that leaves the player alone until provoked (endermen, piglins, spiders, wolves, bees)
     * @param attacking it is going for someone now
     * @param hitPlayer it hit the player a moment ago
     * @param offLimits a player, anyone's pet, a villager or a trader
     * @param named     it has a name tag: somebody's
     * @param creeper   a creeper: hitting it brings it close, so back away
     * @param strong    a mob not to pick a fight with (a warden, a boss, a ravager, an iron golem, a creaking)
     */
    public record Facts(boolean enemy, boolean neutral, boolean attacking, boolean hitPlayer, boolean offLimits,
                        boolean named, boolean creeper, boolean strong) {
    }

    /** Dangerous to walk by: leave it room. */
    public static boolean avoid(Facts f) {
        return !f.offLimits() && (f.hitPlayer() || (f.neutral() ? f.attacking() : f.enemy()));
    }

    /** A mob that shoots does it from this far: a skeleton's sight. */
    static final double SHOOTS_FROM = 16;

    /** Too near for a player with little health: within {@code reach}, or wherever it can shoot from. */
    static boolean tooNear(boolean shoots, double distance, double reach) {
        return distance <= (shoots ? Math.max(reach, SHOOTS_FROM) : reach);
    }

    /**
     * May be hit when it blocks the way or hits the player. A neutral kind or a named mob only once it hit the player
     * itself: "attacking" may mean it hunts a sheep.
     */
    public static boolean fight(Facts f) {
        return avoid(f) && !f.creeper() && !f.strong() && (f.hitPlayer() || f.enemy() && !f.neutral() && !f.named());
    }
}
