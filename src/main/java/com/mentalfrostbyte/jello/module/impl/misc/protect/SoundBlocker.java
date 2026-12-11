package com.mentalfrostbyte.jello.module.impl.misc.protect;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.StringListSetting;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * New (Meteor parity): silences chosen sounds, client and server ones alike. Three sources, all checked against the
 * sound's id when {@code SoundEngine.play} starts it ({@code mixin.protect.SoundEngineProtectMixin}):
 * <ul>
 * <li>"Sounds": vanilla sound events, picked from the registry with search;</li>
 * <li>presets: groups of loud or spammy sounds, as id prefixes;</li>
 * <li>"Other sounds": free text for server resource-pack sounds that are not in the registry. {@code entity.cat.*}
 * matches every id that starts with {@code entity.cat.}; without a namespace, {@code minecraft} is assumed.</li>
 * </ul>
 */
public class SoundBlocker extends Module {
    /** Sounds blocked since launch (dev check and debugging). */
    public static final AtomicInteger BLOCKED = new AtomicInteger();

    private record Preset(BooleanSetting setting, List<String> prefixes) {
    }

    private final SoundEventListSetting sounds;
    private final StringListSetting other;
    private final List<Preset> presets = new ArrayList<>();
    private Set<Identifier> exact = Set.of();
    private List<String> prefixes = List.of();
    /** What the caches were built from: config loads replace the lists without notifying observers. */
    private List<SoundEvent> builtSounds;
    private List<String> builtOther;
    private int builtPresets = -1;

    public SoundBlocker() {
        super(ModuleCategory.MISC, "SoundBlocker", "Blocks chosen sounds");
        this.registerSetting(this.sounds = new SoundEventListSetting("Sounds", "Vanilla sounds to block"));
        this.preset("Explosions", "Explosions, primed TNT and creepers", false,
                "entity.generic.explode", "entity.dragon_fireball.explode", "entity.tnt.primed", "entity.creeper.primed",
                "entity.wind_charge.wind_burst");
        this.preset("Boss and raid", "Wither, dragon, raid horn, end portal, elder guardian, sonic boom", false,
                "entity.wither.spawn", "entity.wither.death", "entity.wither.break_block", "entity.ender_dragon.death",
                "entity.ender_dragon.growl", "block.end_portal.spawn", "event.raid.horn", "entity.elder_guardian.curse",
                "entity.warden.sonic_boom");
        this.preset("Weather", "Rain and thunder", false, "weather.", "entity.lightning_bolt.");
        this.preset("Villagers", "Villagers and wandering traders", false, "entity.villager.", "entity.wandering_trader.");
        this.preset("Fireworks", "Firework launches and blasts", false, "entity.firework_rocket.");
        this.preset("Portals", "Nether portal hum and travel", false, "block.portal.");
        this.preset("Note blocks and bells", "Note blocks and bells", false, "block.note_block.", "block.bell.");
        this.registerSetting(this.other = new StringListSetting("Other sounds", "Sound ids to block; end with * to match a prefix"));

        this.refresh();
    }

    private void preset(String name, String description, boolean enabled, String... ids) {
        BooleanSetting setting = new BooleanSetting(name, description, enabled);
        this.registerSetting(setting);
        List<String> list = new ArrayList<>();
        for (String id : ids) {
            list.add("minecraft:" + id);
        }
        this.presets.add(new Preset(setting, List.copyOf(list)));
    }

    @Override
    public void onEnable() {
        this.refresh();
    }

    private int presetMask() {
        int mask = 0;
        for (int i = 0; i < this.presets.size(); i++) {
            if (this.presets.get(i).setting().getCurrentValue()) {
                mask |= 1 << i;
            }
        }
        return mask;
    }

    private void refresh() {
        this.builtSounds = this.sounds.getCurrentValue();
        this.builtOther = this.other.getCurrentValue();
        this.builtPresets = this.presetMask();
        Set<Identifier> exact = new HashSet<>();
        for (SoundEvent event : this.sounds.getCurrentValue()) {
            Identifier id = BuiltInRegistries.SOUND_EVENT.getKey(event);
            exact.add(id != null ? id : event.location());
        }

        List<String> prefixes = new ArrayList<>();
        for (Preset preset : this.presets) {
            if (preset.setting().getCurrentValue()) {
                prefixes.addAll(preset.prefixes());
            }
        }
        for (String text : this.other.getCurrentValue()) {
            String pattern = text.trim().toLowerCase(Locale.ROOT);
            if (pattern.isEmpty()) {
                continue;
            }
            if (pattern.indexOf(':') < 0) {
                pattern = "minecraft:" + pattern;
            }
            if (pattern.endsWith("*")) {
                prefixes.add(pattern.substring(0, pattern.length() - 1));
            } else {
                Identifier id = Identifier.tryParse(pattern);
                if (id != null) {
                    exact.add(id);
                }
            }
        }

        this.exact = Set.copyOf(exact);
        this.prefixes = List.copyOf(prefixes);
    }

    /** Whether the sound with this id is blocked. */
    public boolean blocks(Identifier id) {
        if (this.builtSounds != this.sounds.getCurrentValue() || this.builtOther != this.other.getCurrentValue()
                || this.builtPresets != this.presetMask()) {
            this.refresh();
        }
        if (this.exact.contains(id)) {
            return true;
        }
        String text = id.toString();
        for (String prefix : this.prefixes) {
            if (text.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /** From {@code SoundEngineProtectMixin}, on the render thread. */
    public static boolean shouldBlock(SoundInstance instance) {
        SoundBlocker module = Client.getInstance().getModule(SoundBlocker.class);
        if (module == null || !module.isEnabled() || instance == null || !module.blocks(instance.getIdentifier())) {
            return false;
        }
        BLOCKED.incrementAndGet();
        return true;
    }
}
