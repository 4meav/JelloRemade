package com.mentalfrostbyte.jello.debug.capture;

import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloSettingsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.UnfinishedModes;
import com.mentalfrostbyte.jello.i18n.CutText;
import com.mentalfrostbyte.jello.i18n.JelloLanguage;
import com.mentalfrostbyte.jello.i18n.JelloText;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The capture runner's {@code language} commands (lane b5-l-i18n), for the overflow checks of the translations:
 * <ul>
 *   <li>{@code language <tag>|same}: Jello's language, as a pick in Jello Settings does ({@code same}: Same as
 *   Minecraft);</li>
 *   <li>{@code language settings <Category>}: Jello Settings on that category (its English id: Interface, About…);</li>
 *   <li>{@code language list}: Jello Settings with the language choice open;</li>
 *   <li>{@code language keys on|off}: the developer switch "Show keys" (every text shows its key);</li>
 *   <li>{@code language unfinished on|off}: the developer switch "Show unfinished", saved as a click on it does;</li>
 *   <li>{@code language cuts <shot>}: logs every text drawn cut short with "…" since the last {@code cuts}, as
 *   {@code [capture] cut <shot>: <text>} (the first {@code cuts} starts watching).</li>
 * </ul>
 */
final class LanguageCapture {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/Capture");

    private LanguageCapture() {
    }

    static void run(String arg) {
        String[] a = arg.trim().split("\\s+", 2);
        switch (a[0]) {
            case "settings" -> {
                JelloSettingsScreen screen = new JelloSettingsScreen();
                screen.showCategory(screen.categoryIndex(a.length > 1 ? a[1] : "Screens"));
                SigmaScreenHost.open(screen);
            }
            case "list" -> {
                JelloSettingsScreen screen = new JelloSettingsScreen();
                screen.devOpenLanguages();
                SigmaScreenHost.open(screen);
            }
            case "cuts" -> {
                String shot = a.length > 1 ? a[1] : "";
                if (CutText.watching) {
                    for (String text : CutText.take()) {
                        LOGGER.info("[capture] cut {}: {}", shot, text);
                    }
                }
                CutText.watching = true;
                CutText.take();
            }
            case "keys" -> JelloText.setShowKeys(a.length > 1 && a[1].trim().equals("on"));
            case "unfinished" -> UnfinishedModes.setShow(a.length > 1 && a[1].trim().equals("on"));
            case "same" -> JelloText.choose(null);
            default -> {
                JelloLanguage language = JelloLanguage.byTag(a[0]);
                if (language == null) {
                    throw new IllegalArgumentException("language: no language " + a[0]);
                }
                JelloText.choose(language);
            }
        }
    }
}
