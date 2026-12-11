package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.combat.criticals.AAC4Criticals;
import com.mentalfrostbyte.jello.module.impl.combat.criticals.HoverCriticals;
import com.mentalfrostbyte.jello.module.impl.combat.criticals.MinemenCriticals;
import com.mentalfrostbyte.jello.module.impl.combat.criticals.NoGroundCriticals;
import com.mentalfrostbyte.jello.module.impl.combat.criticals.PacketCriticals;

/**
 * Critical hits without jumping. Packet and NoGround are ported; Hover, Minemen and AAC 4 are P2 stubs.
 * Upstream's first mode, Minis, is dropped, so Packet is the default; a saved "Minis" falls back to it.
 */
public class Criticals extends ModuleWithModuleSettings {
    public Criticals() {
        super(ModuleCategory.COMBAT, "Criticals", "Automatically does criticals without jumping",
                new PacketCriticals(), new NoGroundCriticals(), new HoverCriticals(), new MinemenCriticals(), new AAC4Criticals());
    }
}
