package com.mentalfrostbyte.jello.module.impl.combat.pvp;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

import java.util.List;
import java.util.Locale;

/** Distance from your eyes to the hitbox of the last player or mob you hit, in a HUD box. */
public class ReachDisplay extends Module {
    public ReachDisplay() {
        super(ModuleCategory.GUI, "Reach Display", "Shows the distance of your last landed hit");
        PvpTracker.ensureRegistered();
        PvpHudElement.register(this, "pvp.reach", "Reach Display", () -> List.of(new PvpHudElement.Row(JelloText.t("modtext.reachdisplay.reach", "Reach"), reach())));
    }

    static String reach() {
        double reach = PvpTracker.lastReach();
        return reach < 0.0 ? "-" : String.format(Locale.ROOT, "%.2f", reach);
    }
}
