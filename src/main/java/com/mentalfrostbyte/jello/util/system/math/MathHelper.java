package com.mentalfrostbyte.jello.util.system.math;

import javax.sound.sampled.AudioFormat;

/**
 * Sigma's own math helpers (not Mojang's {@code Mth}). Ported from upstream; pure Java.
 * <p>Renamed: {@code method27665} → {@link #easeInOutCubic}. See docs/renames/F3.md.
 */
public class MathHelper {
	/** Cubic ease-in (Penner signature: progress, start, change, duration). */
	public static float calculateBackwardTransition(float progress, float start, float change, float duration) {
		progress /= duration;
		return change * progress * progress * progress + start;
	}

	/** Cubic ease-out (Penner signature: progress, start, change, duration). */
	public static float calculateTransition(float progress, float start, float change, float duration) {
		progress /= duration;
		return change * (progress * progress * --progress + 1.0F) + start;
	}

	public static double getRandomValue() {
		return Math.random() * 1.0E-8;
	}

	/** Cubic ease-in-out (Penner signature). Was {@code method27665}. */
	public static float easeInOutCubic(float progress, float start, float change, float duration) {
		progress /= duration / 2.0F;
		if (!(progress < 1.0F)) {
			progress -= 2.0F;
			return change / 2.0F * (progress * progress * progress + 2.0F) + start;
		} else {
			return change / 2.0F * progress * progress * progress + start;
		}
	}

	public static float[] convertToPCMFloatArray(byte[] audioBytes, AudioFormat audioFormat) {
		float[] pcmValues = new float[audioBytes.length / audioFormat.getFrameSize()];

		for (int i = 0; i < audioBytes.length; i += audioFormat.getFrameSize()) {
			int sample = !audioFormat.isBigEndian()
					? bytesToIntLE(audioBytes, i, audioFormat.getFrameSize())
					: bytesToIntBE(audioBytes, i, audioFormat.getFrameSize());
			pcmValues[i / audioFormat.getFrameSize()] = (float) sample / 32768.0F;
		}

		return pcmValues;
	}

	public static double[] calculateAmplitudes(float[] realPart, float[] imaginaryPart) {
		double[] amplitudes = new double[realPart.length / 2];

		for (int i = 0; i < amplitudes.length; i++) {
			amplitudes[i] = Math.sqrt(realPart[i] * realPart[i] + imaginaryPart[i] * imaginaryPart[i]);
		}

		return amplitudes;
	}

	public static int bytesToIntLE(byte[] byteArray, int startIndex, int length) {
		int result = 0;

		for (int i = 0; i < length; i++) {
			int currentByte = byteArray[startIndex + i] & 0xFF;
			result += currentByte << (8 * i);
		}

		return result;
	}

	public static int bytesToIntBE(byte[] byteArray, int startIndex, int length) {
		int result = 0;

		for (int i = 0; i < length; i++) {
			int currentByte = byteArray[startIndex + i] & 0xFF;
			result += currentByte << (8 * (length - i - 1));
		}

		return result;
	}

	public static double generateRandomSmallValue() {
		return Math.random() * 1.0E-8;
	}

	public static double round(float number, float roundTo) {
		double rounded = Math.round(number / roundTo);
		return rounded * roundTo;
	}

	public static float wrapAngleTo180_float(float angle) {
		float wrapped = angle % 360.0F;
		if (wrapped >= 180.0F) {
			wrapped -= 360.0F;
		}

		if (wrapped < -180.0F) {
			wrapped += 360.0F;
		}

		return wrapped;
	}
}
