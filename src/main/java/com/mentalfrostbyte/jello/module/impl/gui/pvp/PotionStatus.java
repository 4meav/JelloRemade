package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.hud.SigmaHudElement.Anchor;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.world.effect.MobEffectInstance;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Your active effects: a colour dot (the effect's own colour), its name and the time left. */
public class PotionStatus extends PvpHudModule {
    public static final String AMBIENT = "Beacon effects";

    public PotionStatus() {
        super("Potion Status", "Shows your active potion effects and their time left", "pvp.potions", Anchor.MIDDLE_RIGHT, 10, 0);
        this.registerSetting(new BooleanSetting(AMBIENT, "Include effects from beacons and conduits", true));
    }

    private static String name(MobEffectInstance effect) {
        String name = effect.getEffect().value().getDisplayName().getString();
        int level = effect.getAmplifier() + 1;
        return level <= 1 ? name : name + " " + Language.getInstance().getOrDefault("enchantment.level." + level, String.valueOf(level));
    }

    private static String time(MobEffectInstance effect) {
        if (effect.isInfiniteDuration()) {
            return "**:**";
        }
        int seconds = Math.max(0, effect.getDuration() / 20);
        return seconds >= 3600 ? String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    @Override
    protected List<Row> rows() {
        Minecraft mc = Minecraft.getInstance();
        List<Row> rows = new ArrayList<>();
        if (mc.player == null) {
            return rows;
        }

        boolean ambient = this.getBooleanValueFromSettingName(AMBIENT);
        List<MobEffectInstance> effects = new ArrayList<>();
        for (MobEffectInstance effect : mc.player.getActiveEffects()) {
            if (ambient || !effect.isAmbient()) {
                effects.add(effect);
            }
        }
        effects.sort(Comparator.comparing(PotionStatus::name));
        for (MobEffectInstance effect : effects) {
            rows.add(Row.swatch(0xFF000000 | effect.getEffect().value().getColor(), name(effect), time(effect)));
        }
        return rows;
    }

    @Override
    protected List<Row> sampleRows() {
        return List.of(Row.swatch(0xFF7CAFC6, JelloText.t("modtext.potionstatus.sampleSpeed", "Speed II"), "1:23"), Row.swatch(0xFFE49A3A, JelloText.t("modtext.potionstatus.sampleFire", "Fire Resistance"), "4:50"),
                Row.swatch(0xFF932423, JelloText.t("modtext.potionstatus.sampleStrength", "Strength"), "0:31"));
    }
}
