package com.mentalfrostbyte.jello.gui.host;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;

/**
 * 1.16 GLFW input constants for ported GUI code.
 *
 * <p>26.3 replaced GLFW with SDL: key values are SDL scancodes and mouse buttons are 1-based
 * (left 1, middle 2, right 3). Sigma's widget code compares against GLFW key codes and 0-based
 * GLFW buttons, so {@link SigmaScreenHost} translates every input event with {@link #fromSdlKey}
 * and {@link #fromSdlButton} before it reaches the component tree. Ported files only swap their
 * {@code org.lwjgl.glfw.GLFW} import for this class.
 */
public final class GLFW {
    private GLFW() {
    }

    public static final int GLFW_KEY_UNKNOWN = -1;
    public static final int GLFW_KEY_SPACE = 32;
    public static final int GLFW_KEY_APOSTROPHE = 39;
    public static final int GLFW_KEY_COMMA = 44;
    public static final int GLFW_KEY_MINUS = 45;
    public static final int GLFW_KEY_PERIOD = 46;
    public static final int GLFW_KEY_SLASH = 47;
    public static final int GLFW_KEY_0 = 48;
    public static final int GLFW_KEY_1 = 49;
    public static final int GLFW_KEY_2 = 50;
    public static final int GLFW_KEY_3 = 51;
    public static final int GLFW_KEY_4 = 52;
    public static final int GLFW_KEY_5 = 53;
    public static final int GLFW_KEY_6 = 54;
    public static final int GLFW_KEY_7 = 55;
    public static final int GLFW_KEY_8 = 56;
    public static final int GLFW_KEY_9 = 57;
    public static final int GLFW_KEY_SEMICOLON = 59;
    public static final int GLFW_KEY_EQUAL = 61;
    public static final int GLFW_KEY_A = 65;
    public static final int GLFW_KEY_B = 66;
    public static final int GLFW_KEY_C = 67;
    public static final int GLFW_KEY_D = 68;
    public static final int GLFW_KEY_E = 69;
    public static final int GLFW_KEY_F = 70;
    public static final int GLFW_KEY_G = 71;
    public static final int GLFW_KEY_H = 72;
    public static final int GLFW_KEY_I = 73;
    public static final int GLFW_KEY_J = 74;
    public static final int GLFW_KEY_K = 75;
    public static final int GLFW_KEY_L = 76;
    public static final int GLFW_KEY_M = 77;
    public static final int GLFW_KEY_N = 78;
    public static final int GLFW_KEY_O = 79;
    public static final int GLFW_KEY_P = 80;
    public static final int GLFW_KEY_Q = 81;
    public static final int GLFW_KEY_R = 82;
    public static final int GLFW_KEY_S = 83;
    public static final int GLFW_KEY_T = 84;
    public static final int GLFW_KEY_U = 85;
    public static final int GLFW_KEY_V = 86;
    public static final int GLFW_KEY_W = 87;
    public static final int GLFW_KEY_X = 88;
    public static final int GLFW_KEY_Y = 89;
    public static final int GLFW_KEY_Z = 90;
    public static final int GLFW_KEY_LEFT_BRACKET = 91;
    public static final int GLFW_KEY_BACKSLASH = 92;
    public static final int GLFW_KEY_RIGHT_BRACKET = 93;
    public static final int GLFW_KEY_GRAVE_ACCENT = 96;
    public static final int GLFW_KEY_WORLD_1 = 161;
    public static final int GLFW_KEY_WORLD_2 = 162;
    public static final int GLFW_KEY_ESCAPE = 256;
    public static final int GLFW_KEY_ENTER = 257;
    public static final int GLFW_KEY_TAB = 258;
    public static final int GLFW_KEY_BACKSPACE = 259;
    public static final int GLFW_KEY_INSERT = 260;
    public static final int GLFW_KEY_DELETE = 261;
    public static final int GLFW_KEY_RIGHT = 262;
    public static final int GLFW_KEY_LEFT = 263;
    public static final int GLFW_KEY_DOWN = 264;
    public static final int GLFW_KEY_UP = 265;
    public static final int GLFW_KEY_PAGE_UP = 266;
    public static final int GLFW_KEY_PAGE_DOWN = 267;
    public static final int GLFW_KEY_HOME = 268;
    public static final int GLFW_KEY_END = 269;
    public static final int GLFW_KEY_CAPS_LOCK = 280;
    public static final int GLFW_KEY_SCROLL_LOCK = 281;
    public static final int GLFW_KEY_NUM_LOCK = 282;
    public static final int GLFW_KEY_PRINT_SCREEN = 283;
    public static final int GLFW_KEY_PAUSE = 284;
    public static final int GLFW_KEY_F1 = 290;
    public static final int GLFW_KEY_F12 = 301;
    public static final int GLFW_KEY_F13 = 302;
    public static final int GLFW_KEY_F24 = 313;
    public static final int GLFW_KEY_KP_0 = 320;
    public static final int GLFW_KEY_KP_1 = 321;
    public static final int GLFW_KEY_KP_9 = 329;
    public static final int GLFW_KEY_KP_DECIMAL = 330;
    public static final int GLFW_KEY_KP_DIVIDE = 331;
    public static final int GLFW_KEY_KP_MULTIPLY = 332;
    public static final int GLFW_KEY_KP_SUBTRACT = 333;
    public static final int GLFW_KEY_KP_ADD = 334;
    public static final int GLFW_KEY_KP_ENTER = 335;
    public static final int GLFW_KEY_KP_EQUAL = 336;
    public static final int GLFW_KEY_LEFT_SHIFT = 340;
    public static final int GLFW_KEY_LEFT_CONTROL = 341;
    public static final int GLFW_KEY_LEFT_ALT = 342;
    public static final int GLFW_KEY_LEFT_SUPER = 343;
    public static final int GLFW_KEY_RIGHT_SHIFT = 344;
    public static final int GLFW_KEY_RIGHT_CONTROL = 345;
    public static final int GLFW_KEY_RIGHT_ALT = 346;
    public static final int GLFW_KEY_RIGHT_SUPER = 347;
    public static final int GLFW_KEY_MENU = 348;

