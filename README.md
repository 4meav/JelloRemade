# Jello

Jello is a client for **Minecraft: Java Edition 26.3** on Fabric, with its own native launcher.

The client is a port of the Jello 5.1 client (from SigmaRebase) to modern Minecraft and the Fabric loader. The launcher is a new native Windows app written in Rust.

## What's here

| Folder | What it is |
|---|---|
| `src/` | The client mod (Java, Fabric Loom) |
| `launcher/` | The native launcher (Rust workspace) |
| `docs/` | Porting notes, hook and module maps, contract changes |
| `tests/visual/` | Reference screenshots used to compare the UI against the original |
| `libs/` | Local jars the build depends on |

### Client

- **Modules:** about 140, in eight groups: Combat, Movement, Player, Render, World, Item, Misc and GUI.
- **Interface:** the Jello main menu, Click GUI and HUD.
- **Cosmetics:** a wardrobe for capes, wings, hats and emotes.
- **Skins:** a skin library where you add a skin from a file or copy a player's skin, and switch between them.
- **Screenshots:** a screenshot manager. Uploading is optional and asks for confirmation the first time.
- **Bundled mods:** the jar includes these performance and visual mods, so they don't need installing separately:
  - Sodium
  - Lithium
  - FerriteCore
  - ImmediatelyFast
  - Continuity
  - Entity Texture Features
  - Nuit
- **Required separately:** Fabric API. The launcher installs it for you.

### Launcher (`launcher/`)

A small native app with no browser engine. It draws its interface on the GPU with winit, wgpu and glyphon.

| Crate | Job |
|---|---|
| `jello-ui` | The UI engine: glass panels with real blur, text, animations and the window frame |
| `jello-launcher` | The app and its screens |
| `jello-auth` | Microsoft account sign-in (device code flow, Xbox Live, XSTS, Minecraft services). Refresh tokens are kept in Windows Credential Manager. |
| `jello-game` | Installs Minecraft, Mojang's Java runtime, Fabric and Fabric API, then launches the game and reads its log |
| `jello-core` | Settings, profiles, run logs, skins, screenshots and the mod list |

Set `JELLO_HOME` to keep the launcher's data in a folder of your choice. Otherwise it uses `%APPDATA%\Jello`.

## Building

### Client

You need JDK 25.

```sh
export JAVA_HOME=/path/to/jdk-25
./gradlew build -x test
```

The mod jar is written to `build/libs/`.

### Launcher

You need a current stable Rust toolchain.

```sh
cd launcher
cargo build --release -p jello-launcher
```

`jello-launcher --snapshot home out.png` renders a screen to a PNG without opening a window.

## Status

Work in progress.

- The client builds and runs on Minecraft 26.3.
- The launcher's parts work on their own, and they're being wired together in the app.
- Microsoft sign-in in the launcher is waiting on Minecraft API approval for its app ID.
