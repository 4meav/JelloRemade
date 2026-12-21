package com.mentalfrostbyte.jello.i18n;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.ButtonSetting;
import com.mentalfrostbyte.jello.module.settings.impl.SubOptionSetting2;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;

/**
 * The words of modules on screen, in the player's language: descriptions, categories and settings.
 *
 * <p>Module names stay English, as do commands and brands. A setting's name and every mode stay the ids that configs,
 * profiles and commands use; only their labels on screen go through here. The keys are built from those English names,
 * so a module needs no change to be translated:
 * <ul>
 *   <li>{@code module.<id>.description}, with {@code <id>} the English name in lower case, letters and digits only
 *   ({@code KillAura} → {@code killaura});</li>
 *   <li>{@code module.<id>.setting.<slug>} for a setting's label, {@code .description} after it
 *   for its description and {@code .button} for a button's caption;
 *   {@code <slug>} is the setting's name in lower case with {@code _} between words. Settings inside a sub-option
 *   or a mode add the parent's slug or the mode's id: {@code module.fly.vanilla.setting.speed};</li>
 *   <li>{@code module.category.<id>} for a category;</li>
 *   <li>Classic mode's own versions of a module ({@code ...impl.gui.classic.ActiveMods}) put {@code classic.} after
 *   {@code module.} in every key.</li>
 * </ul>
 * {@code en.json} lists them all; {@code ModuleTextKeysTest} builds every module to check it.
 */
public final class ModuleText {
    /** Where each setting's keys start, found by walking the modules; weak, so a rebuilt module set is not kept. */
    private static final Map<Setting<?>, String> PREFIXES = new WeakHashMap<>();

    private ModuleText() {
    }

    /**
     * Ids and slugs already made, by English name: the HUD asks for them every frame. Module, mode, category and
     * setting names are a fixed set; past {@link #CACHE_LIMIT} entries nothing more is kept.
     */
    private static final Map<String, String> IDS = new ConcurrentHashMap<>();
    private static final Map<String, String> SLUGS = new ConcurrentHashMap<>();
    private static final int CACHE_LIMIT = 8192;

    /** {@code KillAura} → {@code killaura}. */
    public static String id(String englishName) {
        String id = IDS.get(englishName);
        if (id == null) {
            id = makeId(englishName);
            if (IDS.size() < CACHE_LIMIT) {
                IDS.put(englishName, id);
            }
        }
        return id;
    }

