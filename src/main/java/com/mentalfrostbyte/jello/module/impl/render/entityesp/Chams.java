package com.mentalfrostbyte.jello.module.impl.render.entityesp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;

/**
 * Chams: entities drawn again, without depth, on top of the world, so they show through walls.
 * <p>
 * <b>Where it hooks on 26.x.</b> Entities are no longer drawn while they are visited: renderers <i>submit</i> model
 * parts to a {@code SubmitNodeCollector}, and the level executes the queued submits by phase (solid, translucent,
 * outline, ...). Every entity model part (body, armor and other layers, the end crystal) funnels into
 * {@code SubmitNodeCollection.submitModel}, every item into {@code submitItem}. One phase has no depth at all: the
 * shared {@code seeThrough} phase, which vanilla fills with see-through name tags and executes in its own
 * "See through features" pass after the whole level (main colour target only, no depth attachment). Chams adds a copy
 * of each flagged part to that phase (see {@link EspeRender}): a {@code ModelFeatureRenderer.Submit} with a chams render
 * type whose pipeline has no depth state ({@link ChamsRenderTypes}), full-bright, tinted with the chams colour and
 * alpha. The copy re-poses the shared model from the entity's render state, like vanilla's own submits.
 * <p>
 * Flags are set at render-state extraction (Fabric render-state data), so the hook needs no entity reference, and
 * are only honoured while the level renders (inventory previews stay plain). Flagged entities also skip the section
 * occlusion check during extraction, or entities behind enough terrain would not be submitted at all.
 * <p>
 * Limits: the layer is drawn over everything, including the entity itself when it is in view (there is no depth to
 * test "behind walls only"); with alpha below 1 overlapping parts blend twice. Dropped items use the vanilla item
 * outline render type (flat, opaque, colour only); held items, glint and energy-swirl overlays are not copied.
 */
public class Chams extends Module {
    public Chams() {
        super(ModuleCategory.RENDER, "Chams", "Shows entities through walls");
        this.registerSetting(new ModeSetting("Mode", "Textured keeps the skin, Flat draws a plain silhouette", "Textured", "Textured", "Flat"));
        this.registerSetting(new ColorSetting("Color", "Tint (Textured) or silhouette colour (Flat)", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
        this.registerSetting(new NumberSetting("Alpha", "Opacity of the see-through layer", 0.6F, 0.1F, 1.0F, 0.05F));
        this.registerSetting(new BooleanSetting("Fill", "Filled faces; off draws a wireframe", true));
        this.registerSetting(new BooleanSetting("Players", "Chams on players", true));
        this.registerSetting(new BooleanSetting("Mobs", "Chams on hostile mobs", true));
        this.registerSetting(new BooleanSetting("Animals", "Chams on passive mobs", false));
        this.registerSetting(new BooleanSetting("Items", "Chams on dropped items (flat)", false));
        this.registerSetting(new BooleanSetting("Crystals", "Chams on end crystals", true));
    }

    public boolean isTextured() {
        return "Textured".equals(this.getStringSettingValueByName("Mode"));
    }

    /** The ARGB chams colour for {@code entity}, or 0 when it gets none. */
    public int colorFor(Entity entity) {
        if (entity == mc.player || !this.shows(entity)) {
            return 0;
        }
        int alpha = Math.round(Math.clamp(this.getNumberValueBySettingName("Alpha"), 0.1F, 1.0F) * 255.0F);
        return ARGB.color(alpha, this.parseSettingValueToIntBySettingName("Color") & 0xFFFFFF);
    }

    private boolean shows(Entity entity) {
        if (entity instanceof Avatar) {
            return this.getBooleanValueFromSettingName("Players") && !EspTargets.isBot(entity);
        } else if (entity instanceof ItemEntity) {
            return this.getBooleanValueFromSettingName("Items");
        } else if (entity instanceof EndCrystal) {
            return this.getBooleanValueFromSettingName("Crystals");
        } else if (entity instanceof ArmorStand || !(entity instanceof LivingEntity)) {
            return false;
        }
        return this.getBooleanValueFromSettingName(entity instanceof Enemy ? "Mobs" : "Animals");
    }
}
