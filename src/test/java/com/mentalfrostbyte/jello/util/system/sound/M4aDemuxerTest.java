package com.mentalfrostbyte.jello.util.system.sound;

import net.sourceforge.jaad.aac.Decoder;
import net.sourceforge.jaad.aac.SampleBuffer;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Demuxes synthetic fragmented and progressive m4a files built here, and (when present) decodes a real YouTube DASH
 * m4a with JAAD. The real file is fetched by hand with the local yt-dlp into {@code build/mu/test-dash.m4a}; it is not
 * committed, and the test is skipped without it.
 */
class M4aDemuxerTest {
    private static final byte[] ASC = {0x12, 0x10}; // AAC LC, 44.1 kHz, stereo
    private static final int RATE = 44100;
    private static final int FRAME = 1024;

    // ---- synthetic MP4 ----

    private static byte[] box(String type, byte[]... payloads) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int size = 8;
        for (byte[] payload : payloads) {
            size += payload.length;
        }

        out.writeBytes(u32(size));
        out.writeBytes(type.getBytes(StandardCharsets.ISO_8859_1));
        for (byte[] payload : payloads) {
            out.writeBytes(payload);
        }

        return out.toByteArray();
    }

    private static byte[] u32(long value) {
        return ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt((int) value).array();
    }

    private static byte[] u64(long value) {
        return ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(value).array();
    }

    private static byte[] u16(int value) {
        return new byte[]{(byte) (value >> 8), (byte) value};
    }

    private static byte[] bytes(int... values) {
        byte[] data = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            data[i] = (byte) values[i];
        }

        return data;
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }

        return out.toByteArray();
    }

    /** Full box header: version and flags. */
    private static byte[] full(int version, int flags) {
        return bytes(version, flags >> 16, flags >> 8, flags);
    }

    private static byte[] esds() {
        byte[] dsi = concat(bytes(0x05, ASC.length), ASC);
        byte[] dcd = concat(bytes(0x04, 13 + dsi.length, 0x40, 0x15, 0, 0, 0), u32(128000), u32(128000), dsi);
        byte[] es = concat(bytes(0x03, 3 + dcd.length + 3, 0, 1, 0), dcd, bytes(0x06, 1, 2));
        return box("esds", full(0, 0), es);
    }

    private static byte[] mp4a() {
        return box("mp4a",
                new byte[6], u16(1), // reserved, data reference index
                u16(0), new byte[6], // version 0, reserved
                u16(2), u16(16), new byte[4], // channels, sample size, reserved
                u32((long) RATE << 16),
                esds());
    }

    private static byte[] stbl(byte[] stts, byte[] stsc, byte[] stsz, byte[] stco) {
        return box("stbl", box("stsd", full(0, 0), u32(1), mp4a()), stts, stsc, stsz, stco);
    }

    private static byte[] trak(long duration, byte[] stbl) {
        return box("trak",
                box("tkhd", full(0, 3), u32(0), u32(0), u32(1), u32(0), u32(duration), new byte[60]),
                box("mdia",
                        box("mdhd", full(0, 0), u32(0), u32(0), u32(RATE), u32(duration), u32(0)),
                        box("hdlr", full(0, 0), u32(0), "soun".getBytes(StandardCharsets.ISO_8859_1), new byte[12], bytes(0)),
                        box("minf", stbl)));
    }

    private static byte[] mvhd(long duration) {
        return box("mvhd", full(0, 0), u32(0), u32(0), u32(1000), u32(duration), new byte[80]);
    }

    private static byte[] sample(int index) {
        byte[] data = new byte[50 + index % 7];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) (index * 31 + i);
        }

        return data;
    }

    /** A YouTube-style DASH m4a: moov with an empty sample table, a sidx, then {@code fragments} moof+mdat pairs. */
    private static byte[] fragmented(int fragments, int perFragment, boolean withSidx) {
        byte[] emptyStbl = stbl(box("stts", full(0, 0), u32(0)), box("stsc", full(0, 0), u32(0)),
                box("stsz", full(0, 0), u32(0), u32(0)), box("stco", full(0, 0), u32(0)));
        byte[] ftyp = box("ftyp", "dash".getBytes(StandardCharsets.ISO_8859_1), u32(0), "iso6".getBytes(StandardCharsets.ISO_8859_1));
        // mdhd duration 0 (as YouTube writes it); the length comes from the sidx.
        byte[] moov = box("moov", mvhd(0), trak(0, emptyStbl),
                box("mvex", box("trex", full(0, 0), u32(1), u32(1), u32(FRAME), u32(0), u32(0))));

        List<byte[]> segments = new ArrayList<>();
        int index = 0;
        for (int f = 0; f < fragments; f++) {
            ByteArrayOutputStream entries = new ByteArrayOutputStream();
            ByteArrayOutputStream mdat = new ByteArrayOutputStream();
            for (int s = 0; s < perFragment; s++) {
                byte[] data = sample(index++);
                entries.writeBytes(u32(data.length));
                mdat.writeBytes(data);
            }

            // trun: data offset + per-sample sizes (durations from trex); tfdt gives the decode time.
            int trunSize = 8 + 4 + 4 + 4 + perFragment * 4;
            int tfhdSize = 8 + 4 + 4;
            int tfdtSize = 8 + 4 + 8;
            int trafSize = 8 + tfhdSize + tfdtSize + trunSize;
            int moofSize = 8 + 16 + trafSize;
            byte[] moof = box("moof",
                    box("mfhd", full(0, 0), u32(f + 1)),
                    box("traf",
                            box("tfhd", full(0, 0x020000), u32(1)),
                            box("tfdt", full(1, 0), u64((long) f * perFragment * FRAME)),
                            box("trun", full(0, 0x201), u32(perFragment), u32(moofSize + 8), entries.toByteArray())));
            assertEquals(moofSize, moof.length);
            segments.add(concat(moof, box("mdat", mdat.toByteArray())));
        }

        byte[] sidx = new byte[0];
        if (withSidx) {
            ByteArrayOutputStream references = new ByteArrayOutputStream();
            for (byte[] segment : segments) {
                references.writeBytes(u32(segment.length));
                references.writeBytes(u32((long) perFragment * FRAME));
                references.writeBytes(u32(0x90000000L));
            }

            sidx = box("sidx", full(0, 0), u32(1), u32(RATE), u32(0), u32(0), u16(0), u16(fragments), references.toByteArray());
        }

        return concat(ftyp, moov, sidx, concat(segments.toArray(new byte[0][])));
    }

    /** A progressive m4a (moov first): samples in chunks of 3, described by the sample table. */
    private static byte[] progressive(int samples) {
        ByteArrayOutputStream sizes = new ByteArrayOutputStream();
        ByteArrayOutputStream mdatData = new ByteArrayOutputStream();
        for (int i = 0; i < samples; i++) {
            byte[] data = sample(i);
            sizes.writeBytes(u32(data.length));
            mdatData.writeBytes(data);
        }

        int chunks = (samples + 2) / 3;
        byte[] stsc = samples % 3 == 0
                ? box("stsc", full(0, 0), u32(1), u32(1), u32(3), u32(1))
                : box("stsc", full(0, 0), u32(2), u32(1), u32(3), u32(1), u32(chunks), u32(samples % 3), u32(1));
        // stco needs the mdat position, which depends on the moov size: build once with zeros, then with the offsets.
        long[] offsets = new long[chunks];
        byte[] moov = null;
        for (int pass = 0; pass < 2; pass++) {
            ByteArrayOutputStream stco = new ByteArrayOutputStream();
            for (long offset : offsets) {
                stco.writeBytes(u32(offset));
            }

            byte[] table = stbl(box("stts", full(0, 0), u32(1), u32(samples), u32(FRAME)), stsc,
                    box("stsz", full(0, 0), u32(0), u32(samples), sizes.toByteArray()),
                    box("stco", full(0, 0), u32(chunks), stco.toByteArray()));
            moov = box("moov", mvhd(samples * FRAME * 1000L / RATE), trak((long) samples * FRAME, table));
            long position = moov.length + 8;
            int sample = 0;
            for (int c = 0; c < chunks; c++) {
                offsets[c] = position;
                for (int i = 0; i < 3 && sample < samples; i++) {
                    position += sample(sample++).length;
                }
            }
        }

        return concat(moov, box("mdat", mdatData.toByteArray()));
    }

    // ---- tests ----

    @Test
    void readsFragmentedFileWithSidx() throws IOException {
        M4aDemuxer demuxer = new M4aDemuxer(M4aDemuxer.Source.of(fragmented(4, 10, true)));
        assertTrue(demuxer.isFragmented());
        assertArrayEquals(ASC, demuxer.getDecoderSpecificInfo());
        assertEquals(RATE, demuxer.getSampleRate());
        assertEquals(2, demuxer.getChannelCount());
        assertEquals(40.0 * FRAME / RATE, demuxer.getDuration(), 1e-9);
        assertEquals(demuxer.getDuration(), demuxer.getBufferedTime(), 1e-9);

        for (int i = 0; i < 40; i++) {
            assertTrue(demuxer.hasMoreFrames());
            assertEquals((double) i * FRAME / RATE, demuxer.getNextTimeStamp(), 1e-9);
            M4aDemuxer.Frame frame = demuxer.readNextFrame();
            assertArrayEquals(sample(i), frame.data(), "frame " + i);
            assertEquals((double) i * FRAME / RATE, frame.time(), 1e-9);
        }

        assertFalse(demuxer.hasMoreFrames());
    }

    @Test
    void seeksInFragmentedFile() throws IOException {
        for (boolean withSidx : new boolean[]{true, false}) {
            M4aDemuxer demuxer = new M4aDemuxer(M4aDemuxer.Source.of(fragmented(4, 10, withSidx)));
            // Frame 25 starts at 25 * 1024 / 44100 s; aim a little after it.
            double time = demuxer.seek((25.5 * FRAME) / RATE);
            assertEquals(25.0 * FRAME / RATE, time, 1e-9, "sidx " + withSidx);
            assertArrayEquals(sample(25), demuxer.readNextFrame().data());

            assertEquals(0.0, demuxer.seek(0.0), 1e-9);
            assertArrayEquals(sample(0), demuxer.readNextFrame().data());

            demuxer.seek(1000.0);
            assertFalse(demuxer.hasMoreFrames(), "past the end");
        }
    }

    @Test
    void readsFragmentedFileWithoutSidx() throws IOException {
        M4aDemuxer demuxer = new M4aDemuxer(M4aDemuxer.Source.of(fragmented(3, 5, false)));
        assertEquals(-1.0, demuxer.getDuration());
        int count = 0;
        while (demuxer.hasMoreFrames()) {
            assertArrayEquals(sample(count), demuxer.readNextFrame().data());
            count++;
        }

        assertEquals(15, count);
    }

    @Test
    void readsProgressiveFile() throws IOException {
        M4aDemuxer demuxer = new M4aDemuxer(M4aDemuxer.Source.of(progressive(20)));
        assertFalse(demuxer.isFragmented());
        assertArrayEquals(ASC, demuxer.getDecoderSpecificInfo());
        assertEquals(20.0 * FRAME / RATE, demuxer.getDuration(), 1e-9);
        for (int i = 0; i < 20; i++) {
            M4aDemuxer.Frame frame = demuxer.readNextFrame();
            assertArrayEquals(sample(i), frame.data(), "frame " + i);
            assertEquals((double) i * FRAME / RATE, frame.time(), 1e-9);
        }

        assertFalse(demuxer.hasMoreFrames());
        assertEquals(7.0 * FRAME / RATE, demuxer.seek(7.2 * FRAME / RATE), 1e-9);
        assertArrayEquals(sample(7), demuxer.readNextFrame().data());
    }

    @Test
    void rejectsFilesWithoutAac() {
        assertThrows(M4aDemuxer.UnsupportedFormatException.class,
                () -> new M4aDemuxer(M4aDemuxer.Source.of(box("ftyp", "M4A ".getBytes(StandardCharsets.ISO_8859_1)))));
        assertThrows(IOException.class, () -> new M4aDemuxer(M4aDemuxer.Source.of(new byte[]{0, 0, 0, 4, 'f', 't'})));
    }

    @Test
    void decodesRealYoutubeDashFile() throws IOException {
        Path file = Path.of("build/mu/test-dash.m4a");
        Assumptions.assumeTrue(Files.isRegularFile(file), "no build/mu/test-dash.m4a (fetch one with yt-dlp -f 140)");
        M4aDemuxer demuxer = new M4aDemuxer(M4aDemuxer.Source.of(Files.readAllBytes(file)));
        assertTrue(demuxer.isFragmented());
        double duration = demuxer.getDuration();
        assertTrue(duration > 10.0, "duration " + duration);

        Decoder decoder = new Decoder(demuxer.getDecoderSpecificInfo());
        SampleBuffer buffer = new SampleBuffer();
        long frames = 0;
        long pcmSamples = 0;
        double sumSquares = 0.0;
        double lastTime = -1.0;
        while (demuxer.hasMoreFrames()) {
            M4aDemuxer.Frame frame = demuxer.readNextFrame();
            assertTrue(frame.time() > lastTime, "times increase");
            lastTime = frame.time();
            decoder.decodeFrame(frame.data(), buffer);
            byte[] pcm = buffer.getData();
            ByteBuffer samples = ByteBuffer.wrap(pcm).order(buffer.isBigEndian() ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
            while (samples.remaining() >= 2) {
                double value = samples.getShort() / 32768.0;
                sumSquares += value * value;
                pcmSamples++;
            }

            frames++;
        }

        assertEquals(16, buffer.getBitsPerSample());
        int channels = buffer.getChannels();
        double decodedSeconds = (double) pcmSamples / channels / buffer.getSampleRate();
        double rms = Math.sqrt(sumSquares / pcmSamples);
        System.out.printf("Decoded %d frames: %.2f s of %d Hz x %d PCM (file says %.2f s), RMS %.3f%n",
                frames, decodedSeconds, buffer.getSampleRate(), channels, duration, rms);
        assertEquals(duration, decodedSeconds, 0.2);
        assertTrue(rms > 0.01, "not silent");

        // Seek into the middle and decode again.
        double target = duration / 2.0;
        double landed = demuxer.seek(target);
        assertTrue(landed <= target && target - landed < 0.05, "landed at " + landed);
        decoder.decodeFrame(demuxer.readNextFrame().data(), buffer);
        assertTrue(buffer.getData().length > 0);
    }
}
