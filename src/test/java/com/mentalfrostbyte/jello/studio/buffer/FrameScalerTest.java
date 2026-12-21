package com.mentalfrostbyte.jello.studio.buffer;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class FrameScalerTest {
	/** The filter as it was, one {@code setRGB} per pixel: the thumbnails must stay the same. */
	private static BufferedImage reference(int sw, int sh, FrameScaler.Pixels image, int width, int height) {
		double k = Math.min(sw / (double) width, sh / (double) height);
		double left = (sw - width * k) / 2.0;
		double top = (sh - height * k) / 2.0;
		int samples = Math.max(1, Math.min(4, (int) k));
		BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				int r = 0;
				int g = 0;
				int b = 0;
				for (int j = 0; j < samples; j++) {
					for (int i = 0; i < samples; i++) {
						int px = Math.min(sw - 1, (int) (left + (x + (i + 0.5) / samples) * k));
						int py = Math.min(sh - 1, (int) (top + (y + (j + 0.5) / samples) * k));
						int argb = image.argb(px, py);
						r += argb >> 16 & 0xFF;
						g += argb >> 8 & 0xFF;
						b += argb & 0xFF;
					}
				}
				int n = samples * samples;
				out.setRGB(x, y, r / n << 16 | g / n << 8 | b / n);
			}
		}
		return out;
	}

	private static int[] pixels(BufferedImage image) {
		return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
	}

	@Test
	void sameThumbnailsAsBefore() {
		int[][] sizes = {{1920, 1080}, {2560, 1440}, {1366, 768}, {854, 480}, {400, 300}, {3840, 1600}, {1, 1}};
		Random random = new Random(7);
		for (int[] size : sizes) {
			int sw = size[0];
			int sh = size[1];
			int[] frame = new int[sw * sh];
			for (int i = 0; i < frame.length; i++) {
				frame[i] = random.nextInt();
			}
			FrameScaler.Pixels source = (x, y) -> frame[y * sw + x];
			BufferedImage now = FrameScaler.scale(sw, sh, source, 480, 270);
			BufferedImage before = reference(sw, sh, source, 480, 270);
			assertEquals(BufferedImage.TYPE_INT_RGB, now.getType());
			assertArrayEquals(pixels(before), pixels(now), sw + "x" + sh);
		}
	}
}
