package com.mentalfrostbyte.jello.gui.impl.jello;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.macro.MacroManager;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.client.ClientMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * Key binds: a key opens a Sigma screen, toggles a module or switches to a profile.
 * <p>
 * Keys are stored by Minecraft key <b>name</b> ({@code "key.keyboard.r"}, {@code "key.mouse.middle"}); 26.3 reads
 * input through SDL, so the old GLFW int codes are not valid key values any more. Convert a name to a live key with
 * {@code InputConstants.getKey(name)}, and an input event to a name with {@code InputConstants.getKey(event).getName()}
 * (or {@code InputConstants.Type.MOUSE.getOrCreate(button).getName()}).
 * <p>
 * Config format, in {@code sigma5/config.json}: {@code "keybinds": [{"type": "mod"|"screen"|"profile", "target":
 * <module, screen or profile name>, "keyName": "key.keyboard.r", "key": 82}]}. {@code keyName} is authoritative; {@code key} is the old
 * GLFW code, still written so older clients can read the file, and read (then migrated) when {@code keyName} is
 * missing. Screen targets are the old screen names: "Click GUI", "Keybind Manager", "Jello Maps", "Snake", "Bird",
 * "Spotlight" ("Command Palette", the Spotlight's old second name, still opens it; see {@link #load}).
 * <p>
 * {@code "profile"} binds (new; older clients skip the type) switch to the named profile with a toast
 * ({@link ProfileManager#switchTo(String, String)}). Profile names match case-insensitively, and a chord key works
 * as for any bind.
 */
public class KeyManager {
    public static final String CLICK_GUI_SCREEN = "Click GUI";
    public static final String DEFAULT_CLICK_GUI_KEY = "key.keyboard.right.shift";
    /** W2-3: the Baritone Hub's default key. B has no default vanilla binding in 26.3 (the narrator is Ctrl+B). */
    public static final String BARITONE_HUB_SCREEN = "Baritone Hub";
    public static final String DEFAULT_BARITONE_HUB_KEY = "key.keyboard.b";
    public static final String UNBOUND = "key.keyboard.unknown";
    /**
     * The Spotlight, the client's one search, a tap of Left Alt by default: bound to a bare Alt it opens when the key is
     * tapped ({@link AltTap}), so holding Alt stays free. A bind key may be a chord written {@code "ctrl+<key name>"};
     * {@link #dispatchPress(String, boolean)} tries the chord first while Ctrl is held.
     */
    public static final String SPOTLIGHT_SCREEN = "Spotlight";
    public static final String DEFAULT_SPOTLIGHT_KEY = "key.keyboard.left.alt";
    /** The Spotlight's first default, ` (grave): a config that holds it keeps it, and the old-name moves below still use it. */
    static final String GRAVE_SPOTLIGHT_KEY = "key.keyboard.grave.accent";
    /**
     * The Spotlight's old second name: the newer command palette was bound as "Command Palette" before the two searches
     * became one. Such a bind opens the Spotlight; {@link #load} moves it onto {@link #SPOTLIGHT_SCREEN}, keeping it
     * under this name only while the config also gives the Spotlight a different key of its own (so both keys work).
     */
    public static final String COMMAND_PALETTE_SCREEN = "Command Palette";
    /** @deprecated the Spotlight's default key; use {@link #DEFAULT_SPOTLIGHT_KEY}. */
    @Deprecated
    public static final String DEFAULT_COMMAND_PALETTE_KEY = DEFAULT_SPOTLIGHT_KEY;
    public static final String CTRL_CHORD = "ctrl+";
    /** The palette's first default, Ctrl+Space; it clashed with sprinting, so configs still holding it move to `. */
    static final String LEGACY_COMMAND_PALETTE_KEY = CTRL_CHORD + "key.keyboard.space";
    public static final String MAPS_SCREEN = "Jello Maps";
    public static final String DEFAULT_MAPS_KEY = "key.keyboard.m";
    /** Screens with a default key. Any config or profile that never mentions one (bound or unbound) gets its default. */
    private static final Map<String, String> DEFAULT_SCREEN_KEYS = new LinkedHashMap<>();
    static {
        DEFAULT_SCREEN_KEYS.put(CLICK_GUI_SCREEN, DEFAULT_CLICK_GUI_KEY);
        DEFAULT_SCREEN_KEYS.put(BARITONE_HUB_SCREEN, DEFAULT_BARITONE_HUB_KEY);
        DEFAULT_SCREEN_KEYS.put(SPOTLIGHT_SCREEN, DEFAULT_SPOTLIGHT_KEY);
        DEFAULT_SCREEN_KEYS.put(MAPS_SCREEN, DEFAULT_MAPS_KEY);
    }

    private static final Map<Integer, String> GLFW_TO_NAME = new HashMap<>();
    private static final Map<String, Integer> NAME_TO_GLFW = new HashMap<>();

    private final LinkedHashSet<Bound> boundables = new LinkedHashSet<>();

    /**
     * @param freshConfig true when there was no config file; binds Right Shift to the Click GUI, like the old client,
     *                    and B to the Baritone Hub
     */
    public KeyManager(boolean freshConfig) {
        if (freshConfig) {
            this.addDefaultScreenBinds(DEFAULT_SCREEN_KEYS.keySet());
        }
    }

    /** Binds {@code keyName} to toggle {@code module}, replacing the module's previous bind. */
    public void bindModule(String keyName, Module module) {
        Objects.requireNonNull(module, "module");
        this.unbind(module);
        if (isBound(keyName)) {
            this.boundables.add(new Bound(keyName, module, null));
        }
    }

    /** Binds {@code keyName} to open the screen named {@code screenName}, replacing the screen's previous bind. */
    public void bindScreen(String keyName, String screenName) {
        Objects.requireNonNull(screenName, "screenName");
        this.unbind(screenName);
        if (isBound(keyName)) {
            this.boundables.add(new Bound(keyName, null, screenName));
        }
    }

    /** Binds {@code keyName} to switch to the profile {@code profileName}, replacing that profile's previous bind. */
    public void bindProfile(String keyName, String profileName) {
        Objects.requireNonNull(profileName, "profileName");
        this.unbindProfile(profileName);
        if (isBound(keyName)) {
            this.boundables.add(new Bound(keyName, null, null, profileName));
        }
    }

    public void unbindProfile(String profileName) {
        this.unbind(new ProfileTarget(profileName));
    }

    /** Moves a profile's bind to its new name (after a rename). */
    public void renameProfile(String oldName, String newName) {
        String key = this.getKeybindForProfile(oldName);
        if (key != null) {
            this.unbindProfile(oldName);
            this.bindProfile(key, newName);
        }
    }

    /** The key name bound to a profile, or null. */
    public String getKeybindForProfile(String profileName) {
        ProfileTarget target = new ProfileTarget(profileName);
        for (Bound bound : this.boundables) {
            if (bound.getKeybindType() == BindType.PROFILE && bound.getTarget().equals(target)) {
                return bound.key();
            }
        }
        return null;
    }

    /** Removes the bind of a module, a screen name or a {@link ProfileTarget}. */
    public void unbind(Object target) {
        this.boundables.removeIf(bound -> bound.getTarget().equals(target));
    }

    /** The key name bound to a screen, or null. */
    public String getKeybindFor(String screenName) {
        for (Bound bound : this.boundables) {
            if (bound.getKeybindType() == BindType.SCREEN && bound.screen().equals(screenName)) {
                return bound.key();
            }
        }
        return null;
    }

    /** The key name bound to a module, or null. */
    public String getKeybindFor(Module module) {
        for (Bound bound : this.boundables) {
            if (bound.getKeybindType() == BindType.MODULE && bound.module() == module) {
                return bound.key();
            }
        }
        return null;
    }

    /**
     * A key or mouse button went down (the old {@code ModuleKeyPress.press}): toggles the modules bound to
     * {@code keyName} and opens the bound Sigma screen. Called by the core input hooks with no screen open, on the
     * first press only (the old client also toggled on key repeat, so holding a bind flickered the module).
     */
    public void press(String keyName) {
        for (Bound bound : this.getBindedObjects(keyName)) {
            switch (bound.getKeybindType()) {
                case MODULE -> bound.module().toggle();
                case SCREEN -> {
                    // On a bare Alt the Spotlight opens when the key is tapped (dispatchTap), not as it goes down.
                    if (!isBareAlt(keyName) || !SPOTLIGHT_SCREEN.equals(canonicalScreen(bound.getScreenTarget()))) {
                        openScreen(bound.getScreenTarget());
                    }
                }
                case PROFILE -> {
                    ProfileManager profiles = ProfileManager.current();
                    if (profiles != null) {
                        profiles.switchTo(bound.profile(), "Keybind");
                    }
                }
            }
        }
        // Lane CMD: macros bound to this key (MacroManager keeps its own key list, saved in sigma5/macros.json).
        MacroManager.onKeyPress(keyName);
    }

    /**
     * Input-hook entry point: {@link #press(String)} on the current module manager's binds, except in "No addons"
     * mode and before a mode is picked.
     */
    /**
     * Lane M7: sees every press {@link #dispatchPress(String, boolean)} gets (key name, Ctrl held) before the binds do;
     * true holds it back. Set by the emote wheel, which shares B with the Baritone Hub's default bind.
     */
    public static volatile BiPredicate<String, Boolean> pressInterceptor;

    public static void dispatchPress(String keyName) {
        dispatchPress(keyName, false);
    }

    /**
     * As {@link #dispatchPress(String)}; with {@code ctrl} held, binds on the chord {@code "ctrl+" + keyName} run
     * instead of the key's own binds when there are any (Ctrl+key chords set by the user).
     */
    public static void dispatchPress(String keyName, boolean ctrl) {
        // Lane M7 (emote wheel): may hold the press back from the binds to tell a tap from a hold; it replays taps.
        BiPredicate<String, Boolean> interceptor = pressInterceptor;
        if (interceptor != null && interceptor.test(keyName, ctrl)) {
            return;
        }
        Client client = Client.getInstance();
        if (client.clientMode != ClientMode.NOADDONS && client.moduleManager != null) {
            KeyManager keys = client.moduleManager.getKeyManager();
            if (ctrl && !keys.getBindedObjects(CTRL_CHORD + keyName).isEmpty()) {
                keys.press(CTRL_CHORD + keyName);
                return;
            }
            keys.press(keyName);
        }
    }

    /** True for Left or Right Alt by itself. */
    public static boolean isBareAlt(String keyName) {
        return "key.keyboard.left.alt".equals(keyName) || "key.keyboard.right.alt".equals(keyName);
    }

    /** Whether {@code keyName} is bound to the Spotlight (or its old "Command Palette" name). */
    public boolean opensSpotlight(String keyName) {
        return this.getBindedObjects(keyName).stream().anyMatch(bound -> bound.getKeybindType() == BindType.SCREEN
                && SPOTLIGHT_SCREEN.equals(canonicalScreen(bound.screen())));
    }

    /** A bare Alt was tapped ({@link AltTap}): opens the Spotlight when it is bound to it. */
    static void dispatchTap(String keyName) {
        Client client = Client.getInstance();
        if (client.clientMode != ClientMode.NOADDONS && client.moduleManager != null
                && client.moduleManager.getKeyManager().opensSpotlight(keyName)) {
            openScreen(SPOTLIGHT_SCREEN);
        }
    }

    /** Opens the Sigma screen with this old display name ("Click GUI", ...) through GuiManager. */
    private static void openScreen(String screenName) {
        GuiManager guiManager = Client.getInstance().guiManager;
        if (guiManager != null) {
            guiManager.openScreenByName(canonicalScreen(screenName));
        }
    }

    /** The screen a bind target opens: "Command Palette" is the Spotlight's old name; other names are their own. */
    public static String canonicalScreen(String screenName) {
        return COMMAND_PALETTE_SCREEN.equals(screenName) ? SPOTLIGHT_SCREEN : screenName;
    }

    /** Every bind on {@code keyName}, in bind order. */
    public List<Bound> getBindedObjects(String keyName) {
        List<Bound> bound = new ArrayList<>();
        if (isBound(keyName)) {
            for (Bound boundable : this.boundables) {
                if (boundable.key().equals(keyName)) {
                    bound.add(boundable);
                }
            }
        }
        return bound;
    }

    public List<Bound> getBinds() {
        return Collections.unmodifiableList(new ArrayList<>(this.boundables));
    }

    /** Writes the {@code "keybinds"} array into {@code config}. */
    public void getKeybindsJSONObject(JsonObject config) {
        JsonArray keybinds = new JsonArray();
        for (Bound bound : this.boundables) {
            JsonObject obj = new JsonObject();
            obj.addProperty("type", switch (bound.getKeybindType()) {
                case MODULE -> "mod";
                case SCREEN -> "screen";
                case PROFILE -> "profile";
            });
            obj.addProperty("target", switch (bound.getKeybindType()) {
                case MODULE -> bound.module().getName();
                case SCREEN -> bound.screen();
                case PROFILE -> bound.profile();
            });
            obj.addProperty("keyName", bound.key());
            obj.addProperty("key", NAME_TO_GLFW.getOrDefault(bound.key(), -1));
            keybinds.add(obj);
        }
        for (String screen : DEFAULT_SCREEN_KEYS.keySet()) {
            if (this.getKeybindFor(screen) == null) {
                // An explicit "unbound" entry, so loading doesn't give the screen its default key back.
                JsonObject obj = new JsonObject();
                obj.addProperty("type", "screen");
                obj.addProperty("target", screen);
                obj.addProperty("keyName", UNBOUND);
                obj.addProperty("key", -1);
                keybinds.add(obj);
            }
        }
        String spotlight = this.getKeybindFor(SPOTLIGHT_SCREEN);
        if (this.getKeybindFor(COMMAND_PALETTE_SCREEN) == null && spotlight != null && !spotlight.equals(GRAVE_SPOTLIGHT_KEY)
                && !spotlight.equals(DEFAULT_SPOTLIGHT_KEY)) {
            // A rebound Spotlight: mention the old palette, so loading does not add ` back as its second key.
            JsonObject obj = new JsonObject();
            obj.addProperty("type", "screen");
            obj.addProperty("target", COMMAND_PALETTE_SCREEN);
            obj.addProperty("keyName", UNBOUND);
            obj.addProperty("key", -1);
            keybinds.add(obj);
        }
        config.add("keybinds", keybinds);
    }

    /**
     * Reads the {@code "keybinds"} array of {@code config}, adding to the current binds. Module targets are resolved
     * through {@code moduleByName} (exact name, then legacy names); binds whose module is unknown or whose key is
     * invalid are dropped.
     * <p>
     * A config that predates the Baritone Hub (no entry for it, bound or unbound) gets the Hub's default key, unless
     * that key already has a bind (W2).
     */
    public void load(JsonObject config, Function<String, Module> moduleByName) {
        JsonElement keybindsElement = config == null ? null : config.get("keybinds");
        if (keybindsElement == null || !keybindsElement.isJsonArray()) {
            this.addDefaultScreenBinds(DEFAULT_SCREEN_KEYS.keySet());
            return;
        }

        // Module targets saved under their current name; an entry under an old name of the same module is skipped.
        Set<Module> boundByCurrentName = new HashSet<>();
        for (JsonElement element : keybindsElement.getAsJsonArray()) {
            if (element != null && element.isJsonObject() && "mod".equals(string(element.getAsJsonObject(), "type"))) {
                String target = string(element.getAsJsonObject(), "target");
                Module module = target != null ? moduleByName.apply(target) : null;
                if (module != null && target.equals(module.getName())) {
                    boundByCurrentName.add(module);
                }
            }
        }

        Set<String> notMentioned = new LinkedHashSet<>(DEFAULT_SCREEN_KEYS.keySet());
        boolean paletteMentioned = false;
        for (JsonElement element : keybindsElement.getAsJsonArray()) {
            if (element == null || !element.isJsonObject()) {
                continue;
            }

            JsonObject json = element.getAsJsonObject();
            String type = string(json, "type");
            String target = string(json, "target");
            String keyName = readKeyName(json);
            if ("screen".equals(type) && target != null) {
                notMentioned.remove(target);
                paletteMentioned |= COMMAND_PALETTE_SCREEN.equals(target);
            }
            if (type == null || target == null || !isBound(keyName)) {
                continue;
            }

            switch (type) {
                case "mod" -> {
                    Module module = moduleByName.apply(target);
                    if (module != null && (target.equals(module.getName()) || !boundByCurrentName.contains(module))) {
                        this.bindModule(keyName, module);
                    }
                }
                case "screen" -> this.bindScreen(keyName, target);
                case "profile" -> this.bindProfile(keyName, target);
                default -> {
                }
            }
        }

        this.mergeCommandPalette(paletteMentioned, notMentioned);
        this.addDefaultScreenBinds(notMentioned);
    }

    /**
     * Folds the old "Command Palette" bind into the Spotlight's (they are one screen now):
     * <ul>
     *   <li>its first default, Ctrl+Space, moves to ` (it fought with sprinting);</li>
     *   <li>its key becomes the Spotlight's, unless the config also binds the Spotlight to a different key: then it
     *   stays as a second bind that opens the Spotlight too;</li>
     *   <li>a mention of it (bound or explicitly unbound) counts as a mention of the Spotlight, so an unbound palette
     *   stays unbound;</li>
     *   <li>a config from before the palette that binds the Spotlight to another key also gets ` (the palette's default),
     *   as a second bind; a Spotlight on Left Alt, today's default, is not such a config.</li>
     * </ul>
     */
    private void mergeCommandPalette(boolean paletteMentioned, Set<String> notMentioned) {
        if (LEGACY_COMMAND_PALETTE_KEY.equals(this.getKeybindFor(COMMAND_PALETTE_SCREEN)) && this.getBindedObjects(GRAVE_SPOTLIGHT_KEY).isEmpty()) {
            this.bindScreen(GRAVE_SPOTLIGHT_KEY, COMMAND_PALETTE_SCREEN);
        }
        String palette = this.getKeybindFor(COMMAND_PALETTE_SCREEN);
        String own = this.getKeybindFor(SPOTLIGHT_SCREEN);
        if (palette != null && (own == null || own.equals(palette))) {
            this.unbind(COMMAND_PALETTE_SCREEN);
            this.bindScreen(palette, SPOTLIGHT_SCREEN);
        }
        if (paletteMentioned) {
            notMentioned.remove(SPOTLIGHT_SCREEN);
        } else if (own != null && !own.equals(GRAVE_SPOTLIGHT_KEY) && !own.equals(DEFAULT_SPOTLIGHT_KEY)
                && this.getBindedObjects(GRAVE_SPOTLIGHT_KEY).isEmpty()) {
            this.boundables.add(new Bound(GRAVE_SPOTLIGHT_KEY, null, COMMAND_PALETTE_SCREEN));
        }
    }

    /** Gives each of these screens its default key, unless it already has a bind or that key is taken. */
    private void addDefaultScreenBinds(Iterable<String> screens) {
        for (String screen : screens) {
            String key = DEFAULT_SCREEN_KEYS.get(screen);
            if (key != null && this.getKeybindFor(screen) == null && this.getBindedObjects(key).isEmpty()) {
                this.boundables.add(new Bound(key, null, screen));
            }
        }
    }

    private static String readKeyName(JsonObject json) {
        String keyName = string(json, "keyName");
        if (keyName != null) {
            return keyName;
        }

        JsonElement key = json.get("key");
        if (key != null && key.isJsonPrimitive()) {
            try {
                return migrateGlfwKey(key.getAsInt());
            } catch (NumberFormatException exception) {
                // A string here is already a key name.
                return key.getAsString();
            }
        }
        return null;
    }

    private static String string(JsonObject json, String key) {
        JsonElement element = json.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
    }

    private static boolean isBound(String keyName) {
        return keyName != null && !keyName.isEmpty() && !keyName.equals(UNBOUND);
    }

    /**
     * Converts an old (1.16, GLFW) key code to a 26.3 key name. Codes 0-7 are mouse buttons, as the old client stored
     * them. Returns null for -1, 0 as a key, and codes without a 26.3 equivalent.
     */
    public static String migrateGlfwKey(int glfwKey) {
        return GLFW_TO_NAME.get(glfwKey);
    }

    /** The old GLFW code for a key name, or -1. */
    public static int toGlfwKey(String keyName) {
        return NAME_TO_GLFW.getOrDefault(keyName, -1);
    }

    private static void glfw(int code, String name) {
        GLFW_TO_NAME.put(code, name);
        NAME_TO_GLFW.putIfAbsent(name, code);
    }

    static {
        // Mouse buttons (the old client passed GLFW button numbers 0-7 as key codes).
        glfw(0, "key.mouse.left");
        glfw(1, "key.mouse.right");
        glfw(2, "key.mouse.middle");
        for (int button = 3; button <= 7; button++) {
            glfw(button, "key.mouse." + (button + 1));
        }

        glfw(32, "key.keyboard.space");
        glfw(39, "key.keyboard.apostrophe");
        glfw(44, "key.keyboard.comma");
        glfw(45, "key.keyboard.minus");
        glfw(46, "key.keyboard.period");
        glfw(47, "key.keyboard.slash");
        for (int digit = 0; digit <= 9; digit++) {
            glfw(48 + digit, "key.keyboard." + digit);
        }
        glfw(59, "key.keyboard.semicolon");
        glfw(61, "key.keyboard.equal");
        for (char letter = 'a'; letter <= 'z'; letter++) {
            glfw(65 + (letter - 'a'), "key.keyboard." + letter);
        }
        glfw(91, "key.keyboard.left.bracket");
        glfw(92, "key.keyboard.backslash");
        glfw(93, "key.keyboard.right.bracket");
        glfw(96, "key.keyboard.grave.accent");
        glfw(161, "key.keyboard.world.1");
        glfw(162, "key.keyboard.world.2");

        glfw(256, "key.keyboard.escape");
        glfw(257, "key.keyboard.enter");
        glfw(258, "key.keyboard.tab");
        glfw(259, "key.keyboard.backspace");
        glfw(260, "key.keyboard.insert");
        glfw(261, "key.keyboard.delete");
        glfw(262, "key.keyboard.right");
        glfw(263, "key.keyboard.left");
        glfw(264, "key.keyboard.down");
        glfw(265, "key.keyboard.up");
        glfw(266, "key.keyboard.page.up");
        glfw(267, "key.keyboard.page.down");
        glfw(268, "key.keyboard.home");
        glfw(269, "key.keyboard.end");
        glfw(280, "key.keyboard.caps.lock");
        glfw(281, "key.keyboard.scroll.lock");
        glfw(282, "key.keyboard.num.lock");
        glfw(283, "key.keyboard.print.screen");
        glfw(284, "key.keyboard.pause");
        for (int f = 1; f <= 24; f++) {
            glfw(289 + f, "key.keyboard.f" + f);
        }
        for (int digit = 0; digit <= 9; digit++) {
            glfw(320 + digit, "key.keyboard.keypad." + digit);
        }
        glfw(330, "key.keyboard.keypad.period");
        glfw(331, "key.keyboard.keypad.divide");
        glfw(332, "key.keyboard.keypad.multiply");
        glfw(333, "key.keyboard.keypad.subtract");
        glfw(334, "key.keyboard.keypad.add");
        glfw(335, "key.keyboard.keypad.enter");
        glfw(336, "key.keyboard.keypad.equal");
        glfw(340, "key.keyboard.left.shift");
        glfw(341, "key.keyboard.left.control");
        glfw(342, "key.keyboard.left.alt");
        glfw(343, "key.keyboard.left.win");
        glfw(344, "key.keyboard.right.shift");
        glfw(345, "key.keyboard.right.control");
        glfw(346, "key.keyboard.right.alt");
        glfw(347, "key.keyboard.right.win");
        glfw(348, "key.keyboard.menu");
    }

    public enum BindType {
        MODULE,
        SCREEN,
        PROFILE
    }

    /** A profile as a bind target; equal by name, ignoring case (profile lookups ignore case). */
    public record ProfileTarget(String name) {
        @Override
        public boolean equals(Object other) {
            return other instanceof ProfileTarget target && this.name.equalsIgnoreCase(target.name);
        }

        @Override
        public int hashCode() {
            return this.name.toLowerCase(Locale.ROOT).hashCode();
        }
    }

    /**
     * One bind: {@code key} toggles {@code module}, opens the screen named {@code screen} or switches to the profile
     * named {@code profile} (exactly one is set). Two binds are equal when they have the same target.
     */
    public record Bound(String key, Module module, String screen, String profile) {
        public Bound(String key, Module module, String screen) {
            this(key, module, screen, null);
        }

        public BindType getKeybindType() {
            return this.module != null ? BindType.MODULE : this.screen != null ? BindType.SCREEN : BindType.PROFILE;
        }

        public Object getTarget() {
            return this.module != null ? this.module : this.screen != null ? this.screen : new ProfileTarget(this.profile);
        }

        public String getProfileTarget() {
            return this.profile;
        }

        public String getKeybind() {
            return this.key;
        }

        public Module getModuleTarget() {
            return this.module;
        }

        public String getScreenTarget() {
            return this.screen;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Bound bound && this.getTarget().equals(bound.getTarget());
        }

        @Override
        public int hashCode() {
            return this.getTarget().hashCode();
        }
    }
}
