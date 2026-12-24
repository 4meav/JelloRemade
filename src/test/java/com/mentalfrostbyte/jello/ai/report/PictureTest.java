package com.mentalfrostbyte.jello.ai.report;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class PictureTest {
    /** Bottom half red, top half blue, as the graphics card gives it: the bottom row first. */
    private static byte[] frame(int width, int rows) {
        byte[] out = new byte[width * rows * 4];
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < width; x++) {
                out[(y * width + x) * 4 + (y < rows / 2 ? 0 : 2)] = (byte) 200;
            }
        }
        return out;
    }

    @Test
    void isSmallAndTheRightWayUp() throws IOException {
        for (int step : new int[]{1, 2}) {
            byte[] jpeg = PictureTaker.encode(frame(1920, 1080 / step), 1920, 1080 / step, step);
            assertNotNull(jpeg);
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(jpeg));
            assertEquals(PictureTaker.WIDTH, image.getWidth());
            assertEquals(PictureTaker.HEIGHT, image.getHeight());
            int top = image.getRGB(320, 40);
            int bottom = image.getRGB(320, 320);
            assertTrue((top & 0xFF) > 150 && (top >> 16 & 0xFF) < 60, "blue on top");
            assertTrue((bottom >> 16 & 0xFF) > 150 && (bottom & 0xFF) < 60, "red below");
        }
    }

    @Test
    void anEmptyFrameIsNoPicture() {
        assertNull(PictureTaker.encode(new byte[640 * 360 * 4], 640, 360, 1));
    }
}
