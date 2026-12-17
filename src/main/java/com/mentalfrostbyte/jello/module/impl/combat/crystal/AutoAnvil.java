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
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AnvilBlock;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;

/**
 * Drops anvils on your target: places one "Height" blocks above its head when the air between is clear, so it falls
 * on the target. Works on a target that cannot step away (in a hole or webbed), not under AutoTrap's roof block.
 */
public class AutoAnvil extends BlockPlaceModule {
    public AutoAnvil() {
        super("AutoAnvil", "Drops anvils on your target");
        this.registerSetting(new ModeSetting("Target", "Which enemy to drop anvils on", 0, "Closest", "Lowest health"));
        this.registerSetting(new NumberSetting<Float>("Range", "How far away anvils are placed", 4.5F, 1.0F, 6.0F, 0.1F));
        this.registerSetting(new NumberSetting<Float>("Height", "Blocks above the target's head", 2.0F, 1.0F, 5.0F, 1.0F));
        this.registerSetting(new NumberSetting<Float>("Delay", "Ticks between anvils", 10.0F, 0.0F, 40.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Air place", "Places with nothing next to the anvil", true));
        this.registerSetting(new BooleanSetting("Rotate", "Looks at the block before placing", true));
        this.registerSetting(new BooleanSetting("Placement preview", "Shows where the anvil goes", true));
    }

    @Override
    protected boolean isItem(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof AnvilBlock;
    }

    @Override
    protected List<BlockPos> wanted(LocalPlayer player, ClientLevel level) {
        LivingEntity target = AutoTrap.pick(this.range() + 3.0, this.getStringSettingValueByName("Target"));
        if (target == null) {
            return List.of();
        }
        BlockPos head = CombatHelper.feet(target).above();
        int height = (int) this.getNumberValueBySettingName("Height");
        for (int dy = 1; dy < height; dy++) {
            if (!level.getBlockState(head.above(dy)).getCollisionShape(level, head.above(dy)).isEmpty()) {
                return List.of();
            }
        }
        return List.of(head.above(height));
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
