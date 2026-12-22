Jello Launcher 6.0.0 beta 5.2 is a small update to launcher beta 5.1. It adds Jello plugins to the Mods screen, starting with Seed Cracker.

This is a beta. Expect rough edges, and keep a backup of worlds you care about.

If you have an earlier launcher, it finds this update by itself on the Beta channel and installs it after a restart. The Jello client stays at 6.0.0 beta 5 for Minecraft 26.4.1 (and beta 2 for 26.3), which work with this launcher.

To install fresh:

- **Windows** (64-bit): download `jello-launcher-6.0.0-beta.5.2-windows-x64.exe` below and run it. On first start it asks where to keep Jello (your user folder by default) and moves itself there.
- **Mac** (Preview, macOS 11 or newer, Apple silicon and Intel): download `jello-launcher-6.0.0-beta.5.2-macos-universal.dmg`, open it and start Jello. The `.zip` holds the same app, for the launcher's own updates.
- **Linux** (Preview, 64-bit, glibc 2.31 or newer): download `jello-launcher-6.0.0-beta.5.2-linux-x86_64.AppImage`, make it executable and run it, or use the `.tar.gz`.

## What's new

- **Jello plugins in Mods**: Plugins made for Jello now show in the Mods screen under the built-in mods, with a blue Jello Plugin tag and a short line on what each one does. They are off until you switch them on, and each profile keeps its own choice.
- **Seed Cracker**: The first Jello plugin finds a server's world seed as you explore. It works with Minecraft 26.4.1; on other versions its row says it isn't out yet. Its source is at [4meav/SeedcrackerX](https://github.com/4meav/SeedcrackerX), a fork of SeedcrackerX under the MIT licence.
- **ViaFabricPlus and ViaFabric for 26.4.1**: These now show as ready in Mods for 26.4.1, together with Continuity. If you still see "Not out for 26.4.1 yet", press Refresh in Mods.

## How plugins are installed

When a plugin is switched on, Play downloads it from its own GitHub release and checks it against the size and SHA-256 the Jello data publishes before putting it in the profile's mods folder. Switching it off removes the copy the launcher put there at the next Play. A copy you added to the mods folder yourself is never removed.

## Known issues

- The "Jello Plugin" tag is in English in every language until it is translated.
- A plugin shows its own icon once it has been installed one time; before that it shows a puzzle tile.
- Launcher beta 5.1 and older don't show plugins. Update to this launcher to use Seed Cracker.
- Everything in the known issues of launcher beta 5 and 5.1 still applies.
