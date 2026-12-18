package com.mentalfrostbyte.jello.module.impl.combat.crystal;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.combat.util.ExplosionDamage;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockPlacer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Beds as a weapon where they explode (the Nether and the End): places a bed by the target, turned so its head lands
 * on the best spot, then right-clicks it, one click per tick, choosing the spot by the estimated damage. The bed's
 * direction comes from the way you face, so this always turns you for the placement.
 */
public class BedAura extends BlastAura {
    public BedAura() {
        super("BedAura", "Places and sets off beds by your target where beds explode");
    }

    @Override
    protected @Nullable Plan plan(LocalPlayer player, ClientLevel level, LivingEntity target) {
        if (level.dimension() == Level.OVERWORLD) {
            this.status = JelloText.t("modtext.bedaura.overworld", "Overworld");
            return null;
        }
        Vec3 eye = player.getEyePosition();
        double range = this.range();
        BlockPos feet = CombatHelper.feet(target);

        // A bed already there: set it off (any item; the bed's head is where it explodes).
        Plan best = null;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(3, 2, 3))) {
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof BedBlock) || state.getValue(BedBlock.PART) != BedPart.HEAD
                    || eye.distanceTo(Vec3.atCenterOf(pos)) > range) {
                continue;
            }
            BlockPos head = pos.immutable();
            Vec3 centre = Vec3.atCenterOf(head);
            float damage = this.worth(player, target, centre, ExplosionDamage.BED, p -> level.getBlockState(p).getBlock() instanceof BedBlock);
            if (damage <= 0.0F || (best != null && damage <= best.damage())) {
                continue;
            }
            float self = ExplosionDamage.estimate(player, centre, ExplosionDamage.BED, p -> level.getBlockState(p).getBlock() instanceof BedBlock);
            Direction face = Direction.getApproximateNearest(eye.subtract(centre));
            best = new Plan(JelloText.t("modtext.bedaura.settingOff", "setting off"), head, centre, null, damage, self,
                    () -> CombatHelper.clickBlock(player, InteractionHand.MAIN_HAND, head, face));
        }
        if (best != null) {
            return best;
        }
        int beds = CombatHelper.findHotbar(stack -> stack.is(ItemTags.BEDS));
        if (beds == CombatHelper.NONE) {
            this.status = JelloText.t("modtext.bedaura.noBeds", "no beds");
            return null;
        }

        // A new bed: its foot on solid ground, its head toward the target.
        BlockState bed = Blocks.BED.asList().getFirst().defaultBlockState();
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-2, 0, -2), feet.offset(2, 1, 2))) {
            BlockPos head = pos.immutable();
            if (!free(level, head, bed)) {
                continue;
            }
            Vec3 centre = Vec3.atCenterOf(head);
            float damage = this.worth(player, target, centre, ExplosionDamage.BED, null);
            if (damage <= 0.0F || (best != null && damage <= best.damage())) {
                continue;
            }
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                BlockPos foot = head.relative(facing.getOpposite());
                BlockPos ground = foot.below();
                if (!free(level, foot, bed) || !BlockPlacer.isClickable(level, ground, level.getBlockState(ground))) {
                    continue;
                }
                Vec3 hit = BlockPlacer.faceCentre(ground, Direction.UP);
                if (eye.distanceTo(hit) > range) {
                    continue;
                }
                float self = ExplosionDamage.estimate(player, centre, ExplosionDamage.BED);
                best = new Plan(JelloText.t("modtext.bedaura.placing", "placing"), head, hit, facing.toYRot(), damage, self,
                        () -> CombatHelper.withSlot(beds, true, () -> CombatHelper.clickBlock(player, InteractionHand.MAIN_HAND, ground, Direction.UP)));
                break;
            }
        }
        return best;
    }

    private static boolean free(ClientLevel level, BlockPos pos, BlockState bed) {
        return level.getBlockState(pos).canBeReplaced() && level.isUnobstructed(bed, pos, CollisionContext.empty());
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
