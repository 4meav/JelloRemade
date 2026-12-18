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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Respawn anchors as a weapon, outside the Nether (the only place they do not explode): places an anchor by the
 * target, charges it with glowstone and sets it off with any other item, one click per tick, choosing the spot by
 * the estimated damage. Needs anchors and glowstone in the hotbar.
 */
public class AnchorAura extends BlastAura {
    public AnchorAura() {
        super("AnchorAura", "Places, charges and sets off respawn anchors by your target");
    }

    @Override
    protected @Nullable Plan plan(LocalPlayer player, ClientLevel level, LivingEntity target) {
        if (level.dimension() == Level.NETHER) {
            this.status = JelloText.t("modtext.anchoraura.nether", "Nether");
            return null;
        }
        int anchors = CombatHelper.findHotbar(Items.RESPAWN_ANCHOR);
        int glowstone = CombatHelper.findHotbar(Items.GLOWSTONE);
        Vec3 eye = player.getEyePosition();
        double range = this.range();
        BlockPos feet = CombatHelper.feet(target);

        // An anchor already there: charge it, or set it off.
        Plan best = null;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(3, 3, 3))) {
            BlockState state = level.getBlockState(pos);
            if (!state.is(Blocks.RESPAWN_ANCHOR) || eye.distanceTo(Vec3.atCenterOf(pos)) > range) {
                continue;
            }
            BlockPos spot = pos.immutable();
            Vec3 centre = Vec3.atCenterOf(spot);
            float damage = this.worth(player, target, centre, ExplosionDamage.ANCHOR, spot::equals);
            if (damage <= 0.0F || (best != null && damage <= best.damage())) {
                continue;
            }
            float self = ExplosionDamage.estimate(player, centre, ExplosionDamage.ANCHOR, spot::equals);
            Direction face = Direction.getApproximateNearest(eye.subtract(centre));
            if (state.getValue(RespawnAnchorBlock.CHARGE) > 0) {
                int slot = detonateSlot(player.getInventory());
                best = new Plan(JelloText.t("modtext.anchoraura.settingOff", "setting off"), spot, centre, null, damage, self,
                        () -> CombatHelper.withSlot(slot, true, () -> CombatHelper.clickBlock(player, InteractionHand.MAIN_HAND, spot, face)));
            } else if (glowstone != CombatHelper.NONE) {
                best = new Plan(JelloText.t("modtext.anchoraura.charging", "charging"), spot, centre, null, damage, self,
                        () -> CombatHelper.withSlot(glowstone, true, () -> CombatHelper.clickBlock(player, InteractionHand.MAIN_HAND, spot, face)));
            }
        }
        if (best != null) {
            return best;
        }
        if (anchors == CombatHelper.NONE || glowstone == CombatHelper.NONE) {
            this.status = anchors == CombatHelper.NONE ? JelloText.t("modtext.anchoraura.noAnchors", "no anchors") : JelloText.t("modtext.anchoraura.noGlowstone", "no glowstone");
            return null;
        }

        // A new anchor next to the target.
        BlockState anchor = Blocks.RESPAWN_ANCHOR.defaultBlockState();
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-2, -1, -2), feet.offset(2, 2, 2))) {
            if (!level.getBlockState(pos).canBeReplaced() || !level.isUnobstructed(anchor, pos, CollisionContext.empty())) {
                continue;
            }
            BlockPos spot = pos.immutable();
            Vec3 centre = Vec3.atCenterOf(spot);
            float damage = this.worth(player, target, centre, ExplosionDamage.ANCHOR, null);
            if (damage <= 0.0F || (best != null && damage <= best.damage())) {
                continue;
            }
            BlockPlacer.Target click = BlockPlacer.find(level, eye, spot, range, false);
            if (click == null) {
                continue;
            }
            float self = ExplosionDamage.estimate(player, centre, ExplosionDamage.ANCHOR);
            best = new Plan(JelloText.t("modtext.anchoraura.placing", "placing"), spot, click.hit(), null, damage, self,
                    () -> CombatHelper.withSlot(anchors, true, () -> BlockPlacer.place(mc, player, click)));
        }
        return best;
    }

    /** Any hotbar slot but glowstone (clicking a charged anchor with glowstone would charge it more). */
    private static int detonateSlot(Inventory inventory) {
        if (!inventory.getItem(inventory.getSelectedSlot()).is(Items.GLOWSTONE)) {
            return inventory.getSelectedSlot();
        }
        return CombatHelper.findHotbar(stack -> !stack.is(Items.GLOWSTONE));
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
