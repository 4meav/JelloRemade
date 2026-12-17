package com.mentalfrostbyte.jello.module.impl.combat.crystal;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.impl.combat.util.BlockPlaceModule;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Places a cobweb where your target stands (and at its head with "Head too"), slowing it down. Cobwebs have no
 * collision, so they go in the target's own block.
 */
public class AutoWeb extends BlockPlaceModule {
    public AutoWeb() {
        super("AutoWeb", "Places cobwebs on your target");
        this.registerSetting(new ModeSetting("Target", "Which enemy to web", 0, "Closest", "Lowest health"));
        this.registerSetting(new NumberSetting<Float>("Range", "How far away webs are placed", 4.5F, 1.0F, 6.0F, 0.1F));
        this.registerSetting(new BooleanSetting("Head too", "Also places a web at the target's head", false));
        this.registerSetting(new NumberSetting<Float>("Delay", "Ticks between webs", 2.0F, 0.0F, 20.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Rotate", "Looks at the block before placing", true));
        this.registerSetting(new BooleanSetting("Placement preview", "Shows where the web goes", true));
    }

    @Override
    protected boolean isItem(ItemStack stack) {
        return stack.is(Items.COBWEB);
    }

    @Override
    protected List<BlockPos> wanted(LocalPlayer player, ClientLevel level) {
        List<BlockPos> wanted = new ArrayList<>();
        LivingEntity target = AutoTrap.pick(this.range() + 1.0, this.getStringSettingValueByName("Target"));
        if (target == null) {
            return wanted;
        }
        BlockPos feet = CombatHelper.feet(target);
        wanted.add(feet);
        if (this.getBooleanValueFromSettingName("Head too")) {
            wanted.add(feet.above());
        }
        return wanted;
    }

    @EventTarget
    @Override
    public void onMotion(EventMotion event) {
        super.onMotion(event);
    }

    @EventTarget
    @Override
    public void onRender3D(EventRender3D event) {
        super.onRender3D(event);
    }

    @EventTarget
    @Override
    public void onRender2D(EventRender2DCustom event) {
        super.onRender2D(event);
    }
}
