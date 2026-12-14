package com.mentalfrostbyte.jello.gui.impl.jello.skins;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * "Add from file": the system's own open-file dialog, through SDL 3 (which 26.3 runs its window on), filtered to PNG
 * images. The dialog is not modal to the game; SDL calls back once, on any thread, and {@link #pick}'s callback then
 * runs on the render thread.
 */
final class SkinFilePicker {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Native callback and filter, made once: SDL may still hold them while a dialog is open, so they are never freed. */
    private static @Nullable SDL_DialogFileCallback callback;
    private static SDL_DialogFileFilter.@Nullable Buffer filters;
    private static @Nullable Consumer<@Nullable Path> waiting;

    private SkinFilePicker() {
    }

    static boolean isOpen() {
        return waiting != null;
    }

    /**
     * Opens the dialog unless one is open already. {@code done} gets the chosen file, or null when the dialog was
     * cancelled or could not open. Render thread.
     */
    static void pick(Consumer<@Nullable Path> done) {
        if (waiting != null) {
            return;
        }
        try {
            if (callback == null) {
                ByteBuffer name = MemoryUtil.memUTF8("PNG image");
                ByteBuffer pattern = MemoryUtil.memUTF8("png");
                filters = SDL_DialogFileFilter.calloc(1);
                filters.get(0).name(name).pattern(pattern);
                callback = SDL_DialogFileCallback.create(SkinFilePicker::chosen);
            }
            waiting = done;
            SDLDialog.SDL_ShowOpenFileDialog(callback, 0L, Minecraft.getInstance().getWindow().handle(), filters, (CharSequence) null, false);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("Could not open the file dialog", e);
            waiting = null;
            done.accept(null);
        }
    }

    /** SDL's callback: {@code files} is a null-terminated list of paths, empty if cancelled, null on an error. */
    private static void chosen(long userdata, long files, int filter) {
        Path path = null;
        if (files == 0L) {
            LOGGER.warn("File dialog failed: {}", SDLError.SDL_GetError());
        } else {
            long first = MemoryUtil.memGetAddress(files);
            if (first != 0L) {
                try {
                    path = Path.of(MemoryUtil.memUTF8(first));
                } catch (RuntimeException e) {
                    LOGGER.warn("File dialog gave an unusable path", e);
                }
            }
        }
        Path chosen = path;
        Minecraft.getInstance().execute(() -> {
            Consumer<@Nullable Path> done = waiting;
            waiting = null;
            if (done != null) {
                done.accept(chosen);
            }
        });
    }
}
