package com.mentalfrostbyte.jello.module.impl.combat.pvp;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

import java.util.List;

/** Consecutive hits you landed without taking damage, in a HUD box. */
public class ComboCounter extends Module {
    public ComboCounter() {
        super(ModuleCategory.GUI, "Combo Counter", "Shows your hits in a row without taking damage");
        PvpTracker.ensureRegistered();
        PvpHudElement.register(this, "pvp.combo", "Combo Counter", () -> List.of(new PvpHudElement.Row(JelloText.t("modtext.combocounter.combo", "Combo"), String.valueOf(PvpTracker.combo()))));
    }
}
