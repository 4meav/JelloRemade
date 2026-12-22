Jello Launcher 6.0.0 beta 5 brings Minecraft 26.4.1 beside 26.3, a launcher for Mac and Linux (Preview), and eight more languages.

This is a beta. Expect rough edges, and keep a backup of worlds you care about.

If you have beta 1 through 2.3, it finds this update by itself on the Beta channel and installs it after a restart. It comes out just before Jello client 6.0.0 beta 5, which needs it: until the launcher is updated, it keeps the client you have, which works as before.

To install fresh:

- **Windows** (64-bit): download `jello-launcher-6.0.0-beta.5-windows-x64.exe` below and run it. On first start it asks where to keep Jello (your user folder by default) and moves itself there.
- **Mac** (Preview, macOS 11 or newer, Apple silicon and Intel): download `jello-launcher-6.0.0-beta.5-macos-universal.dmg`, open it and start Jello. On first start it offers to move itself to Applications. The `.zip` holds the same app, for the launcher's own updates.
- **Linux** (Preview, 64-bit, glibc 2.31 or newer, such as Debian 11 or Ubuntu 20.04): download `jello-launcher-6.0.0-beta.5-linux-x86_64.AppImage`, make it executable and run it, or use the `.tar.gz`. On first start it offers to move itself into your Jello folder and add Jello to your apps menu.

Then sign in with the Microsoft account that owns Minecraft, and press Play.

The launcher and the Jello client are released separately; the client has its own releases, tagged `client-v...`, and the launcher installs it when you press Play.

## What's new

### Minecraft 26.4.1

- **Minecraft 26.4.1**: New profiles start on 26.4.1, where Jello client beta 5 runs. The profiles you have stay on 26.3 and keep Jello client beta 2, so nothing changes until you move them.
- **Version menu**: The version button at the top, and the version in Edit profile, list 26.4.1 (Latest) and 26.3 (Older).
- **Move a profile without losing worlds**: Picking 26.4.1 for a profile with worlds asks how. "Make a 26.4.1 copy" (recommended) leaves the original as it is. "Switch and keep a backup" backs up its worlds first. You can bring along your own mods, and Stop cancels the move while it runs.
- **A mods folder per version**: 26.4.1 profiles keep their mods in their own folder, so 26.3 mods never load in 26.4.1.
- **Add-ons not out yet**: In a 26.4.1 profile, the Mods screen shows Baritone, Continuity, ViaFabricPlus and ViaFabric as not out for 26.4.1 yet. Your switches stay as they are, so they come back once their authors release them.
- **Parties across versions**: Joining a party uses one of your profiles on the party's Minecraft version and never changes a profile's version. With none, the Party screen offers "Make a 26.4.1 profile for this party".
- **Versions in the profile list**: When your profiles are on different versions, each row shows its version. The list now scrolls.
- **Old world backups**: Settings › Storage › Old world backups lists the backups a version switch made. Review one, then Delete moves it to the Recycle Bin (the Trash on Mac and Linux).

### Profiles

- **No Addons profiles**: Edit profile › Client has Jello, Jello Legit and No Addons. Play passes the profile's mode to the game, so Jello's mode screen starts on it.
- **Graphics per profile**: Edit profile › Graphics picks Same as Jello Settings, Vulkan or OpenGL. It stays on each PC and isn't synced.

### Mac and Linux (Preview)

- **A launcher for Mac and Linux**: The same launcher, built for both, with a native-style window on a Mac. On Linux it works on X11 and Wayland.
- **Updates itself**: On Mac and Linux the launcher updates itself after a restart, as on Windows. Where it can't, a "Jello can't update itself here" row says why, with a Move button.
- **Sign-ins stay safe**: Sign-ins are saved encrypted, with the key kept in the Mac's Keychain or Linux's keyring, so they stay after the launcher closes. Remove Jello deletes the key.
- **Small things**: Times show in your local time, copy and paste work, and Play finds the Java that Minecraft's own Mac launcher installed.

### Languages

- **Eight more languages**: Deutsch, Español, Français, Português (Brasil), Polski, Русский, 简体中文 and 日本語. Pick one in Settings › General › Language, or with the language button on the first-start screen. Jello starts in your computer's language when it has it, and in English when it doesn't.
- **Drafts for now**: The translations are drafts that native speakers haven't reviewed yet, so the Language sheet marks them "Draft". Polish, Russian, Chinese and Japanese download a matching font (Inter, Noto Sans SC or Noto Sans JP) the first time you pick them, shared with the client; until it arrives, your computer's own font is used. "Help translate Jello" there opens the translator guide.

### Wardrobe

- **The game's own models**: The Wardrobe now draws the same wings, halos, hats and pets as the game, with new tiles. "Take it all off" and "Play an emote" are there too.

## Fixed

- The Fabric API cleanup compared versions as text, so it could keep 0.169.9 over 0.169.10 and delete the new one. It now compares them by number, and always keeps the one Play just installed.
- Settings › About said "Native app for Windows" on every system. It now names the system it runs on.
- A mod row's reason wrote "jello" and "minecraft" in lower case.

## Known issues

The Mac and Linux launchers are a Preview. They are built and tested automatically, but haven't been tried on a real Mac or Linux PC yet.

The Mac launcher isn't signed by Apple yet, so macOS says it can't check it the first time. Go to System Settings › Privacy & Security and choose Open Anyway, or on older macOS, right-click Jello and choose Open. The download stays in your Downloads folder after Jello moves to Applications; delete it yourself. Remove Jello may ask for permission to control Finder.

On Linux without a keyring (GNOME Keyring or KWallet), the key that protects your sign-ins is kept in a file that only you can read.

If you use Cloud sync, update the launcher on every PC: an older launcher can't play a profile you moved to 26.4.1.

In some languages, a few words may be cut off at small window sizes.

The launcher isn't signed yet, so Windows SmartScreen may say it doesn't recognise the downloaded file. Choose More info, then Run anyway. If Windows Defender flags the launcher, please report it as a false positive at https://www.microsoft.com/wdsi/filesubmission.

There is no official Jello Orbit server yet. To try Orbit, run your own: the server's source and setup steps are in the `network` folder of this repository.

An account that wears one of Minecraft's default skins (Steve, Alex and the others) still shows Jello's stand-in figure in the Wardrobe.

"Open Jello when your computer starts" in Settings is saved but doesn't do anything yet.
