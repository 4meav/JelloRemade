package com.mentalfrostbyte.jello.managers.util.notifs;

/**
 * What a notice is about. Each kind has its own route (toast, pill or off) and "also in chat" switch in Notifier's
 * settings; the defaults follow one rule: live and ongoing things go to the status pill, one-off events to the toast,
 * chat only when the user opts in.
 */
public enum NoticeKind {
    /** Module switched on or off. Pill by default, as before (the pill polls toggles itself). */
    MODULE("Module toggles", Route.PILL),
    /** Gotos: arrival, failure, pauses, guide mode, deaths. The pill shows the live path and its result itself. */
    PATHING("Pathing", Route.PILL),
    /** Baritone's own chat messages. */
    BARITONE("Baritone messages", Route.TOAST),
    /** A chain or routine finished, ended early or was stopped; a chain's Notify step. */
    CHAIN("Chains", Route.TOAST),
    /** Totem pops and deaths after popping. */
    TOTEM("Totem pops", Route.TOAST),
    /** Players entering or leaving render distance. */
    RANGE("Visual range", Route.TOAST),
    /** Players joining or leaving the server. */
    PLAYERS("Joins and leaves", Route.TOAST),
    /** Everything else (modules' own toasts). */
    GENERAL("Other", Route.TOAST);

    public enum Route {
        TOAST("Toast"), PILL("Pill"), OFF("Off");

        public final String label;

        Route(String label) {
            this.label = label;
        }

        public static Route of(String label) {
            for (Route route : values()) {
                if (route.label.equals(label)) {
                    return route;
                }
            }
            return TOAST;
        }
    }

    public final String label;
    public final Route defaultRoute;

    NoticeKind(String label, Route defaultRoute) {
        this.label = label;
        this.defaultRoute = defaultRoute;
    }
}
