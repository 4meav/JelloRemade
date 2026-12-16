package com.mentalfrostbyte.jello.module.impl.render.legit;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import org.jspecify.annotations.Nullable;

/**
 * Entity Toggles (Jello Legit, for FPS): stops drawing the chosen kinds of entity, everywhere or only beyond a
 * distance. Drawing only ({@code mixin.legitmods.LegitEntityRenderDispatcherMixin}): hidden entities stay in the
 * world with their hitboxes, can still be hit, picked up and used, and nothing is sent to the server. Players, the
 * camera entity and whatever you ride are never hidden.
 */
public class EntityToggles extends Module {
    /** The module while it is on, for the render mixin. */
    public static volatile @Nullable EntityToggles active;

    private final BooleanSetting itemFrames;
    private final BooleanSetting armorStands;
    private final BooleanSetting items;
    private final BooleanSetting orbs;
    private final BooleanSetting paintings;
    private final BooleanSetting fallingBlocks;
    private final BooleanSetting arrows;
    private final BooleanSetting minecarts;
    private final BooleanSetting displays;
    private final BooleanSetting fireworks;
    private final NumberSetting<Float> beyond;

    public EntityToggles() {
        super(ModuleCategory.RENDER, "Entity Toggles", "Stops drawing chosen entity types for more FPS");
        this.registerSetting(this.itemFrames = new BooleanSetting("Item Frames", "Hides item frames and glow item frames", true));
        this.registerSetting(this.armorStands = new BooleanSetting("Armor Stands", "Hides armor stands (servers also use them for holograms)", false));
        this.registerSetting(this.items = new BooleanSetting("Dropped Items", "Hides items on the ground", false));
        this.registerSetting(this.orbs = new BooleanSetting("XP Orbs", "Hides experience orbs", true));
        this.registerSetting(this.paintings = new BooleanSetting("Paintings", "Hides paintings", false));
        this.registerSetting(this.fallingBlocks = new BooleanSetting("Falling Blocks", "Hides falling sand, gravel, anvils and the like", false));
        this.registerSetting(this.arrows = new BooleanSetting("Arrows", "Hides arrows and tridents in flight or stuck in blocks", false));
        this.registerSetting(this.minecarts = new BooleanSetting("Minecarts", "Hides minecarts you are not riding", false));
        this.registerSetting(this.displays = new BooleanSetting("Display Entities", "Hides text, block and item displays", false));
        this.registerSetting(this.fireworks = new BooleanSetting("Fireworks", "Hides firework rockets", false));
        this.registerSetting(this.beyond = new NumberSetting<Float>("Beyond", "Only hide them farther away than this, in blocks (0: everywhere)", 0.0F, 0.0F, 64.0F, 1.0F));
    }

    @Override
    public void onEnable() {
        active = this;
    }

    @Override
    public void onDisable() {
        active = null;
    }

    /** After a config load, which sets the enabled flag without onEnable/onDisable. */
    @Override
    public void initialize() {
        super.initialize();
        active = this.isEnabled() ? this : null;
    }

    /** For the render mixin: true when this entity is not drawn this frame. */
    public boolean hides(Entity entity, double camX, double camY, double camZ) {
        if (entity instanceof Player || entity == mc.getCameraEntity() || (mc.player != null && entity == mc.player.getVehicle())) {
            return false;
        }
        if (!this.chosen(entity)) {
            return false;
        }
        float beyond = this.beyond.getCurrentValue();
        return beyond <= 0.0F || entity.distanceToSqr(camX, camY, camZ) > (double) beyond * beyond;
    }

    private boolean chosen(Entity entity) {
        if (entity instanceof ItemFrame) {
            return this.itemFrames.getCurrentValue();
        }
        if (entity instanceof ArmorStand) {
            return this.armorStands.getCurrentValue();
        }
        if (entity instanceof ItemEntity) {
            return this.items.getCurrentValue();
        }
        if (entity instanceof ExperienceOrb) {
            return this.orbs.getCurrentValue();
        }
        if (entity instanceof Painting) {
            return this.paintings.getCurrentValue();
        }
        if (entity instanceof FallingBlockEntity) {
            return this.fallingBlocks.getCurrentValue();
        }
        if (entity instanceof AbstractArrow) {
            return this.arrows.getCurrentValue();
        }
        if (entity instanceof AbstractMinecart) {
            return this.minecarts.getCurrentValue();
        }
        if (entity instanceof Display) {
            return this.displays.getCurrentValue();
        }
        return entity instanceof FireworkRocketEntity && this.fireworks.getCurrentValue();
    }
}
