package com.mentalfrostbyte.jello.optivisuals;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;

/**
 * The Animated textures chips (lane M3).
 * <ul>
 *   <li>Water, Lava, Fire and Portal freeze those textures' animation in the block atlas: each animated sprite gets its
 *   chip when the atlas makes its animation state ({@link AnimatedGroup}), and its tick is skipped while the chip is off.</li>
 *   <li>Redstone (redstone dust particles), Explosions (explosion particles) and Particles (every other particle) are
 *   filtered where particles are made.</li>
 *   <li>Mob spawners: the spawner's client tick is skipped, so the mob inside stops spinning and no flames come out.</li>
 * </ul>
 */
public final class VisualsAnimations {
    private static final Map<ParticleType<?>, Integer> PARTICLE_CHIPS = new IdentityHashMap<>();

    static {
        PARTICLE_CHIPS.put(ParticleTypes.DUST, VisualsPrefs.ANIM_REDSTONE);
        PARTICLE_CHIPS.put(ParticleTypes.EXPLOSION, VisualsPrefs.ANIM_EXPLOSIONS);
        PARTICLE_CHIPS.put(ParticleTypes.EXPLOSION_EMITTER, VisualsPrefs.ANIM_EXPLOSIONS);
    }

    private VisualsAnimations() {
    }

    /** The chip that animates the sprite {@code name}, or 0 for one no chip controls. */
    public static int spriteChip(Identifier name) {
        if (!"minecraft".equals(name.getNamespace())) {
            return 0;
        }
        return switch (name.getPath()) {
            case "block/water_still", "block/water_flow" -> VisualsPrefs.ANIM_WATER;
            case "block/lava_still", "block/lava_flow" -> VisualsPrefs.ANIM_LAVA;
            case "block/fire_0", "block/fire_1", "block/soul_fire_0", "block/soul_fire_1", "block/campfire_fire",
                 "block/soul_campfire_fire" -> VisualsPrefs.ANIM_FIRE;
            case "block/nether_portal" -> VisualsPrefs.ANIM_PORTAL;
            default -> 0;
        };
    }

    /** False while the chip of a sprite's animation is off (its frame stays where it is). */
    public static boolean spriteTicks(int chip) {
        return chip == 0 || (VisualsPrefs.animations & chip) != 0;
    }

    /** False for a particle whose chip is off: Redstone, Explosions, or Particles for all the rest. */
    public static boolean particleAllowed(ParticleOptions options) {
        int animations = VisualsPrefs.animations;
        if (animations == VisualsPrefs.ANIM_ALL) {
            return true;
        }
        Integer chip = PARTICLE_CHIPS.get(options.getType());
        return (animations & (chip != null ? chip : VisualsPrefs.ANIM_PARTICLES)) != 0;
    }

    /** Block-breaking crumbs are added without going through {@code createParticle}; they belong to Particles. */
    public static boolean particleAllowed(Particle particle) {
        return (VisualsPrefs.animations & VisualsPrefs.ANIM_PARTICLES) != 0 || !(particle instanceof TerrainParticle);
    }

    public static boolean spawnersAnimate() {
        return (VisualsPrefs.animations & VisualsPrefs.ANIM_SPAWNERS) != 0;
    }
}
