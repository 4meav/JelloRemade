package com.mentalfrostbyte.jello.module.impl.render.tweaks;

import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.module.settings.impl.StringListSetting;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Per-category and per-sound volume sliders, applied where {@code SoundEngine} works out a sound's volume
 * ({@code mixin.pvptweaks.SoundEngineVolumeMixin}, the same engine path SoundBlocker uses). Sliders only turn sounds
 * down (0 to 100 percent): the game's own volume is already the ceiling, so this never makes anything louder than
 * vanilla. "Sounds" lists {@code sound.id=percent} entries; {@code block.note_block.*=20} matches every id with that
 * prefix, and an id without a namespace is {@code minecraft}.
 */
public class BetterSounds extends TweakModule {
    private final StringListSetting named;
    private Map<Identifier, Float> exact = Map.of();
    private List<Map.Entry<String, Float>> prefixes = List.of();

    public BetterSounds() {
        super(ModuleCategory.MISC, "BetterSounds", "Sets the volume of single sounds and groups of sounds");
        this.registerSetting(new NumberSetting<Integer>("Footsteps", "Volume of footsteps, in percent", 100.0F, 0.0F, 100.0F, 1.0F));
        this.registerSetting(new NumberSetting<Integer>("Hits", "Volume of the sounds of hitting and getting hurt, in percent", 100.0F, 0.0F, 100.0F, 1.0F));
        this.registerSetting(new NumberSetting<Integer>("Explosions", "Volume of explosions, in percent", 100.0F, 0.0F, 100.0F, 1.0F));
        this.registerSetting(new NumberSetting<Integer>("Music discs", "Volume of music discs and jukeboxes, in percent", 100.0F, 0.0F, 100.0F, 1.0F));
        this.registerSetting(this.named = new StringListSetting("Sounds", "Sound ids and volumes, like entity.arrow.hit_player=50"));
        this.named.addObserver(setting -> this.refresh());
        this.refresh();
    }

    @Override
    protected void publish(boolean on) {
        if (on) {
            this.refresh();
            TweakHooks.sounds = this;
        } else if (TweakHooks.sounds == this) {
            TweakHooks.sounds = null;
        }
    }

    private void refresh() {
        Map<Identifier, Float> exact = new HashMap<>();
        List<Map.Entry<String, Float>> prefixes = new ArrayList<>();
        for (String text : this.named.getCurrentValue()) {
            int split = text.lastIndexOf('=');
            if (split <= 0) {
                continue;
            }

            float percent;
            try {
                percent = Float.parseFloat(text.substring(split + 1).trim());
            } catch (NumberFormatException e) {
                continue;
            }

            float factor = Math.max(0.0F, Math.min(100.0F, percent)) / 100.0F;
            String pattern = text.substring(0, split).trim().toLowerCase(Locale.ROOT);
            if (pattern.isEmpty()) {
                continue;
            }
            if (pattern.indexOf(':') < 0) {
                pattern = "minecraft:" + pattern;
            }
            if (pattern.endsWith("*")) {
                prefixes.add(Map.entry(pattern.substring(0, pattern.length() - 1), factor));
            } else {
                Identifier id = Identifier.tryParse(pattern);
                if (id != null) {
                    exact.put(id, factor);
                }
            }
        }
        this.exact = Map.copyOf(exact);
        this.prefixes = List.copyOf(prefixes);
    }

    /** The multiplier (0 to 1) for this sound's volume. */
    public float factor(SoundInstance instance) {
        Identifier id = instance.getIdentifier();
        String path = id.getPath();
        float factor = 1.0F;

        if (instance.getSource() == SoundSource.RECORDS) {
            factor *= this.percent("Music discs");
        }
        if (path.endsWith(".step") || path.endsWith(".step_ladder")) {
            factor *= this.percent("Footsteps");
        }
        if (path.startsWith("entity.player.attack.") || path.startsWith("entity.player.hurt")) {
            factor *= this.percent("Hits");
        }
        if (path.endsWith(".explode") || path.equals("entity.generic.explode")) {
            factor *= this.percent("Explosions");
        }

        Float own = this.exact.get(id);
        if (own != null) {
            factor *= own;
        }
        if (!this.prefixes.isEmpty()) {
            String text = id.toString();
            for (Map.Entry<String, Float> entry : this.prefixes) {
                if (text.startsWith(entry.getKey())) {
                    factor *= entry.getValue();
                }
            }
        }
        return factor;
    }

    private float percent(String setting) {
        return this.getNumberValueBySettingName(setting) / 100.0F;
    }
}
