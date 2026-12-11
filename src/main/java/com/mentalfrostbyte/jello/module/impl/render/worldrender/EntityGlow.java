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
 * <p>
 * A mask-only provider ({@link #setMaskOnly}) makes entities glow only for their silhouettes in the outline target (the
 * world-mode mask, Shadow ESP): vanilla's outline overlay is skipped in frames where nothing else glows
 * ({@code mixin.worldrender.LevelRendererEntityOutlineMixin}).
 */
public final class EntityGlow {
    private record Provider(Object owner, Predicate<Entity> glowing, ToIntFunction<Entity> color, boolean maskOnly) {
    }

    private static volatile Provider provider;
    /** An entity glowed for vanilla's own reasons since the last outline overlay. */
    private static volatile boolean vanillaGlowSeen;

    private EntityGlow() {
    }

    /**
     * @param owner   the module setting it; only it can {@link #clear(Object)} it
     * @param glowing which entities glow in addition to vanilla's own
     * @param color   outline RGB for those entities, or null to keep the team colour (1.16 VanillaESP behaviour)
     */
    public static synchronized void set(Object owner, Predicate<Entity> glowing, ToIntFunction<Entity> color) {
        provider = new Provider(owner, glowing, color, false);
    }

    /** As {@link #set}, but the glow only feeds the silhouette mask: vanilla's outline overlay is not drawn for it. */
    public static synchronized void setMaskOnly(Object owner, Predicate<Entity> glowing, ToIntFunction<Entity> color) {
        provider = new Provider(owner, glowing, color, true);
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
        if (vanilla) {
            vanillaGlowSeen = true;
            return true;
        }
        Provider current = provider;
        return current != null && current.glowing().test(entity);
    }

    /**
     * Called before vanilla draws the outline overlay each frame: true to skip it, when the provider is mask-only and
     * no entity glowed for vanilla's own reasons since the last call.
     */
    public static boolean hidesVanillaOutline() {
        boolean seen = vanillaGlowSeen;
        vanillaGlowSeen = false;
        Provider current = provider;
        return current != null && current.maskOnly() && !seen;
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
