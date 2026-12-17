Jello Launcher 6.0.0 beta 2.1 is a small update to launcher beta 2, to keep Windows Defender from mistaking the launcher for malware.

This is a beta. Expect rough edges, and keep a backup of worlds you care about.

If you have beta 1, 1.1 or 2, it finds this update by itself on the Beta channel and installs it after a restart. Beta 1 may list it as "6.0 beta 2 1"; it is this version. The Jello client stays at 6.0.0 beta 2, which works with this launcher.

To install fresh, download `jello-launcher-6.0.0-beta.2.1-windows-x64.exe` below and run it. On first start it asks where to keep Jello (your user folder by default) and moves itself there. Sign in with the Microsoft account that owns Minecraft, then press Play.

The launcher is Windows only for now (64-bit). The launcher and the Jello client are released separately; the client has its own releases, tagged `client-v...`, and the launcher installs it when you press Play.

## What's new

- **Fewer false alarms**: Windows Defender flagged launcher beta 1 and 1.1 as "Trojan:Win32/Bearfoos.B!ml", a guess its machine learning makes about unsigned apps, and could close the launcher and delete it. The launcher is not malware. This version names its maker (Meav Prod) and version in the file's details, includes a standard Windows manifest, and no longer removes Windows' "downloaded from the internet" mark from files, which antivirus watches for.
- **Installed copy**: The launcher still installs into your Jello folder as a fresh copy, so Windows doesn't ask about it again each time you start it from a shortcut. A launcher you keep in Downloads keeps the mark, and Windows may ask before each start.

## If Defender removed your launcher

Your Jello folder, worlds, accounts and settings are not touched when Defender removes the launcher; only `Jello.exe` in that folder goes. Download this version, put it in your Jello folder as `Jello.exe`, and start it from there. If Defender quarantined an older launcher, leave it in quarantine: this version replaces it.

## Known issues

The launcher isn't signed yet, so Windows SmartScreen may say it doesn't recognise the downloaded file. Choose More info, then Run anyway. Defender could still flag a future build; if it does, please report it as a false positive at https://www.microsoft.com/wdsi/filesubmission.

There is no official Jello Orbit server yet. To try Orbit, run your own: the server's source and setup steps are in the `network` folder of this repository.

"Open Jello when your computer starts" in Settings is saved but doesn't do anything yet.
