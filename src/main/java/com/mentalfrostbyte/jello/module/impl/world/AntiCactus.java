package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.event.impl.game.world.EventBlockCollision;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code world/AntiCactus}: cactus gets a full-width collision box so the player never touches it,
 * fire (and soul fire, {@link BaseFireBlock}) a solid one so the player cannot walk in. With "Above", the cactus box
 * is a full block, so standing on it does not hurt either (upstream used 0.999, which still overlaps the block on
 * 26.x's inside-block check).
 * <p>AvoidHazards (module wave, movement lane) is folded in here rather than added as a second module, since M2DevCheck
 * tests AntiCactus by name. The extra hazards get a full-block box you walk over instead of into: lava (not while
 * already in it, so you can still climb out), sweet berry bushes, wither roses and powder snow. They are off by
 * default, so the upstream behaviour is unchanged until turned on; "Fire" defaults on, as upstream always did it.
 * <p>Reads block state only (CR-M2-5: the collision hook's thread is not documented yet).
 */
public class AntiCactus extends Module {
    private static final VoxelShape FULL_BLOCK = Shapes.block();

    public AntiCactus() {
        super(ModuleCategory.WORLD, "AntiCactus", "Prevent you from taking damage from cactus");
        this.registerSetting(new BooleanSetting("Above", "Avoid damage above cactus also", true));
        this.registerSetting(new BooleanSetting("Fire", "Keep out of fire", true));
        this.registerSetting(new BooleanSetting("Lava", "Walk over lava instead of into it", false));
        this.registerSetting(new BooleanSetting("Berry bushes", "Keep out of sweet berry bushes", false));
        this.registerSetting(new BooleanSetting("Wither roses", "Keep out of wither roses", false));
        this.registerSetting(new BooleanSetting("Powder snow", "Walk on powder snow", false));
    }

    @EventTarget
    public void onBlockCollision(EventBlockCollision event) {
        BlockState state = mc.level.getBlockState(event.getBlockPos());
        if (state.getBlock() instanceof CactusBlock) {
            event.setVoxelShape(Shapes.box(0.0, 0.0, 0.0, 1.0, this.getBooleanValueFromSettingName("Above") ? 1.0 : 0.9375, 1.0));
        } else if (state.getBlock() instanceof BaseFireBlock) {
            if (this.getBooleanValueFromSettingName("Fire")) {
                event.setVoxelShape(Shapes.box(-0.01, 0.0, -0.01, 1.02, 1.9375, 1.02));
            }
        } else if (state.is(Blocks.LAVA)) {
            if (this.getBooleanValueFromSettingName("Lava") && mc.player != null && !mc.player.isInLava()) {
                event.setVoxelShape(FULL_BLOCK);
            }
        } else if (state.is(Blocks.SWEET_BERRY_BUSH)) {
            if (this.getBooleanValueFromSettingName("Berry bushes")) {
                event.setVoxelShape(FULL_BLOCK);
            }
        } else if (state.is(Blocks.WITHER_ROSE)) {
            if (this.getBooleanValueFromSettingName("Wither roses")) {
                event.setVoxelShape(FULL_BLOCK);
            }
        } else if (state.is(Blocks.POWDER_SNOW)) {
            if (this.getBooleanValueFromSettingName("Powder snow")) {
                event.setVoxelShape(FULL_BLOCK);
            }
        }
    }
}
