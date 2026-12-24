# Jello plugins

A Jello plugin adds modules, screens, HUD elements, chat commands, Spotlight entries and settings to Jello 6. This guide is for
plugin authors. The code is in `com.mentalfrostbyte.jello.plugin` (loader) and `com.mentalfrostbyte.jello.plugin.api`
(the public API). A working example is in `src/examplePlugin`.

## How plugins load

**A plugin is an ordinary Fabric mod** that declares a `jello` entrypoint. Players install it like any mod: drop the
jar in `mods/`.

Why a Fabric mod and not a separate plugin folder with its own class loader:

- Fabric already loads jars, resolves dependencies, reads metadata and shows crash reports. A second loader would
  repeat all of that, and worse.
- Plugins can use mixins and the Fabric API when the Jello API is not enough.
- The launcher's mod handling (profiles, the mods folder) works for plugins unchanged.

What that means for safety: Jello decides whether a plugin's *Jello features* run (on/off, safe mode, Jello Legit), but
the jar itself is loaded by Fabric. A plugin's mixins and its own Fabric hooks are active even when Jello has it off.
Each plugin's page says so (its "full access" warning). To remove a plugin completely, take its jar out of `mods/`.

## Quick start

`fabric.mod.json`:

```json
{
  "schemaVersion": 1,
  "id": "my-plugin",
  "version": "1.0.0",
  "name": "My Plugin",
  "description": "What it adds, in one line. Shown on the Plugins page.",
  "authors": ["You"],
  "icon": "assets/my-plugin/icon.png",
  "contact": { "homepage": "https://...", "sources": "https://...", "issues": "https://..." },
  "environment": "client",
  "entrypoints": { "jello": ["com.example.myplugin.MyPlugin"] },
  "depends": { "sigma": "*" },
  "custom": {
    "jello:plugin": { "api": 2, "legitSafe": false, "needsRestart": false, "minJello": "6.0.0" }
  }
}
```

`"sigma"` is Jello's Fabric mod id. Depend on `"*"`, not on a Jello version: Fabric refuses to start the game when a
version dependency fails, while Jello's own check (below) only turns the plugin off and says why.

The entrypoint:

```java
public final class MyPlugin implements JelloPlugin {
    @Override
    public void onLoad(PluginContext ctx) {
        ctx.registerModule(MyModule::new);
        ctx.registerHudElement(new MyHudElement());
        ctx.registerCommand(new MyCommand());
        ctx.registerSpotlightAction("hello", "Say hello", "", () -> ctx.logger().info("Hello"));
    }
}
```

A module:

```java
public final class MyModule extends PluginModule {
    public MyModule() {
        super(ModuleCategory.MISC, "My Module", "What it does");
        this.registerSetting(new BooleanSetting("Loud", "Says more", false));
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        // runs every player tick while the module is on
    }
}
```

Build against the Jello jar (compile only; do not ship it). On 26.x Minecraft is unobfuscated, so a plain `jar` works:
no remapping.

## The `jello:plugin` block

| Field          | Meaning |
|----------------|---------|
| `api`          | **Required.** The plugin API version it was built for. This Jello has API `2` and still runs plugins built for `1`. |
| `minJello`     | Oldest Jello version it runs on, e.g. `"6.0.0"`. Optional. |
| `legitSafe`    | `true` if it only adds what servers allow (HUD, cosmetics, quality of life). Only such plugins can run in Jello Legit, and only after the user allows each one. Default `false`. |
| `needsRestart` | `true` if it sets things up only at launch. Turning it on or off then takes effect after a restart. Default `false`. |

Name, version, description, authors, icon and contact links come from the standard Fabric fields. The icon (square,
64 px or more) shows on the Plugins page; without one the page draws a grey puzzle piece. `homepage` and `sources`
are the page's Website and Source links; "Report to the author" on a failed plugin opens `issues` (else `sources`,
else `homepage`). Only `http(s)` links are opened.

A plugin is **not run** and shows as "needs a newer Jello" or "incompatible" when `api` is missing, newer than this
Jello's API, older than the oldest API it still runs (`JelloPluginApi.MIN_SUPPORTED`), or when `minJello` is newer than
the installed Jello.

