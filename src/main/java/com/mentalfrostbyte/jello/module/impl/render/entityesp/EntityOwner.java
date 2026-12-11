package com.mentalfrostbyte.jello.module.impl.render.entityesp;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.PositionUtil;
import com.mentalfrostbyte.mixin.espe.ProjectileAccessor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.projectile.Projectile;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Owner names above tamed animals (and horses) and projectiles. The name is the owner entity's if it is loaded, else
 * the tab list's, else the profile cache's ({@code usercache.json}), else "Unknown". Positions are projected in
 * EventRender3D (compat world mode) and the Jello tags drawn in EventRender2DCustom, so they keep their size.
 */
public class EntityOwner extends Module {
    public static final String UNKNOWN = "Unknown";
    private final List<Label> labels = new ArrayList<>();

    /** A projected tag: screen position (Sigma units) of its bottom centre, depth, text. */
    public record Label(Entity entity, double x, double y, double depth, String name, String caption) {
    }

    public EntityOwner() {
        super(ModuleCategory.RENDER, "EntityOwner", "Shows who owns tamed animals and projectiles");
        this.registerSetting(new BooleanSetting("Animals", "Owners of tamed animals", true));
        this.registerSetting(new BooleanSetting("Projectiles", "Shooters of arrows, tridents and other projectiles", true));
        this.registerSetting(new NumberSetting("Range", "How far owners are shown", 64.0F, 8.0F, 128.0F, 4.0F));
    }

    @Override
    public void onDisable() {
        this.labels.clear();
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        this.labels.clear();
        if (mc.player == null || mc.level == null) {
            return;
        }
        double range = this.getNumberValueBySettingName("Range");
        boolean animals = this.getBooleanValueFromSettingName("Animals");
        boolean projectiles = this.getBooleanValueFromSettingName("Projectiles");
        for (Entity entity : mc.level.entitiesForRendering()) {
            boolean ownable = animals && entity instanceof OwnableEntity && entity instanceof LivingEntity;
            boolean projectile = projectiles && entity instanceof Projectile;
            if (!ownable && !projectile || entity.isInvisible() || mc.player.distanceToSqr(entity) > range * range) {
                continue;
            }
            UUID owner = ownerId(entity);
            if (owner == null) {
                continue;
            }
            PositionUtil.Vector3d rel = PositionUtil.getRelativePosition(entity);
            // Above the vanilla name tag when the entity has one.
            double above = entity.hasCustomName() ? 0.75 : 0.25;
            double[] screen = RenderUtil.worldToScreen(rel.x, rel.y + entity.getBbHeight() + above, rel.z);
            if (screen != null && screen[2] >= 0.0 && screen[2] < 1.0) {
                this.labels.add(new Label(entity, screen[0], screen[1], screen[2], ownerName(entity, owner),
                        ownable ? "Owner" : "Shooter"));
            }
        }
        this.labels.sort(Comparator.comparingDouble(Label::depth).reversed());
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        if (mc.player == null) {
            return;
        }
        int accent = ClientColors.LIGHT_GREYISH_BLUE.getColor();
        for (Label label : this.labels) {
            GL11.glPushMatrix();
            GL11.glTranslated(label.x(), label.y(), 0.0);
            JelloTag.draw(-JelloTag.height(label.caption()), label.name(), label.caption(), accent);
            GL11.glPopMatrix();
        }
        // Back to the HUD frame's alpha test (GREATER 0.1) for later HUD draws.
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** The labels of the last frame (dev harness check). */
    public List<Label> labels() {
        return this.labels;
    }

    /** The owner's UUID of a tamed animal or a projectile, or null when it has none. */
    public static @Nullable UUID ownerId(Entity entity) {
        EntityReference<?> reference = null;
        if (entity instanceof OwnableEntity ownable) {
            reference = ownable.getOwnerReference();
        } else if (entity instanceof Projectile projectile) {
            reference = ((ProjectileAccessor) projectile).sigma$owner();
        }
        return reference != null ? reference.getUUID() : null;
    }

    /** The owner's name: the loaded owner entity, the tab list, the profile cache, else {@link #UNKNOWN}. */
    public static String ownerName(Entity entity, UUID owner) {
        return firstKnown(owner, List.of(
                id -> {
                    Entity loaded = mc.level != null ? mc.level.getEntity(id) : null;
                    return loaded != null ? loaded.getName().getString() : null;
                },
                id -> {
                    PlayerInfo info = mc.getConnection() != null ? mc.getConnection().getPlayerInfo(id) : null;
                    return info != null ? info.getProfile().name() : null;
                },
                id -> {
                    Optional<NameAndId> cached = mc.services().nameToIdCache().get(id);
                    return cached.map(NameAndId::name).orElse(null);
                }));
    }

    /** The first non-blank name a source knows for {@code id}, in order, else {@link #UNKNOWN}. */
    static String firstKnown(UUID id, List<Function<UUID, @Nullable String>> sources) {
        for (Function<UUID, @Nullable String> source : sources) {
            String name = source.apply(id);
            if (name != null && !name.isBlank()) {
                return name;
            }
        }
        return UNKNOWN;
    }
}
