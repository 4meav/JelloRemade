package com.mentalfrostbyte.jello.music.spotify;

/**
 * How often Jello asks Spotify what is playing (plan section 4.3). The Web API has no push, so Jello polls, and every
 * poll counts against the player's own app quota:
 * <ul>
 *   <li>every second while Now Playing or the Click GUI music panel is open;</li>
 *   <li>the player's setting (2, 4 or 10 s, default 4) while only the HUD shows Spotify;</li>
 *   <li>there, 15 s once Spotify has been paused for a minute and 30 s once nothing has played for five;</li>
 *   <li>not at all when nothing shows Spotify, or the game window has been in the background for two minutes.</li>
 * </ul>
 * A surface counts as showing while it marked itself within the last {@link #SEEN_MS}.
 */
public final class PollPolicy {
    public static final long SEEN_MS = 1500;
    public static final long FULL_MS = 1000;
    public static final long PAUSED_MS = 15_000;
    public static final long IDLE_MS = 30_000;
    public static final long PAUSED_AFTER = 60_000;
    public static final long IDLE_AFTER = 5 * 60_000;
    public static final long BACKGROUND_AFTER = 2 * 60_000;
    /** The extra poll after a command (Spotify doesn't promise commands land in order, plan F9). */
    public static final long AFTER_COMMAND_MS = 400;
    public static final int[] HUD_CHOICES = {2, 4, 10};
    public static final int HUD_DEFAULT = 4;

    private PollPolicy() {
    }

    /**
     * Milliseconds between polls now, or -1 to stop polling.
     *
     * @param fullSeen     when Now Playing or the Click GUI panel last drew (0: never)
     * @param hudSeen      when the HUD last drew Spotify (0: never)
     * @param hudSeconds   the player's "Check Spotify every" setting
     * @param pausedSince  since when Spotify has been paused (0: playing)
     * @param idleSince    since when nothing has been loaded (0: something is)
     * @param unfocusedAt  since when the game window has been in the background (0: in front)
     */
    public static long interval(long now, long fullSeen, long hudSeen, int hudSeconds, long pausedSince, long idleSince, long unfocusedAt) {
        if (unfocusedAt > 0 && now - unfocusedAt > BACKGROUND_AFTER) {
            return -1;
        }
        boolean full = fullSeen > 0 && now - fullSeen < SEEN_MS;
        boolean hud = hudSeen > 0 && now - hudSeen < SEEN_MS;
        if (full) {
            return FULL_MS;
        }
        if (!hud) {
            return -1;
        }
        long base = hudSeconds(hudSeconds) * 1000L;
        if (idleSince > 0 && now - idleSince > IDLE_AFTER) {
            return Math.max(base, IDLE_MS);
        }
        if (pausedSince > 0 && now - pausedSince > PAUSED_AFTER) {
            return Math.max(base, PAUSED_MS);
        }
        return base;
    }

    /** The setting snapped to one of 2, 4, 10. */
    public static int hudSeconds(int seconds) {
        for (int choice : HUD_CHOICES) {
            if (choice == seconds) {
                return seconds;
            }
        }
        return HUD_DEFAULT;
    }

    /** The wait after the {@code failures}-th failure in a row: 2, 4, 8, then 30 s. */
    public static long backoff(int failures) {
        return switch (Math.max(1, failures)) {
            case 1 -> 2000;
            case 2 -> 4000;
            case 3 -> 8000;
            default -> 30_000;
        };
    }
}
