package com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteItem;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.util.client.ClientMode;

import java.util.List;

/**
 * Chains wiring, run once when the Jello UX starts: the runner and the trigger watcher on the event bus, the Spotlight
 * actions (new chain, "Disconnect when done", stop, and one per routine) and the {@code .routine} command. Chains are a
 * Jello feature: in Jello Legit (which shares the Jello UX) none of it shows and nothing runs.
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
        Triggers.get().register();
        Client client = Client.getInstance();
        if (client.commandManager != null) {
            client.commandManager.register(new RoutineCommand());
        }
        PaletteIndex.registerAction(() -> W2Services.inWorld() && enabled()
                ? PaletteIndex.action("chain:new", ChainRunner.get().isRunning()
                ? JelloText.t("pathing.screen.chain.palette.open", "Open the running chain") : JelloText.t("pathing.screen.chain.palette.new", "New chain"),
                JelloText.t("pathing.screen.chain.palette.newSub", "Chain Baritone jobs and what happens after them"), UxIcons.GO, () -> ChainScreen.open(false))
                : null);
        PaletteIndex.registerAction(() -> {
            PathStatus status = PathingService.get().status();
            if (!status.isActive() || ChainRunner.get().isRunning() || !enabled()) {
                return null;
            }
            return PaletteIndex.action("chain:disconnect", JelloText.t("pathing.screen.chain.palette.disconnect", "Disconnect when done"),
                    JelloText.t("pathing.screen.chain.palette.after", "After {0}", status.goal() == null ? JelloText.t("pathing.screen.chain.palette.thisJob", "this job") : status.goal()),
                    UxIcons.POWER, Chains::disconnectWhenDone);
        });
        PaletteIndex.registerAction(() -> {
            PathStatus status = PathingService.get().status();
            if (!status.isActive() || ChainRunner.get().isRunning() || !enabled()) {
                return null;
            }
            return PaletteIndex.action("chain:then", JelloText.t("pathing.screen.chain.then", "Then..."),
                    JelloText.t("pathing.screen.chain.palette.addAfter", "Add steps after {0}", status.goal() == null ? JelloText.t("pathing.screen.chain.palette.thisJob", "this job") : status.goal()),
                    UxIcons.PLUS, () -> ChainScreen.open(false));
        });
        PaletteIndex.registerAction(() -> ChainRunner.get().isRunning() && enabled()
                ? PaletteIndex.action("chain:stop", JelloText.t("pathing.screen.chain.stop", "Stop chain"), ChainRunner.get().progressLabel(), UxIcons.STOP,
                () -> ChainRunner.get().cancel(JelloText.t("pathing.screen.chain.stopped", "Stopped"), true))
                : null);
        // one result per routine: a supplier each, looked up by position so new routines show without a restart
        for (int i = 0; i < 24; i++) {
            int index = i;
            PaletteIndex.registerAction(() -> routineItem(index));
        }
    }

    private static PaletteItem routineItem(int index) {
        List<Routines.Routine> routines = Routines.all();
        if (index >= routines.size() || !W2Services.inWorld() || !enabled()) {
            return null;
        }
        Routines.Routine routine = routines.get(index);
        PaletteItem item = PaletteIndex.action("routine:" + routine.name(), JelloText.t("pathing.screen.chain.palette.run", "Run {0}", routine.name()), routine.sentence(), UxIcons.PLAY, () -> run(routine));
        item.alt = JelloText.t("pathing.screen.chain.palette.alt", "routine chain");
        item.more.add(new PaletteItem.Action(JelloText.t("pathing.screen.chain.palette.edit", "Edit routine"), UxIcons.EDIT, palette -> {
            palette.closeQuietly();
            ChainScreen.openRoutine(routine);
        }));
        return item;
    }

    /** Chains are Jello's: off in Jello Legit (which shares the Jello UX, but holds Baritone in guide mode). */
    public static boolean enabled() {
        Client client = Client.getInstance();
        return client != null && client.clientMode == ClientMode.JELLO;
    }

    /** Arms or disarms a routine's trigger and says so in the pill; false when it has no trigger. */
    public static boolean setArmed(Routines.Routine routine, boolean armed) {
        Routines.Routine updated = Routines.setArmed(routine.name(), armed);
        if (updated == null) {
            return false;
        }
        if (armed) {
            StatusPill.post(routine.trigger().kind().icon(), JelloText.t("pathing.screen.chain.armed", "Armed {0}", routine.name()), routine.trigger().phrase(), UxRender.ACCENT, 2600L);
        } else {
            StatusPill.post(UxIcons.PAUSE, JelloText.t("pathing.screen.chain.isOff", "{0} is off", routine.name()), JelloText.t("pathing.screen.chain.runsOnlyStart", "It runs only when you start it"), UxRender.mix(UxRender.WHITE, 0xFF000000, 0.35F), 2200L);
        }
        return true;
    }

    /** Runs a routine because its trigger fired; a refusal shows in the pill. */
    static void runTriggered(Routines.Routine routine, String reason) {
        String problem = ChainRunner.get().runTriggered(routine, reason);
        if (problem != null) {
            StatusPill.post(UxIcons.ALERT, JelloText.t("pathing.screen.chain.triggeredCantRun", "{0}: can't run {1}", reason, routine.name()), problem, UxRender.RED, 3600L);
        }
    }

    /** Runs a routine; a refusal shows in the pill. */
    public static void run(Routines.Routine routine) {
        String problem = ChainRunner.get().run(routine.name(), routine.steps());
        if (problem != null) {
            StatusPill.post(UxIcons.ALERT, JelloText.t("pathing.screen.chain.cantRun", "Can't run {0}", routine.name()), problem, UxRender.RED, 3200L);
        }
    }

    /** The one-step chain the Spotlight offers while a job runs. */
    public static void disconnectWhenDone() {
        String problem = ChainRunner.get().attach(List.of(ChainStep.create(ChainStep.Kind.DISCONNECT, ChainStep.When.SUCCESS)));
        if (problem != null) {
            StatusPill.post(UxIcons.ALERT, JelloText.t("pathing.screen.chain.cantAdd", "Can't add that"), problem, UxRender.RED, 3200L);
        } else {
            StatusPill.post(UxIcons.POWER, JelloText.t("pathing.screen.chain.disconnectingWhenDone", "Disconnecting when done"),
                    JelloText.t("pathing.screen.chain.countdownFirst", "A 5 s countdown comes first"), UxRender.ACCENT, 2600L);
        }
    }
}
