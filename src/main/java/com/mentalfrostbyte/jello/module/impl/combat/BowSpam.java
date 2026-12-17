package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.BowItem;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * While you hold right-click with a bow, lets the arrow go as soon as it has drawn for "Charge" ticks; vanilla then
 * draws the next one at once. Shoots as fast as the bow allows, through normal use and release, with no extra packets
 * (a bow needs about 3 ticks of draw to fire at all; 20 is a full-power shot).
 */
public class BowSpam extends Module {
    public BowSpam() {
        super(ModuleCategory.COMBAT, "BowSpam", "Shoots arrows as fast as the bow allows");
        this.registerSetting(new NumberSetting<Float>("Charge", "Ticks of draw before each shot", 3.0F, 3.0F, 20.0F, 1.0F));
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || !player.isUsingItem() || !(player.getUseItem().getItem() instanceof BowItem)) {
            return;
        }
        if (player.getTicksUsingItem() >= this.getNumberValueBySettingName("Charge") && mc.options.keyUse.isDown()) {
            mc.gameMode.releaseUsingItem(player);
        }
    }
}
