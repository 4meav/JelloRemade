package com.mentalfrostbyte.jello.changelog;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import net.minecraft.client.Minecraft;

/**
 * TODO(release-remove): the capture harness's handle on the changelog.
 * <ul>
 *   <li>{@code changelog state fresh|update}: a first start of Jello 6, a new install or an update (the tour not seen,
 *   no changelog seen); {@code changelog state seen <version>}: the tour seen, that version's changelog seen.</li>
 *   <li>{@code changelog start}: let the client's own trigger run (with {@code welcome start} for the tour's).</li>
 *   <li>{@code changelog flag}: as if the game was started with {@code --jello-show-whats-new}.</li>
 *   <li>{@code changelog open [section] [pixels] [history]}: open it at a part, settled: 0 the hero, 1 to 6 the
 *   chapters, 7 the full list, {@code pixels} further down; {@code history} unfolds the Jello 5 changelog.</li>
 *   <li>{@code changelog split <0..1>}: move the Look chapter's divider.</li>
 * </ul>
 */
public final class ChangelogCapture {
    private ChangelogCapture() {
    }

    public static void run(Minecraft mc, String arg) {
        String[] words = arg.trim().split("\\s+");
        switch (words[0]) {
            case "state" -> state(words);
            case "start" -> {
                Changelog.underCapture = true;
                Changelog.resetForCapture();
            }
            case "flag" -> Changelog.flagUnderCapture = true;
            case "open" -> {
                ChangelogScreen screen = new ChangelogScreen(mc.gui.screen());
                mc.gui.setScreen(screen);
                screen.show(words.length > 1 ? Integer.parseInt(words[1]) : 0,
                        words.length > 2 ? Float.parseFloat(words[2]) : 0.0F,
                        words.length > 3 && words[3].equals("history"));
            }
            case "split" -> {
                if (mc.gui.screen() instanceof ChangelogScreen screen) {
                    screen.split(Float.parseFloat(words[1]));
                }
            }
            default -> throw new UnsupportedOperationException("changelog " + arg);
        }
    }

    private static void state(String[] words) {
        switch (words[1]) {
            case "fresh", "update" -> {
                UxStore.setWelcomeInstall(words[1]);
                UxStore.setWelcomeSeen(false);
                UxStore.setChangelogSeen(null);
            }
            case "seen" -> {
                UxStore.setWelcomeSeen(true);
                UxStore.setChangelogSeen(words[2]);
            }
            default -> throw new UnsupportedOperationException("changelog state " + words[1]);
        }

        Changelog.resetForCapture();
    }
}
