package com.mentalfrostbyte.jello.studio.buffer;

import java.awt.image.BufferedImage;
import java.awt.image.WritableRaster;

/** The instant replay's thumbnail filter: a box-filtered copy of the middle of a frame, cropped to the target's aspect. */
public final class FrameScaler {
	private FrameScaler() {
	}

	/** Reads one pixel of a source frame as ARGB. */
	@FunctionalInterface
	public interface Pixels {
		int argb(int x, int y);
	}

	/**
	 * {@code InstantReplay.scale}'s box filter over any source. Each output row is built in one array and stored with one
	 * raster call: {@link BufferedImage#setRGB(int, int, int)} per pixel made an array for every pixel (about 3 MB of
	 * garbage per thumbnail), and the sample columns are worked out once instead of for every row. The pixels are the
	 * same.
	 */
	public static BufferedImage scale(int sw, int sh, Pixels image, int width, int height) {
		double k = Math.min(sw / (double) width, sh / (double) height);
		double left = (sw - width * k) / 2.0;
		double top = (sh - height * k) / 2.0;
		int samples = Math.max(1, Math.min(4, (int) k));
		int n = samples * samples;
		BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		WritableRaster raster = out.getRaster();
		int[] row = new int[width];
		// The source column of each output column's samples: the same for every row.
		int[] columns = new int[width * samples];
		for (int x = 0; x < width; x++) {
			for (int i = 0; i < samples; i++) {
				columns[x * samples + i] = Math.min(sw - 1, (int) (left + (x + (i + 0.5) / samples) * k));
			}
		}
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				int r = 0;
				int g = 0;
				int b = 0;
				for (int j = 0; j < samples; j++) {
					int py = Math.min(sh - 1, (int) (top + (y + (j + 0.5) / samples) * k));
					for (int i = 0; i < samples; i++) {
						int argb = image.argb(columns[x * samples + i], py);
						r += argb >> 16 & 0xFF;
						g += argb >> 8 & 0xFF;
						b += argb & 0xFF;
					}
				}
				row[x] = r / n << 16 | g / n << 8 | b / n;
			}
			raster.setDataElements(0, y, width, 1, row);
		}
		return out;
	}
}
