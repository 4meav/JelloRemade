Jello Launcher 6.0.0 beta 2 is the second Jello Launcher beta: your account's own skin, mod icons, a version menu, and switches for joining servers on other Minecraft versions.

This is a beta. Expect rough edges, and keep a backup of worlds you care about.

If you have beta 1 or beta 1.1, it finds this update by itself on the Beta channel and installs it after a restart. Jello client beta 2 needs this launcher: until the launcher is updated, it keeps the client you have, which works as before.

To install fresh, download `jello-launcher-6.0.0-beta.2-windows-x64.exe` below and run it. On first start it asks where to keep Jello (your user folder by default) and moves itself there. Sign in with the Microsoft account that owns Minecraft, then press Play.

The launcher is Windows only for now (64-bit). The launcher and the Jello client are released separately; the client has its own releases, tagged `client-v...`, and the launcher installs it when you press Play.

## What's new

- **Your account's skin**: Skins shows the Minecraft skin on your Microsoft account, and Wear puts a skin on the account, so other players see it on every server.
- **Join other versions**: "Built into Jello" on the Mods screen has two new switches, ViaFabricPlus and ViaFabric (which comes with ViaVersion and ViaBackwards). Both are off by default, and only one can be on: turning one on turns the other off.
- **Mod icons**: The "Built into Jello" rows show each mod's own icon, taken from the mod or its Modrinth page.
- **Version menu**: The "Jello 26.3" button at the top opens a list of Minecraft versions. 26.3 is the only one for now.
- **Clicks show at once**: Settings, notifications and the memory buttons change as soon as you click, without moving the mouse.
- **SmartScreen asks once**: The installed launcher removes Windows' "downloaded from the internet" mark from its own copy, so SmartScreen only asks about the file you downloaded.
- **Sign-in libraries**: The launcher now provides MinecraftAuth and two small libraries to the game, which Jello client beta 2 needs for Microsoft alts.

## Fixed

- The mouse pointer no longer stays a resize arrow after crossing the window edge.

## Known issues

There is no official Jello Orbit server yet. To try Orbit, run your own: the server's source and setup steps are in the `network` folder of this repository.

The launcher isn't signed yet, so Windows SmartScreen may say it doesn't recognise the downloaded file. Choose More info, then Run anyway.

"Open Jello when your computer starts" in Settings is saved but doesn't do anything yet.
