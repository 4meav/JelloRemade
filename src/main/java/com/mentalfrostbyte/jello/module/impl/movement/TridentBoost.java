package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;

/**
 * A stronger Riptide: the launch is multiplied by "Multiplier", and with "On land" a Riptide trident also works out
 * of water and rain. Both are read by {@code TridentBoostMixin} on the local player only. On land the server does
 * not launch you itself, so how far that gets depends on the server.
 */
public class TridentBoost extends Module {
    public TridentBoost() {
        super(ModuleCategory.MOVEMENT, "TridentBoost", "Stronger Riptide that also works on land");
        this.registerSetting(new NumberSetting<>("Multiplier", "Launch strength", 2.0F, 1.0F, 5.0F, 0.1F));
        this.registerSetting(new BooleanSetting("On land", "Riptide out of water and rain", true));
    }

    /** Read by {@code TridentBoostMixin}. */
    public float multiplier() {
        return this.isEnabled() ? this.getNumberValueBySettingName("Multiplier") : 1.0F;
    }

    /** Read by {@code TridentBoostMixin}. */
    public boolean onLand() {
        return this.isEnabled() && this.getBooleanValueFromSettingName("On land");
    }
}
