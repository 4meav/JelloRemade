package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;

import java.util.Locale;

/**
 * {@code .config code [name] [keybinds]} copies a profile's code (the current profile without a name; "keybinds"
 * includes them), and {@code .config import [code]} opens the preview for a code (the clipboard without one). Called
 * from {@code Config}'s switch.
 */
public final class ConfigCodeCommand {
    private ConfigCodeCommand() {
    }

    public static void code(ProfileManager profiles, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
        if (ConfigCodes.mode() == null) {
            throw new CommandException(JelloText.t("configcode.command.mode", "Codes work in Jello and Jello Legit"));
        }
        boolean keybinds = false;
        String name = null;
        for (int i = 1; i < args.length; i++) {
            String arg = args[i].getArguments();
            if (i == args.length - 1 && arg.toLowerCase(Locale.ROOT).equals("keybinds")) {
                keybinds = true;
            } else if (name == null) {
                name = arg;
            } else {
                throw new CommandException("Usage: .config code [name] [keybinds]");
            }
        }
        Profile profile = name == null ? profiles.getCurrentConfig() : profiles.getConfigByName(name);
        if (profile == null) {
            throw new CommandException(JelloText.t("configcode.command.notFound", "No profile called {0}", name));
        }
        int length = ConfigCodes.copy(profile, keybinds);
        if (length < 0) {
            throw new CommandException(JelloText.t("configcode.command.mode", "Codes work in Jello and Jello Legit"));
        }
        executor.send(keybinds
                ? JelloText.t("configcode.command.copiedKeys", "Copied the code for {0} ({1} characters, keybinds included).", profile.profileName, length)
                : JelloText.t("configcode.command.copied", "Copied the code for {0} ({1} characters).", profile.profileName, length));
        executor.send(JelloText.t("configcode.command.send", "Send it to a friend; they paste it with .config import or Paste code."));
    }

    public static void importCode(ChatCommandArguments[] args) {
        // Every word after "import": a code pasted with spaces or line breaks in it still reads (whitespace is ignored).
        StringBuilder joined = new StringBuilder();
        for (int i = 1; i < args.length; i++) {
            joined.append(args[i].getArguments());
        }
        String code = joined.isEmpty() ? null : joined.toString();
        // After the chat screen closes.
        CommandManager.runRunnable(() -> {
            if (code != null) {
                ConfigCodes.open(code, null);
            } else {
                ConfigCodes.paste(null);
            }
        });
    }
}
