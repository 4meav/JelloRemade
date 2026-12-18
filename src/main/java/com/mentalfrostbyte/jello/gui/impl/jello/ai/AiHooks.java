package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/**
 * Where other lanes plug into the Jello AI screens without editing them: Tell Jello's box in the Hub's title row
 * (board t01), its page in Settings (board t05), and Build a module's row in the Hub's list (board f01). Each is set
 * once, when that feature installs; null leaves the screens as they are without it.
 * <p>Both draw in the screens' 1920×1080 board units, inside the screen's own {@link Ui6Context}: clicks, hovers and
 * typing into a focused field reach them through {@code ui.input} like every other widget on the screen.
 */
public final class AiHooks {
    private static @Nullable HubBox hubBox;
    private static @Nullable SettingsPage settingsPage;
    private static @Nullable Runnable buildModule;

    private AiHooks() {
    }

    /** A box drawn in the Hub's title row, in place of the engine label (the engine card already names the engine). */
    public interface HubBox {
        /** Draws the box at {@code x, y}, {@code w} by {@code h}: 1100 by 60, right-aligned with the Hub's card. */
        void draw(Ui6Context ui, float x, float y, float w, float h);

        /** Keys the Hub gets before its own (Tab focuses the box); true when the box used the key. */
        default boolean keyPressed(KeyEvent event) {
            return false;
        }

        /** The Hub's footer key for the box, as a key and its words ("Tab", "Tell Jello"), or null for none. */
        default String @Nullable [] footerKey() {
            return null;
        }
    }

    /** A page at the end of Settings' list, after Server rules. */
    public interface SettingsPage {
        /** Its name in the list and its heading ("Tell Jello"). */
        String name();

        /** Words the settings search matches it by, lower case. */
        default String words() {
            return "";
        }

        /** Its icon in the list, {@code size} square at {@code x, y}. */
        void icon(Ui6Canvas canvas, float x, float y, float size, int color);

        /**
         * The page itself, from the content column's top left: {@code w} wide (1160) and {@code h} high (the card's
         * height, 724). The heading is the page's to draw, at {@code y + 26} like the other pages.
         */
        void draw(Ui6Context ui, float x, float y, float w, float h);
    }

    public static void setHubBox(@Nullable HubBox box) {
        hubBox = box;
    }

    public static @Nullable HubBox hubBox() {
        return hubBox;
    }

    public static void setSettingsPage(@Nullable SettingsPage page) {
        settingsPage = page;
    }

    public static @Nullable SettingsPage settingsPage() {
        return settingsPage;
    }

    /** Opens Build a module over the screen that is up (the Hub); the Hub shows its "Build a module" row while set. */
    public static void setBuildModule(@Nullable Runnable open) {
        buildModule = open;
    }

    public static @Nullable Runnable buildModule() {
        return buildModule;
    }
}
