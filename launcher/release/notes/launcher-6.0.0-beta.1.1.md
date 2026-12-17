Jello Launcher 6.0.0 beta 1.1 is a small update to the first Jello Launcher beta: private Jello Orbit servers and the Jello icon.

This is a beta. Expect rough edges, and keep a backup of worlds you care about.

If you have beta 1, it finds this update by itself on the Beta channel and installs it after a restart. Beta 1 may list it as "6.0 beta 1 1"; it is this version.

To install fresh, download `jello-launcher-6.0.0-beta.1.1-windows-x64.exe` below and run it. On first start it asks where to keep Jello (your user folder by default) and moves itself there. Sign in with the Microsoft account that owns Minecraft, then press Play.

The launcher is Windows only for now (64-bit). The launcher and the Jello client are released separately; the client has its own releases, tagged `client-v...`, and the launcher installs it when you press Play.

## What's new

- **Private Orbit servers**: Settings, Orbit, Server: add your own Jello Orbit server by its address, check that it answers, and switch between servers. You stay signed in to each one, and friends, parties and cloud sync follow the server you pick.
- **No server by default**: Orbit starts with no server until you add one. If an Orbit server is running on this PC, This PC is one click away.
- **Home-network servers**: Addresses must be https, except this PC and home-network or Tailscale addresses typed as numbers, which show a "not encrypted on your network" warning.
- **The Jello icon**: The launcher has its own icon in the taskbar, Alt+Tab, Explorer and shortcuts.

## Known issues

There is no official Jello Orbit server yet. To try Orbit, run your own: the server's source and setup steps are in the `network` folder of this repository.

The launcher isn't signed yet, so Windows SmartScreen may say it doesn't recognise the app. Choose More info, then Run anyway.

"Open Jello when your computer starts" in Settings is saved but doesn't do anything yet.
