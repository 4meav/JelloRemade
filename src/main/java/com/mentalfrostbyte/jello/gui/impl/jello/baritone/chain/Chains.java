package com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteItem;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;

import java.util.List;

/**
 * Chains wiring, run once when the Jello UX starts: the runner on the event bus, the Spotlight actions (new chain,
 * "Disconnect when done", stop, and one per routine) and the {@code .routine} command.
 */
public final class Chains {
    private static boolean registered;

    private Chains() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        ChainRunner.get().register();
        Client client = Client.getInstance();
        if (client.commandManager != null) {
            client.commandManager.register(new RoutineCommand());
        }
        PaletteIndex.registerAction(() -> W2Services.inWorld()
                ? PaletteIndex.action("chain:new", ChainRunner.get().isRunning() ? "Open the running chain" : "New chain",
                "Chain Baritone jobs and what happens after them", UxIcons.GO, () -> ChainScreen.open(false))
                : null);
        PaletteIndex.registerAction(() -> {
            PathStatus status = PathingService.get().status();
            if (!status.isActive() || ChainRunner.get().isRunning()) {
                return null;
            }
            return PaletteIndex.action("chain:disconnect", "Disconnect when done", "After " + (status.goal() == null ? "this job" : status.goal()),
                    UxIcons.POWER, Chains::disconnectWhenDone);
        });
        PaletteIndex.registerAction(() -> {
            PathStatus status = PathingService.get().status();
            if (!status.isActive() || ChainRunner.get().isRunning()) {
                return null;
            }
            return PaletteIndex.action("chain:then", "Then...", "Add steps after " + (status.goal() == null ? "this job" : status.goal()),
                    UxIcons.PLUS, () -> ChainScreen.open(false));
        });
        PaletteIndex.registerAction(() -> ChainRunner.get().isRunning()
                ? PaletteIndex.action("chain:stop", "Stop chain", ChainRunner.get().progressLabel(), UxIcons.STOP,
                () -> ChainRunner.get().cancel("Stopped", true))
                : null);
        // one result per routine: a supplier each, looked up by position so new routines show without a restart
        for (int i = 0; i < 24; i++) {
            int index = i;
            PaletteIndex.registerAction(() -> routineItem(index));
        }
    }

    private static PaletteItem routineItem(int index) {
        List<Routines.Routine> routines = Routines.all();
        if (index >= routines.size() || !W2Services.inWorld()) {
            return null;
        }
        Routines.Routine routine = routines.get(index);
        PaletteItem item = PaletteIndex.action("routine:" + routine.name(), "Run " + routine.name(), routine.sentence(), UxIcons.PLAY, () -> run(routine));
        item.alt = "routine chain";
        item.more.add(new PaletteItem.Action("Edit routine", UxIcons.EDIT, palette -> {
            palette.closeQuietly();
            ChainScreen.openRoutine(routine);
        }));
        return item;
    }

    /** Runs a routine; a refusal shows in the pill. */
    public static void run(Routines.Routine routine) {
        String problem = ChainRunner.get().run(routine.name(), routine.steps());
        if (problem != null) {
            StatusPill.post(UxIcons.ALERT, "Can't run " + routine.name(), problem, UxRender.RED, 3200L);
        }
    }

    /** The one-step chain the Spotlight offers while a job runs. */
    public static void disconnectWhenDone() {
        String problem = ChainRunner.get().attach(List.of(ChainStep.create(ChainStep.Kind.DISCONNECT, ChainStep.When.SUCCESS)));
        if (problem != null) {
            StatusPill.post(UxIcons.ALERT, "Can't add that", problem, UxRender.RED, 3200L);
        } else {
            StatusPill.post(UxIcons.POWER, "Disconnecting when done", "A 5 s countdown comes first", UxRender.ACCENT, 2600L);
        }
    }
}
