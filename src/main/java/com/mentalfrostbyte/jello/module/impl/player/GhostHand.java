package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.game.action.EventClick;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Use (right click) reaches through walls and entities to the first chosen block along your view within reach. New
 * module (no upstream).
 * <p>It only acts when that block is not what you already aim at. The use goes to that block exactly as a normal click
 * would; a vanilla server checks only reach for block use, not line of sight.
 */
public class GhostHand extends Module {
    private final BlockListSetting blocks;

    public GhostHand() {
        super(ModuleCategory.PLAYER, "GhostHand", "Open containers through walls and entities");
        this.registerSetting(new BooleanSetting("Containers", "Any block with an inventory or a menu (chests, furnaces, crafting tables...)", true));
        this.registerSetting(this.blocks = new BlockListSetting("Blocks", "More blocks to reach through walls for"));
    }

    @EventTarget
    public void onClick(EventClick event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || event.getButton() != EventClick.Button.RIGHT || player == null || mc.level == null
                || mc.gameMode == null || mc.gameMode.isDestroying() || player.isHandsBusy()) {
            return;
        }
        if (mc.hitResult instanceof BlockHitResult aimed && aimed.getType() == HitResult.Type.BLOCK && this.isTarget(aimed.getBlockPos())) {
            return; // already aimed at one: vanilla handles it
        }

        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1.0F).scale(player.blockInteractionRange()));
        BlockHitResult hit = BlockGetter.traverseBlocks(eye, end, null,
                (context, pos) -> this.isTarget(pos) ? Shapes.block().clip(eye, end, pos) : null, context -> null);
        if (hit == null) {
            return;
        }

        event.setCancelled(true);
        if (mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit) instanceof InteractionResult.Success success
                && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
            player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getInteractAnimation(), false);
        }
    }

    private boolean isTarget(@Nullable BlockPos pos) {
        if (pos == null) {
            return false;
        }
        BlockState state = mc.level.getBlockState(pos);
        if (state.isAir()) {
            return false;
        }
        boolean container = state.getBlock() instanceof EnderChestBlock || state.getMenuProvider(mc.level, pos) != null;
        return container && this.getBooleanValueFromSettingName("Containers")
                || this.blocks.contains(state.getBlock());
    }
}
