package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Config codes in the running client: Copy code ({@link #copy}) puts a profile's code on the clipboard; Paste code
 * ({@link #paste}) reads the clipboard and opens the preview ({@link ConfigCodeScreen}), where Add profile
 * ({@link #add}) adds it as a new profile. Jello and Jello Legit only.
 */
public final class ConfigCodes {
    private static final Logger LOGGER = LoggerFactory.getLogger("Jello/ConfigCodes");
    /** Client config key: whether codes made here include keybinds (the "+" panel and Server Profiles checkbox). */
    private static final String KEYBINDS = "configCodeKeybinds";

    private ConfigCodes() {
    }

    /** The running mode as a code mode, or null outside Jello and Jello Legit. */
    public static ConfigCode.@Nullable Mode mode() {
        ClientMode mode = Client.getInstance().clientMode;
        return mode == ClientMode.LEGIT ? ConfigCode.Mode.LEGIT : mode == ClientMode.JELLO ? ConfigCode.Mode.JELLO : null;
    }

    /** "Jello", "Jello Legit", or a neutral word for a mode this version does not know. */
    public static String modeName(ConfigCode.@Nullable Mode mode) {
        if (mode == null) {
            return JelloText.t("configcode.mode.other", "another mode");
        }
        return mode == ConfigCode.Mode.LEGIT ? "Jello Legit" : "Jello";
    }

    public static boolean includeKeybinds() {
        JsonObject config = Client.getInstance().config;
        return config != null && config.has(KEYBINDS) && config.get(KEYBINDS).isJsonPrimitive() && config.get(KEYBINDS).getAsBoolean();
    }

    public static void setIncludeKeybinds(boolean on) {
        JsonObject config = Client.getInstance().config;
        if (config != null) {
            config.addProperty(KEYBINDS, on);
        }
    }

    // ---------------------------------------------------------------- copy

    /** The code for {@code profile}, or null outside the Jello modes. The current profile is read from the live modules. */
    public static @Nullable String export(Profile profile, boolean keybinds) {
        ConfigCode.Mode mode = mode();
        ModuleManager modules = Client.getInstance().moduleManager;
        ProfileManager profiles = modules != null ? modules.getConfigurationManager() : null;
        if (mode == null || profiles == null) {
            return null;
        }
        if (profile == profiles.getCurrentConfig()) {
            // The current profile's saved config lags behind the live modules until the next save.
            profile.moduleConfig = modules.writeModulesOver(profile.moduleConfig);
        }
        Map<String, ConfigCode.ModuleState> states = new LinkedHashMap<>();
        for (Module module : modules.getModules()) {
            ConfigCode.ModuleState state = ConfigCodeValues.exportModule(module, profile.getModuleConfig(module), keybinds);
            if (state != null) {
                states.put(module.getName(), state);
            }
        }
        Map<String, String> binds = new LinkedHashMap<>();
        KeyManager keys = modules.getKeyManager();
        if (keybinds && keys != null) {
            for (Module module : modules.getModules()) {
                String key = keys.getKeybindFor(module);
                if (key != null && ConfigCode.KEY.matcher(key).matches()) {
                    binds.put(module.getName(), key);
                }
            }
        }
        return ConfigCode.encode(new ConfigCode.Payload(mode, ConfigCode.cleanName(profile.profileName), states, binds, 0));
    }

    /** Copies {@code profile}'s code; returns its length, or -1 when there is none. */
    public static int copy(Profile profile, boolean keybinds) {
        String code = export(profile, keybinds);
        if (code == null) {
            return -1;
        }
        Minecraft.getInstance().keyboardHandler.setClipboard(code);
        return code.length();
    }

    // ---------------------------------------------------------------- paste

    /** Reads the clipboard and opens the preview, or the card that says why the code cannot be used. */
    public static void paste(@Nullable Screen back) {
        String text;
        try {
            text = Minecraft.getInstance().keyboardHandler.getClipboard();
        } catch (RuntimeException exception) {
            text = null;
        }
        open(text, back);
    }

    /** Opens the preview for {@code text}; {@code back} is the screen Cancel and OK return to. */
    public static void open(@Nullable String text, @Nullable Screen back) {
        Minecraft.getInstance().gui.setScreen(ConfigCodeScreen.of(read(text), back));
    }

    /** The decode result and, for a readable code, its preview against the running client. */
    public record Read(ConfigCode.Result result, ConfigCodeImport.@Nullable Preview preview) {
    }

    static Read read(@Nullable String text) {
        ConfigCode.Result result = ConfigCode.decode(text);
        ConfigCode.Mode mode = mode();
        ModuleManager modules = Client.getInstance().moduleManager;
        if (result.payload() == null || mode == null || modules == null) {
            return new Read(result, null);
        }
        ProfileManager profiles = modules.getConfigurationManager();
        ConfigCodeImport.Preview preview = ConfigCodeImport.preview(result.payload(), mode, modules::getModuleByName, ConfigCodes::lockedOn,
                name -> profiles != null && profiles.getConfigByName(name) != null);
        return new Read(result, preview);
    }

    /** The server whose rules lock {@code module} here (Jello Legit on a server), or null. */
    private static @Nullable String lockedOn(Module module) {
        if (!ServerLocks.locked(module)) {
            return null;
        }
        ServerRules.Server here = ServerLocks.here();
        return here != null && !here.name().isBlank() ? here.name() : JelloText.t("configcode.thisServer", "this server");
    }

    /**
     * Adds the code as a new profile named {@code name} (made unique again, in case it was taken since), and with
     * {@code useKeybinds} binds its modules' keys, replacing any bind on the same key. Nothing is loaded.
     */
    public static @Nullable Profile add(ConfigCodeImport.Preview preview, String name, boolean useKeybinds) {
        ModuleManager modules = Client.getInstance().moduleManager;
        ProfileManager profiles = modules != null ? modules.getConfigurationManager() : null;
        if (profiles == null) {
            return null;
        }
        String unique = ConfigCodeImport.uniqueName(ConfigCode.cleanName(name), n -> profiles.getConfigByName(n) != null);
        Profile profile = new Profile(unique, preview.moduleConfig(useKeybinds));
        profiles.saveConfig(profile);
        KeyManager keys = modules.getKeyManager();
        if (useKeybinds && keys != null) {
            preview.binds().forEach((module, key) -> {
                for (KeyManager.Bound bound : keys.getBindedObjects(key)) {
                    keys.unbind(bound.getTarget());
                }
                keys.bindModule(key, module);
            });
        }
        try {
            Client.getInstance().saveClientData();
        } catch (RuntimeException exception) {
            LOGGER.warn("Could not save after importing {}", unique, exception);
        }
        return profile;
    }
}
