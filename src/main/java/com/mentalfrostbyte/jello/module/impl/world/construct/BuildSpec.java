package com.mentalfrostbyte.jello.module.impl.world.construct;

import net.minecraft.world.level.block.Block;

import java.util.List;

/**
 * What to build and how, read from the module's settings every tick (so slider changes apply at once).
 *
 * @param width           blocks across (diagonals widen it to stay walkable, see {@link #band})
 * @param height          clear blocks above the floor (2 = a player)
 * @param floor           what happens at y -1 under the clear area (and under the rails)
 * @param rails           one-block guardrails at y 0 on both sides
 * @param clearAboveRails also clear y 1..height-1 above the rails
 * @param mineAhead       mine the clear area; off = only place (pave or bridge)
 * @param floorBlocks     floor and rail material; empty means the filler
 * @param fillerBlocks    throwaway blocks that seal fluids and fill floor holes (falls back to floorBlocks)
 * @param torches         torch placement (Tunneler)
 * @param torchSpacing    blocks between torches for {@link TorchMode#SPACING}
 * @param torchLight      block light below which {@link TorchMode#LIGHT} places one
 * @param airPlace        place without a supporting neighbour (vanilla allows it; some servers do not)
 * @param rotate          aim the server rotation at each block before acting
 * @param range           reach, eye to the clicked face or the mined block
 * @param placesPerTick   placements per tick
 * @param placeDelay      ticks between placement ticks
 * @param breakDelay      ticks between finishing one block and starting the next
 * @param minHealth       stop below this health (absorption counts); 0 = off
 * @param minDurability   never use a tool with this many uses or fewer left; stop when a needed tool is out
 * @param walk            who moves the player forward
 * @param safeWalk        never walk off an edge (vanilla sneak back-off) while enabled
 * @param length          steps to build before stopping; 0 = no limit
 */
public record BuildSpec(int width, int height, FloorMode floor, boolean rails, boolean clearAboveRails, boolean mineAhead,
		List<Block> floorBlocks, List<Block> fillerBlocks, TorchMode torches, int torchSpacing, int torchLight,
		boolean airPlace, boolean rotate, double range, int placesPerTick, int placeDelay, int breakDelay,
		float minHealth, int minDurability, WalkMode walk, boolean safeWalk, int length) {

	public enum FloorMode {
		/** Leave the floor alone. */
		NONE,
		/** Fill holes and fluids with any block. */
		FILL,
		/** Every floor block must be a floor block: others are mined and replaced. */
		REPLACE
	}

	public enum TorchMode {
		OFF,
		SPACING,
		LIGHT
	}

	public enum WalkMode {
		OFF,
		OWN,
		BARITONE
	}

	/**
	 * The inclusive {@code b} range of the clear area. Cardinal: {@code width} columns around the start column.
	 * Diagonal: {@code round(width * sqrt 2)} half-columns, at least 3, so the corridor is at least sqrt(2) blocks across
	 * and the player's box fits through it.
	 */
	public int[] band(boolean diagonal) {
		int count = diagonal ? Math.max(3, (int) Math.round(this.width * Math.sqrt(2.0))) : Math.max(1, this.width);
		int min = -((count - 1) / 2);
		return new int[]{min, min + count - 1};
	}

	/** Blocks for the floor and rails. */
	public List<Block> floorMaterial() {
		return this.floorBlocks.isEmpty() ? this.fillerBlocks : this.floorBlocks;
	}
}