    public static final int GLFW_MOUSE_BUTTON_LEFT = 0;
    public static final int GLFW_MOUSE_BUTTON_RIGHT = 1;
    public static final int GLFW_MOUSE_BUTTON_MIDDLE = 2;

    public static final int GLFW_RELEASE = 0;
    public static final int GLFW_PRESS = 1;
    public static final int GLFW_REPEAT = 2;

    /** SDL scancode (index) to GLFW key code. */
    private static final int[] SDL_TO_GLFW = new int[512];
    /** GLFW key code (index) to SDL scancode. */
    private static final int[] GLFW_TO_SDL = new int[512];

    static {
        java.util.Arrays.fill(SDL_TO_GLFW, GLFW_KEY_UNKNOWN);
        java.util.Arrays.fill(GLFW_TO_SDL, -1);
        for (int i = 0; i < 26; i++) {
            map(InputConstants.KEY_A + i, GLFW_KEY_A + i);
        }
        for (int i = 0; i < 9; i++) {
            map(InputConstants.KEY_1 + i, GLFW_KEY_1 + i);
        }
        map(InputConstants.KEY_0, GLFW_KEY_0);
        map(InputConstants.KEY_RETURN, GLFW_KEY_ENTER);
        map(InputConstants.KEY_ESCAPE, GLFW_KEY_ESCAPE);
        map(InputConstants.KEY_BACKSPACE, GLFW_KEY_BACKSPACE);
        map(InputConstants.KEY_TAB, GLFW_KEY_TAB);
        map(InputConstants.KEY_SPACE, GLFW_KEY_SPACE);
        map(InputConstants.KEY_MINUS, GLFW_KEY_MINUS);
        map(InputConstants.KEY_EQUALS, GLFW_KEY_EQUAL);
        map(InputConstants.KEY_LBRACKET, GLFW_KEY_LEFT_BRACKET);
        map(InputConstants.KEY_RBRACKET, GLFW_KEY_RIGHT_BRACKET);
        map(InputConstants.KEY_BACKSLASH, GLFW_KEY_BACKSLASH);
        map(InputConstants.KEY_SEMICOLON, GLFW_KEY_SEMICOLON);
        map(InputConstants.KEY_APOSTROPHE, GLFW_KEY_APOSTROPHE);
        map(InputConstants.KEY_GRAVE, GLFW_KEY_GRAVE_ACCENT);
        map(InputConstants.KEY_COMMA, GLFW_KEY_COMMA);
        map(InputConstants.KEY_PERIOD, GLFW_KEY_PERIOD);
        map(InputConstants.KEY_SLASH, GLFW_KEY_SLASH);
        map(100, GLFW_KEY_WORLD_2); // SDL_SCANCODE_NONUSBACKSLASH
        map(InputConstants.KEY_CAPSLOCK, GLFW_KEY_CAPS_LOCK);
        for (int i = 0; i < 12; i++) {
            map(InputConstants.KEY_F1 + i, GLFW_KEY_F1 + i);
        }
        for (int i = 0; i < 12; i++) {
            map(InputConstants.KEY_F13 + i, GLFW_KEY_F13 + i);
        }
        map(InputConstants.KEY_PRINTSCREEN, GLFW_KEY_PRINT_SCREEN);
        map(InputConstants.KEY_SCROLLLOCK, GLFW_KEY_SCROLL_LOCK);
        map(InputConstants.KEY_PAUSE, GLFW_KEY_PAUSE);
        map(InputConstants.KEY_INSERT, GLFW_KEY_INSERT);
        map(InputConstants.KEY_HOME, GLFW_KEY_HOME);
        map(InputConstants.KEY_PAGEUP, GLFW_KEY_PAGE_UP);
        map(InputConstants.KEY_DELETE, GLFW_KEY_DELETE);
        map(InputConstants.KEY_END, GLFW_KEY_END);
        map(InputConstants.KEY_PAGEDOWN, GLFW_KEY_PAGE_DOWN);
        map(InputConstants.KEY_RIGHT, GLFW_KEY_RIGHT);
        map(InputConstants.KEY_LEFT, GLFW_KEY_LEFT);
        map(InputConstants.KEY_DOWN, GLFW_KEY_DOWN);
        map(InputConstants.KEY_UP, GLFW_KEY_UP);
        map(InputConstants.KEY_NUMLOCK, GLFW_KEY_NUM_LOCK);
        map(84, GLFW_KEY_KP_DIVIDE); // SDL_SCANCODE_KP_DIVIDE
        map(InputConstants.KEY_MULTIPLY, GLFW_KEY_KP_MULTIPLY);
        map(86, GLFW_KEY_KP_SUBTRACT); // SDL_SCANCODE_KP_MINUS
        map(InputConstants.KEY_ADD, GLFW_KEY_KP_ADD);
        map(InputConstants.KEY_NUMPADENTER, GLFW_KEY_KP_ENTER);
        for (int i = 0; i < 9; i++) {
            map(InputConstants.KEY_NUMPAD1 + i, GLFW_KEY_KP_1 + i);
        }
        map(InputConstants.KEY_NUMPAD0, GLFW_KEY_KP_0);
        map(99, GLFW_KEY_KP_DECIMAL); // SDL_SCANCODE_KP_PERIOD
        map(101, GLFW_KEY_MENU); // SDL_SCANCODE_APPLICATION
        map(InputConstants.KEY_NUMPADEQUALS, GLFW_KEY_KP_EQUAL);
        map(InputConstants.KEY_LCONTROL, GLFW_KEY_LEFT_CONTROL);
        map(InputConstants.KEY_LSHIFT, GLFW_KEY_LEFT_SHIFT);
        map(InputConstants.KEY_LALT, GLFW_KEY_LEFT_ALT);
        map(InputConstants.KEY_LGUI, GLFW_KEY_LEFT_SUPER);
        map(InputConstants.KEY_RCONTROL, GLFW_KEY_RIGHT_CONTROL);
        map(InputConstants.KEY_RSHIFT, GLFW_KEY_RIGHT_SHIFT);
        map(InputConstants.KEY_RALT, GLFW_KEY_RIGHT_ALT);
        map(InputConstants.KEY_RGUI, GLFW_KEY_RIGHT_SUPER);
    }