## Lifecycle

All on the client thread.

1. **Launch:** Jello reads every plugin's metadata and checks versions. No plugin code runs yet.
2. **A client mode is set up** (the mode picker, or a mode switch): Jello starts the plugins that run in that mode.
   The first time, it creates the entrypoint and calls `onLoad(ctx)`; register everything there. Then `onEnable()`.
3. Jello builds the module list, creating the plugin's modules from the factories it registered. A plugin module
   whose name an existing module already has is left out (with a warning in the log).
4. **Stop:** `onDisable()` when the user turns the plugin off, the client switches to a mode it does not run in, or it
   fails. Its listeners leave the event bus, its HUD elements, commands and Spotlight entries go away, and its modules
   are left out of the next module list.

`onLoad` runs once per session. Turning a plugin off and on again calls `onDisable` and `onEnable`, not `onLoad`.

## What the API offers

`PluginContext`:

- `registerModule(Supplier<? extends PluginModule>)`: a factory, because Jello builds a fresh module list on every mode
  change. Module state and keybinds are saved with Jello's own modules and profiles.
- `registerHudElement(SigmaHudElement)`: movable in the HUD editor. Its id gets the plugin id in front
  (`my-plugin.clock`). Draw with `HudUx`.
- `registerCommand(Command)`: a `.command`. Names taken by Jello's commands are refused.
- `registerSpotlightAction(key, title, subtitle, Runnable)`: an action in Spotlight, with a chip that names the plugin.
- `registerSetting(setting)`: a plugin-wide setting, saved in the Jello config, shown on the plugin's page and found in
  Spotlight as "<plugin name> › <setting>". The page draws `BooleanSetting` (a check), `NumberSetting` (a slider),
  `ModeSetting` (click to go to the next mode) and `ColorSetting` (its colour); other types show their value only.
