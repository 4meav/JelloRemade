package com.mentalfrostbyte.jello.module.impl.combat.crystal;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatRender;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockBreaker;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Mines a block of your target's surround (the obsidian beside its feet; never bedrock), so a crystal can be placed
 * right next to it. Prefers a block with obsidian or bedrock under it, where the crystal can go. Mines with your best
 * pickaxe on vanilla's own timeline ({@link BlockBreaker}).
 */
public class AutoCity extends Module {
    private final BlockBreaker breaker = new BlockBreaker();
    private @Nullable BlockPos mining;
    private int previous = CombatHelper.NONE;

    public AutoCity() {
        super(ModuleCategory.COMBAT, "AutoCity", "Mines a block of your target's surround");
        this.registerSetting(new ModeSetting("Target", "Which enemy to open up", 0, "Closest", "Lowest health"));
        this.registerSetting(new NumberSetting<Float>("Range", "How far away blocks are mined", 4.5F, 1.0F, 6.0F, 0.1F));
        this.registerSetting(new BooleanSetting("Only if a crystal fits", "Mines only blocks with obsidian or bedrock under them", true));
        this.registerSetting(new BooleanSetting("Rotate", "Looks at the block while mining", true));
        this.registerSetting(new BooleanSetting("Off when done", "Turns off once the block is gone", true));
        this.registerSetting(new BooleanSetting("Placement preview", "Shows the block being mined", true));
    }

    @Override
    public void onDisable() {
        this.breaker.abort(mc, mc.player, mc.level);
        this.mining = null;
        if (mc.player != null && this.previous != CombatHelper.NONE) {
            mc.player.getInventory().setSelectedSlot(this.previous);
        }
        this.previous = CombatHelper.NONE;
        super.onDisable();
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.gameMode == null) {
            return;
        }
        if (!event.isPre()) {
            this.mine(player, level);
            return;
        }
        if (this.mining == null || level.getBlockState(this.mining).isAir()
                || player.getEyePosition().distanceTo(Vec3.atCenterOf(this.mining)) > this.getNumberValueBySettingName("Range")) {
            if (this.breaker.isActive()) {
                this.breaker.abort(mc, player, level);
            }
            this.mining = this.pick(player, level);
        }
        if (this.mining != null && this.getBooleanValueFromSettingName("Rotate")) {
            CombatHelper.rotate(event, CombatHelper.aim(Vec3.atCenterOf(this.mining)));
        }
    }

    private void mine(LocalPlayer player, ClientLevel level) {
        BlockPos pos = this.mining;
        if (pos == null) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        int tool = bestTool(player.getInventory(), state);
        if (tool != CombatHelper.NONE && tool != player.getInventory().getSelectedSlot()) {
            if (this.previous == CombatHelper.NONE) {
                this.previous = player.getInventory().getSelectedSlot();
            }
            player.getInventory().setSelectedSlot(tool);
            return;
        }
        boolean done;
        if (!this.breaker.isActive()) {
            Direction side = Direction.getApproximateNearest(player.getEyePosition().subtract(Vec3.atCenterOf(pos)));
            done = this.breaker.start(mc, player, level, pos, side);
        } else {
            done = this.breaker.tick(mc, player, level);
        }
        if (done) {
            this.mining = null;
            if (this.previous != CombatHelper.NONE) {
                player.getInventory().setSelectedSlot(this.previous);
                this.previous = CombatHelper.NONE;
            }
            if (this.getBooleanValueFromSettingName("Off when done")) {
                this.setEnabled(false);
            }
        }
    }

    /** The target's surround block to mine: obsidian beside its feet in reach, with room for a crystal first. */
    private @Nullable BlockPos pick(LocalPlayer player, ClientLevel level) {
        double range = this.getNumberValueBySettingName("Range");
        LivingEntity target = AutoTrap.pick(range + 3.0, this.getStringSettingValueByName("Target"));
        if (target == null) {
            return null;
        }
        boolean crystalOnly = this.getBooleanValueFromSettingName("Only if a crystal fits");
        Vec3 eye = player.getEyePosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : CombatHelper.ring(target, 0)) {
            BlockState state = level.getBlockState(pos);
            if (!state.is(Blocks.OBSIDIAN) && !state.is(Blocks.CRYING_OBSIDIAN) && !state.is(Blocks.ENDER_CHEST)) {
                continue;
            }
            BlockState below = level.getBlockState(pos.below());
            boolean fits = below.is(Blocks.OBSIDIAN) || below.is(Blocks.BEDROCK);
            if (crystalOnly && !fits) {
                continue;
            }
            double distance = eye.distanceTo(Vec3.atCenterOf(pos));
            if (distance <= range && distance < bestDistance) {
                best = pos;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static int bestTool(Inventory inventory, BlockState state) {
        int best = CombatHelper.NONE;
        float bestSpeed = 1.0F;
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            float speed = ItemModuleUtil.miningSpeed(inventory.getItem(slot), state);
            if (speed > bestSpeed) {
                bestSpeed = speed;
                best = slot;
            }
        }
        return best;
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        BlockPos pos = this.mining;
        if (pos == null || !this.getBooleanValueFromSettingName("Placement preview")) {
            return;
        }
        try (Ui6World world = Ui6World.begin()) {
            world.depth(false).lineWidth(1.6F);
            CombatRender.solid(world, CombatRender.block(pos), CombatRender.ORANGE, 0.4F + 0.6F * this.breaker.progress());
        }
    }
}
