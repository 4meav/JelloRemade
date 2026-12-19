package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.host.DevKeys;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;

import java.util.ArrayList;
import java.util.List;

/**
 * Beta 5: a module's modes that are still {@code @InDevelopment} are left out of its mode list (the ClickGUI's mode
 * dropdown, the classic TabGUI) unless "Show unfinished" (Jello Settings, About, Developer) is on; then they are listed
 * as "Name (WIP)". The mode a module has now is always listed. The switch is kept in {@code sigma5/config.json} under
 * {@code "jelloDev"}, written as it changes (the file is written as for {@link JelloUiPrefs}). It is a developer's: in a
 * player's launch ({@link DevKeys#enabled()}) it counts as off, and what is saved stays as it is.
 */
public final class UnfinishedModes {
    public static final String KEY = "jelloDev";

    private static boolean loaded;
    private static boolean show;

    private UnfinishedModes() {
    }

    /** "Show unfinished": list unfinished modes too. Default off; always off in a player's launch. */
    public static boolean show() {
        return show(DevKeys.enabled());
    }

    static boolean show(boolean developer) {
        load();
        return developer && show;
    }

    public static void setShow(boolean on) {
        load();
        show = on;
        Client client = Client.getInstance();
        if (client != null && client.config != null) {
            JsonObject json = new JsonObject();
            json.addProperty("showUnfinished", show);
            client.config.add(KEY, json);
        }
    }

    /** The modes of {@code setting} to list for {@code owner}, in order (see the class comment). */
    public static List<String> listed(Module owner, ModeSetting setting) {
        return listed(owner, setting, show());
    }

    static List<String> listed(Module owner, ModeSetting setting, boolean showUnfinished) {
        List<String> all = setting.getAvailableModes();
        if (showUnfinished || !(owner instanceof ModuleWithModuleSettings parent) || parent.modeSetting != setting) {
            return all;
        }
        List<String> listed = new ArrayList<>(all.size());
        for (String mode : all) {
            if (mode.equals(setting.getCurrentValue()) || !unfinished(parent, mode)) {
                listed.add(mode);
            }
        }
        return listed;
    }

    /** True when {@code mode} is one of {@code owner}'s modes and still {@code @InDevelopment}. */
    public static boolean unfinished(Module owner, String mode) {
        if (owner instanceof ModuleWithModuleSettings parent && parent.moduleArray != null) {
            for (Module module : parent.moduleArray) {
                if (module.getName().equals(mode)) {
                    return module.isInDevelopment();
                }
            }
        }
        return false;
    }

    /** What the list shows for each of {@code modes}: the name, with " (WIP)" after an unfinished one. */
    public static List<String> labels(Module owner, List<String> modes) {
        List<String> labels = new ArrayList<>(modes.size());
        for (String mode : modes) {
            labels.add(unfinished(owner, mode) ? JelloText.t("modes.unfinished", "{0} (WIP)", mode) : mode);
        }
        return labels;
    }

    private static void load() {
        if (loaded) {
            return;
        }
        Client client = Client.getInstance();
        if (client == null || client.config == null) {
            return;
        }
        loaded = true;
        show = saved(client.config);
    }

    /** What {@code config} has saved for the switch. */
    static boolean saved(JsonObject config) {
        JsonElement element = config.get(KEY);
        JsonElement value = element != null && element.isJsonObject() ? element.getAsJsonObject().get("showUnfinished") : null;
        return value != null && value.isJsonPrimitive() && value.getAsBoolean();
    }
}
