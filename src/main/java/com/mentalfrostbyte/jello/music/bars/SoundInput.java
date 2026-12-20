package com.mentalfrostbyte.jello.music.bars;

import java.io.IOException;

/**
 * What the computer is playing, as it comes in: 16-bit stereo at {@link SoundSpectrum#RATE}. Opened, read and closed on
 * the one thread that listens ({@link ComputerSound}).
 */
interface SoundInput extends AutoCloseable {
    /**
     * Copies the next packet into {@code buffer} (left, right, left, ...) without waiting; of a packet longer than the
     * buffer, its end.
     *
     * @return the stereo frames copied, 0 when nothing has come in since the last call
     * @throws IOException when the sound can't be read any more (the output device is gone or another one took over):
     *                     close this and open a new one
     */
    int read(short[] buffer) throws IOException;

    @Override
    void close();

    interface Opener {
        SoundInput open() throws IOException;
    }
}
