package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mentalfrostbyte.jello.event.impl.game.action.EventClick;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashMap;
import java.util.Map;

/**
 * Particle Changer (PvP visuals, cosmetic only, nothing is sent to the server). The particle multiplier every PvP
 * client has: each crit and sharpness (enchanted hit) burst on a target is drawn "Crit Multiplier" and "Sharpness
 * Multiplier" times. "Always Crit" and "Always Sharpness" give every hit you land a burst even when vanilla would not
 * show one (Lunar's "always show sharpness"); the vanilla burst for that hit, which can arrive a few ticks later from
 * the server, is then dropped so it is not drawn twice. "Recolor" tints those particles (and damage indicators) and
 * the chosen types can be hidden.
 * <p>
 * Hooks: {@code mixin.legitmods.LegitParticleEngineMixin} (multiply, on {@code ParticleEngine.createTrackingEmitter},
 * where vanilla's crit and magic-crit bursts start), {@code mixin.pvpvisuals.PvpParticleEngineMixin} (hide) and
 * {@code PvpSingleQuadParticleMixin} (tint).
 */
public class ParticleChanger extends Module {
    /** The module while it is on, for the particle mixins. */
    public static volatile @Nullable ParticleChanger active;

    /** How long after an "Always" burst the vanilla burst of the same hit is dropped, in ticks. */
    private static final int DEDUPE_TICKS = 10;

    private final NumberSetting<Float> crit;
    private final NumberSetting<Float> sharpness;
    private final BooleanSetting alwaysCrit;
    private final BooleanSetting alwaysSharpness;
    private final BooleanSetting recolor;
    private final ColorSetting color;
    private final BooleanSetting hideCrit;
    private final BooleanSetting hideSharpness;
    private final BooleanSetting hideDamage;

    /** Entity id to the tick of this module's last "Always" burst on it, per type. Main thread only. */
    private final Map<Integer, Integer> alwaysCritAt = new HashMap<>();
    private final Map<Integer, Integer> alwaysSharpnessAt = new HashMap<>();
    /** True while this module spawns its own bursts, so the emitter hook does not multiply them again. */
    private boolean spawning;

    public ParticleChanger() {
        super(ModuleCategory.RENDER, "Particle Changer", "Multiplies, recolors or hides hit particles");
        this.registerSetting(this.crit = new NumberSetting<Float>("Crit Multiplier", "How many times each crit burst is drawn", 2.0F, 1.0F, 10.0F, 1.0F));
        this.registerSetting(this.sharpness = new NumberSetting<Float>("Sharpness Multiplier", "How many times each sharpness burst is drawn", 2.0F, 1.0F, 10.0F, 1.0F));
        this.registerSetting(this.alwaysCrit = new BooleanSetting("Always Crit", "Every hit you land shows crit particles", true));
        this.registerSetting(this.alwaysSharpness = new BooleanSetting("Always Sharpness", "Every hit you land shows sharpness particles", true));
        this.registerSetting(this.recolor = new BooleanSetting("Recolor", "Tints crit, sharpness and damage particles", false));
        this.registerSetting(this.color = new ColorSetting("Color", "The particle tint", 0xFF55AAFF));
        this.registerSetting(this.hideCrit = new BooleanSetting("Hide Crit", "Hides crit particles", false));
        this.registerSetting(this.hideSharpness = new BooleanSetting("Hide Sharpness", "Hides sharpness particles", false));
        this.registerSetting(this.hideDamage = new BooleanSetting("Hide Damage Indicator", "Hides the damage hearts", false));
        // The sliders were "extra bursts per hit" before they became multipliers.
        this.addLegacySettingName("Crit Particles", "Crit Multiplier");
        this.addLegacySettingName("Sharpness Particles", "Sharpness Multiplier");
    }

    @Override
    public void onEnable() {
        active = this;
        this.forget();
    }

    @Override
    public void onDisable() {
        active = null;
        this.forget();
    }

    /** After a config load, which sets the enabled flag without onEnable/onDisable. */
    @Override
    public void initialize() {
        super.initialize();
        active = this.isEnabled() ? this : null;
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.forget();
    }

    private void forget() {
        this.alwaysCritAt.clear();
        this.alwaysSharpnessAt.clear();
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

        int now = mc.player.tickCount;
        if (this.alwaysCritAt.size() > 256) {
            this.forget();
        }
        if (this.alwaysCrit.getCurrentValue()) {
            this.burst(living, ParticleTypes.CRIT, this.times(this.crit));
            this.alwaysCritAt.put(living.getId(), now);
        }
        if (this.alwaysSharpness.getCurrentValue()) {
            this.burst(living, ParticleTypes.ENCHANTED_HIT, this.times(this.sharpness));
            this.alwaysSharpnessAt.put(living.getId(), now);
        }
    }

    /**
     * For the particle engine, before vanilla starts a tracking emitter. Multiplies crit and sharpness bursts; returns
     * true to drop a vanilla burst that an "Always" burst already showed for the same hit.
     */
    public boolean onVanillaBurst(Entity entity, ParticleOptions options) {
        if (this.spawning || mc.player == null) {
            return false;
        }

        ParticleType<?> type = options.getType();
        Map<Integer, Integer> always;
        NumberSetting<Float> multiplier;
        if (type == ParticleTypes.CRIT) {
            always = this.alwaysCritAt;
            multiplier = this.crit;
        } else if (type == ParticleTypes.ENCHANTED_HIT) {
            always = this.alwaysSharpnessAt;
            multiplier = this.sharpness;
        } else {
            return false;
        }

        Integer at = always.get(entity.getId());
        if (at != null && Math.abs(mc.player.tickCount - at) <= DEDUPE_TICKS) {
            // Shown already, when the hit landed; this one is the server's copy of the same hit.
            always.remove(entity.getId());
            return true;
        }

        this.burst(entity, options, this.times(multiplier) - 1);
        return false;
    }

    private void burst(Entity entity, ParticleOptions options, int count) {
        if (count <= 0) {
            return;
        }
        this.spawning = true;
        try {
            for (int i = 0; i < count; i++) {
                mc.particleEngine.createTrackingEmitter(entity, options);
            }
        } finally {
            this.spawning = false;
        }
    }

    private int times(NumberSetting<Float> multiplier) {
        // An old config can hold 0 (the "extra bursts" sliders started at 0).
        return Math.max(1, Math.min(10, Math.round(multiplier.getCurrentValue())));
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
