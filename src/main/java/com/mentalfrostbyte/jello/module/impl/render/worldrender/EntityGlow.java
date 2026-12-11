package com.mentalfrostbyte.jello.module.impl.render.worldrender;

import net.minecraft.world.entity.Entity;

import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Client-side glow for ESP. 1.16 {@code Entity.setGlowing} set shared flag 6 locally; on 26.x the client reads the
 * server's flag, so local writes are ignored. {@code mixin.worldrender.EntityRendererMixin} asks this class instead,
 * when the renderer fills {@code EntityRenderState.outlineColor}.
 * <p>
 * One provider at a time: ESP modes set it on enable and clear it on disable (Vanilla mode and Shadow mode never run
 * together, they are modes of the same module).
 */
public final class EntityGlow {
    private static volatile Predicate<Entity> glowing;
    private static volatile ToIntFunction<Entity> color;

    private EntityGlow() {
    }

    /**
     * @param glowing which entities glow in addition to vanilla's own
     * @param color   outline RGB for those entities, or null to keep the team colour (1.16 VanillaESP behaviour)
     */
    public static void set(Predicate<Entity> glowing, ToIntFunction<Entity> color) {
        EntityGlow.glowing = glowing;
        EntityGlow.color = color;
    }

    public static void clear() {
        glowing = null;
        color = null;
    }

    /** Called from the mixin for every entity render-state extraction. */
    public static boolean isGlowing(Entity entity, boolean vanilla) {
        Predicate<Entity> provider = glowing;
        return vanilla || provider != null && provider.test(entity);
    }

    /** Called from the mixin; {@code vanillaColor} is {@code entity.getTeamColor()}. */
    public static int color(Entity entity, int vanillaColor) {
        Predicate<Entity> provider = glowing;
        ToIntFunction<Entity> colorProvider = color;
        if (provider == null || colorProvider == null || !provider.test(entity)) {
            return vanillaColor;
        }
        return colorProvider.applyAsInt(entity);
    }
}
