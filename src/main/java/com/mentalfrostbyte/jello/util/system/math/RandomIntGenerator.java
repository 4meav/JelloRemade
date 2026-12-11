package com.mentalfrostbyte.jello.util.system.math;

import java.util.Random;

/**
 * {@link Random} with an inclusive-exclusive {@code nextInt(min, max)}. Ported verbatim.
 */
public class RandomIntGenerator extends Random {
	@Override
	public int nextInt(int min, int max) {
		return this.nextInt(max - min) + min;
	}
}
