package com.mentalfrostbyte.compat.gl;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.BufferUtils;

import java.nio.ByteBuffer;

/**
 * {@code glReadPixels} on the main render target. The render API reads the GPU back only asynchronously (a mid-frame
 * submit would recycle frame memory still in use), so the target is copied to a buffer after the GUI is drawn, every
 * {@link #INTERVAL} frames while a Sigma screen is open (Alert backdrops, color picking) and for a while after any
 * read; reads are served from the newest finished copy: the finished frame, world and GUI, as 1.16's framebuffer held
 * it between frames. The copy is a few frames old; before the first copy pixels read as zero.
 * <p>
 * Copies alternate between two buffers, so the newest finished one stays readable while the next is in flight. A read
 * converts only the rows it needs from that buffer into {@link #snapshot}, with a bulk copy, the first time it needs them.
 */
final class FramebufferReadback {
    private static final int INTERVAL = 4;
    /** Frames to keep copying after a read outside a Sigma screen (HUD color sampling). */
    private static final int KEEP_ALIVE = 120;
    private static final int GL_BGRA = 0x80E1;

    /** RGBA8 pixels of the newest finished copy, rows {@link #validLo} to {@link #validHi} converted so far. */
    private static @Nullable ByteBuffer snapshot;
    private static int snapshotWidth;
    private static int snapshotHeight;
    private static int validLo;
    private static int validHi;
    /** Copy targets; {@link #latest} holds the newest finished copy (-1 before the first), the other the next. */
    private static final @Nullable GpuBuffer[] buffers = new GpuBuffer[2];
    private static int latest = -1;
    private static int latestTexel;
    private static boolean hasCopy;
    private static boolean copyInFlight;
    private static boolean screenFrameSeen;
    private static int framesSinceCopy = INTERVAL;
    private static int keepAlive;

    private FramebufferReadback() {
    }

    /** A Sigma screen (non-HUD 2D frame) was drawn this frame. */
    static void onScreenFrame() {
        screenFrameSeen = true;
    }

