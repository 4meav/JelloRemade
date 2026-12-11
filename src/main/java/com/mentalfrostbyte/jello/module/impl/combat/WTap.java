package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.combat.wtap.LegitWTap;
import com.mentalfrostbyte.jello.module.impl.combat.wtap.NormalWTap;

/** Sprint reset on hits for extra knockback. Same modes as upstream. */
public class WTap extends ModuleWithModuleSettings {
    public WTap() {
        super(ModuleCategory.COMBAT, "WTap", "Increase the knockback you give to players", new NormalWTap(), new LegitWTap());
    }
}
