Jello Launcher 6.0.0 beta 2.3 is a small update to launcher beta 2.2 that fixes the Wardrobe.

This is a beta. Expect rough edges, and keep a backup of worlds you care about.

If you have beta 1, 1.1, 2, 2.1 or 2.2, it finds this update by itself on the Beta channel and installs it after a restart. Beta 1 may list it as "6.0 beta 2 3"; it is this version. The Jello client stays at 6.0.0 beta 2, which works with this launcher.

To install fresh, download `jello-launcher-6.0.0-beta.2.3-windows-x64.exe` below and run it. On first start it asks where to keep Jello (your user folder by default) and moves itself there. Sign in with the Microsoft account that owns Minecraft, then press Play.

The launcher is Windows only for now (64-bit). The launcher and the Jello client are released separately; the client has its own releases, tagged `client-v...`, and the launcher installs it when you press Play.

## What's fixed

- **Wardrobe**: The Wardrobe showed Jello's stand-in figure instead of the skin your Minecraft account wears. It now reads your account's skin itself, as the Skins screen does, and shows it as soon as it arrives. Until then, or when your account can't be reached, it shows the skin you wore last time it could.

## Known issues

An account that wears one of Minecraft's default skins (Steve, Alex and the others) still shows Jello's stand-in figure in the Wardrobe.

The launcher isn't signed yet, so Windows SmartScreen may say it doesn't recognise the downloaded file. Choose More info, then Run anyway. If Windows Defender flags the launcher, please report it as a false positive at https://www.microsoft.com/wdsi/filesubmission. If it removed your launcher, your Jello folder, worlds, accounts and settings are untouched: put this version in your Jello folder as `Jello.exe` and start it from there.

There is no official Jello Orbit server yet. To try Orbit, run your own: the server's source and setup steps are in the `network` folder of this repository.

"Open Jello when your computer starts" in Settings is saved but doesn't do anything yet.
