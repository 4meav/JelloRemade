package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.gui.impl.jello.ai.hub.AiHubScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiAreaScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.settings.AiSettingsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiGoToScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiMineScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiQueueScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.schematic.SchematicsHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Where each Jello AI screen opens from: the Hub, its tiles and rows, keys, commands and the Spotlight. */
public final class AiScreens {
    private AiScreens() {
    }

    public static Screen hub(@Nullable Screen parent) {
        return new AiHubScreen(parent);
    }

    /**
     * GuiManager's swap for screens vanilla is about to show: the Baritone Hub holder (its key, Spotlight) becomes the
     * Jello AI Hub. Anything else comes back as it is.
     */
    public static net.minecraft.client.gui.screens.@Nullable Screen swap(net.minecraft.client.gui.screens.@Nullable Screen screen) {
        return screen instanceof com.mentalfrostbyte.jello.gui.impl.jello.baritone.BaritoneHubHolder ? hub(null) : screen;
    }

    public static void openHub() {
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setScreen(hub(mc.gui.screen()));
    }

    /** Go to (board 07); {@code queue}: its main button queues. */
    public static void goTo(Screen parent, boolean queue) {
        Minecraft.getInstance().gui.setScreen(new AiGoToScreen(parent, queue, AiGoToScreen.Source.PLACE));
    }

    /** Go to with Player picked (the Follow tile). */
    public static void follow(Screen parent, boolean queue) {
        Minecraft.getInstance().gui.setScreen(new AiGoToScreen(parent, queue, AiGoToScreen.Source.PLAYER));
    }

    public static void mine(Screen parent, boolean queue) {
        Minecraft.getInstance().gui.setScreen(new AiMineScreen(parent, queue));
    }

    /** Mine set up for {@code blockId} (the Mine key: the block the player looks at). */
    public static void mineBlock(String blockId) {
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setScreen(new AiMineScreen(mc.gui.screen(), false).pick(blockId));
    }

    public static void area(Screen parent, boolean queue) {
        Minecraft.getInstance().gui.setScreen(new AiAreaScreen(parent, queue));
    }

    public static void queue(Screen parent) {
        Minecraft.getInstance().gui.setScreen(new AiQueueScreen(parent));
    }

    /** Settings at page {@code page} (0 Engine, 1 Movement, 2 Safety, 3 Mining rules, 4 Look and path, 5 Keys, 6 Server rules). */
    public static void settings(Screen parent, int page) {
        Minecraft.getInstance().gui.setScreen(new AiSettingsScreen(parent, page));
    }

    public static void routines() {
        ChainScreen.open(true);
    }

    public static void build() {
        Minecraft.getInstance().gui.setScreen(new SchematicsHolder(net.minecraft.network.chat.Component.literal("Schematics")));
    }
}
