package com.mentalfrostbyte.jello.module.impl.world.hunting;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockPlacer;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Casts lava into cobblestone, layer by layer (Jello 6, lane j6-world). Look at the top or side of a block and turn it
 * on: lava is poured next to it, left to run for "Lava time", picked back up, then water is poured in the same spot so
 * the lava still flowing turns to cobblestone, and after "Water time" the water is picked up too. With more "Layers"
 * the cycle repeats, one block higher each time with "Raise" (each new spot needs a block beside it to pour against).
 * Needs a lava bucket and a water bucket.
 */
public class Lavacast extends Module {
	private static final int ACTION_TIMEOUT = 40;

	private enum Stage { PLACE_LAVA, WAIT_LAVA, TAKE_LAVA, PLACE_WATER, WAIT_WATER, TAKE_WATER }

	private final NumberSetting<Float> lavaTime;
	private final NumberSetting<Float> waterTime;
	private final NumberSetting<Float> layers;
	private final BooleanSetting raise;

	private @Nullable BlockPos spot;
	private Stage stage = Stage.PLACE_LAVA;
	private int stageTicks;
	private int layer;

	public Lavacast() {
		super(ModuleCategory.WORLD, "Lavacast", "Casts lava into cobblestone, layer by layer");
		this.registerSetting(this.lavaTime = new NumberSetting<>("Lava time", "Seconds the lava runs", 5.0F, 1.0F, 30.0F, 0.5F));
		this.registerSetting(this.waterTime = new NumberSetting<>("Water time", "Seconds the water runs", 2.0F, 0.5F, 10.0F, 0.5F));
		this.registerSetting(this.layers = new NumberSetting<>("Layers", "How many casts to make", 1.0F, 1.0F, 32.0F, 1.0F));
		this.registerSetting(this.raise = new BooleanSetting("Raise", "Make each cast one block higher", true));
	}

	@Override
	public void onEnable() {
		this.spot = null;
		this.layer = 0;
		this.setStage(Stage.PLACE_LAVA);
		if (mc.level != null && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
			BlockPos pos = hit.getBlockPos().relative(hit.getDirection());
			if (mc.level.getBlockState(pos).canBeReplaced()) {
				this.spot = pos;
			}
		}
		if (this.spot == null) {
			WorldActions.chat(this.getName(), JelloText.t("modtext.lavacast.lookAt", "look at the top or side of a block to cast next to"));
			this.setEnabled(false);
		}
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (!event.isPre() || player == null || level == null || mc.gameMode == null || this.spot == null) {
			return;
		}
		BlockPos pos = this.spot;
		FluidState fluid = level.getFluidState(pos);
		this.stageTicks++;

		switch (this.stage) {
			case PLACE_LAVA -> {
				if (fluid.is(FluidTags.LAVA) && fluid.isSource()) {
					this.setStage(Stage.WAIT_LAVA);
				} else {
					this.pour(event, player, level, pos, Items.LAVA_BUCKET, JelloText.t("modtext.lavacast.lavaBucket", "lava bucket"));
				}
			}
			case WAIT_LAVA -> {
				if (this.stageTicks >= this.lavaTime.getCurrentValue() * 20.0F) {
					this.setStage(Stage.TAKE_LAVA);
				}
			}
			case TAKE_LAVA -> {
				if (!(fluid.is(FluidTags.LAVA) && fluid.isSource())) {
					this.setStage(Stage.PLACE_WATER);
				} else {
					this.take(event, player, pos);
				}
			}
			case PLACE_WATER -> {
				if (fluid.is(FluidTags.WATER) && fluid.isSource()) {
					this.setStage(Stage.WAIT_WATER);
				} else {
					this.pour(event, player, level, pos, Items.WATER_BUCKET, JelloText.t("modtext.lavacast.waterBucket", "water bucket"));
				}
			}
			case WAIT_WATER -> {
				if (this.stageTicks >= this.waterTime.getCurrentValue() * 20.0F) {
					this.setStage(Stage.TAKE_WATER);
				}
			}
			case TAKE_WATER -> {
				if (!(fluid.is(FluidTags.WATER) && fluid.isSource())) {
					this.nextLayer();
				} else {
					this.take(event, player, pos);
				}
			}
		}
	}

	/** Pours the bucket so the fluid lands at {@code pos}, by aiming at a block face next to it. */
	private void pour(EventMotion event, LocalPlayer player, ClientLevel level, BlockPos pos, Item bucket, String name) {
		if (this.stageTicks > ACTION_TIMEOUT) {
			this.stop(JelloText.t("modtext.lavacast.couldNotPour", "could not pour the {0}", name));
			return;
		}
		if (!level.getBlockState(pos).canBeReplaced()) {
			this.stop(JelloText.t("modtext.lavacast.blocked", "the spot is blocked"));
			return;
		}
		if (!WorldActions.hold(player, stack -> stack.is(bucket))) {
			this.stop(JelloText.t("modtext.lavacast.needs", "needs a {0}", name));
			return;
		}
		BlockPlacer.Target target = WorldActions.placeTarget(player, pos, false);
		if (target == null) {
			this.stop(JelloText.t("modtext.lavacast.nothingBeside", "nothing beside the spot to pour against"));
			return;
		}
		WorldActions.aim(event, target.hit());
		if (this.stageTicks % 5 == 1) {
			event.attackPost(() -> WorldActions.useItemToward(player, target.hit()));
		}
	}

	/** Scoops the source at {@code pos} with an empty bucket. */
	private void take(EventMotion event, LocalPlayer player, BlockPos pos) {
		if (this.stageTicks > ACTION_TIMEOUT) {
			this.stop(JelloText.t("modtext.lavacast.couldNotPickUp", "could not pick the fluid back up"));
			return;
		}
		if (!WorldActions.hold(player, stack -> stack.is(Items.BUCKET))) {
			this.stop(JelloText.t("modtext.lavacast.needsEmptyBucket", "needs an empty bucket"));
			return;
		}
		Vec3 centre = Vec3.atCenterOf(pos);
		WorldActions.aim(event, centre);
		if (this.stageTicks % 5 == 1) {
			event.attackPost(() -> WorldActions.useItemToward(player, centre));
		}
	}

	private void nextLayer() {
		this.layer++;
		if (this.layer >= Math.round(this.layers.getCurrentValue())) {
			this.stop(JelloText.t("modtext.lavacast.done", "done"));
			return;
		}
		if (this.raise.getCurrentValue() && this.spot != null) {
			this.spot = this.spot.above();
		}
		this.setStage(Stage.PLACE_LAVA);
	}

	private void stop(String reason) {
		WorldActions.chat(this.getName(), reason);
		this.setEnabled(false);
	}

	private void setStage(Stage stage) {
		this.stage = stage;
		this.stageTicks = 0;
	}
}
