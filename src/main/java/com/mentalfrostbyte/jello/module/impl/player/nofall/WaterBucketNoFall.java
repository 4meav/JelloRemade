package com.mentalfrostbyte.jello.module.impl.player.nofall;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.AutoMLG;

/**
 * NoFall's "Water Bucket" mode: AutoMLG merged into NoFall (MODULE_OWNERSHIP). Same behaviour and settings as
 * {@link AutoMLG}: falling more than 3 blocks with a water bucket in the hotbar, it aims at the landing block and
 * empties the bucket just before impact.
 */
@InDevelopment
public class WaterBucketNoFall extends AutoMLG {
    public WaterBucketNoFall() {
        super(ModuleCategory.PLAYER, "Water Bucket", "Places water under you before you land");
    }
}
