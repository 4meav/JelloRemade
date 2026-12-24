package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A report's pictures: read on their own thread, on the graphics card while a screen shows them. Render thread only. */
public final class AiReportPictures {
    private static final ExecutorService READER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Jello AI report pictures");
        thread.setDaemon(true);
        return thread;
    });

    private final Map<Path, CompletableFuture<Optional<BufferedImage>>> reading = new HashMap<>();
    private final Map<Path, Optional<Ui6Texture>> shown = new HashMap<>();

    /** Null while it is read; empty when it can't be. */
    @SuppressWarnings("OptionalAssignedToNull")
    public @Nullable Optional<Ui6Texture> get(Path file) {
        Optional<Ui6Texture> texture = this.shown.get(file);
        if (texture == null) {
            CompletableFuture<Optional<BufferedImage>> read = this.reading.computeIfAbsent(file, f -> CompletableFuture.supplyAsync(() -> read(f), READER));
            if (!read.isDone()) {
                return null;
            }
            this.reading.remove(file);
            texture = read.join().map(image -> Ui6Texture.of("report picture", image));
            this.shown.put(file, texture);
        }
        return texture;
    }

    private static Optional<BufferedImage> read(Path file) {
        try {
            return Optional.ofNullable(ImageIO.read(file.toFile()));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    /** Takes them off the graphics card; asked for again, they are read again. */
    public void release() {
        this.reading.clear();
        this.shown.values().forEach(t -> t.ifPresent(Ui6Texture::release));
        this.shown.clear();
    }
}
