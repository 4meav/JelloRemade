package com.mentalfrostbyte.jello.schematic;

/**
 * Palette indices for every cell of a schematic, bit-packed (vanilla {@code SimpleBitStorage} layout: entries never
 * span two longs). Grows its bit width when a larger index is stored, so parsers can fill it before the palette is
 * final. Not thread-safe; a {@link Schematic} is immutable once built.
 */
final class PackedVolume {
    private final int length;
    private int bits;
    private int perLong;
    private long mask;
    private long[] data;

    PackedVolume(int length, int initialBits) {
        if (length < 0) {
            throw new IllegalArgumentException("negative length " + length);
        }
        this.length = length;
        this.resize(Math.max(1, initialBits), null);
    }

    int length() {
        return this.length;
    }

    int get(int index) {
        int cell = index / this.perLong;
        int shift = (index - cell * this.perLong) * this.bits;
        return (int) (this.data[cell] >>> shift & this.mask);
    }

    void set(int index, int value) {
        if (value < 0) {
            throw new IllegalArgumentException("negative palette index " + value);
        }
        if (value > this.mask) {
            this.resize(32 - Integer.numberOfLeadingZeros(value), this);
        }
        int cell = index / this.perLong;
        int shift = (index - cell * this.perLong) * this.bits;
        this.data[cell] = this.data[cell] & ~(this.mask << shift) | ((long) value & this.mask) << shift;
    }

    private void resize(int newBits, PackedVolume copyFrom) {
        long[] oldData = this.data;
        int oldBits = this.bits;
        int oldPerLong = this.perLong;
        long oldMask = this.mask;
        this.bits = newBits;
        this.perLong = 64 / newBits;
        this.mask = (1L << newBits) - 1L;
        this.data = new long[(this.length + this.perLong - 1) / this.perLong];
        if (copyFrom != null && oldData != null) {
            for (int i = 0; i < this.length; i++) {
                int cell = i / oldPerLong;
                int value = (int) (oldData[cell] >>> (i - cell * oldPerLong) * oldBits & oldMask);
                if (value != 0) {
                    int newCell = i / this.perLong;
                    this.data[newCell] |= (long) value << (i - newCell * this.perLong) * this.bits;
                }
            }
        }
    }
}
