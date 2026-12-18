package com.mentalfrostbyte.jello.module.impl.combat.b5;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatRender;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatTargets;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockPlacer;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Jello only (beta 5, B5-COMBAT): while you stand in a hole, puts a block over your head when an enemy is near (or only
 * when one holds a bed or an anvil), so nothing can be dropped into the hole on you. One click per "Click delay", off by
 * default like every Jello module that clicks for you.
 */
public class HoleGuard extends Module {
    private final List<BlockPos> pending = new ArrayList<>();
    private BlockPlacer.@Nullable Target planned;
    private int slot = CombatHelper.NONE;
    private int cooldown;

    public HoleGuard() {
        super(ModuleCategory.COMBAT, "HoleGuard", "Covers your hole when an enemy could drop a bed or anvil in");
        this.registerSetting(new ModeSetting("Trigger", "When the cover goes on", 0, "Enemy near", "Enemy holds bed or anvil"));
        this.registerSetting(new NumberSetting<Float>("Enemy range", "How close an enemy has to be", 8.0F, 3.0F, 16.0F, 0.5F));
        this.registerSetting(new BooleanSetting("Only in a hole", "Only when all four sides of your feet are blocks", true));
        this.registerSetting(new ModeSetting("Block", "The block to place", 0, "Obsidian", "Ender chest", "Any"));
        this.registerSetting(new NumberSetting<Float>("Click delay", "Ticks between two placements", 2.0F, 0.0F, 20.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Rotate", "Looks at the block before placing it", true));
        this.registerSetting(new BooleanSetting("Placement preview", "Shows where the cover goes", true));
    }

    @Override
    public void onDisable() {
        this.pending.clear();
        this.planned = null;
        this.cooldown = 0;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (this.cooldown > 0) {
            this.cooldown--;
        }
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (!event.isPre()) {
            this.place(player);
            return;
        }
        this.planned = null;
        this.pending.clear();
        if (player == null || level == null || mc.gameMode == null || !player.isAlive()) {
            return;
        }
        if (this.getBooleanValueFromSettingName("Only in a hole") && !inHole(level, player)) {
            return;
        }
        if (!this.threatened(player)) {
            return;
        }
        for (BlockPos cell : CombatHelper.cells(player)) {
            BlockPos cover = cell.above(2);
            if (level.getBlockState(cover).canBeReplaced()) {
                this.pending.add(cover);
            }
        }
        if (this.pending.isEmpty() || this.cooldown > 0) {
            return;
        }
        this.slot = CombatHelper.findHotbar(this::isBlock);
        if (this.slot == CombatHelper.NONE || !(player.getInventory().getItem(this.slot).getItem() instanceof BlockItem item)) {
            return;
        }
        BlockState state = item.getBlock().defaultBlockState();
        for (BlockPos pos : this.pending) {
            if (!level.isUnobstructed(state, pos, CollisionContext.empty())) {
                continue;
            }
            BlockPlacer.Target target = BlockPlacer.find(level, player.getEyePosition(), pos, player.blockInteractionRange(), false);
            if (target != null) {
                this.planned = target;
                break;
            }
        }
        if (this.planned != null && this.getBooleanValueFromSettingName("Rotate")) {
            CombatHelper.rotate(event, CombatHelper.aim(this.planned.hit()));
        }
    }

    private void place(@Nullable LocalPlayer player) {
        BlockPlacer.Target target = this.planned;
        this.planned = null;
        if (target == null || player == null) {
            return;
        }
        CombatHelper.withSlot(this.slot, true, () -> BlockPlacer.place(mc, player, target));
        this.cooldown = (int) this.getNumberValueBySettingName("Click delay");
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (this.pending.isEmpty() || !this.getBooleanValueFromSettingName("Placement preview")) {
            return;
        }
        try (Ui6World world = Ui6World.begin()) {
            world.depth(false).lineWidth(1.6F);
            for (BlockPos pos : this.pending) {
                CombatRender.pending(world, CombatRender.block(pos));
            }
        }
    }

    private boolean threatened(LocalPlayer player) {
        double range = this.getNumberValueBySettingName("Enemy range");
        boolean itemsOnly = "Enemy holds bed or anvil".equals(this.getStringSettingValueByName("Trigger"));
        for (LivingEntity enemy : CombatTargets.enemies(range, false)) {
            if (!(enemy instanceof Player other)) {
                continue;
            }
            if (!itemsOnly || dropsOnYou(other.getMainHandItem()) || dropsOnYou(other.getOffhandItem())) {
                return true;
            }
        }
        return false;
    }

    /** A bed (it blows up outside the Overworld) or an anvil (it falls). */
    static boolean dropsOnYou(ItemStack stack) {
        return stack.is(ItemTags.BEDS) || stack.getItem() instanceof BlockItem item && item.getBlock() instanceof AnvilBlock;
    }

    /** All four horizontal neighbours of each cell of your feet are solid blocks. */
    static boolean inHole(ClientLevel level, LocalPlayer player) {
        List<BlockPos> cells = CombatHelper.cells(player);
        for (BlockPos cell : cells) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos side = cell.relative(direction);
                if (cells.contains(side)) {
                    continue;
                }
                if (level.getBlockState(side).getCollisionShape(level, side).isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean isBlock(ItemStack stack) {
        String mode = this.getStringSettingValueByName("Block");
        return switch (mode == null ? "Any" : mode) {
            case "Obsidian" -> CombatHelper.places(stack, Blocks.OBSIDIAN) || CombatHelper.places(stack, Blocks.CRYING_OBSIDIAN);
            case "Ender chest" -> CombatHelper.places(stack, Blocks.ENDER_CHEST);
            default -> CombatHelper.isBlastProofBlock(stack);
        };
    }
}
