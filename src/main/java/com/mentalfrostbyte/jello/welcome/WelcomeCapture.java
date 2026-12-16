package com.mentalfrostbyte.jello.welcome;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloSettingsScreen;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Locale;

/**
 * TODO(release-remove): the capture harness's handle on the welcome tour. {@code welcome open
 * fresh|import|update|again}, with a made-up player, then {@code welcome step <name>}. {@code import} reads the folder
 * named by {@code jello.welcome.setupDir} when it is set, and makes the counts up otherwise. {@code welcome start} lets
 * the real first start happen: the client's own trigger, with the run's own facts. {@code welcome about} opens Jello
 * settings on About, where the tour can be run again.
 */
public final class WelcomeCapture {
    private static final String PLAYER = "Mira_Fox";
    private static final List<String> PARTY = List.of("KaitoDev", "Pixelpine", "Juno_Ray");

    private WelcomeCapture() {
    }

    public static void run(Minecraft mc, String arg) {
        String[] words = arg.split("\\s+");
        switch (words[0]) {
            case "open" -> open(mc, words.length > 1 ? words[1] : "fresh");
            case "start" -> Welcome.underCapture = true;
            case "about" -> about();
            case "step" -> ((WelcomeScreen) mc.gui.screen()).go(WelcomeScreen.Step.valueOf(words[1].toUpperCase(Locale.ROOT)));
            default -> throw new UnsupportedOperationException("welcome " + arg);
        }
    }

    private static void about() {
        JelloSettingsScreen settings = new JelloSettingsScreen();
        settings.showCategory(settings.categoryIndex("About"));
        Client.getInstance().guiManager.handleScreen(settings);
    }

    private static void open(Minecraft mc, String kind) {
        boolean again = kind.equals("again");
        boolean fresh = !kind.equals("update");
        SetupImport.Found older = null;
        if (kind.equals("import")) {
            older = SetupImport.find();
            if (older == null) {
                older = made(mc);
            }
        }

        SetupImport.Found kept = fresh ? null : made(mc);
        mc.gui.setScreen(new WelcomeScreen(new WelcomeScreen.Facts(PLAYER, true, !again, fresh, older, kept, PARTY),
                mc.gui.screen()));
    }

    /** A setup that is not there: importing it finds nothing to copy. */
    private static SetupImport.Found made(Minecraft mc) {
        return new SetupImport.Found(mc.gameDirectory.toPath().resolve("no-such-setup"), "12 December", 34,
                List.of("default", "bedwars", "skywars"), 21, true, true, 14, 3, 12);
    }
}
