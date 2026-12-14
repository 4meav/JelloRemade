package com.mentalfrostbyte.jello.screenshots;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Where uploads go. A host must take anonymous uploads (no account, no key) and give back something that takes the
 * image down again. Add one with {@link Uploader#register} and pick it with {@link Uploader#use}.
 */
public interface ImageHost {
    /** Stable id, saved with each upload so Remove goes to the host that has it. */
    String id();

    /** Shown to the user ("Uploads go to … only when you press Upload"). */
    String displayName();

    /** Largest file the host takes, in bytes. */
    long maxBytes();

    /** Uploads {@code file}; blocking, never on the render thread. */
    ShotLibrary.Upload upload(Path file) throws IOException, InterruptedException;

    /** Takes {@code upload} down; blocking. */
    void delete(ShotLibrary.Upload upload) throws IOException, InterruptedException;
}
