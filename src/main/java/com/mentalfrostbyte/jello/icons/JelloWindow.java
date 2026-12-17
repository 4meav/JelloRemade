package com.mentalfrostbyte.jello.icons;

import com.sun.jna.Native;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.win32.StdCallLibrary;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.packs.resources.IoSupplier;
import org.jspecify.annotations.Nullable;
import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDLVideo;

/** The game window's Jello icon (in place of Minecraft's grass block) and title. */
public final class JelloWindow {
    /** Replaces "Minecraft* 26.3" at the start of the window title. */
    public static final String TITLE = "Jello 6";

    /** For SDL, largest first: the window takes the first as its main image and the rest as alternates. */
    private static final int[] SDL_SIZES = {256, 128, 48, 32, 24, 16};
    /** Every size there is a file for, smallest first (16 to 32 is the pixel J, 40 to 64 "Jello"). */
    private static final int[] ALL_SIZES = {16, 20, 24, 32, 40, 48, 64, 128, 256};
    private static final String DIR = "/assets/sigma/icons/window/";

    private JelloWindow() {
    }

    private static String path(int size) {
        return DIR + "icon_" + size + ".png";
    }

    /** The Jello icon images for SDL, or null if one is missing (the window then keeps Minecraft's). */
    public static @Nullable List<IoSupplier<InputStream>> icons() {
        List<IoSupplier<InputStream>> out = new ArrayList<>(SDL_SIZES.length);
        for (int size : SDL_SIZES) {
            String path = path(size);
            if (JelloWindow.class.getResource(path) == null) {
                return null;
            }
            out.add(() -> open(path));
        }
        return out;
    }

    private static InputStream open(String path) throws IOException {
        InputStream in = JelloWindow.class.getResourceAsStream(path);
        if (in == null) {
            throw new FileNotFoundException(path);
        }
        return in;
    }

    /** "Minecraft* 26.3 - Singleplayer" becomes "Jello 6 - Singleplayer". */
    public static String title(String vanilla) {
        return vanilla.replaceFirst("^Minecraft\\*? \\S+", TITLE);
    }

    /**
     * Windows: SDL makes one icon from the 256 px image for both the title bar and the taskbar, and Windows shrinks
     * it, so "Jello 6" turns to specks. Give the window its small (16 px) and big (32 px) icons at the display's
     * scale from the matching drawings instead: the pixel J.
     */
    public static void applyWindowsIcons(long sdlWindow) throws IOException {
        long hwnd = SDLProperties.SDL_GetPointerProperty(SDLVideo.SDL_GetWindowProperties(sdlWindow),
                SDLVideo.SDL_PROP_WINDOW_WIN32_HWND_POINTER, 0L);
        if (hwnd == 0L) {
            return;
        }
        float scale = SDLVideo.SDL_GetWindowDisplayScale(sdlWindow);
        if (!(scale > 0.0F)) {
            scale = 1.0F;
        }
        WinDef.HWND window = new WinDef.HWND(new com.sun.jna.Pointer(hwnd));
        setIcon(window, Win32.ICON_SMALL, Math.round(16 * scale));
        setIcon(window, Win32.ICON_BIG, Math.round(32 * scale));
    }

    private static void setIcon(WinDef.HWND window, int which, int px) throws IOException {
        int file = ALL_SIZES[ALL_SIZES.length - 1];
        for (int size : ALL_SIZES) {
            if (size >= px) {
                file = size;
                break;
            }
        }
        byte[] png;
        try (InputStream in = open(path(file))) {
            png = in.readAllBytes();
        }
        // Windows takes PNG-compressed icon images (as in .ico files) and scales them to px if the sizes differ
        WinDef.HICON icon = Win32.INSTANCE.CreateIconFromResourceEx(png, png.length, true, 0x00030000, px, px, 0);
        if (icon != null) {
            User32.INSTANCE.SendMessage(window, Win32.WM_SETICON, new WinDef.WPARAM(which), new WinDef.LPARAM(com.sun.jna.Pointer.nativeValue(icon.getPointer())));
        }
    }

    private interface Win32 extends StdCallLibrary {
        Win32 INSTANCE = Native.load("user32", Win32.class);
        int WM_SETICON = 0x0080;
        int ICON_SMALL = 0;
        int ICON_BIG = 1;

        WinDef.HICON CreateIconFromResourceEx(byte[] bits, int size, boolean icon, int version, int cx, int cy, int flags);
    }
}
