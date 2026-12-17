<!-- Draft for the next client release. make-release.ps1 reads notes/client-<version>.md: rename this file to that,
     fill in the version and the rest of the notes (beta 1.1's intro can be reused), and delete this comment. -->

## What's new

- **ViaFabricPlus as an add-on**: The launcher can install ViaFabricPlus, to join servers on other Minecraft versions. It is off by default; switch it on per profile under "Built into Jello" on the launcher's Mods screen.
- **ViaFabric as an add-on**: The other way to join servers on other Minecraft versions: ViaFabric with ViaVersion and ViaBackwards, under one switch on the Mods screen, off by default. Only one of ViaFabric and ViaFabricPlus can be on: turning one on turns the other off. The Jello Portal version picker works with either.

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
