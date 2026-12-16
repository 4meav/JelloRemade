package com.mentalfrostbyte.jello.module.impl.world.building;

import com.mentalfrostbyte.jello.event.impl.game.world.EventBlockCollision;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Makes things solid that you would otherwise fall into or touch (Jello 6, lane j6-world):
 * <ul>
 *   <li>Cactus: a full block, so neither its sides nor its top hurt (AntiCactus does the same, plus fire).</li>
 *   <li>Void: a floor under the bottom of the world.</li>
 *   <li>Unloaded chunks: you cannot walk or fall into a chunk that has not loaded yet. Vanilla has no collision there
 *   at all, so this stops the move instead ({@link EventMove}).</li>
 * </ul>
 * Uses the local player's collision hook ({@code mixin.core.BlockCollisionsMixin}).
 */
public class Collisions extends Module {
	private final BooleanSetting cactus;
	private final BooleanSetting voidFloor;
	private final BooleanSetting unloaded;

	public Collisions() {
		super(ModuleCategory.WORLD, "Collisions", "Makes cactus, the void and unloaded chunks solid");
		this.registerSetting(this.cactus = new BooleanSetting("Cactus", "Cactus is a full solid block", true));
		this.registerSetting(this.voidFloor = new BooleanSetting("Void", "A floor under the bottom of the world", true));
		this.registerSetting(this.unloaded = new BooleanSetting("Unloaded chunks", "Do not move into chunks that have not loaded", true));
	}

	@EventTarget
	public void onBlockCollision(EventBlockCollision event) {
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		if (this.voidFloor.getCurrentValue() && event.getBlockPos().getY() < level.getMinY()) {
			event.setVoxelShape(Shapes.block());
		} else if (this.cactus.getCurrentValue() && level.getBlockState(event.getBlockPos()).getBlock() instanceof CactusBlock) {
			event.setVoxelShape(Shapes.block());
		}
	}

	@EventTarget
	public void onMove(EventMove event) {
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (!this.unloaded.getCurrentValue() || player == null || level == null || player.noPhysics) {
			return;
		}
		AABB moved = player.getBoundingBox().move(event.getX(), 0.0, event.getZ());
		if (!this.loaded(level, moved)) {
			event.setX(0.0);
			event.setZ(0.0);
		}
		if (!this.loaded(level, player.getBoundingBox()) && event.getY() < 0.0) {
			event.setY(0.0);
		}
	}

	/** Every chunk the box touches is loaded. */
	private boolean loaded(ClientLevel level, AABB box) {
		int minX = SectionPos.blockToSectionCoord(Math.floor(box.minX));
		int maxX = SectionPos.blockToSectionCoord(Math.floor(box.maxX));
		int minZ = SectionPos.blockToSectionCoord(Math.floor(box.minZ));
		int maxZ = SectionPos.blockToSectionCoord(Math.floor(box.maxZ));
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				if (!level.hasChunk(x, z)) {
					return false;
				}
			}
		}
		return true;
	}
}
