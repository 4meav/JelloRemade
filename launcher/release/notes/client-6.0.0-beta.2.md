Jello client 6.0.0 beta 2 is the second Jello 6 beta, a Minecraft client for Minecraft Java Edition 26.3.

This is a beta. Expect rough edges, and keep a backup of worlds you care about.

The easiest way to play is the Jello Launcher (its releases are tagged `launcher-v...`): it installs this client and its add-ons when you press Play. This client needs launcher beta 2 or newer; an older launcher keeps your current client until it is updated.

The client jar is a standard Fabric mod for Minecraft 26.3. To use it without the launcher, put `jello-6.0.0-beta.2.jar` in the mods folder of a Fabric install for 26.3, with Fabric API, on Java 25. Microsoft alts in Jello's alt manager then need MinecraftAuth and the two lenni0451 libraries on the game's classpath, listed under `libraries` in `compatible-mods.json`; everything else works without them. It has not been tested on macOS or Linux.

`jello-release.json` lists the jar with its SHA-256, the Minecraft version and the oldest launcher that can install it (6.0.0 beta 2). `compatible-mods.json` lists the add-ons below and the libraries.

## What's new in beta 2

- **The Jello 5 HUD**: The HUD, Click GUI, music player and spectrum keep the Jello 5 look in Jello and Jello Legit, whichever look you pick. The Jello 5.1 compass strip is back.
- **Compass markers**: Waypoints and party members show on the compass in a row under its labels, with how far away they are.
- **Legit modules stay in Legit**: 29 HUD modules made for strict servers, like CPS, FPS, Ping and Armor Status, are in Jello Legit only, so the Jello module list is shorter.
- **Join other Minecraft versions**: With ViaFabricPlus or ViaFabric switched on in the launcher, the Jello Portal on Jello Multiplayer picks the version you join with, and the server panel shows a version set for a single server. Jello Legit warns before you join a server whose rules ban version-changing mods.
- **ViaFabric as an add-on**: The other way to join servers on other Minecraft versions: ViaFabric with ViaVersion and ViaBackwards, under one switch on the launcher's Mods screen, off by default. Only one of ViaFabric and ViaFabricPlus can be on.
- **A smaller jar**: MinecraftAuth and its libraries are no longer packed inside the Jello jar; the launcher provides them.

## Fixed

- Every button on the "failed to connect" screen now matches Jello's look, not just Reconnect.

## Known issues

There is no official Jello Orbit server yet. To try Orbit, run your own: the server's source and setup steps are in the `network` folder of this repository.

Jello Studio exports video with ffmpeg, which isn't included; without it, Jello saves the frames as pictures.

Some servers don't allow version-changing mods. ViaFabric only translates packets, so on old servers movement follows 26.3's rules; ViaFabricPlus copies old versions more closely.

## Compatible add-ons

These mods are made by their own authors and are not part of Jello. Jello doesn't need any of them to run; they are add-ons it is known to work with. The launcher downloads each one, unmodified, from the address in `compatible-mods.json`, checks it against the SHA-256 listed there, and lets you switch most of them on or off per profile.

- **Sodium** 0.9.4 by JellySquid and contributors (CaffeineMC), PolyForm Shield 1.0.0: https://modrinth.com/mod/sodium
- **Lithium** 0.26.6 by JellySquid and 2No2Name (CaffeineMC), LGPL-3.0: https://modrinth.com/mod/lithium, source https://github.com/CaffeineMC/lithium/tree/mc26.3-0.26.6
- **FerriteCore** 9.0.0 by malte0811, MIT: https://modrinth.com/mod/ferrite-core
- **ImmediatelyFast** 1.17.1 by RK_01 (RaphiMC), LGPL-3.0: https://modrinth.com/mod/immediatelyfast, source https://github.com/RaphiMC/ImmediatelyFast/tree/v1.17.1
- **Baritone** 1.20.0 by cabaletta, LGPL-3.0: https://github.com/cabaletta/baritone, source https://github.com/cabaletta/baritone/tree/v1.20.0. Without it, Jello's pathing falls back to guide mode.
- **Continuity** 3.0.1 by PepperCode1, LGPL-3.0: https://modrinth.com/mod/continuity, source https://github.com/PepperCode1/Continuity/tree/fe34da420aa188c92a5d3e325b12742d56c88474
- **Entity Texture Features** 7.2.9 by Traben, LGPL-3.0: https://modrinth.com/mod/entitytexturefeatures, source https://github.com/Traben-0/Entity_Texture_Features/tree/v7.2.9
- **Nuit** 1.0.0 by FlashyReese, MIT: https://modrinth.com/mod/nuit
- **Nuit Interop** 1.0.0 by FlashyReese, MIT: https://modrinth.com/mod/nuit-interop
- **ViaFabricPlus** 5.1.4 by Florian Reuth (EnZaXD), RK_01 and the ViaVersion contributors, GPL-3.0: https://modrinth.com/mod/viafabricplus, source https://github.com/ViaVersion/ViaFabricPlus/tree/a6b1bf58699eba58f7fe41b44bc16c75c371ee50. It lets you join servers on other Minecraft versions and includes ViaVersion, ViaBackwards, ViaAprilFools and ViaLegacy. It is off by default: switch it on per profile in the launcher. Some servers don't allow version-changing mods.
- **ViaFabric** 0.4.22+203-26.x by creeper123123321, Florian Reuth (EnZaXD), kennytv, Kichura and the ViaVersion contributors, GPL-3.0: https://modrinth.com/mod/viafabric, source https://github.com/ViaVersion/ViaFabric. With **ViaVersion** 5.13.2 (https://modrinth.com/mod/viaversion, source https://github.com/ViaVersion/ViaVersion) and **ViaBackwards** 5.13.2 (https://modrinth.com/mod/viabackwards, source https://github.com/ViaVersion/ViaBackwards), both GPL-3.0. Off by default, and never on together with ViaFabricPlus. Some servers don't allow version-changing mods.

Jello does not redistribute these files: each download comes from its authors, and the LGPL-3.0 and GPL-3.0 mods' corresponding source is at the links above.