    /** {@code replaceAll("[^a-z0-9]", "")} of the lower-case name, without a regex. */
    static String makeId(String englishName) {
        String lower = englishName.toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (letterOrDigit(c)) {
                out.append(c);
            }
        }
        return out.length() == lower.length() ? lower : out.toString();
    }

    private static boolean letterOrDigit(char c) {
        return c >= 'a' && c <= 'z' || c >= '0' && c <= '9';
    }

    /** {@code Auto Jump} → {@code auto_jump}. */
    public static String slug(String englishName) {
        String slug = SLUGS.get(englishName);
        if (slug == null) {
            slug = makeSlug(englishName);
            if (SLUGS.size() < CACHE_LIMIT) {
                SLUGS.put(englishName, slug);
            }
        }
        return slug;
    }

    /** {@code replaceAll("[^a-z0-9]+", "_")} of the lower-case name, without a regex, then {@code _} trimmed. */
    static String makeSlug(String englishName) {
        String lower = englishName.toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(lower.length());
        boolean inRun = false;
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (letterOrDigit(c)) {
                out.append(c);
                inRun = false;
            } else if (!inRun) {
                out.append('_');
                inRun = true;
            }
        }
        String slug = out.toString();
        int start = 0;
        int end = slug.length();
        while (start < end && slug.charAt(start) == '_') {
            start++;
        }
        while (end > start && slug.charAt(end - 1) == '_') {
            end--;
        }
        return slug.substring(start, end);
    }

    public static String description(Module module) {
        String english = module.getDescription() == null ? "" : module.getDescription();
        return english.isEmpty() || JelloText.untranslated() ? english : JelloText.t(prefix(module) + "description", english);
    }

    public static String category(ModuleCategory category) {
        return category(category.name());
    }

    public static String category(String englishName) {
        if (JelloText.untranslated()) {
            return englishName;
        }
        return JelloText.t("module.category." + id(englishName), englishName);
    }

    /** A setting's label: its name in the player's language. */
    public static String label(Setting<?> setting) {
        if (JelloText.untranslated()) {
            return setting.getName();
        }
        String prefix = settingPrefix(setting);
        return prefix == null ? setting.getName() : JelloText.t(prefix + slug(setting.getName()), setting.getName());
    }

    public static String description(Setting<?> setting) {
        String english = setting.getDescription() == null ? "" : setting.getDescription();
        if (english.isEmpty() || JelloText.untranslated()) {
            return english;
        }
        String prefix = settingPrefix(setting);
        return prefix == null || english.isEmpty() ? english
                : JelloText.t(prefix + slug(setting.getName()) + ".description", english);
    }

    /** A button setting's caption ("Open"). */
    public static String button(ButtonSetting setting) {
        if (JelloText.untranslated()) {
            return setting.text();
        }
        String prefix = settingPrefix(setting);
        return prefix == null ? setting.text() : JelloText.t(prefix + slug(setting.getName()) + ".button", setting.text());
    }

    /** Every key of a module, its modes and its settings, with the English: what {@code en.json} lists. */
    public static Map<String, String> keys(Module module) {
        Map<String, String> keys = new LinkedHashMap<>();
        String prefix = prefix(module);
        if (module.getDescription() != null && !module.getDescription().isEmpty()) {
            keys.put(prefix + "description", module.getDescription());
        }
        settingKeys(module.settingMap.values(), prefix + "setting.", keys);
        if (module instanceof ModuleWithModuleSettings modes && modes.moduleArray != null) {
            for (Module mode : modes.moduleArray) {
                keys.putAll(keys(mode));
            }
        }
        return keys;
    }

    @SuppressWarnings("rawtypes")
    private static void settingKeys(Collection<? extends Setting> settings, String prefix, Map<String, String> keys) {
        for (Setting setting : settings) {
            String slug = slug(setting.getName());
            keys.put(prefix + slug, setting.getName());
            if (setting.getDescription() != null && !setting.getDescription().isEmpty()) {
                keys.put(prefix + slug + ".description", setting.getDescription());
            }
            if (setting instanceof ButtonSetting button && button.text() != null && !button.text().isEmpty()) {
                keys.put(prefix + slug + ".button", button.text());
            }
            if (setting instanceof SubOptionSetting2 group && group.getSubSettings() != null) {
                settingKeys(group.getSubSettings(), prefix + slug + ".", keys);
            }
        }
    }

    /**
     * {@code module.<id>.} for a module, {@code module.<id>.<mode>.} for one of its modes. Classic mode's own modules
     * (ActiveMods, ESP, TabGUI...) share a name with Jello's but not their words: {@code module.classic.<id>.}.
     */
    private static String prefix(Module module) {
        Module parent = module.access();
        if (parent != module) {
            return prefix(parent) + id(module.getName()) + ".";
        }
        boolean classic = module.getClass().getPackageName().contains(".classic");
        return (classic ? "module.classic." : "module.") + id(module.getName()) + ".";
    }

    private static @Nullable String settingPrefix(Setting<?> setting) {
        synchronized (PREFIXES) {
            String prefix = PREFIXES.get(setting);
            if (prefix == null && !PREFIXES.containsKey(setting)) {
                index();
                prefix = PREFIXES.get(setting);
                if (prefix == null) {
                    // A plugin's or a screen's own setting: no key, its English stays.
                    PREFIXES.put(setting, null);
                }
            }
            return prefix;
        }
    }

    private static void index() {
        Client client = Client.getInstance();
        if (client == null || client.moduleManager == null) {
            return;
        }
        for (Module module : client.moduleManager.getModules()) {
            index(module);
        }
    }

    private static void index(Module module) {
        index(module.settingMap.values(), prefix(module) + "setting.");
        if (module instanceof ModuleWithModuleSettings modes && modes.moduleArray != null) {
            for (Module mode : modes.moduleArray) {
                index(mode);
            }
        }
    }

    @SuppressWarnings("rawtypes")
    private static void index(Collection<? extends Setting> settings, String prefix) {
        for (Setting setting : settings) {
            PREFIXES.put(setting, prefix);
            if (setting instanceof SubOptionSetting2 group && group.getSubSettings() != null) {
                index(group.getSubSettings(), prefix + slug(setting.getName()) + ".");
            }
        }
    }
}
