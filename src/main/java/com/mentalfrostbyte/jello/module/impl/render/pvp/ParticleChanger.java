package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mentalfrostbyte.jello.event.impl.game.action.EventClick;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Particle Changer (PvP visuals, cosmetic only, nothing is sent to the server). On every hit you land it spawns extra
 * critical and sharpness (enchanted hit) particles on the target, like Lunar's "always show sharpness". "Recolor"
 * tints those particles (and damage indicators) and the chosen types can be hidden. The hooks are
 * {@code mixin.pvpvisuals.PvpParticleEngineMixin} (hide) and {@code PvpSingleQuadParticleMixin} (tint).
 */
public class ParticleChanger extends Module {
    /** The module while it is on, for the particle mixins. */
    public static volatile @Nullable ParticleChanger active;

    private final NumberSetting<Float> crit;
    private final NumberSetting<Float> sharpness;
    private final BooleanSetting recolor;
    private final ColorSetting color;
    private final BooleanSetting hideCrit;
    private final BooleanSetting hideSharpness;
    private final BooleanSetting hideDamage;

    public ParticleChanger() {
        super(ModuleCategory.RENDER, "Particle Changer", "Multiplies, recolors or hides hit particles");
        this.registerSetting(this.crit = new NumberSetting<Float>("Crit Particles", "Extra crit bursts on each hit you land", 2.0F, 0.0F, 10.0F, 1.0F));
        this.registerSetting(this.sharpness = new NumberSetting<Float>("Sharpness Particles", "Extra sharpness bursts on each hit you land", 2.0F, 0.0F, 10.0F, 1.0F));
        this.registerSetting(this.recolor = new BooleanSetting("Recolor", "Tints crit, sharpness and damage particles", false));
        this.registerSetting(this.color = new ColorSetting("Color", "The particle tint", 0xFF55AAFF));
        this.registerSetting(this.hideCrit = new BooleanSetting("Hide Crit", "Hides crit particles", false));
        this.registerSetting(this.hideSharpness = new BooleanSetting("Hide Sharpness", "Hides sharpness particles", false));
        this.registerSetting(this.hideDamage = new BooleanSetting("Hide Damage Indicator", "Hides the damage hearts", false));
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

    @EventTarget
    public void onClick(EventClick event) {
        if (event.getButton() != EventClick.Button.LEFT || mc.player == null || mc.level == null || mc.gui.screen() != null) {
            return;
        }

        Entity target = mc.crosshairPickEntity;
        if (!(target instanceof LivingEntity living) || !living.isAlive() || living == mc.player) {
            return;
        }

        for (int i = 0; i < Math.round(this.crit.getCurrentValue()); i++) {
            mc.particleEngine.createTrackingEmitter(living, ParticleTypes.CRIT);
        }

        for (int i = 0; i < Math.round(this.sharpness.getCurrentValue()); i++) {
            mc.particleEngine.createTrackingEmitter(living, ParticleTypes.ENCHANTED_HIT);
        }
    }

    /** For the particle engine: whether this particle is dropped. */
    public boolean hides(ParticleOptions options) {
        if (options.getType() == ParticleTypes.CRIT) {
            return this.hideCrit.getCurrentValue();
        }

        if (options.getType() == ParticleTypes.ENCHANTED_HIT) {
            return this.hideSharpness.getCurrentValue();
        }

        return options.getType() == ParticleTypes.DAMAGE_INDICATOR && this.hideDamage.getCurrentValue();
    }

    /** For the particle renderer: the tint (ARGB), or 0 when recoloring is off. */
    public int tint() {
        return this.recolor.getCurrentValue() ? (this.color.getCurrentValue() | 0xFF000000) : 0;
    }
}
