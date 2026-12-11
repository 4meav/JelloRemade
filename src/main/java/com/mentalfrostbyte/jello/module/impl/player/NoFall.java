package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.player.nofall.CancelNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.Hypixel2NoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.HypixelNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.NCPSpigotNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.OldHypixelNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.VanillaLegitNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.VanillaNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.VerusNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.VulcanPhaseNoFall;
import com.mentalfrostbyte.jello.module.impl.player.nofall.WaterBucketNoFall;

/**
 * Port of upstream {@code player/NoFall}; the mode setting keeps its custom name "Mode". Mode order is upstream's,
 * minus AAC (dropped: a NaN Y position disconnects on modern servers, 02 §6.1). An old config with Mode=AAC falls
 * back to Vanilla. P2 modes (Hypixel, Hypixel2, NCPSpigot, OldHypixel, Verus, VulcanPhase) stay F3's
 * {@code @InDevelopment} stubs until ported. "Water Bucket" (last, so old mode indexes keep their meaning) is AutoMLG
 * merged in per the ownership note.
 */
@InDevelopment
public class NoFall extends ModuleWithModuleSettings {
    public NoFall() {
        super(
                ModuleCategory.PLAYER,
                "NoFall",
                "Avoid you from getting fall damages",
                "Mode",
                new VanillaNoFall(),
                new CancelNoFall(),
                new HypixelNoFall(),
                new Hypixel2NoFall(),
                new NCPSpigotNoFall(),
                new OldHypixelNoFall(),
                new VanillaLegitNoFall(),
                new VerusNoFall(),
                new VulcanPhaseNoFall(),
                new WaterBucketNoFall()
        );
    }
}
