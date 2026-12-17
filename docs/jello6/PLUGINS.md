# Jello plugins

A Jello plugin adds modules, HUD elements, chat commands, Spotlight entries and settings to Jello 6. This guide is for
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
    "jello:plugin": { "api": 1, "legitSafe": false, "needsRestart": false, "minJello": "6.0.0" }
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
| `api`          | **Required.** The plugin API version it was built for. This Jello runs API `1`. |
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
- `subscribe(listener)` / `unsubscribe(listener)`: put any object's `@EventTarget` methods on the event bus while the
  plugin runs (module listeners are on the bus while the module is on, as in Jello).
- `logger()`, `info()`, `dataDir()` (`<game dir>/jello/plugins/<id>/`, for the plugin's own files).

Besides `com.mentalfrostbyte.jello.plugin.api`, the API version covers these Jello classes: `module.Module` (through
`PluginModule`), `module.data.ModuleCategory`, the setting classes in `module.settings` and `module.settings.impl`,
`command.Command`, `hud.SigmaHudElement`, `hud.ui6.HudUx`, the events in `event.impl` and
`team.sdhq.eventBus.annotations`. Everything else in Jello may change in any release.

API versioning: additions keep the version. A change that breaks plugins raises `JelloPluginApi.VERSION`; Jello keeps
running older plugins down to `MIN_SUPPORTED` when it can.

## Errors

A plugin that throws is turned off for the session, the error is logged with the plugin's id and what it was doing,
and the player gets a notification ("Plugin turned off: <name> had an error."; the details are on the Plugins page and in the log). The game keeps running. This
covers exceptions from:

- `onLoad`, `onEnable`, creating its modules;
- turning one of its modules on or off;
- an event listener (its module's or a subscribed object's);
- a HUD element (any method);
- a command;
- a Spotlight action.

Not covered: a plugin's own mixins and Fabric callbacks, threads it starts, and errors that are not exceptions (an
endless loop freezes the game). `OutOfMemoryError` and other JVM errors are not caught.

A failed plugin stays off until the next launch. The Plugins page shows it in red ("Failed to load", or "Turned off:
error" when it failed while running) with a red dot on the sidebar; "Show details" opens the error with Copy error,
Open log, Report to the author and Try again. Try again starts a plugin that failed while running again at once; one
that failed while loading gets its next try at the next start (Jello asks to close the game).

## On/off, Jello Legit and safe mode

- **On/off:** saved per plugin in `sigma5/config.json` under `"plugins"` → `"<id>"` → `"enabled"`. A new plugin is on;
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

- **`sigma5/plugins-state.json`**, written by Jello after it finds the plugins and whenever one starts, stops or fails
  (temp file and rename, only when something changed). It is not rewritten when the game closes, so afterwards it says
  how the last session left each plugin.

  ```json
  {"pluginApi": 1, "plugins": {"my-plugin": {"state": "failed", "error": "IllegalStateException: boom (while starting)"}}}
  ```

  `state` is `running`, `off` (turned off, safe mode, or not run in this mode), `failed` or `incompatible`. `error`
  (one line, at most 300 characters) is there only for `failed` and `incompatible`. The log has a "Plugin states for
  the launcher" line each time it changes.
- **The plugin API range** in Jello's own `fabric.mod.json`: `"custom": {"jello:pluginApi": {"version": 1,
  "minSupported": 1}}`, the same numbers as `JelloPluginApi.VERSION` and `MIN_SUPPORTED` (a test checks they match).
- **`-Djello.plugins.off=<id>,<id>`**: the listed plugins start off and are saved as off (`"enabled": false`, written to
  `config.json` at once), with no "New plugin is on" notice. The launcher passes it only for a profile that has no
  `config.json` yet, so a switch turned off before the first run holds. Ids that are not installed are logged and
  skipped. If a listed plugin already has an entry, the flag still sets it off.

## Where plugins show up

- **Jello Settings → Plugins**, between Visuals and About, only when a plugin is installed: each plugin's icon, name,
  version, author, what it adds and its state, with its switch. A click on a row opens the plugin's page: the full-access
  warning, its settings, what it adds, its links, its file and how long it took to start.
- **Click GUI:** a plugin's modules sit in Jello's categories with a small puzzle piece after the name; resting the
  pointer on one names the plugin.
- **Spotlight:** plugin modules and actions carry a chip with the plugin's name; each plugin has a "<name> settings"
  entry that opens its page.

## The example plugin

`src/examplePlugin` is a complete plugin: a Step Counter module (counts the blocks you walk, with a setting), a HUD
line, a `.steps` command, a Spotlight action ("Reset step counter"), three plugin settings ("Milestones in chat",
"Longest step", "Units"), an icon and a file in its data folder. It is Legit-safe.

- Build its jar: `./gradlew examplePluginJar` → `build/libs/plugins/jello-example-plugin-1.0.0.jar`.
- Run it in the dev client: `./gradlew runClient -PwithExamplePlugin`.
- Try the error handling: add `-Djello.examplePlugin.fail=load`, `=event` or `=command` to the game's JVM options.
  The plugin is turned off and reported; the game carries on.
- Capture scenarios: `tests/visual/scenarios/plugins*.txt` (see their headers); `plugins-launcher.txt` runs a fresh
  profile (`CAPTURE_FRESH_PROFILE=1`, no `config.json`) with `-Djello.plugins.off`.
