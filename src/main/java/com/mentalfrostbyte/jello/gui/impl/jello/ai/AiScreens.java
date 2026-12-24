package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.hub.AiHubScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiAreaScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiFarmScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.settings.AiSettingsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiGoToScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiMineScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiStorageScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiQueueScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiReportsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiTradeScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiSchematicsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubUse;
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
     * Jello AI Hub, the Schematics holder (its key, chat) the Schematics screen. Anything else comes back as it is.
     */
    public static net.minecraft.client.gui.screens.@Nullable Screen swap(net.minecraft.client.gui.screens.@Nullable Screen screen) {
        return screen instanceof com.mentalfrostbyte.jello.gui.impl.jello.baritone.BaritoneHubHolder ? hub(null)
                : screen instanceof SchematicsHolder ? new AiSchematicsScreen(null) : screen;
    }

    public static void openHub() {
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setScreen(hub(mc.gui.screen()));
    }

    /** Go to (board 07); {@code queue}: its main button queues. */
    public static void goTo(Screen parent, boolean queue) {
        HubUse.used("goto");
        Minecraft.getInstance().gui.setScreen(new AiGoToScreen(parent, queue, AiGoToScreen.Source.PLACE));
    }

    /** Go to with Player picked (the Follow tile). */
    public static void follow(Screen parent, boolean queue) {
        Minecraft.getInstance().gui.setScreen(new AiGoToScreen(parent, queue, AiGoToScreen.Source.PLAYER));
    }

    public static void mine(Screen parent, boolean queue) {
        HubUse.used("mine");
        Minecraft.getInstance().gui.setScreen(new AiMineScreen(parent, queue));
    }

    /** Mine set up for {@code blockId} (the Mine key: the block the player looks at). */
    public static void mineBlock(String blockId) {
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setScreen(new AiMineScreen(mc.gui.screen(), false).pick(blockId));
    }

    public static void area(Screen parent, boolean queue) {
        HubUse.used("area");
        Minecraft.getInstance().gui.setScreen(new AiAreaScreen(parent, queue));
    }

    /** Trade (board r10); {@code queue}: its main button queues. */
    public static void trade(@Nullable Screen parent, boolean queue) {
        Minecraft.getInstance().gui.setScreen(new AiTradeScreen(parent, queue));
    }

    /** Reports (board r11), on the newest one. */
    public static void reports(@Nullable Screen parent) {
        reports(parent, null);
    }

    /** Reports, on the one with that id. */
    public static void reports(@Nullable Screen parent, @Nullable String report) {
        Minecraft.getInstance().gui.setScreen(new AiReportsScreen(parent, report));
    }

    /** Farm setup (board f02). */
    public static void farm(@Nullable Screen parent, boolean queue) {
        HubUse.used("farm");
        Minecraft.getInstance().gui.setScreen(new AiFarmScreen(parent, queue));
    }

    /**
     * Opens the screen that sets up {@code spec}, filled in from it (Tell Jello's Edit): Go to when its spot is a saved
     * place, Mine setup, Area, Farm setup, Trade. {@code queue}: its main button queues. Returns false, and opens nothing, for the kinds
     * with no screen in beta 5 yet (follow, explore, nearest block, stash) and for a spot that is no saved place.
     */
    public static boolean edit(@Nullable Screen parent, JobSpec spec, boolean queue) {
        Screen screen = switch (spec) {
            case JobSpec.GoTo g -> {
                AiGoToScreen go = new AiGoToScreen(parent, queue, AiGoToScreen.Source.PLACE);
                yield go.fill(g) ? go : null;
            }
            case JobSpec.Mine m -> new AiMineScreen(parent, queue).fill(m);
            case JobSpec.Area a -> new AiAreaScreen(parent, queue).fill(a);
            case JobSpec.Fill f -> new AiAreaScreen(parent, queue).fill(f);
            case JobSpec.Farm f -> new AiFarmScreen(parent, queue).fill(f);
            case JobSpec.Trade t -> new AiTradeScreen(parent, queue).fill(t);
            default -> null;
        };
        if (screen == null) {
            return false;
        }

        Minecraft.getInstance().gui.setScreen(screen);
        return true;
    }

    /**
     * Board 15's question when a start answered {@link StartResult.Outcome#NEEDS_ANSWER}: shown over {@code parent} (on it
     * when it is a Jello AI screen). {@code retry} runs once the player answered "Allow here", "Guide only" or "Start
     * anyway", to start the job again; Cancel and Esc run nothing. Any other result shows nothing.
     */
    public static void askRules(@Nullable Screen parent, StartResult result, Runnable retry) {
        if (result.outcome() == StartResult.Outcome.NEEDS_ANSWER) {
            AiRulesDialog.ask(result.ask(), null, retry, parent);
        }
    }

    /** Design a build (board R3). */
    public static void design(@Nullable Screen parent) {
        Minecraft.getInstance().gui.setScreen(new com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiDesignScreen(parent));
    }

    /** Storage (boards R7 to R9): the room, the sort and what to keep on the player. */
    public static void storage(@Nullable Screen parent) {
        Minecraft.getInstance().gui.setScreen(new AiStorageScreen(parent));
    }

    public static void queue(Screen parent) {
        Minecraft.getInstance().gui.setScreen(new AiQueueScreen(parent));
    }

    /** Settings at page {@code page} (0 Engine, 1 Movement, 2 Safety, 3 Mining rules, 4 Look and path, 5 Elytra, 6 Keys, 7 Server rules, 8 Reports). */
    public static void settings(Screen parent, int page) {
        Minecraft.getInstance().gui.setScreen(new AiSettingsScreen(parent, page));
    }

    public static void routines() {
        ChainScreen.open(true);
    }

    /** Schematics, over the screen that is open. */
    public static void build() {
        schematics(Minecraft.getInstance().gui.screen());
    }

    /** Schematics (boards R4 to R6). */
    public static void schematics(@Nullable Screen parent) {
        Minecraft.getInstance().gui.setScreen(new AiSchematicsScreen(parent));
    }
}