    /** After the GUI of a frame is drawn: starts a copy of the main target when one is due. */
    static void afterGui() {
        boolean wanted = screenFrameSeen || keepAlive > 0;
        screenFrameSeen = false;
        if (keepAlive > 0) {
            keepAlive--;
        }

        framesSinceCopy++;
        if (!wanted || copyInFlight || framesSinceCopy < INTERVAL && hasCopy) {
            return;
        }

        GpuTexture texture = Minecraft.getInstance().gameRenderer.mainRenderTarget().getColorTexture();
        if (texture == null) {
            return;
        }

        int width = texture.getWidth(0), height = texture.getHeight(0);
        int texel = texture.getFormat().blockSize();
        long size = (long) width * height * texel;
        // Never the newest finished copy, which stays readable (at its own size) until this one finishes.
        int next = latest == 0 ? 1 : 0;
        if (buffers[next] != null && buffers[next].size() != size) {
            buffers[next].close();
            buffers[next] = null;
        }

        if (buffers[next] == null) {
            buffers[next] = RenderSystem.getDevice().createBuffer(() -> "Sigma framebuffer readback",
                    GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, size);
        }

        GpuBuffer buffer = buffers[next];
        int index = next;
        copyInFlight = true;
        framesSinceCopy = 0;
        RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, buffer, 0L, 0);
        // 26.4.1: the copy takes no callback; a fenced task runs once the GPU has finished it
        RenderSystem.queueFencedTask(() -> {
            copyInFlight = false;
            if (buffer != buffers[index]) {
                return;
            }

            latest = index;
            latestTexel = texel;
            snapshotWidth = width;
            snapshotHeight = height;
            validLo = validHi = 0;
            hasCopy = true;
        });
    }

    /**
     * Makes rows {@code lo} to {@code hi} of the snapshot hold the newest finished copy: converts the ones not yet
     * converted (the union with the converted rows stays one range).
     */
    private static void convertRows(int lo, int hi) {
        lo = Math.max(0, lo);
        hi = Math.min(snapshotHeight, hi);
        if (lo >= hi || latest < 0 || buffers[latest] == null) {
            return;
        }

        int pixels = snapshotWidth * snapshotHeight;
        if (snapshot == null || snapshot.capacity() != pixels * 4) {
            snapshot = BufferUtils.createByteBuffer(pixels * 4);
            validLo = validHi = 0;
        }

        if (validLo >= validHi) {
            validLo = lo;
            validHi = lo;
        }

        if (lo >= validLo && hi <= validHi) {
            return;
        }

        try (GpuBufferSlice.MappedView view = buffers[latest].map(true, false)) {
            ByteBuffer data = view.data();
            if (lo < validLo) {
                copyRows(data, lo, validLo);
                validLo = lo;
            }

            if (hi > validHi) {
                copyRows(data, validHi, hi);
                validHi = hi;
            }
        }
    }

    /** Rows {@code lo} to {@code hi} of the mapped copy into the snapshot, one pixel to 4 bytes. */
    private static void copyRows(ByteBuffer data, int lo, int hi) {
        ByteBuffer out = snapshot;
        int texel = latestTexel;
        int from = lo * snapshotWidth, to = hi * snapshotWidth;
        if (texel == 4 && data.order() == out.order()) {
            out.put(from * 4, data, from * 4, (to - from) * 4);
            return;
        }

        for (int i = from; i < to; i++) {
            out.putInt(i * 4, data.getInt(i * texel));
        }
    }

    /**
     * Reads GL_RGBA / GL_RGB / GL_BGRA unsigned bytes, or signed normalized bytes ({@code GL_BYTE}, {@code round(c * 127)}
     * as GL packs them; 1.16's {@code RenderUtil.getColorFromScreen} reads those and doubles them), rows from the bottom,
     * {@code GL_PACK_ALIGNMENT} 4, into {@code out} from its position. False when the format is not supported; pixels
     * with no data are left alone.
     */
    static boolean read(int x, int y, int width, int height, int format, int type, ByteBuffer out) {
        int components = switch (format) {
            case GL11.GL_RGBA, GL_BGRA -> 4;
            case GL11.GL_RGB -> 3;
            default -> 0;
        };
        boolean signed = type == GL11.GL_BYTE;
        if (components == 0 || type != GL11.GL_UNSIGNED_BYTE && !signed) {
            return false;
        }

        keepAlive = KEEP_ALIVE;
        if (!hasCopy || width <= 0 || height <= 0) {
            return true;
        }

        int x0 = Math.max(0, x), y0 = Math.max(0, y);
        int x1 = Math.min(snapshotWidth, x + width), y1 = Math.min(snapshotHeight, y + height);
        convertRows(y0, y1);
        ByteBuffer source = snapshot;
        if (source == null) {
            return true;
        }
        int rowStride = (width * components + 3) & ~3;
        int base = out.position();
        // The texture's rows start at the bottom, as glReadPixels' do.
        for (int row = y0; row < y1; row++) {
            for (int col = x0; col < x1; col++) {
                int src = (col + row * snapshotWidth) * 4;
                int dst = base + (row - y) * rowStride + (col - x) * components;
                if (dst + components > out.limit()) {
                    return true;
                }

                byte r = source.get(src), g = source.get(src + 1), b = source.get(src + 2), a = source.get(src + 3);
                if (signed) {
                    r = toSigned(r);
                    g = toSigned(g);
                    b = toSigned(b);
                    a = toSigned(a);
                }

                if (format == GL_BGRA) {
                    out.put(dst, b).put(dst + 1, g).put(dst + 2, r).put(dst + 3, a);
                } else {
                    out.put(dst, r).put(dst + 1, g).put(dst + 2, b);
                    if (components == 4) {
                        out.put(dst + 3, a);
                    }
                }
            }
        }

        return true;
    }

    /** An unsigned normalized byte as a signed normalized one: {@code round(c * 127)} for {@code c = u / 255}. */
    private static byte toSigned(byte unsigned) {
        return (byte) Math.round((unsigned & 0xFF) * 127 / 255.0F);
    }
}
