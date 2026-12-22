Jello Launcher 6.0.0 beta 5.1 is a small update to launcher beta 5. Lists and news it used to need a new launcher for now arrive by themselves.

This is a beta. Expect rough edges, and keep a backup of worlds you care about.

If you have an earlier launcher, it finds this update by itself on the Beta channel and installs it after a restart. The Jello client stays at 6.0.0 beta 5 for Minecraft 26.4.1 (and beta 2 for 26.3), which work with this launcher.

To install fresh:

- **Windows** (64-bit): download `jello-launcher-6.0.0-beta.5.1-windows-x64.exe` below and run it. On first start it asks where to keep Jello (your user folder by default) and moves itself there.
- **Mac** (Preview, macOS 11 or newer, Apple silicon and Intel): download `jello-launcher-6.0.0-beta.5.1-macos-universal.dmg`, open it and start Jello. The `.zip` holds the same app, for the launcher's own updates.
- **Linux** (Preview, 64-bit, glibc 2.31 or newer): download `jello-launcher-6.0.0-beta.5.1-linux-x86_64.AppImage`, make it executable and run it, or use the `.tar.gz`.

## What's new

- **Lists that update by themselves**: Which add-ons work with each Minecraft version, the Home "What's new" card, and short notices now come from the Jello data, a small release of lists on this page (tagged `data`). The launcher reads it each time it starts and on Check now, so a newly released add-on can show up without a new launcher or client.
- **Refresh in Mods**: The Mods screen has a Refresh button. When the add-on list changes, a line says what is new, and new add-ons are tagged New until you look again.
- **Jello data in Settings**: Settings › Updates shows each part of the Jello data and when it last changed. Check now checks the launcher, the client and the Jello data together.
- **New Minecraft versions without a new launcher**: The version menu lists every Minecraft version that has a Jello client release this launcher can install.
- **Stop switch for bad releases**: If a launcher or client version turns out broken, it can be pulled. A pulled version is never installed or offered, and a profile already on a pulled client goes back to the version before it the next time you press Play. A banner on Home says why.
- **Languages download when you pick them**: Only English is inside the launcher now; the other languages download from the Jello data when you pick one (about 0.1 MB each) and then work offline. On a computer set to another language, the first start downloads it in the background. The launcher is about 0.5 MB smaller.

## How it stays safe

The Jello data is text and lists only, never code. Every file is checked against the size and SHA-256 its index publishes before it is used, and comes only from this repository's releases. If a part can't be fetched or doesn't match, the launcher keeps the last good copy, or what is built in.

## Known issues

- The 45 new sentences of this update are in English in every language until they are translated.
- Offline on first start, the launcher shows English until it has been online once.
- Everything in the known issues of launcher beta 5 still applies.
