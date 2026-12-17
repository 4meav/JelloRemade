Jello client 6.0.0 beta 1 is the first test release of Jello 6, a Minecraft client for Minecraft Java Edition 26.3.

This is a beta. Expect rough edges, and keep a backup of worlds you care about.

The easiest way to play is the Jello Launcher (its releases are tagged `launcher-v...`): it installs this client and its add-ons when you press Play. You don't need to download anything from this page.

The client jar is a standard Fabric mod for Minecraft 26.3. To use it without the launcher, put `jello-6.0.0-beta.1.jar` in the mods folder of a Fabric install for 26.3, with Fabric API, on Java 25. It has not been tested on macOS or Linux.

`jello-release.json` lists the jar with its SHA-256, the Minecraft version and the oldest launcher that can install it (6.0.0 beta 1). `compatible-mods.json` lists the add-ons below.

## What's new in Jello 6

- **A new look**: Menus, screens and HUD redrawn on a new engine; switch between the Jello 6 look and the classic Jello 5 look.
- **Jello Atlas**: A full-screen map with places, 3D relief and a route planner, plus MiniMap 2, a compass and markers in the world.
- **Jello Orbit**: Friends, parties and cosmetics other Jello players see, off until you join.
- **Jello Studio**: Press F8 to save the last seconds, trim them, add camera paths and titles, and export a video.
- **Spotlight finds more**: Tap Alt and type to find modules, settings, places, friends, replays, servers and quick answers.
- **Welcome to Jello 6**: A short first-start tour to pick your look; skip it any time.
- **Add-ons, not bundles**: Jello no longer ships other authors' mods. It lists the ones it works with, and the launcher downloads them from their authors' own pages.

## Known issues

Jello Orbit has no server running yet, so friends, parties, presence and messages won't connect.

Jello Studio exports video with ffmpeg, which isn't included; without it, Jello saves the frames as pictures.

## Compatible add-ons

These mods are made by their own authors and are not part of Jello. Jello doesn't need any of them to run; they are add-ons it is known to work with. The launcher downloads each one, unmodified, from the address in `compatible-mods.json`, checks it against the SHA-256 listed there, and lets you switch most of them off per profile.

- **Sodium** 0.9.4 by JellySquid and contributors (CaffeineMC), PolyForm Shield 1.0.0: https://modrinth.com/mod/sodium
- **Lithium** 0.26.6 by JellySquid and 2No2Name (CaffeineMC), LGPL-3.0: https://modrinth.com/mod/lithium, source https://github.com/CaffeineMC/lithium/tree/mc26.3-0.26.6
- **FerriteCore** 9.0.0 by malte0811, MIT: https://modrinth.com/mod/ferrite-core
- **ImmediatelyFast** 1.17.1 by RK_01 (RaphiMC), LGPL-3.0: https://modrinth.com/mod/immediatelyfast, source https://github.com/RaphiMC/ImmediatelyFast/tree/v1.17.1
- **Baritone** 1.20.0 by cabaletta, LGPL-3.0: https://github.com/cabaletta/baritone, source https://github.com/cabaletta/baritone/tree/v1.20.0. Without it, Jello's pathing falls back to guide mode.
- **Continuity** 3.0.1 by PepperCode1, LGPL-3.0: https://modrinth.com/mod/continuity, source https://github.com/PepperCode1/Continuity/tree/fe34da420aa188c92a5d3e325b12742d56c88474
- **Entity Texture Features** 7.2.9 by Traben, LGPL-3.0: https://modrinth.com/mod/entitytexturefeatures, source https://github.com/Traben-0/Entity_Texture_Features/tree/v7.2.9
- **Nuit** 1.0.0 by FlashyReese, MIT: https://modrinth.com/mod/nuit
- **Nuit Interop** 1.0.0 by FlashyReese, MIT: https://modrinth.com/mod/nuit-interop

Jello does not redistribute these files: each download comes from its authors, and the LGPL-3.0 mods' corresponding source is at the links above.
