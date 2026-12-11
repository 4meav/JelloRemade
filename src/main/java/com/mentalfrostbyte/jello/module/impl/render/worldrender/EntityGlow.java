package com.mentalfrostbyte.jello.module.impl.render.worldrender;

import net.minecraft.world.entity.Entity;

import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Client-side glow for ESP. 1.16 {@code Entity.setGlowing} set shared flag 6 locally; on 26.x the client reads the
 * server's flag, so local writes are ignored. {@code mixin.worldrender.EntityRendererMixin} asks this class instead,
 * when the renderer fills {@code EntityRenderState.outlineColor}.
 * <p>
 * One provider at a time, keyed by its owner: ESP modes set it on enable and clear it on disable. A mode switch
 * enables the new mode before it disables the old one, so {@link #clear(Object)} only clears its own provider.
 */
public final class EntityGlow {
    private record Provider(Object owner, Predicate<Entity> glowing, ToIntFunction<Entity> color) {
    }

    private static volatile Provider provider;

    private EntityGlow() {
    }

    /**
     * @param owner   the module setting it; only it can {@link #clear(Object)} it
     * @param glowing which entities glow in addition to vanilla's own
     * @param color   outline RGB for those entities, or null to keep the team colour (1.16 VanillaESP behaviour)
     */
    public static synchronized void set(Object owner, Predicate<Entity> glowing, ToIntFunction<Entity> color) {
        provider = new Provider(owner, glowing, color);
    }

    /** Removes {@code owner}'s provider; does nothing if another owner set one since. */
    public static synchronized void clear(Object owner) {
        Provider current = provider;
        if (current != null && current.owner() == owner) {
            provider = null;
        }
    }

    /** Called from the mixin for every entity render-state extraction. */
    public static boolean isGlowing(Entity entity, boolean vanilla) {
        Provider current = provider;
        return vanilla || current != null && current.glowing().test(entity);
    }

    /** Called from the mixin; {@code vanillaColor} is {@code entity.getTeamColor()}. */
    public static int color(Entity entity, int vanillaColor) {
        Provider current = provider;
        if (current == null || current.color() == null || !current.glowing().test(entity)) {
            return vanillaColor;
        }
        return current.color().applyAsInt(entity);
    }
}
