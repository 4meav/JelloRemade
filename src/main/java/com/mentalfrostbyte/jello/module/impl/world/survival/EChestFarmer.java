package com.mentalfrostbyte.jello.module.impl.world.survival;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockBreaker;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockPlacer;
import com.mentalfrostbyte.jello.module.impl.world.construct.ConstructInventory;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.function.Predicate;

/**
 * Places ender chests and mines them for obsidian (Jello 6, lane j6-world). Each ender chest mined with a pickaxe
 * without Silk Touch drops eight obsidian. The chest goes where the block you look at would be placed when the
 * module is turned on (or in front of your feet); stand close so the drops land on you. Stops at "Target" obsidian or
 * when the ender chests run out.
 */
public class EChestFarmer extends Module {
	private static final int MIN_DURABILITY = 2;

	private final NumberSetting<Float> target;
	private final BooleanSetting rotate;

	private final BlockBreaker breaker = new BlockBreaker();
	private @Nullable BlockPos spot;

	public EChestFarmer() {
		super(ModuleCategory.WORLD, "EChestFarmer", "Places ender chests and mines them for obsidian");
		this.registerSetting(this.target = new NumberSetting<>("Target", "Stop at this much obsidian", 64.0F, 8.0F, 576.0F, 8.0F));
		this.registerSetting(this.rotate = new BooleanSetting("Rotate", "Face the ender chest", true));
	}

	@Override
	public void onEnable() {
		this.spot = null;
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (player == null || level == null) {
			return;
		}
		HitResult hit = mc.hitResult;
		if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
			BlockPos looked = blockHit.getBlockPos();
			this.spot = level.getBlockState(looked).is(Blocks.ENDER_CHEST) ? looked : looked.relative(blockHit.getDirection());
		} else {
			this.spot = player.blockPosition().relative(player.getDirection());
		}
	}

	@Override
	public void onDisable() {
		this.breaker.abort(mc, mc.player, mc.level);
		this.spot = null;
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (!event.isPre() || player == null || level == null || mc.gameMode == null || this.spot == null) {
			return;
		}
		BlockPos pos = this.spot;
		if (WorldActions.count(player, stack -> stack.is(Items.OBSIDIAN)) >= Math.round(this.target.getCurrentValue())) {
			this.stop(JelloText.t("modtext.echestfarmer.reached", "reached the target"));
			return;
		}
		if (!WorldActions.inReach(player, pos)) {
			this.stop(JelloText.t("modtext.echestfarmer.outOfReach", "the spot is out of reach"));
			return;
		}

		BlockState state = level.getBlockState(pos);
		if (state.is(Blocks.ENDER_CHEST)) {
			Predicate<ItemStack> pickaxe = stack -> stack.is(ItemTags.PICKAXES) && ConstructInventory.usable(stack, MIN_DURABILITY)
					&& stack.getEnchantments().keySet().stream().noneMatch(holder -> holder.is(Enchantments.SILK_TOUCH));
			if (!WorldActions.hold(player, pickaxe)) {
				this.stop(JelloText.t("modtext.echestfarmer.needsPickaxe", "needs a pickaxe without Silk Touch"));
				return;
			}
			this.aim(event, Vec3.atCenterOf(pos));
			if (this.breaker.isActive()) {
				event.attackPost(() -> this.breaker.tick(mc, player, level));
			} else {
				event.attackPost(() -> this.breaker.start(mc, player, level, pos, WorldActions.faceToward(player, pos)));
			}
			return;
		}
		this.breaker.abort(mc, player, level);

		if (!WorldActions.canPlaceAt(level, pos)) {
			if (!state.canBeReplaced()) {
				this.stop(JelloText.t("modtext.echestfarmer.taken", "the spot is taken by another block"));
			}
			return;
		}
		if (!WorldActions.hold(player, stack -> stack.is(Items.ENDER_CHEST))) {
			this.stop(JelloText.t("modtext.echestfarmer.outOfChests", "out of ender chests"));
			return;
		}
		BlockPlacer.Target place = WorldActions.placeTarget(player, pos, false);
		if (place == null) {
			this.stop(JelloText.t("modtext.echestfarmer.nothingToPlaceAgainst", "nothing to place the ender chest against"));
			return;
		}
		this.aim(event, place.hit());
		event.attackPost(() -> WorldActions.place(player, place));
	}

	private void stop(String reason) {
		WorldActions.chat(this.getName(), reason);
		this.setEnabled(false);
	}

	private void aim(EventMotion event, Vec3 target) {
		if (this.rotate.getCurrentValue()) {
			WorldActions.aim(event, target);
		}
	}
}