    private static void map(int sdl, int glfw) {
        SDL_TO_GLFW[sdl] = glfw;
        GLFW_TO_SDL[glfw] = sdl;
    }

    /** SDL scancode (26.3 {@code KeyEvent.key()}) to the GLFW key code the old GUI expects. */
    public static int fromSdlKey(int sdlScancode) {
        return sdlScancode >= 0 && sdlScancode < SDL_TO_GLFW.length ? SDL_TO_GLFW[sdlScancode] : GLFW_KEY_UNKNOWN;
    }

    /** GLFW key code to the SDL scancode 26.3 uses, or -1. */
    public static int toSdlKey(int glfwKey) {
        return glfwKey >= 0 && glfwKey < GLFW_TO_SDL.length ? GLFW_TO_SDL[glfwKey] : -1;
    }

    /** SDL mouse button (left 1, middle 2, right 3, then 4...) to the 0-based GLFW button. */
    public static int fromSdlButton(int sdlButton) {
        return switch (sdlButton) {
            case InputConstants.MOUSE_BUTTON_LEFT -> GLFW_MOUSE_BUTTON_LEFT;
            case InputConstants.MOUSE_BUTTON_RIGHT -> GLFW_MOUSE_BUTTON_RIGHT;
            case InputConstants.MOUSE_BUTTON_MIDDLE -> GLFW_MOUSE_BUTTON_MIDDLE;
            default -> sdlButton - 1;
        };
    }

    /** Old {@code glfwGetClipboardString(window)}; the handle is ignored. */
    public static String glfwGetClipboardString(long window) {
        return Minecraft.getInstance().keyboardHandler.getClipboard();
    }

    /** Old {@code glfwSetClipboardString(window, text)}; the handle is ignored. */
    public static void glfwSetClipboardString(long window, CharSequence text) {
        Minecraft.getInstance().keyboardHandler.setClipboard(text.toString());
    }
}
