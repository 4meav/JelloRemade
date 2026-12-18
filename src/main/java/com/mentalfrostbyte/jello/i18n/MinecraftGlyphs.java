package com.mentalfrostbyte.jello.i18n;

import com.mentalfrostbyte.Client;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Minecraft's own glyphs, the last fallback of {@link FallbackFonts}: its unifont ({@code font/unifont.zip}, and
 * {@code font/unifont_jp.zip} first for Japanese, as Minecraft does), read from the game's resources the first time a
 * letter has no system font. Each glyph is a 16-row bitmap; it is given as an outline (the union of its pixels) so the
 * renderers fill or field it like any other glyph, 16 rows to the em with the baseline under row 14.
 */
public final class MinecraftGlyphs {
    private static final int ROWS = 16;
    private static final int BASELINE_ROW = 14;
    private static final Object LOCK = new Object();
    /** Null until the game's resources can be read; empty when they have no unifont. */
    private static @Nullable Int2ObjectOpenHashMap<byte[]> unifont;
    private static @Nullable Int2ObjectOpenHashMap<byte[]> japanese;

    private MinecraftGlyphs() {
    }

    /** The outline of {@code codePoint} at {@code size} px, pen at x 0 on the baseline y 0; null when Minecraft has none. */
    public static @Nullable Shape outline(int codePoint, float size) {
        byte[] bits = bits(codePoint);
        if (bits == null) {
            return null;
        }
        int width = bits.length * 8 / ROWS;
        int left = left(bits, width);
        float unit = size / ROWS;
        Area area = new Area();
        int bytesPerRow = width / 8;
        for (int row = 0; row < ROWS; row++) {
            int run = -1;
            for (int x = 0; x <= width; x++) {
                boolean on = x < width && (bits[row * bytesPerRow + x / 8] & (0x80 >> (x % 8))) != 0;
                if (on && run < 0) {
                    run = x;
                } else if (!on && run >= 0) {
                    area.add(new Area(new Rectangle2D.Float((run - left + 1.0F) * unit, (row - BASELINE_ROW) * unit, (x - run) * unit, unit)));
                    run = -1;
                }
            }
        }
        return area.isEmpty() ? null : area;
    }

    /** The advance of {@code codePoint} at {@code size} px: its inked width and one pixel each side, or half an em when blank. */
    public static float advance(int codePoint, float size) {
        byte[] bits = bits(codePoint);
        float unit = size / ROWS;
        if (bits == null) {
            return size * 0.5F;
        }
        int width = bits.length * 8 / ROWS;
        int left = left(bits, width);
        int right = right(bits, width);
        return right < left ? size * 0.5F : (right - left + 2) * unit;
    }

    /** True when Minecraft has a glyph for {@code codePoint}. */
    public static boolean has(int codePoint) {
        return bits(codePoint) != null;
    }

    private static int left(byte[] bits, int width) {
        for (int x = 0; x < width; x++) {
            if (column(bits, width, x)) {
                return x;
            }
        }
        return width;
    }

    private static int right(byte[] bits, int width) {
        for (int x = width - 1; x >= 0; x--) {
            if (column(bits, width, x)) {
                return x;
            }
        }
        return -1;
    }

    private static boolean column(byte[] bits, int width, int x) {
        int bytesPerRow = width / 8;
        for (int row = 0; row < ROWS; row++) {
            if ((bits[row * bytesPerRow + x / 8] & (0x80 >> (x % 8))) != 0) {
                return true;
            }
        }
        return false;
    }

    private static byte @Nullable [] bits(int codePoint) {
        synchronized (LOCK) {
            if (unifont == null) {
                unifont = read("font/unifont.zip");
            }
            if (unifont != null && JelloText.language() == JelloLanguage.JAPANESE) {
                if (japanese == null) {
                    japanese = read("font/unifont_jp.zip");
                }
                byte[] bits = japanese != null ? japanese.get(codePoint) : null;
                if (bits != null) {
                    return bits;
                }
            }
            return unifont != null ? unifont.get(codePoint) : null;
        }
    }

    /**
     * One unifont zip from the game's resources: code point to bitmap rows, 8, 16, 24 or 32 px wide. Null before the
     * game's resources are up (asked again later), empty when the zip is missing or unreadable.
     */
    private static @Nullable Int2ObjectOpenHashMap<byte[]> read(String path) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getResourceManager() == null) {
                return null;
            }
            var resource = mc.getResourceManager().getResource(Identifier.withDefaultNamespace(path));
            if (resource.isEmpty()) {
                return new Int2ObjectOpenHashMap<>();
            }
            Int2ObjectOpenHashMap<byte[]> glyphs = new Int2ObjectOpenHashMap<>();
            try (InputStream in = resource.get().open(); ZipInputStream zip = new ZipInputStream(in)) {
                for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                    if (!entry.getName().endsWith(".hex")) {
                        continue;
                    }
                    BufferedReader lines = new BufferedReader(new InputStreamReader(zip, StandardCharsets.US_ASCII));
                    for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                        int colon = line.indexOf(':');
                        int digits = line.length() - colon - 1;
                        if (colon <= 0 || (digits != 32 && digits != 64 && digits != 96 && digits != 128)) {
                            continue;
                        }
                        byte[] bits = new byte[digits / 2];
                        for (int i = 0; i < bits.length; i++) {
                            bits[i] = (byte) Integer.parseInt(line, colon + 1 + 2 * i, colon + 3 + 2 * i, 16);
                        }
                        glyphs.putIfAbsent(Integer.parseInt(line, 0, colon, 16), bits);
                    }
                }
            }
            return glyphs;
        } catch (IOException | RuntimeException | LinkageError exception) {
            Client.logger.warn("Could not read Minecraft's {}", path, exception);
            return new Int2ObjectOpenHashMap<>();
        }
    }
}
