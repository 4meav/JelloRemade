package com.mentalfrostbyte.jello.module.impl.player.nofall;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.AutoMLG;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowerPriority;

/**
 * NoFall's "Water Bucket" mode: AutoMLG merged into NoFall (MODULE_OWNERSHIP). Same behaviour and settings as
 * {@link AutoMLG}: falling more than 3 blocks with a water bucket in the hotbar, it aims at the landing block and
 * empties the bucket just before impact.
 * <p>The event bus only reads the methods a class declares itself, so AutoMLG's listeners are declared again here.
 */
public class WaterBucketNoFall extends AutoMLG {
    public WaterBucketNoFall() {
        super(ModuleCategory.PLAYER, "Water Bucket", "Places water under you before you land");
    }

    @Override
    @EventTarget
    public void onMove(EventMove event) {
        super.onMove(event);
    }

    @Override
    @EventTarget
    @LowerPriority
    public void onMotion(EventMotion event) {
        super.onMotion(event);
    }
}
