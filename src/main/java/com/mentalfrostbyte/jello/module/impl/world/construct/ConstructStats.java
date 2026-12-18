package com.mentalfrostbyte.jello.module.impl.world.construct;

import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.util.Util;

import java.util.Locale;

/** Counters for one run: blocks placed and broken, distance built, and the rate. */
public final class ConstructStats {
	private int placed;
	private int broken;
	private double distance;
	private long startMillis;

	public void reset() {
		this.placed = 0;
		this.broken = 0;
		this.distance = 0.0;
		this.startMillis = Util.getMillis();
	}

	public void placed() {
		this.placed++;
	}

	public void broken() {
		this.broken++;
	}

	/** Records the furthest distance reached (blocks along the direction). */
	public void reached(double blocks) {
		this.distance = Math.max(this.distance, blocks);
	}

	public int getPlaced() {
		return this.placed;
	}

	public int getBroken() {
		return this.broken;
	}

	public double getDistance() {
		return this.distance;
	}

	public double seconds() {
		return Math.max(0.001, (Util.getMillis() - this.startMillis) / 1000.0);
	}

	/** Distance per second since the start. */
	public double blocksPerSecond() {
		return this.distance / this.seconds();
	}

	/** "24 blocks, 0.8/s · placed 120 · broken 210". */
	public String summary() {
		return JelloText.t("modtext.construct.summary", "{0} blocks, {1}/s · placed {2} · broken {3}", (int) Math.floor(this.distance), String.format(Locale.ROOT, "%.2f", this.blocksPerSecond()), this.placed, this.broken);
	}
}
