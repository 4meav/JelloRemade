package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.event.impl.game.action.EventClick;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.mixin.player.MinecraftRightClickDelayAccessor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Places the held block in mid-air when the crosshair is on nothing. New module (module wave, player lane).
 * <p>The use click is sent as a click on the empty spot itself, {@code Distance} blocks along your view (capped at your
 * reach): air is replaceable, so vanilla's placement puts the block there, on the client and on a vanilla server,
 * which only checks reach and that the hit point lies in that block. The face sent is the one turned towards you, so
 * logs, stairs and the like face the way they would against a wall there. Holding use repeats every 4 ticks, as
 * vanilla. Some anti-cheats refuse placements with no neighbour.
 */
public class AirPlace extends Module {
    private final NumberSetting<Float> distance;

    public AirPlace() {
        super(ModuleCategory.WORLD, "AirPlace", "Place blocks in mid-air");
        this.registerSetting(this.distance = new NumberSetting<>("Distance", "How far in front of you the block goes (capped at your reach)", 4.0F, 1.0F, 6.0F, 0.5F));
    }

    @EventTarget
    public void onClick(EventClick event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || event.getButton() != EventClick.Button.RIGHT || player == null || mc.level == null
                || mc.gameMode == null || mc.gameMode.isDestroying() || player.isHandsBusy() || player.isSpectator()) {
            return;
        }
        if (mc.hitResult != null && mc.hitResult.getType() != HitResult.Type.MISS) {
            return; // aiming at a block or an entity: vanilla handles it
        }
        InteractionHand hand = blockHand(player);
        if (hand == null) {
            return;
        }

        Vec3 look = player.getViewVector(1.0F);
        double reach = Math.min(this.distance.getCurrentValue(), player.blockInteractionRange());
        BlockPos pos = BlockPos.containing(player.getEyePosition().add(look.scale(reach)));
        if (!mc.level.getBlockState(pos).canBeReplaced() || !mc.level.getWorldBorder().isWithinBounds(pos)) {
            return;
        }

        event.setCancelled(true);
        ((MinecraftRightClickDelayAccessor) mc).sigmaPlayer$setRightClickDelay(4);
        Direction face = Direction.getApproximateNearest(-look.x, -look.y, -look.z);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), face, pos, false);
        ItemStack stack = player.getItemInHand(hand);
        int oldCount = stack.getCount();
        if (mc.gameMode.useItemOn(player, hand, hit) instanceof InteractionResult.Success success
                && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
            player.swing(hand, stack.getInteractAnimation(), false);
            if (!stack.isEmpty() && (stack.getCount() != oldCount || player.hasInfiniteMaterials())) {
                player.itemUsed(hand);
            }
        }
    }

    /**
     * The main hand if it holds a block; the offhand if it holds one and the main hand is empty (with something else in
     * the main hand, such as food, vanilla's use of that item wins); else null.
     */
    private static @Nullable InteractionHand blockHand(LocalPlayer player) {
        if (player.getMainHandItem().getItem() instanceof BlockItem) {
            return InteractionHand.MAIN_HAND;
        }
        return player.getMainHandItem().isEmpty() && player.getOffhandItem().getItem() instanceof BlockItem ? InteractionHand.OFF_HAND : null;
    }
}
