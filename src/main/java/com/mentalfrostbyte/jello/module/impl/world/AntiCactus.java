package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.event.impl.game.world.EventBlockCollision;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code world/AntiCactus}: cactus gets a full-width collision box so the player never touches it,
 * fire (and soul fire, {@link BaseFireBlock}) a solid one so the player cannot walk in. With "Above", the cactus box
 * is a full block, so standing on it does not hurt either (upstream used 0.999, which still overlaps the block on
 * 26.x's inside-block check).
 * <p>Reads block state only (CR-M2-5: the collision hook's thread is not documented yet).
 */
@InDevelopment
public class AntiCactus extends Module {
    public AntiCactus() {
        super(ModuleCategory.WORLD, "AntiCactus", "Prevent you from taking damage from cactus");
        this.registerSetting(new BooleanSetting("Above", "Avoid damage above cactus also", true));
    }

    @EventTarget
    public void onBlockCollision(EventBlockCollision event) {
        BlockState state = mc.level.getBlockState(event.getBlockPos());
        if (state.getBlock() instanceof CactusBlock) {
            event.setVoxelShape(Shapes.box(0.0, 0.0, 0.0, 1.0, this.getBooleanValueFromSettingName("Above") ? 1.0 : 0.9375, 1.0));
        } else if (state.getBlock() instanceof BaseFireBlock) {
            event.setVoxelShape(Shapes.box(-0.01, 0.0, -0.01, 1.02, 1.9375, 1.02));
        }
    }
}
