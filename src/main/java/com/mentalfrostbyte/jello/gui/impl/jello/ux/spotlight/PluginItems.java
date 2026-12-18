package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloSettingsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.plugin.LoadedPlugin;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import java.util.List;
import java.util.Locale;

/**
 * Plugins in the Spotlight: a "<name> settings" screen per plugin (its page in Jello Settings), and each plugin-wide
 * setting under the plugin's name ("Trail Plus › Trail length"). Plugin modules and actions carry a chip with the
 * plugin's name ({@link PaletteItem#chip}).
 */
final class PluginItems {
    private PluginItems() {
    }

    static void add(List<PaletteItem> items) {
        for (LoadedPlugin plugin : PluginManager.plugins()) {
            String id = plugin.info().id();
            String name = plugin.info().name();
            PaletteItem screen = PaletteIndex.screen("plugin:" + id, JelloText.t("spotlight.plugin.settings", "{0} settings", name), JelloText.t("spotlight.plugin.page", "Plugin page in Jello Settings"), UxIcons.PUZZLE,
                    () -> open(id));
            screen.alt = "plugin plugins addon " + id;
            screen.english(name + " settings");
            items.add(screen);
            String[] path = {name};
            for (Setting<?> setting : plugin.settings()) {
                items.add(setting(plugin, setting, path));
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static PaletteItem setting(LoadedPlugin plugin, Setting<?> setting, String[] path) {
        String description = setting.getDescription() == null ? "" : setting.getDescription();
        String id = plugin.info().id();
        PaletteItem item = new PaletteItem(PaletteItem.Kind.SETTING, "setting:plugin/" + id + "/" + setting.getName(), setting.getName(),
                description, UxIcons.SETTING);
        item.alt = plugin.info().name().toLowerCase(Locale.ROOT) + " plugin " + setting.getName();
        item.path = path;
        item.setting = setting;
        item.right = () -> PaletteIndex.valueLabel(setting);
        if (setting.getCurrentValue() instanceof Boolean) {
            Setting<Boolean> toggle = (Setting<Boolean>) setting;
            item.state = () -> Boolean.TRUE.equals(toggle.getCurrentValue());
            item.tab = () -> toggle.setCurrentValue(!Boolean.TRUE.equals(toggle.getCurrentValue()));
        }
        item.run = host -> {
            host.closeQuietly();
            open(id);
        };
        item.more.add(PaletteIndex.pin(item));
        return item;
    }

    private static void open(String id) {
        JelloSettingsScreen settings = new JelloSettingsScreen();
        settings.showPlugin(id);
        SigmaScreenHost.open(settings);
    }
}
