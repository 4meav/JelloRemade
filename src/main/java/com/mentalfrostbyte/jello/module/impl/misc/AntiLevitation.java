package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * AntiLevitation, under its 1.16 name (parity; configs saved as "NoStatusEffects" load through that legacy name,
 * CR-1): removes the chosen effects on the client every tick. Levitation (on by default, as upstream) stops you floating up, since your client moves you;
 * Blindness, Darkness and Nausea are only drawn by the client, so removing them just clears the view. The server still
 * has every effect.
 */
public class AntiLevitation extends Module {
    public AntiLevitation() {
        super(ModuleCategory.MISC, "AntiLevitation", "Removes levitation effects");
        this.addLegacyName("NoStatusEffects");
        this.registerSetting(new BooleanSetting("Levitation", "Removes levitation", true));
        this.registerSetting(new BooleanSetting("Blindness", "Removes blindness (view only)", false));
        this.registerSetting(new BooleanSetting("Darkness", "Removes darkness (view only)", false));
        this.registerSetting(new BooleanSetting("Nausea", "Removes nausea (view only)", false));
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null) {
            return;
        }
        this.remove(player, "Levitation", MobEffects.LEVITATION);
        this.remove(player, "Blindness", MobEffects.BLINDNESS);
        this.remove(player, "Darkness", MobEffects.DARKNESS);
        this.remove(player, "Nausea", MobEffects.NAUSEA);
    }

    private void remove(LocalPlayer player, String setting, Holder<MobEffect> effect) {
        if (this.getBooleanValueFromSettingName(setting) && player.hasEffect(effect)) {
            player.removeEffect(effect);
        }
    }
}
