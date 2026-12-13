package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.NowPlayingScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.tour.WelcomeTour;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ClickGuiScreen;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.SubOptionSetting2;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Builds the Spotlight's searchable items from the live managers: modules, their settings (sub-options and each mode's
 * settings included), waypoints, Sigma commands, friends, profiles (while there are two or more) and a few screen
 * actions. Other features add actions with {@link #registerAction}.
 * <p>
 * Modules and settings, the bulk of the index, are built once per module manager and reused on every open; their
 * state (on/off, values, hidden) is read live through suppliers. The small parts (actions, waypoints, commands,
 * friends, profiles) are rebuilt each time the Spotlight opens or a result changes them.
 */
public final class PaletteIndex {
    /** The open reason profile switches from the Spotlight show in their toast. */
    public static final String SPOTLIGHT_REASON = "Spotlight";
    private static final List<Supplier<PaletteItem>> EXTRA_ACTIONS = new ArrayList<>();
    private static Object cachedFor;
    private static int cachedModuleCount = -1;
    private static List<PaletteItem> cachedModules = List.of();

    private PaletteIndex() {
    }

    /** Adds an action result (rebuilt each time the Spotlight opens; return null to hide it). */
    public static void registerAction(Supplier<PaletteItem> action) {
        EXTRA_ACTIONS.add(action);
    }

    public static List<PaletteItem> build() {
        List<PaletteItem> items = new ArrayList<>();
        Client client = Client.getInstance();
        actions(items);
        if (client.moduleManager != null) {
            items.addAll(modules(client));
        }
        if (W2Services.inWorld()) {
            for (Waypoint waypoint : WaypointStore.current().all()) {
                items.add(waypoint(waypoint));
            }
        }
        if (client.commandManager != null) {
            for (Command command : client.commandManager.getCommands()) {
                items.add(command(command));
            }
        }
        if (client.friendManager != null) {
            for (String friend : client.friendManager.getFriends()) {
                items.add(friend(friend));
            }
        }
        profiles(items);
        return items;
    }

    /** The module and setting items, built once per module manager (a mode switch makes a new one). */
    private static List<PaletteItem> modules(Client client) {
        int count = client.moduleManager.getModules().size();
        if (cachedFor != client.moduleManager || cachedModuleCount != count) {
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
        items.add(action("open:clickgui", "Open ClickGUI", "All modules by category", UxIcons.MODULE, () -> UxScreens.openByName(UxScreens.CLICK_GUI)));
        items.add(action("open:maps", "Open Jello Maps", "Map and waypoints", UxIcons.MAP, () -> UxScreens.openByName(UxScreens.MAPS)));
        items.add(action("open:hub", "Open Baritone Hub", "Goto, mine and pathing settings", UxIcons.GO, () -> UxScreens.openByName(UxScreens.BARITONE_HUB)));
        items.add(action("open:hud", "Edit HUD layout", "Move, hide and layer HUD elements", UxIcons.HUD, () -> UxScreens.openByName(UxScreens.HUD_EDITOR)));
        if (PathingService.get().status().isActive()) {
            items.add(action("path:stop", "Stop pathing", PathingService.get().status().goal(), UxIcons.STOP, W2Services::stopPathing));
        }
        if (W2Services.inWorld()) {
            items.add(action("waypoint:add", "Add waypoint here", W2Services.formatCoords(W2Services.playerPos(), true), UxIcons.PLUS, PaletteIndex::addWaypointHere));
        }
        items.add(action("music:now-playing", "Now Playing", "Music player with Up Next", UxIcons.MUSIC, NowPlayingScreen::open));
        items.add(action("tour", "Welcome tour", "The four-page introduction", UxIcons.INFO, WelcomeTour::open));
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
        String category = module.getCategoryBasedOnMode() != null ? cap(module.getCategoryBasedOnMode().name()) : "";
        String description = module.getDescription() == null ? "" : module.getDescription();
        PaletteItem item = new PaletteItem(PaletteItem.Kind.MODULE, "module:" + module.getName(), module.getName(),
                description.isEmpty() ? category : description, UxIcons.MODULE);
        item.alt = category + " " + String.join(" ", module.getLegacyNames());
        item.description = description;
        item.module = module;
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
        String description = setting.getDescription() == null ? "" : setting.getDescription();
        PaletteItem item = new PaletteItem(PaletteItem.Kind.SETTING, "setting:" + String.join("/", path) + "/" + setting.getName(), setting.getName(),
                description, UxIcons.SETTING);
        item.alt = String.join(" ", path) + " " + setting.getName();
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

    // ---- waypoints ----

    private static PaletteItem waypoint(Waypoint waypoint) {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.WAYPOINT, "waypoint:" + waypoint.id(), waypoint.name(),
                W2Services.dimensionName(waypoint.dim()) + "  " + W2Services.formatCoords(waypoint.pos(), waypoint.yKnown()), UxIcons.WAYPOINT);
        item.right = () -> {
            double d = W2Services.distanceTo(waypoint.pos(), waypoint.dim(), waypoint.yKnown());
            return d < 0 ? null : W2Services.formatDistance(d);
        };
        item.rightTabular = true;
        item.distance = () -> {
            double d = W2Services.distanceTo(waypoint.pos(), waypoint.dim(), waypoint.yKnown());
            return d < 0 ? Double.MAX_VALUE : d;
        };
        item.run = host -> {
            host.closeQuietly();
            gotoWaypoint(waypoint);
        };
        item.more.add(new PaletteItem.Action("Go", UxIcons.GO, host -> {
            host.closeQuietly();
            gotoWaypoint(waypoint);
        }));
        item.more.add(pin(item));
        item.more.add(new PaletteItem.Action("Copy coords", UxIcons.COPY, host -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(waypoint.pos().getX() + " " + waypoint.pos().getY() + " " + waypoint.pos().getZ());
            StatusPill.post(UxIcons.COPY, "Copied", W2Services.formatCoords(waypoint.pos(), waypoint.yKnown()));
            host.closeQuietly();
        }));
        item.more.add(new PaletteItem.Action("Edit", UxIcons.EDIT, host -> {
            host.closeQuietly();
            UxScreens.openByName(UxScreens.MAPS);
        }));
        return item;
    }

    /** Starts Baritone toward a waypoint and reports a refusal in the pill. */
    public static void gotoWaypoint(Waypoint waypoint) {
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
        PaletteItem item = new PaletteItem(PaletteItem.Kind.COMMAND, "command-line", "Run " + line.trim(), "Sigma command", UxIcons.RETURN);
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

    // ---- helpers ----

    private static PaletteItem.Action pin(PaletteItem item) {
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
