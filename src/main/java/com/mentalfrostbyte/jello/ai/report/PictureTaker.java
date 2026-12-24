package com.mentalfrostbyte.jello.ai.report;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.screenshots.Thumbnails;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jspecify.annotations.Nullable;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Small pictures of the world as the game has just drawn it: before the hand, the HUD, chat and any screen, so none of
 * those are in them. The frame is copied to memory by the graphics card in its own time; the render thread only takes the
 * bytes over, and scaling and writing happen on {@code disk}. A minimised window draws no world, so what is asked for then
 * lapses.
 */
final class PictureTaker {
    static final int WIDTH = 640;
    static final int HEIGHT = 360;
    /** Rows read of a frame, at most: of a larger one every second or third. */
    private static final int ROWS = 1080;
    /** Not drawn by then: the moment is over. */
    private static final long LAPSES_MS = 2_000;
    private static final Logger LOGGER = LogManager.getLogger("Jello AI");

    private record Wanted(long atMs, Consumer<byte[]> to) {
    }

    private final Deque<Wanted> wanted = new ArrayDeque<>();
    private final Executor disk;
    private boolean underWay;
    private boolean broken;

    PictureTaker(Executor disk) {
        this.disk = disk;
        SigmaFrame.addWorldPassListener(this::worldDrawn);
    }

    /** Takes the next frame; {@code to} gets the JPEG on the disk thread. Nothing comes when no world is drawn. */
    void take(long now, Consumer<byte[]> to) {
        if (!this.broken && this.wanted.size() < 4 && !Minecraft.getInstance().getWindow().isIconified()) {
            this.wanted.add(new Wanted(now, to));
        }
    }

    private void worldDrawn() {
        if (this.wanted.isEmpty() || this.underWay) {
            return;
        }
        long now = System.currentTimeMillis();
        this.wanted.removeIf(w -> now - w.atMs() > LAPSES_MS);
        Wanted next = this.wanted.poll();
        if (next != null) {
            SigmaFrame.afterWorldPass(() -> this.copy(next));
        }
    }

    private void copy(Wanted picture) {
        try {
            GpuTexture texture = Minecraft.getInstance().gameRenderer.mainRenderTarget().getColorTexture();
            if (texture == null || texture.getFormat().blockSize() != 4) {
                return;
            }
            int width = texture.getWidth(0);
            int height = texture.getHeight(0);
            if (width < 64 || height < 64) {
                return;
            }
            GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "Jello AI report picture",
                    GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) width * height * 4);
            this.underWay = true;
            RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, buffer, 0L, 0);
            RenderSystem.queueFencedTask(() -> {
                this.underWay = false;
                try (buffer) {
                    int step = Math.max(1, (height + ROWS - 1) / ROWS);
                    int rows = height / step;
                    byte[] pixels = new byte[rows * width * 4];
                    try (GpuBufferSlice.MappedView view = buffer.map(true, false)) {
                        ByteBuffer data = view.data();
                        for (int y = 0; y < rows; y++) {
                            data.get(y * step * width * 4, pixels, y * width * 4, width * 4);
                        }
                    }
                    this.disk.execute(() -> {
                        byte[] jpeg = encode(pixels, width, rows, step);
                        if (jpeg != null) {
                            picture.to().accept(jpeg);
                        }
                    });
                } catch (RuntimeException e) {
                    this.giveUp(e);
                }
            });
        } catch (RuntimeException e) {
            this.giveUp(e);
        }
    }

    private void giveUp(RuntimeException e) {
        this.underWay = false;
        this.broken = true;
        this.wanted.clear();
        LOGGER.warn("No pictures for reports in this start", e);
    }

    /**
     * A small JPEG of a frame, or null when there is nothing to see in it (one plain colour).
     *
     * @param pixels red, green, blue, alpha; the bottom row first
     * @param step   columns to leave out, as was done with the rows
     */
    static byte @Nullable [] encode(byte[] pixels, int width, int rows, int step) {
        int columns = width / step;
        BufferedImage frame = new BufferedImage(columns, rows, BufferedImage.TYPE_INT_RGB);
        int[] line = new int[columns];
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < columns; x++) {
                int i = (y * width + x * step) * 4;
                line[x] = (pixels[i] & 0xFF) << 16 | (pixels[i + 1] & 0xFF) << 8 | pixels[i + 2] & 0xFF;
            }
            frame.setRGB(0, rows - 1 - y, columns, 1, line, 0, columns);
        }
        BufferedImage small = Thumbnails.fit(frame, WIDTH, HEIGHT);
        if (empty(small)) {
            return null;
        }
        // JPEG has no alpha.
        BufferedImage out = new BufferedImage(small.getWidth(), small.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(small, 0, 0, null);
        g.dispose();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream to = ImageIO.createImageOutputStream(bytes)) {
            ImageWriteParam how = writer.getDefaultWriteParam();
            how.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            how.setCompressionQuality(0.85F);
            writer.setOutput(to);
            writer.write(null, new IIOImage(out, null, null), how);
        } catch (IOException e) {
            LOGGER.warn("Could not make a picture ({})", e.getClass().getSimpleName());
            return null;
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    private static boolean empty(BufferedImage image) {
        int[] min = {255, 255, 255};
        int[] max = {0, 0, 0};
        for (int y = 0; y < image.getHeight(); y += 4) {
            for (int x = 0; x < image.getWidth(); x += 4) {
                int rgb = image.getRGB(x, y);
                for (int c = 0; c < 3; c++) {
                    int v = rgb >> 8 * c & 0xFF;
                    min[c] = Math.min(min[c], v);
                    max[c] = Math.max(max[c], v);
                }
            }
        }
        return max[0] - min[0] < 6 && max[1] - min[1] < 6 && max[2] - min[2] < 6;
    }
}
