package com.mentalfrostbyte.jello.module.impl.movement.step;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventSafeWalk;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.Step;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code step/VanillaStep}. Upstream used the SafeWalk event as a per-move hook: 0.5 during the
 * sneak edge check (pre), the maximum for the collision step-up that follows (post), so sneaking does not walk off
 * multi-block drops. Same here through the {@code STEP_HEIGHT} attribute. The setting name keeps upstream's typo.
 */
@InDevelopment
public class VanillaStep extends Module {
    public VanillaStep() {
        super(ModuleCategory.MOVEMENT, "Vanilla", "Step for Vanilla");
        this.registerSetting(new NumberSetting<>("Maximum heigh", "Maximum heigh", 2.0F, 1.0F, 10.0F, 0.5F));
    }

    @Override
    public void onDisable() {
        Step.resetStepHeight();
    }

    @EventTarget
    public void onSafeWalk(EventSafeWalk event) {
        if (mc.player != null) {
            Step.setStepHeight(event.isOnEdge() ? 0.5 : this.getNumberValueBySettingName("Maximum heigh"));
        }
    }
}