- `registerScreen(key, title, subtitle, factory)`, `openScreen(key)`, `openScreen(screen)` (API 2): full screens of your
  own, see [Screens](#screens).
- `toast(Ui6Toast)` (API 2): a notification card, with buttons if you like.
- `tasks()` (API 2): background threads and timers that end with the plugin, see [Background work](#background-work).
- `secrets()` (API 2): sign-in tokens and keys, kept in Windows Credential Manager and never in a file. On macOS and Linux
  they last until the game closes for now.
- `text(key, english, args...)` (API 2): your text in the player's language, from `assets/<plugin id>/i18n/<language>.json`
  in your jar (`de`, `es`, `fr`, `ja`, `pl`, `pt-BR`, `ru`, `zh-Hans`). What has no translation shows in English.
- `map()` (API 2): the land the player explored in this world. `draw` paints it on your screen, `explored` says how far it
  reaches and `open` shows a place in Jello Atlas.
- `seeds()` (API 2): for plugins that work out a world's seed. `offer(seed)` hands Jello the seed of the server being played:
  it is saved only when Jello has none for that server, and Jello Legit takes none. `match(seed)` compares a seed with the
  land the player explored. A seed the player typed is never replaced without them or told to the plugin: `choice` draws the
  question "which of the two" on your screen, and Jello acts on the answer.
- `openSettings()` (API 2): opens the plugin's page in Jello Settings.
- `subscribe(listener)` / `unsubscribe(listener)`: put any object's `@EventTarget` methods on the event bus while the
  plugin runs (module listeners are on the bus while the module is on, as in Jello).
- `logger()`, `info()`, `dataDir()` (`<game dir>/jello/plugins/<id>/`, for the plugin's own files).

Besides `com.mentalfrostbyte.jello.plugin.api`, the API version covers these Jello classes: `module.Module` (through
`PluginModule`), `module.data.ModuleCategory`, the setting classes in `module.settings` and `module.settings.impl`,
`command.Command`, `hud.SigmaHudElement`, `hud.ui6.HudUx`, the events in `event.impl` and
`team.sdhq.eventBus.annotations`. Since API 2 also:

- for screens: the widget kit `ui6.widgets` (except `Ui6Screen`: extend `PluginScreen`), `ui6.gfx.Ui6Canvas`,
  `ui6.gfx.Ui6Texture`, `ui6.text.Ui6Font`, `ui6.layout`, `ui6.Ui6Tokens`, `ui6.Ui6Theme`, `ui6.Ui6Color`;
- for drawing in the world: `ui6.gfx.Ui6World`, from an `EventRender3D` listener ([UI_ENGINE.md](UI_ENGINE.md), 5.6);
- for waypoints, which show on Jello Atlas, the compass and in the world: `waypoint.Waypoint`, `waypoint.WaypointStore`,
  `waypoint.WaypointIcons`.

Everything else in Jello may change in any release. A plugin can call it, but then it may break with the next one.

API versioning: an addition raises `JelloPluginApi.VERSION`, so an older Jello says "Needs a newer Jello" instead of failing
half way. Plugins built for an older version keep running; only a change that breaks them raises `MIN_SUPPORTED`. Set
`api` to the oldest version that has everything you use.

## Screens

```java
public final class HelloScreen extends PluginScreen {
    public HelloScreen() {
        super("Hello");
    }

    @Override
    protected void draw(Ui6Context ui) {
        ui.dimWorld(0.45F);
        float x = (ui.width() - 400) / 2, y = (ui.height() - 200) / 2;
        Ui6Widgets.card(ui.canvas(), x, y, 400, 200);
        ui.text(Ui6Context.light(), "Hello", x + 24, y + 20, 32, ui.palette().ink());
        if (Ui6Widgets.button(ui, "close", "Close", x + 24, y + 140, 120, 36, Ui6Widgets.ButtonKind.PRIMARY)) {
            this.onClose();
        }
    }
}
```

`draw` runs every frame, and a widget returns true in the frame it was clicked: keep your state in fields. The widgets, the
canvas and the springs are described in [UI_ENGINE.md](UI_ENGINE.md), section 16. They follow the player's style (Jello 5 or
Jello 6), accent and GUI scale by themselves.

`ctx.registerScreen("hello", "Hello", "Says hello", HelloScreen::new)` in `onLoad` gives the screen a Spotlight entry and a
row in the Keybind Manager, where the player can bind a key to it. It has no key until they do. When Jello or another plugin
already has a screen with that title, the Keybind Manager lists yours with the plugin's name after it. A screen you only
open yourself needs no registration: `ctx.openScreen(new HelloScreen())`.

Use the hooks `onOpen`, `onClosed`, `onTick` and `onKey`. Escape closes the screen; override `onClose()` to go back to
another screen, and `isPauseScreen()` to pause singleplayer. When the plugin stops or fails, its open screen closes.

## Background work

```java
@Override
public void onEnable() {
    ctx.tasks().every(Duration.ofMinutes(1), this::save);
    ctx.tasks().background(() -> {
        String answer = fetch();                    // as slow as it likes
        ctx.tasks().client(() -> this.show(answer)); // the game, the world and screens: only here
    });
}
```

When the plugin stops, waiting tasks are dropped and running ones are interrupted. Prefer this to threads of your own, whose
errors Jello cannot see and which keep running after the player turned your plugin off.

## What the API does not cover yet

The aim is that any part of Jello could have been a plugin. Three of its own features are the yardstick. A plugin can
already do the rest of their work; this is what is still missing from the API for each:

| Feature | Covered | Missing |
|---|---|---|
| Spotify | its sign-in (`secrets`), polling (`tasks`), connect screen, Spotlight actions, settings | being a source of the music player (Now Playing, the status pill, the player's "Play from"), rows in Spotlight that depend on what was typed |
| Jello Orbit | its connection (`tasks`, `secrets`), hub and friends screens, invites (`toast`), party list on the HUD | a button on the main menu and the pause menu, party heads and pings on Atlas, the compass and the MiniMap, name tags, a step in the welcome screens |
| Jello Studio | library and editor screens, exports (`tasks`), its files | the replay recorder and player as classes the API promises, a button on the main menu and the pause menu |

Until then a plugin can reach these with a mixin, at its own risk. A key the player holds (push to talk, a ping wheel) is a
Fabric key mapping: register it in an ordinary `client` entrypoint, since Minecraft reads its keys before plugins start.

## Errors

A plugin that throws is turned off for the session, the error is logged with the plugin's id and what it was doing,
and the player gets a notification ("Plugin turned off: <name> had an error."; the details are on the Plugins page and in the log). The game keeps running. This
covers exceptions from:

- `onLoad`, `onEnable`, creating its modules;
- turning one of its modules on or off;
- an event listener (its module's or a subscribed object's);
- a HUD element (any method);
- a command;
- a Spotlight action;
- a `PluginScreen` (drawing it, its hooks, a click or a key);
- a task, and the buttons of a notification.

Not covered: a plugin's own mixins and Fabric callbacks, threads it starts itself, Minecraft's own methods it overrides on a
screen, and errors that are not exceptions (an
endless loop freezes the game). `OutOfMemoryError` and other JVM errors are not caught.

A failed plugin stays off until the next launch. The Plugins page shows it in red ("Failed to load", or "Turned off:
error" when it failed while running) with a red dot on the sidebar; "Show details" opens the error with Copy error,
Open log, Report to the author and Try again. Try again starts a plugin that failed while running again at once; one
that failed while loading gets its next try at the next start (Jello asks to close the game).

## On/off, Jello Legit and safe mode

- **On/off:** saved per plugin in `jello/config.json` under `"plugins"` → `"<id>"` → `"enabled"`. A new plugin is on;
  the first start that finds it says so once ("New plugin is on: <name>"), and writes its entry.
- **Jello Legit:** only plugins with `"legitSafe": true` that the user allowed (`"legit": true` in the same place;
  off by default) run. In Legit the Plugins page lists them under "Legit-safe · you choose", and its switch allows one.
- **No Addons:** no plugins.
- **Safe mode:** hold **Shift** while the game loads, or start with `-Djello.safeMode=true` (the launcher's "Start in
  safe mode"). Every plugin stays off for that session (their jars still load, see above); on/off choices are kept.
  The loading screen says "Hold Shift to start with plugins off" while plugins are installed, and "Safe mode: plugins
  stay off this time" once it is on; the player also gets a notification.

The config format above is what the Jello launcher reads and writes; keep it stable.

## For the launcher

The launcher shows and changes plugins without running Jello code. Besides the config above it uses three things;
keep their shapes stable.

- **`jello/plugins-state.json`**, written by Jello after it finds the plugins and whenever one starts, stops or fails
  (temp file and rename, only when something changed). It is not rewritten when the game closes, so afterwards it says
  how the last session left each plugin.

  ```json
  {"pluginApi": 2, "plugins": {"my-plugin": {"state": "failed", "error": "IllegalStateException: boom (while starting)"}}}
  ```

  `state` is `running`, `off` (turned off, safe mode, or not run in this mode), `failed` or `incompatible`. `error`
  (one line, at most 300 characters) is there only for `failed` and `incompatible`. The log has a "Plugin states for
  the launcher" line each time it changes.
- **The plugin API range** in Jello's own `fabric.mod.json`: `"custom": {"jello:pluginApi": {"version": 2,
  "minSupported": 1}}`, the same numbers as `JelloPluginApi.VERSION` and `MIN_SUPPORTED` (a test checks they match).
- **`-Djello.plugins.off=<id>,<id>`**: the listed plugins start off and are saved as off (`"enabled": false`, written to
  `config.json` at once), with no "New plugin is on" notice. The launcher passes it only for a profile that has no
  `config.json` yet, so a switch turned off before the first run holds. Ids that are not installed are logged and
  skipped. If a listed plugin already has an entry, the flag still sets it off.

## The plugin store

`com.mentalfrostbyte.jello.plugin.store` gets, updates and removes the plugins of one list. In chat: `.plugins store`,
`.plugins install <id>`, `.plugins update <id>`, `.plugins remove <id>`. Its screen
(`gui.impl.jello.store.PluginStoreScreen`, opened from Jello Settings → Plugins and from the main menu) reads `PluginStore.get().view()`.

**The list** is `launcher/release/data/plugins.json`, published as the part `plugins` of the Jello data (the index has its size
and SHA-256; `make-release.ps1 -Data` checks it). A listing that fails a check is left out.

```json
{
  "schema": "jello-plugins/1",
  "plugins": [{
    "id": "my-plugin", "title": "My Plugin", "summary": "What it adds, in one line", "author": "You",
    "version": "1.0.0", "minecraft": "26.4.1", "jello_min": "6.0.0-beta.5", "plugin_api": 2,
    "file": "my-plugin-1.0.0.jar",
    "url": "https://github.com/you/my-plugin/releases/download/v1.0.0/my-plugin-1.0.0.jar",
    "sha256": "<64 hex digits>", "size": 12345,
    "license": "MIT", "page": "https://github.com/you/my-plugin",
    "notes": "What the player should know first", "legit_safe": false,
    "kind": "world", "icon": "map", "featured": false,
    "about": "What it does, in a few sentences.", "changes": "What changed in this version.",
    "uses": ["atlas", "modules", "screens", "world", "offline"]
  }]
}
```

- `jello_min` and `notes` may be left out. `id`, `version` and the `jello` entrypoint must be the jar's own.
- The last six fields are for the store's screen and may be left out. `kind`: `world`, `hud`, `combat`, `music` or `ai`. `icon`: `map`,
  `chat`, `clock`, `eye`, `shield`, `target`, `list`, `play`, `spark` or `box`. `uses`: `atlas`, `modules`, `screens`, `world`, `chat`, `acts`, and
  `online` or `offline`; without either of the last two the page says that the plugin doesn't say whether it goes online. `about` and
  `changes` are one paragraph each, at most 2000 characters. The first `featured` plugin has the big place at the top.
- `url` is a file on `cdn.modrinth.com/data/` or of a GitHub release. At most 32 MB.
- A plugin may be listed once per Minecraft version, and again in an older version for older Jello releases: the newest that
  runs is offered.

**What it touches:** only jars it put in the mods folder itself, which it names with their SHA-256 in `.jello-plugins.json` there.
A jar the player added, changed or renamed is the player's; one in the launcher's `.jello-client.json` is the launcher's.
Profiles that share a mods folder share its plugins.

**Restarts:** a new jar goes into the folder at once and starts at the next start. A jar the game has open can't be replaced or
deleted on Windows, so an update waits next to it as `.jello-store-*.new` (which Fabric skips) and a removal waits in the
record. As the game closes it starts a small Java process (`StoreSwap`) that waits for the game to be gone, makes the change
and ends. If that didn't happen, the change keeps waiting and is tried again the next time the game closes.

## Where plugins show up

- **Plugin store:** plugins of the store's list and every other installed one, each with its own page.
- **Jello Settings → Plugins**, between Visuals and About, only when a plugin is installed: each plugin's icon, name,
  version, author, what it adds and its state, with its switch. A click on a row opens the plugin's page: the full-access
  warning, its settings, what it adds, its links, its file and how long it took to start.
- **Click GUI:** a plugin's modules sit in Jello's categories with a small puzzle piece after the name; resting the
  pointer on one names the plugin.
- **Keybind Manager:** a running plugin's screens are listed with Jello's.
- **Spotlight:** plugin modules, screens and actions carry a chip with the plugin's name; each plugin has a "<name> settings"
  entry that opens its page.

## The example plugin

`src/examplePlugin` is a complete plugin: a Step Counter module (counts the blocks you walk, with a setting), a
"Steps" screen, a HUD line, a `.steps` command (`.steps open` opens the screen), a Spotlight action ("Reset step counter"), three plugin settings ("Milestones in chat",
"Longest step", "Units"), an icon, a German translation of the screen and a file in its data folder, saved in the background. It is Legit-safe.

- Build its jar: `./gradlew examplePluginJar` → `build/libs/plugins/jello-example-plugin-1.0.0.jar`.
- Run it in the dev client: `./gradlew runClient -PwithExamplePlugin`.
- Try the error handling: add `-Djello.examplePlugin.fail=load`, `=event`, `=command`, `=screen` or `=task` to the game's JVM options.
  The plugin is turned off and reported; the game carries on.
- Capture scenarios: `tests/visual/scenarios/plugins*.txt` (see their headers); `plugins-launcher.txt` runs a fresh
  profile (`CAPTURE_FRESH_PROFILE=1`, no `config.json`) with `-Djello.plugins.off`.
