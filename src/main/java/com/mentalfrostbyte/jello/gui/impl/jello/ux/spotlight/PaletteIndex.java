package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.i18n.JelloLanguage;
import com.mentalfrostbyte.jello.i18n.ModuleText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.AtlasEntry;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ClickGuiScreen;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.SubOptionSetting2;
import com.mentalfrostbyte.jello.plugin.LoadedPlugin;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Builds the Spotlight's searchable items from the live managers: Atlas places, Jello Network people and party actions,
 * Studio, servers, screens, modules, their settings (sub-options and each mode's settings included), Sigma commands,
 * local friends, profiles (while there are two or more) and a few actions. Other features add actions with
 * {@link #registerAction}. Only what the client already holds is read: no network calls.
 * <p>
 * Modules and settings, the bulk of the index, are built once per module manager and reused on every open; their
 * state (on/off, values, hidden) is read live through suppliers. The small parts (actions, waypoints, commands,
 * friends, profiles) are rebuilt each time the Spotlight opens or a result changes them.
 */
public final class PaletteIndex {
    /** The open reason profile switches from the Spotlight show in their toast. */
    public static final String SPOTLIGHT_REASON = "Spotlight";
    private static final List<Supplier<PaletteItem>> EXTRA_ACTIONS = new ArrayList<>();
    private static final List<java.util.function.Function<String, PaletteItem>> TYPED = new ArrayList<>();
    private static Object cachedFor;
    private static int cachedModuleCount = -1;
    /** The language the cached rows were written in: a new one rebuilds them. */
    private static JelloLanguage cachedLanguage;
    private static List<PaletteItem> cachedModules = List.of();

    private PaletteIndex() {
    }

    /** Adds an action result (rebuilt each time the Spotlight opens; return null to hide it). */
    public static void registerAction(Supplier<PaletteItem> action) {
        EXTRA_ACTIONS.add(action);
    }

    /** Adds a result made from the typed text, listed first (return null to stay out): "Search Spotify for …". */
    public static void registerTyped(java.util.function.Function<String, PaletteItem> make) {
        TYPED.add(make);
    }

    static List<PaletteItem> typed(String typed) {
        List<PaletteItem> out = new ArrayList<>();
        for (java.util.function.Function<String, PaletteItem> make : TYPED) {
            PaletteItem item = make.apply(typed);
            if (item != null) {
                out.add(item);
            }
        }
        return out;
    }

    public static List<PaletteItem> build() {
        List<PaletteItem> items = new ArrayList<>();
        Client client = Client.getInstance();
        actions(items);
        ScreenItems.add(items);
        PluginItems.add(items);
        PlaceItems.add(items);
        com.mentalfrostbyte.jello.gui.impl.jello.ai.AiSpotlight.add(items); // B5-AI: Jello AI's screens and switches
        Set<String> network = NetworkItems.add(items);
        if (client.moduleManager != null) {
            items.addAll(modules(client));
        }
        if (client.commandManager != null) {
            for (Command command : client.commandManager.getCommands()) {
                items.add(command(command));
            }
        }
        if (client.friendManager != null) {
            for (String friend : client.friendManager.getFriends()) {
                // a Network friend already has a row under People
                if (!network.contains(friend.toLowerCase(Locale.ROOT))) {
                    items.add(friend(friend));
                }
            }
        }
        profiles(items);
        ServerItems.add(items);
        StudioItems.add(items);
        return items;
    }

    /** The module and setting items, built once per module manager (a mode switch makes a new one). */
    private static List<PaletteItem> modules(Client client) {
        int count = client.moduleManager.getModules().size();
        if (cachedFor != client.moduleManager || cachedModuleCount != count || cachedLanguage != JelloText.language()) {
            List<PaletteItem> items = new ArrayList<>();
            for (Module module : client.moduleManager.getModules()) {
                items.add(module(module));
                String[] path = {module.getName()};
                for (Setting<?> setting : module.getSettingMap().values()) {
                    settings(items, module, setting, path, () -> !setting.isHidden());
                }
                if (module instanceof ModuleWithModuleSettings modes && modes.moduleArray != null) {
                    // each mode's settings, searchable while that mode is the selected one (the panel shows only it)
                    for (Module mode : modes.moduleArray) {
                        String[] modePath = {module.getName(), mode.getName()};
                        BooleanSupplier selected = () -> mode.getName().equals(modes.getStringSettingValueByName(modes.customModeName));
                        for (Setting<?> setting : mode.getSettingMap().values()) {
                            settings(items, module, setting, modePath, selected);
                        }
                    }
                }
            }
            cachedFor = client.moduleManager;
            cachedModuleCount = count;
            cachedLanguage = JelloText.language();
            cachedModules = items;
        }
        return cachedModules;
    }

    /** A setting and, for a sub-option, its children (drawn nested under it in the ClickGUI). */
    private static void settings(List<PaletteItem> items, Module module, Setting<?> setting, String[] path, BooleanSupplier visible) {
        items.add(setting(module, setting, path, visible));
        if (setting instanceof SubOptionSetting2 parent) {
            String[] childPath = java.util.Arrays.copyOf(path, path.length + 1);
            childPath[path.length] = setting.getName();
            for (Setting<?> child : parent.getSubSettings()) {
                settings(items, module, child, childPath, visible);
            }
        }
    }

    /** "Profile: Mining" actions that switch profile with a toast; none while there is only one profile. */
    private static void profiles(List<PaletteItem> items) {
        ProfileManager profiles = ProfileManager.current();
        if (profiles == null || profiles.getAllConfigs().size() < 2) {
            return;
        }
        KeyManager keys = Client.getInstance().moduleManager.getKeyManager();
        for (Profile profile : profiles.getAllConfigs()) {
            String name = profile.profileName;
            boolean current = profile == profiles.getCurrentConfig();
            String subtitle = current ? "Current profile" : profile.servers.isEmpty() ? "Switch profile" : "Switch profile  ·  " + String.join(", ", profile.servers);
            PaletteItem item = action("profile:" + name.toLowerCase(Locale.ROOT), "Profile: " + name, subtitle, UxIcons.LIST, () -> {
                ProfileManager live = ProfileManager.current();
                if (live != null) {
                    live.switchTo(name, SPOTLIGHT_REASON);
                }
            });
            item.alt = "profile config preset " + name;
            item.right = () -> keyLabel(keys.getKeybindForProfile(name));
            items.add(item);
        }
    }

    // ---- actions ----

    private static void actions(List<PaletteItem> items) {
        if (PathingService.get().status().isActive()) {
            items.add(action("path:stop", "Stop pathing", PathingService.get().status().goal(), UxIcons.STOP, W2Services::stopPathing));
        }
        if (W2Services.inWorld()) {
            PaletteItem add = action("waypoint:add", "Add waypoint here", W2Services.formatCoords(W2Services.playerPos(), true), UxIcons.PLUS,
                    PaletteIndex::addWaypointHere);
            add.alt = "add atlas place here";
            items.add(add);
        }
        items.add(toggleAction("pill:totems", "Pill: totem pops", "Show totem pops in the status pill", UxIcons.SHIELD, UxStore::pillTotems, UxStore::setPillTotems));
        items.add(toggleAction("pill:toggles", "Pill: module toggles", "Show modules turning on and off in the status pill", UxIcons.POWER,
                UxStore::pillToggles, UxStore::setPillToggles));
        for (Supplier<PaletteItem> extra : EXTRA_ACTIONS) {
            PaletteItem item = extra.get();
            if (item != null) {
                items.add(item);
            }
        }
    }

    /** A screen the Spotlight opens; its key is {@code action:<key>}, so pins and recents carry over. */
    public static PaletteItem screen(String key, String title, String subtitle, UxIcons icon, Runnable open) {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.SCREEN, "action:" + key, title, subtitle, icon);
        item.run = host -> {
            host.closeQuietly();
            open.run();
        };
        item.more.add(pin(item));
        return item;
    }

    public static PaletteItem action(String key, String title, String subtitle, UxIcons icon, Runnable run) {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.ACTION, "action:" + key, title, subtitle, icon);
        item.run = host -> {
            host.closeQuietly();
            run.run();
        };
        item.more.add(pin(item));
        return item;
    }

    /** An on/off action shown as ON / OFF; Return and Tab flip it and the Spotlight stays open. */
    public static PaletteItem toggleAction(String key, String title, String subtitle, UxIcons icon, BooleanSupplier get, Consumer<Boolean> set) {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.ACTION, "action:" + key, title, subtitle, icon);
        item.state = get;
        item.tab = () -> set.accept(!get.getAsBoolean());
        item.run = host -> item.tab.run();
        item.more.add(pin(item));
        return item;
    }

    /** Adds a waypoint at the player's feet; public for the empty states. */
    public static void addWaypointHere() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        int n = WaypointStore.current().all().size() + 1;
        Waypoint waypoint = Waypoint.create("Waypoint " + n, mc.player.blockPosition(), mc.level.dimension(), 0xFF3B9BFD, "pin", Waypoint.Type.MANUAL);
        WaypointStore.current().add(waypoint);
        StatusPill.post(UxIcons.WAYPOINT, "Waypoint added", waypoint.name());
    }

    // ---- modules and settings ----

    private static PaletteItem module(Module module) {
        String english = module.getCategoryBasedOnMode() != null ? cap(module.getCategoryBasedOnMode().name()) : "";
        String category = english.isEmpty() ? english : ModuleText.category(module.getCategoryBasedOnMode());
        String description = ModuleText.description(module);
        PaletteItem item = new PaletteItem(PaletteItem.Kind.MODULE, "module:" + module.getName(), module.getName(),
                description.isEmpty() ? category : description, UxIcons.MODULE);
        // the English category still finds it, as before
        item.alt = category + (category.equals(english) ? "" : " " + english) + " " + String.join(" ", module.getLegacyNames());
        item.description = description;
        item.module = module;
        LoadedPlugin plugin = PluginManager.pluginOf(module);
        if (plugin != null) {
            item.chip = plugin.info().name();
        }
        item.state = module::isEnabled;
        item.right = () -> keyLabel(Client.getInstance().moduleManager.getKeyManager().getKeybindFor(module));
        item.tab = module::toggle;
        item.run = host -> {
            host.closeQuietly();
            module.toggle();
        };
        item.more.add(new PaletteItem.Action("Bind", UxIcons.KEY, host -> host.startBind(module)));
        item.more.add(pin(item));
        item.more.add(new PaletteItem.Action("Edit settings", UxIcons.EDIT, host -> {
            host.closeQuietly();
            UxScreens.openModuleSettings(module);
        }));
        return item;
    }

    @SuppressWarnings("unchecked")
    private static PaletteItem setting(Module module, Setting<?> setting, String[] path, BooleanSupplier visible) {
        String description = ModuleText.description(setting);
        String label = ModuleText.label(setting);
        PaletteItem item = new PaletteItem(PaletteItem.Kind.SETTING, "setting:" + String.join("/", path) + "/" + setting.getName(), label,
                description, UxIcons.SETTING);
        // its English name still finds it, as before
        item.alt = String.join(" ", path) + " " + setting.getName() + (label.equals(setting.getName()) ? "" : " " + label);
        item.path = path;
        item.module = module;
        item.setting = setting;
        item.visible = visible;
        item.active = module::isEnabled;
        item.parentKey = "module:" + module.getName();
        item.right = () -> valueLabel(setting);
        if (setting.getCurrentValue() instanceof Boolean) {
            Setting<Boolean> toggle = (Setting<Boolean>) setting;
            item.state = () -> Boolean.TRUE.equals(toggle.getCurrentValue());
            item.tab = () -> toggle.setCurrentValue(!Boolean.TRUE.equals(toggle.getCurrentValue()));
        }
        item.run = host -> {
            host.closeQuietly();
            openSetting(module, setting);
        };
        item.more.add(pin(item));
        item.more.add(new PaletteItem.Action("Edit in ClickGUI", UxIcons.EDIT, host -> {
            host.closeQuietly();
            openSetting(module, setting);
        }));
        return item;
    }

    /**
     * Opens the ClickGUI on {@code module}'s settings, scrolled to {@code setting} with a short highlight pulse. The
     * settings popup is added on the ClickGUI's next frame ({@link UxScreens#openModuleSettings}); the focus is queued
     * right after it.
     */
    public static void openSetting(Module module, Setting<?> setting) {
        UxScreens.openModuleSettings(module);
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host != null && host.getRoot() instanceof ClickGuiScreen click) {
            click.runThisOnDimensionUpdate(() -> {
                if (click.settingGroup != null && click.settingGroup.module == module && click.settingGroup.field20668 != null) {
                    click.settingGroup.field20668.focusSetting(setting);
                }
            });
        }
    }

    /**
     * The value a setting row shows on the right, as the ClickGUI's slider writes it ("4.0", "0.25"), a mode's name, or
     * null for booleans (shown as ON / OFF).
     */
    static String valueLabel(Setting<?> setting) {
        Object value = setting.getCurrentValue();
        if (value instanceof Boolean) {
            return null;
        }
        if (value instanceof Float f) {
            return Float.toString(f);
        }
        if (value instanceof Double d) {
            return Float.toString(d.floatValue());
        }
        String text = String.valueOf(value);
        return text.length() > 24 ? text.substring(0, 24) : text;
    }

    // ---- places ----

    /** "Go there with Jello AI" (B5-AI), "Go there with Baritone", or "Guide there" when nothing can walk. */
    public static String goThereLabel() {
        if (com.mentalfrostbyte.jello.ai.api.JelloAi.get().available()) {
            return "Go there with Jello AI";
        }
        return W2Services.hasBaritone() ? "Go there with Baritone" : "Guide there";
    }

    /** Starts the walk toward a waypoint (Jello AI when it runs, B5-AI) and reports a refusal in the pill. */
    public static void gotoWaypoint(Waypoint waypoint) {
        if (com.mentalfrostbyte.jello.ai.api.JelloAi.get().available()) {
            com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions.run(new com.mentalfrostbyte.jello.ai.api.JobSpec.GoTo(waypoint.pos(),
                    waypoint.dim(), waypoint.yKnown(), waypoint.name(), com.mentalfrostbyte.jello.ai.api.JobSpec.Precision.NEAR, 2, false,
                    false), false);
            return;
        }
        GotoHandle handle = PathingService.get().goTo(waypoint, GotoOptions.defaults(waypoint.name()));
        if (!handle.accepted()) {
            StatusPill.post(UxIcons.ALERT, "Can't go to " + waypoint.name(), handle.failureReason());
        }
    }

    // ---- commands ----

    private static PaletteItem command(Command command) {
        String options = command.getOptions().trim();
        PaletteItem item = new PaletteItem(PaletteItem.Kind.COMMAND, "command:" + command.getName(), "." + command.getName(),
                command.getDescription() + (options.isEmpty() ? "" : "  " + options), UxIcons.COMMAND);
        item.alt = String.join(" ", command.getAlias());
        // Return puts the command in the search field; the "Run" result then runs it with its arguments.
        item.run = host -> host.setQuery("." + command.getName() + " ");
        item.more.add(pin(item));
        return item;
    }

    /** The "Run .line" result shown while the query starts with a dot. */
    public static PaletteItem commandLine(String line) {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.COMMAND, "command-line", "Run " + line.trim(), "Jello command", UxIcons.RETURN);
        item.run = host -> {
            host.closeQuietly();
            Client client = Client.getInstance();
            if (client.commandManager != null) {
                client.commandManager.handleChatMessage(line.trim());
            }
        };
        return item;
    }

    // ---- friends ----

    private static PaletteItem friend(String name) {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.FRIEND, "friend:" + name, name, "Friend", UxIcons.FRIEND);
        item.right = () -> nearby(name) != null ? "Nearby" : null;
        item.run = host -> {
            host.closeQuietly();
            if (nearby(name) == null) {
                StatusPill.post(UxIcons.FRIEND, name + " is not nearby", "Follow needs them in render distance");
            } else if (!PathingService.get().follow(entity -> entity instanceof Player player && player.getName().getString().equalsIgnoreCase(name))) {
                StatusPill.post(UxIcons.ALERT, "Can't follow " + name, PathingService.get().unavailableReason());
            }
        };
        item.more.add(new PaletteItem.Action("Copy name", UxIcons.COPY, host -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(name);
            host.closeQuietly();
        }));
        item.more.add(pin(item));
        item.more.add(new PaletteItem.Action("Remove friend", UxIcons.CROSS, host -> {
            Client.getInstance().friendManager.removeFriend(name);
            StatusPill.post(UxIcons.FRIEND, "Removed friend", name);
            host.rebuild();
        }));
        return item;
    }

    private static Player nearby(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return null;
        }
        for (Player player : mc.level.players()) {
            if (player != mc.player && player.getName().getString().equalsIgnoreCase(name)) {
                return player;
            }
        }
        return null;
    }

    // ---- quick answers ----

    /** A quick answer's rows: the answer, what else can be done with it, and queries to try. */
    record Quick(PaletteItem answer, List<PaletteItem> followUps, List<String> tries) {
    }

    static Quick quick(String typed) {
        QuickAnswer answer = QuickAnswer.of(typed);
        if (answer == null) {
            return null;
        }

        PaletteItem item = new PaletteItem(PaletteItem.Kind.QUICK, "quick", answer.title(), "", UxIcons.RETURN);
        item.working = answer.working();
        item.art = new PaletteItem.Art.Tile(0xFFDFA11F, UxIcons.CALC);
        item.run = host -> copy(host, answer.copy());
        item.buttons.add(new PaletteItem.Button("Copy", true, true, item.run));
        item.more.add(new PaletteItem.Action("Copy", UxIcons.COPY, answer.copy(), item.run));
        List<PaletteItem> followUps = new ArrayList<>();
        List<String> tries = new ArrayList<>();
        QuickAnswer.Coords coords = answer.coords();
        if (coords != null) {
            ResourceKey<Level> dimension = coords.nether() ? Level.NETHER : Level.OVERWORLD;
            String name = (coords.nether() ? "Nether" : "Overworld") + " X " + coords.x() + " Z " + coords.z();
            String asTyped = coords.typedX() + " " + coords.typedZ();
            tries.add((coords.nether() ? "overworld " : "nether ") + coords.x() + " " + coords.z());
            if (W2Services.inWorld()) {
                item.second = host -> {
                    host.closeQuietly();
                    AtlasEntry.show(dimension, coords.x() + 0.5, coords.z() + 0.5);
                };
                item.buttons.add(new PaletteItem.Button("Show on Atlas", false, true, item.second));
                item.more.add(new PaletteItem.Action("Show on Atlas", UxIcons.MAP, "Shift+Return", item.second));

                PaletteItem save = followUp("save", "Save as Atlas place: " + name, "Named for you, rename later", UxIcons.PLUS, host -> {
                    host.closeQuietly();
                    Waypoint waypoint = place(dimension, coords, name);
                    WaypointStore.current().add(waypoint);
                    StatusPill.post(UxIcons.WAYPOINT, "Waypoint added", waypoint.name());
                });
                PaletteItem go = followUp("go", goThereLabel(), name, UxIcons.GO,
                        host -> {
                            host.closeQuietly();
                            gotoWaypoint(place(dimension, coords, name));
                        });
                followUps.add(save);
                followUps.add(go);
                item.more.add(new PaletteItem.Action("Save as place", UxIcons.PLUS, save.run));
                item.more.add(new PaletteItem.Action(go.title, UxIcons.GO, go.run));
            }

            PaletteItem typedCopy = followUp("copy-typed", "Copy as " + (coords.nether() ? "Overworld " : "Nether ") + asTyped, "As typed",
                    UxIcons.COPY, host -> copy(host, asTyped));
            followUps.add(typedCopy);
            item.more.add(new PaletteItem.Action("Copy as typed", UxIcons.COPY, asTyped, typedCopy.run));
        }

        tries.add("2*64+12");
        tries.add("3 stacks 17");
        tries.add("distance 120 -40 300 80");
        tries.removeIf(one -> one.equalsIgnoreCase(typed));
        return new Quick(item, followUps, tries);
    }

    private static PaletteItem followUp(String key, String title, String subtitle, UxIcons icon, Consumer<SpotlightHost> run) {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.ACTION, "quick:" + key, title, subtitle, icon);
        item.run = run;
        return item;
    }

    private static void copy(SpotlightHost host, String text) {
        Minecraft.getInstance().keyboardHandler.setClipboard(text);
        StatusPill.post(UxIcons.COPY, "Copied", text);
        host.closeQuietly();
    }

    /** The column of a quick answer: at the player's height in this dimension, else with no known height. */
    private static Waypoint place(ResourceKey<Level> dimension, QuickAnswer.Coords coords, String name) {
        Minecraft mc = Minecraft.getInstance();
        boolean here = mc.player != null && mc.level != null && mc.level.dimension().equals(dimension);
        int y = here ? mc.player.blockPosition().getY() : WaypointStore.LEGACY_Y;
        return new Waypoint(UUID.randomUUID(), name, new BlockPos(coords.x(), y, coords.z()), here, dimension, 0xFF3B9BFD, "pin",
                Waypoint.Type.MANUAL, true);
    }

    // ---- when nothing matches ----

    /** The message's second line. */
    static String searchedPlaces(List<PaletteItem> all) {
        boolean people = all.stream().anyMatch(item -> item.kind == PaletteItem.Kind.PERSON);
        boolean studio = all.stream().anyMatch(item -> item.kind == PaletteItem.Kind.STUDIO);
        return "Nothing matches in places, " + (people ? "people, " : "") + (studio ? "Studio, " : "")
                + "servers, screens, modules or settings.";
    }

    /** What the typed text can do anyway: name a place here, or run it as a command. */
    static List<PaletteItem> anyway(String typed) {
        List<PaletteItem> out = new ArrayList<>();
        String text = typed.trim();
        if (text.isEmpty() || text.length() > 48) {
            return out;
        }

        if (W2Services.inWorld()) {
            PaletteItem place = followUp("anyway-place", "Add an Atlas place called \u201c" + text + "\u201d here", "At your position",
                    UxIcons.PLUS, host -> {
                        host.closeQuietly();
                        Minecraft mc = Minecraft.getInstance();
                        if (mc.player != null && mc.level != null) {
                            WaypointStore.current().add(Waypoint.create(text, mc.player.blockPosition(), mc.level.dimension(), 0xFF3B9BFD,
                                    "pin", Waypoint.Type.MANUAL));
                            StatusPill.post(UxIcons.WAYPOINT, "Waypoint added", text);
                        }
                    });
            out.add(place);
        }

        Client client = Client.getInstance();
        if (client.commandManager != null) {
            String name = text.split(" ")[0];
            boolean known = client.commandManager.getCommands().stream().anyMatch(command -> command.getName().equalsIgnoreCase(name));
            out.add(followUp("anyway-command", "Run \u201c." + text + "\u201d as a command", known ? "Jello command" : "Not a known command",
                    UxIcons.RETURN, host -> {
                        host.closeQuietly();
                        client.commandManager.handleChatMessage("." + text);
                    }));
        }

        return out;
    }

    /** Queries to try, from what there is: a place, a friend, Studio, a server, the Atlas and a quick answer. */
    static List<String> tries(List<PaletteItem> all) {
        List<String> out = new ArrayList<>();
        addFirst(out, all, PaletteItem.Kind.PLACE);
        addFirst(out, all, PaletteItem.Kind.PERSON);
        if (all.stream().anyMatch(item -> item.kind == PaletteItem.Kind.STUDIO)) {
            out.add("replay");
        }

        addFirst(out, all, PaletteItem.Kind.SERVER);
        out.add("atlas");
        out.add("nether 120 -40");
        return out;
    }

    private static void addFirst(List<String> out, List<PaletteItem> all, PaletteItem.Kind kind) {
        all.stream().filter(item -> item.kind == kind && !"network:join".equals(item.key)).findFirst()
                .ifPresent(item -> out.add(item.title.split(" ")[0].toLowerCase(Locale.ROOT)));
    }

    /** The "Try: ..." row of the empty bar's suggestions. */
    static PaletteItem tryQuickAnswer() {
        return followUp("try", "Try: nether 120 -40", "Quick answer  ·  coordinates and maths", UxIcons.INFO,
                host -> host.setQuery("nether 120 -40"));
    }

    // ---- helpers ----

    static PaletteItem.Action pin(PaletteItem item) {
        return new PaletteItem.Action(UxStore.isPinned(item.key) ? "Unpin" : "Pin", UxIcons.PIN, host -> {
            boolean pinned = UxStore.togglePin(item.key);
            StatusPill.post(UxIcons.PIN, pinned ? "Pinned" : "Unpinned", item.title);
            host.rebuild();
        });
    }

    /** "R", "Right Shift", or null when unbound. */
    public static String keyLabel(String keyName) {
        if (keyName == null || keyName.isEmpty() || KeyManager.UNBOUND.equals(keyName)) {
            return null;
        }
        String prefix = "";
        String base = keyName;
        int plus = keyName.lastIndexOf('+');
        if (plus > 0) {
            prefix = "Ctrl+";
            base = keyName.substring(plus + 1);
        }
        try {
            return prefix + InputConstants.getKey(base).getDisplayName().getString();
        } catch (RuntimeException e) {
            return prefix + base;
        }
    }

    private static String cap(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.isEmpty() ? lower : Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }
}
