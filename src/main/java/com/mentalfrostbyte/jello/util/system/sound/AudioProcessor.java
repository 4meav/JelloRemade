package com.mentalfrostbyte.jello.util.system.sound;

/** Called by {@link AudioStreamer} with the whole downloaded file once the download has finished. Ported verbatim. */
public interface AudioProcessor {
    void processBuffer(byte[] var1, int var2, int var3);
}
