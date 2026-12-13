package com.mentalfrostbyte.jello.module.impl.combat.pvp;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;

import java.util.List;

/** Combo, last reach and clicks per second in one HUD box. */
public class PvpInfo extends Module {
    public PvpInfo() {
        super(ModuleCategory.GUI, "PvP Info", "Shows combo, last reach and CPS in one box");
        PvpTracker.ensureRegistered();
        PvpHudElement.register(this, "pvp.info", "PvP Info", () -> List.of(
                new PvpHudElement.Row("Combo", String.valueOf(PvpTracker.combo())),
                new PvpHudElement.Row("Reach", ReachDisplay.reach()),
                new PvpHudElement.Row("CPS", String.valueOf(PvpTracker.cps()))));
    }
}
