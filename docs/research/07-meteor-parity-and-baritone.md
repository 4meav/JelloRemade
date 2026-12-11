# 07 — Meteor parity target + Baritone/Waypoints integration

Researched 2026-12-11. Every fact below was read from a primary source: a shallow clone, the GitHub API, a release asset listing or a maven metadata file. No code was copied, and the descriptions are paraphrased.

| Source | Revision read |
|---|---|
| Meteor Client, <https://github.com/MeteorDevelopment/meteor-client> | `master` @ `746758c` (2026-12-09, "Fix module subscription leak / crashes (#6824)") |
| Baritone, <https://github.com/cabaletta/baritone> | branch `26.3` @ `5bb372e` (2026-11-22). Release `v1.20.0` |
| Meteor's Baritone fork, <https://github.com/MeteorDevelopment/baritone> | branch `26.3` @ `1cdb177` ("Meteor changes", 2026-10-17) |
| Fabric Loader resolver, <https://github.com/FabricMC/fabric-loader> | `master`: `ModPrioSorter`, `ModSolver`, `ModLoadCondition`, `ModCandidateImpl` |
| Sigma | `SigmaRebase-upstream/src/main/java/com/mentalfrostbyte/jello/` (the same export doc 03 used) |

**Licences (short version)**
- **Meteor is GPL-3.0.** Copying any of its code, or even its hand-written Baritone setting descriptions, would make the client GPL-3.0. Use it as a behaviour reference only and re-implement.
- **Baritone is LGPL-3.0.** The README badge says "LGPL-3.0 with anime exception", and the repo also carries the joke image `LICENSE-Part-2.jpg` ("No anime"). That image is not operative licence text, but flag it for a legal read.
  - Calling `baritone.api` from our own code does **not** pull our code under the LGPL.
  - Bundling an **unmodified** Baritone jar is allowed if we meet the obligations in §C.5.1.
  - Modifying Baritone means publishing the modified Baritone source under the LGPL.

---

## A. Meteor Client feature catalog

### A.0 Version and Minecraft support

| Item | Value | Source |
|---|---|---|
| Version scheme | `<mc>-<build>`. `build.gradle.kts` sets `version = "${minecraft}-$build_number"` | [build.gradle.kts](https://github.com/MeteorDevelopment/meteor-client/blob/master/build.gradle.kts) |
| Current public build | **26.3 – #55**. The site's download button reads "Meteor Client [26.3 - #55]" | <https://meteorclient.com/>, <https://meteorclient.com/api/stats> |
| Toolchain on master | MC **26.3**, Java 25, Fabric Loader 0.19.5, Fabric API 0.162.0+26.3, Loom 1.18-SNAPSHOT, Sodium mc26.3-0.9.3, Iris 1.11.7+26.3 | [libs.versions.toml](https://github.com/MeteorDevelopment/meteor-client/blob/master/gradle/libs.versions.toml) |
| Baritone dependency | `meteordevelopment:baritone:26.1-SNAPSHOT`, **compileOnly** (not bundled). The API is stable enough that they compile against the 26.1 API while running on 26.3 | same file |
| **26.x support** | 26.1.2, 26.2 and 26.3 have builds (stats API: 26.1.2 = 42 builds, 26.2 = 35, 26.3 = 55). **No 26.4 build.** PR [#6874 "Add Minecraft 26.4 support"](https://github.com/MeteorDevelopment/meteor-client/pull/6874) is open (opened 2026-12-10; Loader 0.20.1, FAPI 0.169.3+26.4, Loom 1.19). An earlier attempt, [#6871](https://github.com/MeteorDevelopment/meteor-client/pull/6871), was closed | GitHub |
| Baritone shipping | "Baritone is no longer included with Meteor" ([FAQ](https://meteorclient.com/faq)). The site offers a separate download of Meteor's fork, "Baritone [26.3]" (`/api/downloadBaritone`) | meteorclient.com |
| License | GPL-3.0 | repo |

### A.1 Modules — 169 registered

Counts are from `Modules.java` `init*()`:

| Category | Registered | Notes |
|---|---|---|
| Combat | 29 | `AntiAnchor.java` also exists but is **not registered** (dead file) |
| Player | 31 | |
| Movement | 31 | |
| Render | 38 | |
| World | 24 | `Excavator` and `InfinityMiner` are added **only if `BaritoneUtils.IS_AVAILABLE`** |
| Misc | 16 | |

Default keys: GUI = Right Shift, command bar = `.`.

**Combat (29)**
| Module | What it does |
|---|---|
| AnchorAura | Places and detonates respawn anchors on targets |
| AntiAnvil | Blocks falling anvils aimed at you |
| AntiBed | Places string so beds can't be put on you |
| ArrowDodge | Sidesteps incoming arrows |
| AttributeSwap | Swaps to a chosen hotbar slot on attack |
| AutoAnvil | Drops anvils on players to break helmets |
| AutoArmor | Equips the best armor |
| AutoCity | Mines blocks next to an enemy's feet |
| AutoEXP | Repairs gear with XP bottles in PvP |
| AutoLog | Disconnects when conditions trigger (health, entities…) |
| AutoTotem | Keeps a totem in the offhand |
| AutoTrap | Boxes targets in |
| AutoWeapon | Selects the best hotbar weapon |
| AutoWeb | Places cobwebs on targets |
| BedAura | Places and explodes beds (Nether/End) |
| BowAimbot | Aims the bow |
| BowSpam | Rapid-fires bows and crossbows |
| Burrow | Clips you into a block |
| Criticals | Forces crits |
| CrystalAura | Places and attacks end crystals |
| Hitboxes | Enlarges entity hitboxes |
| HoleFiller | Fills safe holes |
| KillAura | Attacks entities in range, with filters and a pause-Baritone option |
| Offhand | Holds a chosen item in the offhand |
| Quiver | Shoots tipped arrows at yourself |
| SelfAnvil | Anvils yourself to block your hole |
| SelfTrap | Blocks above your head |
| SelfWeb | Webs yourself |
| Surround | Surrounds you with blocks against crystals |

**Player (31)**
| Module | What it does |
|---|---|
| AirPlace | Places blocks in mid-air at the crosshair |
| AntiAFK | Performs actions to avoid AFK kicks |
| AntiHunger | Reduces hunger use |
| AutoClicker | Clicks automatically |
| AutoEat | Eats when hungry or low on health; can pause Baritone |
| AutoFish | Fishes |
| AutoGap | Eats golden or enchanted golden apples |
| AutoMend | Rotates mending items through the offhand |
| AutoReplenish | Refills hotbar and offhand stacks |
| AutoRespawn | Respawns |
| AutoTool | Switches to the best tool |
| BreakDelay | Changes the block-break delay |
| ChestSwap | Swaps chestplate ↔ elytra |
| EXPThrower | Throws XP bottles |
| FakePlayer | Client-side dummy player for testing |
| FastUse | Faster item use |
| GhostHand | Opens containers through walls |
| InstantRebreak | Re-breaks at the same position instantly |
| LiquidInteract | Lets you target liquids |
| MiddleClickExtra | Middle-click actions (pearl, XP, add friend…) |
| Multitask | Use items and attack at once |
| NameProtect | Hides names and skins |
| NoInteract | Blocks chosen interactions |
| NoMiningTrace | Mines through entities |
| NoRotate | Ignores server rotation packets |
| NoStatusEffects | Suppresses selected effects |
| Portals | GUIs work inside nether portals |
| PotionSaver | Freezes potion timers while standing still |
| Reach | Extends reach |
| Rotation | Locks or changes yaw and pitch |
| SpeedMine | Faster mining |

**Movement (31)**
| Module | What it does |
|---|---|
| AirJump | Jump in the air |
| Anchor | Pulls you into holes |
| AntiVoid | Saves you from the void |
| AutoJump | Jumps automatically |
| AutoWalk | Walks forward; its "smart" mode walks via the path manager |
| AutoWasp | Follows a target in a straight line |
| Blink | Withholds movement packets |
| ClickTP | Teleports to the clicked block |
| ElytraBoost | Firework-like boost |
| ElytraFly | Elytra control; modes Vanilla, Packet, Pitch40, Bounce |
| EntityControl | Rides without a saddle |
| FastClimb | Climbs faster |
| Flight | Flies |
| GUIMove | Move while a GUI is open |
| HighJump | Jumps higher |
| Jesus | Walks on liquids and powder snow; syncs Baritone's walk-on-water and walk-on-lava assumptions |
| LongJump | Jumps further |
| NoFall | Prevents fall damage; syncs Baritone's `maxFallHeightNoWater` |
| NoSlow | No item-use slowdown |
| Parkour | Jumps at block edges |
| ReverseStep | Falls down steps faster |
| SafeWalk | Won't walk off edges |
| Scaffold | Places blocks under you |
| Slippy | Changes block friction |
| Sneak | Sneaks for you |
| Speed | Speed; modes Vanilla, Strafe |
| Spider | Climbs walls |
| Sprint | Sprints automatically |
| Step | Steps up full blocks; sets Baritone `assumeStep` |
| TridentBoost | Riptide boost |
| Velocity | Cancels knockback and pushes |

**Render (38)**
| Module | What it does |
|---|---|
| BetterTab | Tab-list improvements |
| BetterTooltips | Rich tooltips: shulker, echest, map and food previews |
| BlockESP | Highlights chosen blocks through walls |
| BlockSelection | Custom block outline |
| Blur | Blurs behind GUIs |
| BossStack | Stacks boss bars |
| Breadcrumbs | Trail of where you walked |
| BreakIndicators | Shows block-break progress |
| CameraTweaks | Third-person camera tweaks |
| Chams | Entity render tweaks |
| CityESP | Shows blocks you can city |
| ESP | Entities through walls |
| EntityOwner | Shows a pet's owner |
| FreeLook | Free camera rotation in third person |
| Freecam | Detached camera; has a "click-to-path" option |
| Fullbright | Removes darkness |
| HandView | Hand and item render tweaks |
| HoleESP | Shows safe holes |
| ItemHighlight | Highlights items in GUIs |
| ItemPhysics | Dropped items lie flat |
| LightOverlay | Shows mob-spawnable blocks |
| LogoutSpots | Box where players logged out |
| Marker | Renders shapes (cuboid, sphere) |
| Nametags | Custom nametags for players, items and entities |
| NoRender | Disables overlays and effects |
| PopChams | Ghost where a totem popped |
| StorageESP | Storage blocks through walls |
| TimeChanger | Client time |
| Tracers | Lines to entities |
| Trail | Particle trail |
| Trajectories | Predicts projectile paths |
| TunnelESP | Highlights 1×2 tunnels |
| VoidESP | Holes in the bedrock floor |
| WallHack | Translucent blocks |
| WaypointsModule (`waypoints`) | Renders waypoints; waypoint list GUI with Goto and TP buttons; death positions |
| WeatherChanger | Client weather |
| Xray | Renders only chosen blocks |
| Zoom | Zoom |

**World (24)**
| Module | What it does |
|---|---|
| Ambience | Recolours sky and fog |
| AutoBreed | Breeds animals |
| AutoBrewer | Brews potions |
| AutoMount | Mounts entities |
| AutoNametag | Nametags entities |
| AutoShearer | Shears sheep |
| AutoSign | Writes signs |
| AutoSmelter | Uses furnaces |
| BuildHeight | Interact at the build limit |
| Collisions | Adds collision boxes to chosen blocks or areas |
| EChestFarmer | Farms obsidian from ender chests |
| EndermanLook | Looks at or away from endermen |
| Excavator † | Clears a selection via Baritone |
| Flamethrower | Ignites mobs |
| HighwayBuilder | Builds highways |
| InfinityMiner † | Mines with Baritone; repairs with mending |
| LiquidFiller | Fills liquid sources |
| NoGhostBlocks | Prevents ghost blocks |
| Nuker | Breaks blocks around you |
| PacketMine | Packet-based mining |
| SpawnProofer | Spawn-proofs dark areas |
| StashFinder | Logs chunks containing storage; has a Goto button |
| Timer | Game speed |
| VeinMiner | Mines connected blocks |

† Registered only when Baritone is present.

**Misc (16)**
| Module | What it does |
|---|---|
| AntiPacketKick | Survives oversized packets |
| AutoReconnect | Reconnects |
| BetterBeacons | Pick any beacon effect |
| BetterChat | Chat improvements: timestamps, anti-spam, custom heads including a `[Baritone]` head |
| BookBot | Writes books (default mode Random UTF-8 — see B.8) |
| DiscordPresence | Discord rich presence |
| InventoryTweaks | Sort, steal, dump, anti-drop… |
| MessageAura | Messages players entering render range |
| Notebot | Plays note blocks |
| Notifier | Chat notifications: totem pops, visual range, pearls, joins and leaves |
| PacketCanceller | Cancels chosen packets |
| PacketLogger | Logs packets |
| ServerSpoof | Spoofs brand, resource pack and channels |
| SoundBlocker | Mutes chosen sounds |
| Spam | Spams chat |
| Swarm | Controls several Meteor instances from one host |

### A.2 Non-module systems

The table lists what Meteor has; our target is parity or better.

| System | Meteor details (source paths are under `meteorclient/`) |
|---|---|
| **GUI and themes** | One theme, `MeteorGuiTheme` (`gui/GuiThemes` registers only it). Tabs, in order: **Modules, Config, GUI, HUD, Friends, Macros, Profiles**, plus a **path-manager tab** titled with `PathManagers.get().getName()` (= "Baritone"), added only when it has settings (`gui/tabs/Tabs.java`). Settings widgets include block, item, entity-type, enchantment, potion, particle, sound, storage-block, packet, color and font pickers (`gui/screens/settings/*`). Modules carry `keybind`, `toggleOnBindRelease`, `chatFeedback`, `favorite`, plus hidden-modules and alias search |
| **HUD editor** | `HudEditorScreen`: drag and snap (`snapping-range`), alignment anchors, `AddHudElementScreen`, `HudElementPresetsScreen`. Global settings: custom-font, hide-in-menus, text-scale, text-colors, border, snapping-range, bind |
| **HUD elements (15)** | active-modules, armor, combat (target info), compass, hole, inventory, item (count), keyboard (pressed keys), lag-notifier, map, **text** (Starscript), module-infos, player-model, player-radar, potion-timers |
| **Text HUD presets** | FPS, TPS, Ping, Speed, Game mode, Durability, Position, Opposite Position, Looking at (± position), Breaking progress, Server, Weather, Biome, World time, Real time, Rotation, Module enabled (± info), Watermark, **"Baritone: {baritone.process_name}"** (`systems/hud/elements/MeteorTextHud.java`) |
| **Starscript** placeholders (`utils/misc/MeteorStarscript.java`) | `mc_version, fps, ping, time, cps`<br>`meteor.{name,version,modules,active_modules,is_module_active(),get_module_info(),get_module_setting(),prefix}`<br>**`baritone.{is_pathing,distance_to_goal,process,process_name,eta,prefix}`** — present only when Baritone is available<br>`camera.{pos,opposite_dim_pos,yaw,pitch,direction}`<br>`player.{health,absorption,hunger,saturation,speed,speed_all,breaking_progress,biome,dimension,opposite_dimension,gamemode,pos,opposite_dim_pos,yaw,pitch,direction,hand,offhand,hand_or_offhand,get_item(),count_items(),xp.{level,progress,total},has_potion_effect(),get_potion_effect(),get_stat()}`<br>`crosshair_target.{type,value}`<br>`server.{tps,time,weather,player_count,difficulty}`<br>Item, block and entity value maps carry name, id, count, durability and pos |
| **Commands** (39; prefix `.`; Brigadier) | `bind <module>` · `binds` · `commands`(help) · `damage <amount>` · `disconnect [reason]` · `dismount` · `drop hand\|offhand\|hotbar\|inventory\|all\|armor\|<item> [amount]` · `enchant one\|all_possible\|clear\|remove …` · `ender-chest` · `fake-player add\|remove\|clear\|list` · `fov <fov>` · `friends add\|remove\|list` · `gamemode <mode>` · `give <item> [n]` · `hclip <blocks>` · `help [command]` · `input <key> <ticks>\|clear\|list\|remove` · `inventory <player>` · `locate <structure>\|cancel` (stronghold triangulation; follows eyes via Baritone) · `macro <macro>\|clear` · `modules` · `name-history <player>` · `nbt add\|set\|remove\|get\|copy\|count` · `notebot play\|preview\|record\|status\|pause\|resume\|stop\|randomsong` · `peek` · `profiles load\|save\|delete <profile>` · `reload` · `reset settings <module>\|all\|gui\|bind\|hud` · `rotation set\|add <yaw> <pitch>` · `save-map [scale]` · `say <msg>` · `server info\|plugins\|tps` · `settings <module> <setting> [value]`, `settings hud\|config …` · `spectate <player>\|reset` · `swarm …` (`goto <x> <z>`, `follow <player>`, `mine <block>`, `infinity-miner`, `toggle`, `scatter`, `stop`, `exec`) · `toggle <module>\|all on\|off` · `vclip <blocks>` · `wasp <player>\|reset` · **`waypoint list\|get <wp>\|add [pos] <name>\|delete <wp>\|toggle <wp>`** |
| **Friends** | Name + UUID + cached head texture. Friend colour in Config. Modules use ignore-friends. Add via `.friends` or middle-click |
| **Macros** | name, `messages` (chat lines or commands), keybind |
| **Profiles** | name; `loadOnJoin` (server list); toggles for which systems a profile saves: hud, macros, modules, waypoints |
| **Waypoints** (`systems/waypoints`, `modules/render/WaypointsModule`) | **Fields:**<br>• `name`<br>• `icon` (built-in: square, circle, triangle, star, diamond, skull; user PNGs from `meteor-client/waypoints/icons/`)<br>• `color`, `visible`, `max-visible-distance`, `scale`<br>• `location` (BlockPos), `dimension` (Overworld, Nether, End), `opposite-dimension` (also show in the paired dimension)<br>• `action-when-near` (Disabled, Hide, Delete) and its distance<br>**Storage:** one NBT file per world, `waypoints/<world>.nbt`<br>**Rendering:** 2D projected icon, name and distance (Render2D, nametag projection), text-render distance, fade distance<br>**Death waypoints:** created when `DeathScreen` opens. Named "Death <time>", skull icon, placed at the death position +2 Y, auto-deleted within 4 blocks, keeps up to `max-death-positions`, optional chat message<br>**Dimension handling:** `getPos()` converts Overworld ↔ Nether by ÷8/×8 using Java integer `/`. That truncates toward zero, an off-by-one for negative coordinates; we use `Math.floorDiv`. The End never converts<br>**GUI:** list with visible toggle, Edit, **Goto** (stops any path, then `PathManagers.get().moveTo(wp.getPos())`), **TP** for operators (`/execute in <dim> run tp`), and Create |
| **Accounts** | Microsoft, Cracked, TheAltening, Session (token); account info screen; status on the title screen |
| **Proxies** | SOCKS4/SOCKS5 with user and password; enabled flag; bulk import screen |
| **Notifications** | No central notification centre: chat feedback with a module prefix, plus `MeteorToast`. The **Notifier** module covers totem pops, visual range, pearls, join/leave, notification delay and simple mode |
| **Config** | custom-font/font, rainbow-speed, title-screen credits and splashes, custom window title, friend-color, sync list-setting widths, accounts and proxies buttons and status, hidden-modules, module-search-count, search aliases, **prefix (`.`)**, chat-feedback, delete-chat-feedback, rotation-hold, use-team-color |
| **Keybinds** | `Keybind` = key or mouse button + modifier set (Ctrl, Shift, Alt, Super), with toggle-on-release. Recent fixes: Caps Lock and Num Lock no longer count as modifiers (#6850); left Ctrl and Shift now do (#6851) |
| **Baritone integration** | See §C.4 |

---

## B. Gap matrix: Meteor → Sigma

The Sigma class column is relative to `module/impl/`. "Action" says whether to port Sigma's module, port and extend it, or build new.

- **Complexity (Cx):** S = under a day; M = needs a new render primitive or mixin; L = a subsystem.
- **Priority:**
  - **P0** = day-one utility parity core.
  - **P1** = second wave.
  - **P2** = later, mostly PvP/anarchy or niche.

### B.1 Combat
| Meteor | Sigma equivalent | Action | Cx | Prio |
|---|---|---|---|---|
| AnchorAura | none | new build | M | P2 |
| AntiAnvil | none | new build | S | P2 |
| AntiBed | none | new build | S | P2 |
| ArrowDodge | none | new build | M | P2 |
| AttributeSwap | none | new build | S | P2 |
| AutoAnvil | none | new build | M | P2 |
| AutoArmor | `item/AutoArmor` | port Sigma's | S | P1 |
| AutoCity | none | new build | M | P2 |
| AutoEXP | none | new build | S | P1 |
| AutoLog | `combat/AutoLog` | port + extend (health, totem and entity triggers) | S | P1 |
| **AutoTotem** | `item/AutoTotem` | port + extend (strict/smart modes, health threshold) | S | **P0** |
| AutoTrap | none | new build | M | P2 |
| AutoWeapon | none (`item/AutoTools` is tools only) | new build | S | P1 |
| AutoWeb | none | new build | S | P2 |
| BedAura | none | new build | L | P2 |
| BowAimbot | `combat/BowAimbot` | port Sigma's | S | P2 |
| BowSpam | `combat/FastBow` (partial) | port + extend (crossbows) | S | P2 |
| Burrow | none | new build | M | P2 |
| Criticals | `combat/Criticals` (keep Packet/NoGround modes only) | port Sigma's | S | P1 |
| CrystalAura | none | new build | L | P2 |
| Hitboxes | none | new build | S | P2 |
| HoleFiller | none | new build | S | P2 |
| KillAura | `combat/KillAura` (+`NewAura`, `Teams`, `AntiBot` as target filters) | port + extend (entity filters, pause-Baritone) | M | P1 |
| Offhand | none (`item/AutoTotem` covers part) | new build | S | P1 |
| Quiver | none | new build | S | P2 |
| SelfAnvil | none | new build | S | P2 |
| SelfTrap | none | new build | S | P2 |
| SelfWeb | none | new build | S | P2 |
| Surround | none | new build | M | P2 |

### B.2 Player
| Meteor | Sigma equivalent | Action | Cx | Prio |
|---|---|---|---|---|
| AirPlace | none | new build | S | P2 |
| AntiAFK | none (`misc/GameIdler` only lowers FPS) | new build | S | P1 |
| AntiHunger | none | new build | S | P2 |
| AutoClicker | `combat/AutoClicker` | port Sigma's | S | P1 |
| **AutoEat** | `item/AutoGapple`, `item/AutoSoup` (partial) | new build (food scoring, pause-Baritone) | M | **P0** |
| AutoFish | none | new build | S | P1 |
| AutoGap | `item/AutoGapple` | port + extend | S | P1 |
| AutoMend | none | new build | S | P2 |
| **AutoReplenish** | none | new build | S | **P0** |
| AutoRespawn | `player/AutoRespawn` | port Sigma's | S | P1 |
| **AutoTool** | `item/AutoTools` | port + extend (silk/fortune preference, anti-break) | S | **P0** |
| BreakDelay | none | new build | S | P2 |
| ChestSwap | none | new build | S | P1 |
| EXPThrower | none | new build | S | P2 |
| FakePlayer | none | new build | S | P2 |
| FastUse | `world/FastPlace` + `player/FastEat` | port + extend | S | P2 |
| GhostHand | none | new build | S | P2 |
| InstantRebreak | none | new build | S | P2 |
| LiquidInteract | none | new build | S | P2 |
| MiddleClickExtra | none | new build (pearl, XP, add friend, **add waypoint**) | S | P1 |
| Multitask | none | new build | S | P2 |
| NameProtect | `render/NameProtect` (+`render/Streaming`) | port + extend (skins) | S | P1 |
| NoInteract | none | new build | S | P2 |
| NoMiningTrace | none | new build | S | P2 |
| NoRotate | `player/NoViewReset` | port Sigma's | S | P2 |
| NoStatusEffects | `misc/AntiLevitation` + `render/AntiBlind` | port + extend | S | P1 |
| Portals | `misc/PortalGui` (unregistered in Sigma) | port Sigma's | S | P1 |
| PotionSaver | none | new build | S | P2 |
| Reach | `combat/InteractRange` | port Sigma's | S | P2 |
| Rotation | none | new build | S | P2 |
| SpeedMine | `world/FastBreak` | port + extend | S | P1 |

### B.3 Movement
| Meteor | Sigma equivalent | Action | Cx | Prio |
|---|---|---|---|---|
| AirJump | none | new build | S | P2 |
| Anchor | none | new build | S | P2 |
| AntiVoid | `player/AntiVoid` | port Sigma's | S | P2 |
| AutoJump | none | new build | S | P2 |
| **AutoWalk** | `player/AutoWalk` | port + extend ("smart" mode through our PathingService) | S | **P0** |
| AutoWasp | none | new build | M | P2 |
| Blink | `player/Blink` | port Sigma's | S | P2 |
| ClickTP | `movement/ClickTP` (Basic mode) | port Sigma's | S | P2 |
| ElytraBoost | none | new build | S | P2 |
| **ElytraFly** | `movement/ElytraFly` | port + extend (Vanilla, Packet, Pitch40 and Bounce-style modes, auto take-off, durability guard) | L | **P0** |
| EntityControl | `movement/EntitySpeed` (partial) | port + extend | S | P2 |
| FastClimb | `movement/FastLadder` | port Sigma's | S | P2 |
| Flight | `movement/Fly` (Vanilla/Creative modes only) | port Sigma's | S | P1 |
| GUIMove | `player/InvMove` | port Sigma's | S | P1 |
| HighJump | `movement/HighJump` (Vanilla) | port Sigma's | S | P2 |
| Jesus | `movement/Jesus` | port + extend (sync Baritone `assumeWalkOnWater`/`Lava`) | S | P2 |
| LongJump | `movement/LongJump` | port Sigma's | S | P2 |
| NoFall | `player/NoFall` (+`item/AutoMLG` as a water-bucket mode) | port + extend (sync Baritone `maxFallHeightNoWater`) | S | P1 |
| NoSlow | `movement/NoSlow` | port Sigma's | S | P1 |
| Parkour | `player/Parkour` | port Sigma's | S | P2 |
| ReverseStep | none | new build | S | P2 |
| SafeWalk | `movement/SafeWalk` | port Sigma's | S | P1 |
| Scaffold | `movement/BlockFly` | port + extend | M | P2 |
| Slippy | none | new build | S | P2 |
| Sneak | `player/Sneak` | port Sigma's | S | P2 |
| Speed | `movement/Speed` (Vanilla, Strafe only) | port Sigma's | M | P2 |
| Spider | `movement/Spider` | port Sigma's | S | P2 |
| **Sprint** | `player/AutoSprint` | port + extend (omni, keep sprint) | S | **P0** |
| Step | `movement/Step` | port + extend (Baritone `assumeStep`) | S | P1 |
| TridentBoost | none | new build | S | P2 |
| Velocity | `combat/AntiKnockback` (Basic mode) | port Sigma's | S | P1 |

### B.4 Render
| Meteor | Sigma equivalent | Action | Cx | Prio |
|---|---|---|---|---|
| BetterTab | none | new build | S | P1 |
| **BetterTooltips** | `gui/jello/ShulkerInfo` (partial) | port + extend (shulker, echest, map, food, beehive and banner previews) | M | **P0** |
| BlockESP | `render/Search` | port + extend | M | P1 |
| BlockSelection | none | new build | S | P2 |
| Blur | none (Jello ClickGUI already blurs) | new build, reusing the Jello blur pass | S | P1 |
| BossStack | `render/NoServerInfo` (partial) | new build | S | P2 |
| Breadcrumbs | `render/Breadcrumbs` | port Sigma's | S | P1 |
| BreakIndicators | none | new build | S | P2 |
| CameraTweaks | `render/CameraNoClip` | port + extend | S | P1 |
| Chams | none | new build | M | P2 |
| CityESP | none | new build | S | P2 |
| **ESP** | `render/jello/ESP` (Shadow, Sims) + `render/classic/ESP` (Box, 2D) | port + extend (outline/glow, entity filters) | M | **P0** |
| EntityOwner | none | new build | S | P2 |
| **FreeLook** | none | new build | S | **P0** |
| **Freecam** | `render/Freecam` | port + extend (click-to-path via Baritone) | M | **P0** |
| **Fullbright** | `render/Fullbright` | port Sigma's | S | **P0** |
| HandView | none | new build | S | P2 |
| HoleESP | none | new build | S | P2 |
| ItemHighlight | none | new build | S | P2 |
| ItemPhysics | `render/ItemPhysics` | port Sigma's | S | P2 |
| LightOverlay | none | new build | S | P1 |
| LogoutSpots | `render/jello/Waypoints` "Unspawn Positions" setting (partial) | port + extend (logout box + auto waypoint) | S | P1 |
| Marker | none | new build | M | P2 |
| **Nametags** | `render/jello/NameTags` | port + extend (items, enchants, health, ping, entity types) | M | **P0** |
| **NoRender** | `render/AntiBlind`, `NoHurtCam`, `LowFire`, `FPSBooster`, `NoServerInfo` | port + extend (merge into one) | M | **P0** |
| PopChams | none | new build | S | P2 |
| **StorageESP** | `render/ChestESP` (Box and Outline modes) | port + extend (all storage types, tracers, fill) | S | **P0** |
| TimeChanger | `world/Weather` (time part) | port Sigma's | S | P2 |
| Tracers | `render/Tracers` | port Sigma's | S | P1 |
| Trail | none | new build | S | P2 |
| Trajectories | `render/Projectiles` | port Sigma's | M | P1 |
| TunnelESP | none | new build | M | P2 |
| VoidESP | none | new build | S | P2 |
| WallHack | none | new build | M | P2 |
| **WaypointsModule** | `render/jello/Waypoints` + `gui/impl/jello/ingame/MapsScreen` + `managers/WaypointsManager` | port + extend (dimension field, icons, death waypoints, Baritone Goto; see §D) | L | **P0** |
| WeatherChanger | `world/Weather` | port Sigma's | S | P2 |
| Xray | `render/XRay` | port + extend (Sodium/Iris compatibility) | M | P1 |
| **Zoom** | none | new build | S | **P0** |

### B.5 World
| Meteor | Sigma equivalent | Action | Cx | Prio |
|---|---|---|---|---|
| Ambience | none | new build | S | P2 |
| AutoBreed | none | new build | S | P2 |
| AutoBrewer | none | new build | M | P2 |
| AutoMount | none | new build | S | P2 |
| AutoNametag | none | new build | S | P2 |
| AutoShearer | none | new build | S | P2 |
| AutoSign | none | new build | S | P2 |
| AutoSmelter | none | new build | M | P2 |
| BuildHeight | none | new build | S | P2 |
| Collisions | `world/AntiCactus` (partial) | port + extend | S | P2 |
| EChestFarmer | none | new build | S | P2 |
| EndermanLook | none | new build | S | P2 |
| Excavator † | none | new build (Baritone selection + `clearArea`) | M | P1 |
| Flamethrower | none | new build | S | P2 |
| HighwayBuilder | none | new build | L | P2 |
| InfinityMiner † | none | new build (Baritone `MineProcess`) | M | P1 |
| LiquidFiller | none | new build | S | P2 |
| NoGhostBlocks | none | new build | S | P2 |
| Nuker | `world/Nuker` | port + extend (filters, flatten; sphere-only default) | M | P2 |
| PacketMine | none | new build | M | P2 |
| SpawnProofer | none | new build | S | P2 |
| StashFinder | none (`world/NewChunks` is different) | new build (each hit becomes a waypoint with a Goto button) | M | P1 |
| Timer | `world/Timer` | port Sigma's | S | P2 |
| VeinMiner | none | new build | S | P2 |

### B.6 Misc
| Meteor | Sigma equivalent | Action | Cx | Prio |
|---|---|---|---|---|
| AntiPacketKick | none | new build | S | P2 |
| **AutoReconnect** | `misc/AutoReconnect` | port Sigma's | S | **P0** |
| BetterBeacons | none | new build | S | P2 |
| BetterChat | `misc/ChatCleaner` (partial) | port + extend (timestamps, anti-spam, coordinate links → add waypoint) | M | P1 |
| BookBot | none | new build — **File mode only** (see B.8) | S | P2 |
| DiscordPresence | none | new build | S | P1 |
| InventoryTweaks | `item/ChestStealer`, `item/InvManager` | port + extend (sort, steal, dump, anti-drop) | M | P1 |
| MessageAura | none | **excluded (abusive: unsolicited DMs)** | – | – |
| Notebot | `misc/NoteblockPlayer` | port + extend | M | P2 |
| Notifier | none (Jello alerts are the output channel) | new build | S | P1 |
| PacketCanceller | none | new build (dev tool) | S | P2 |
| PacketLogger | `misc/PacketDumper` | port Sigma's | S | P2 |
| ServerSpoof | `misc/FakeForge` | port + extend | S | P2 |
| SoundBlocker | none | new build | S | P2 |
| Spam | `misc/Spammer` | **excluded (abusive: chat spam)** | – | – |
| Swarm | none | new build (own accounts only) | L | P2 |

### B.7 Systems gap

| Meteor system | Sigma equivalent | Action | Prio |
|---|---|---|---|
| Module GUI (tabs, settings widgets) | Jello ClickGUI (`gui/impl/jello`) + Classic ClickGUI | **keep Sigma's look**; add Meteor-grade widgets: block, item and entity pickers, search | P0 |
| HUD editor + 15 elements | Sigma HUD modules: ActiveMods, Coords, Compass, InfoHUD, KeyStrokes, MiniMap, RearView, ShulkerInfo | port the Sigma HUD as elements + new drag/snap editor; add armor, inventory, potion-timers, player-radar, text (placeholders) | P0 |
| Starscript-like placeholders | none | new: our own tiny template engine (Starscript is Meteor's library — check its licence or write our own) | P1 |
| Commands (39) | Sigma command system (doc 03 §5) | port + extend: add waypoint, friends, macro, profiles, toggle, settings, bind, `b <baritone cmd>` | P0 |
| Friends | none | new | P0 |
| Macros | none | new | P1 |
| Profiles | Sigma `ConfigScreen` (profiles) | port + extend (load-on-join per server) | P0 |
| Waypoints | `WaypointsManager` (name, x, z, color, y default 64; **no dimension**) + MapsScreen world map | port + extend (§D) | P0 |
| Accounts | Jello Alt Manager (`gui/impl/jello/altmanager`) | port + extend (Microsoft device-code, session) | P1 |
| Proxies | none | new | P2 |
| Notifications | Jello alerts (`gui/base/alerts`) | **keep Sigma's**; route Baritone, Notifier and waypoint events into them | P0 |
| Keybinds | Sigma `KeyboardScreen` (virtual keyboard binder) | keep + add modifiers, mouse buttons, toggle-on-release | P0 |
| Baritone tab + PathManagers | none | new (§C–D) | P0 |

**Sigma-only features worth keeping** (Sigma's identity):
- **Look and navigation:** Jello ClickGUI (blur, animated category panels), Jello and Classic TabGUI, Jello ActiveMods array list, Jello main menu (parallax), Jello Alt Manager, **Spotlight** search dialog (`SpotlightScreen`), Keyboard bind screen.
- **Music:** Music Player (`MusicPlayer`) and MusicParticles audio visualiser.
- **Maps:** the Maps screen (chunk-coloured world map with waypoint panels; `MapsScreen` + `MapPanel` + `WaypointPanel`) — the natural home for our waypoint manager.
- **HUD and visuals:** MiniMap, Fortnite-style Compass, InfoHUD, KeyStrokes, RearView mirror, BrainFreeze snow, ShulkerInfo, Cape, DVDSimulator.
- **Extras:** Snake and Bird mini-games, Changelog and Credits screens, Jello alerts.
- **Utility modules Meteor lacks:** `misc/GameIdler` (low FPS when unfocused), `misc/PacketEssentials` (drops junk cosmetic packets), `world/NewChunks` (P2), `world/AntiVanish` (P2), `player/FlagDetector` (P2), `combat/HitSounds`, `item/AutoMLG` (as a NoFall mode), `player/XCarry` (P2).

### B.8 Excluded or dropped

Each item is excluded (abusive), excluded only in part, or dropped (not abusive, just not worth porting).

| Item | Status | Reason |
|---|---|---|
| Sigma `world/ServerCrasher` | **excluded (abusive)** | Its stated purpose is crashing servers |
| Sigma `misc/Spammer`, `misc/Jargon`; Meteor `Spam`, `MessageAura` | **excluded (abusive)** | Chat spam or unsolicited messages to other players |
| Meteor `BookBot` **Random** mode (default `Random`, `RandomType.Utf8`) | **excluded (abusive)**; the File mode is fine | Oversized random-UTF-8 books are the classic book/chunk-ban vector against other players |
| Sigma `misc/ChatFilter` | drop | Its stated purpose is evading server chat filters |
| Sigma `world/Disabler` (14 modes), FakeLag, `combat/InfiniteAura`, `combat/Regen` (1.8), `misc/PortalGodMode`, `misc/StaffRepealer`, anticheat-specific Fly/Speed modes | drop | Anticheat-specific or dead on 26.x; not utility |
| Sigma `world/Auto32k` | drop | Exploit patched since 1.13 |

---

## C. Baritone

### C.1 Availability for 26.x (Fabric)

| MC | Mojang release | Official cabaletta build | Meteor fork (`meteordevelopment:baritone`) | Status |
|---|---|---|---|---|
| 26.1 | 2026-03-24 | **v1.18.0** (published 2026-08-31) | `26.1-SNAPSHOT` (updated 2026-04-23) | supported |
| 26.2 | 2026-06-16 | **v1.19.0** (published 2026-08-31) | `26.2` and `26.2-SNAPSHOT` (2026-08-13) | supported |
| **26.3** | 2026-09-15 | **[v1.20.0](https://github.com/cabaletta/baritone/releases/tag/v1.20.0)**, 2026-09-23 ("For Minecraft 26.3. Forge/Fabric/NeoForge supported"); branch `26.3` @ 5bb372e | `26.3-SNAPSHOT` (2026-10-17) | **supported — latest** |
| **26.4** | 2026-12-08 | **none.** No `26.4` branch exists | none | **Not supported yet** |

**26.4 tracking:**
- **Baritone:** PR [cabaletta/baritone#5199 "26.4"](https://github.com/cabaletta/baritone/pull/5199), opened 2026-12-11 by a community contributor. It targets `26.3`, asks for a new `26.4` branch, and is +48/−60 lines (fluid API changes).
  - Its jars are on the contributor's fork ([MMZaini/baritone v1.21.0](https://github.com/MMZaini/baritone/releases/tag/v1.21.0)). They are **unofficial and not signed by leijurv — do not ship them**.
- **Meteor:** its 26.4 port is still an open PR ([#6874](https://github.com/MeteorDevelopment/meteor-client/pull/6874)).

**Historical lag after a Mojang release:**
- Official 26.3 build: 8 days.
- Meteor's 26.1 fork snapshot: about a month.
- Official 26.1 and 26.2 releases: months.

Official releases are GPG-signed by leijurv (key 44A3EA646EADAC6A) with `checksums.txt`, and the build is reproducible via Docker ([SETUP.md](https://github.com/cabaletta/baritone/blob/26.3/SETUP.md)).

**Implication for the version decision (the other agent's question):**
- **Target 26.3** if Baritone must work on day one.
- **If we target 26.4**, ship with the no-Baritone fallback (§D.2 (7)). The nested-jar design in §D.2 then lights Baritone up automatically once an official 26.4 build exists.

### C.2 How a client mod should depend on it

**Release artifacts** (v1.20.0; per SETUP.md):

| Jar | Size | Use |
|---|---|---|
| `baritone-api-fabric-1.20.0.jar` | 4.8 MB | **Use this.** A full Fabric mod: `id: "baritone"`, `depends: fabricloader >=0.19.5, minecraft ~26.3`. `baritone.api.*` is left unobfuscated; internals are ProGuard-obfuscated |
| `baritone-standalone-fabric-*.jar` | 4.7 MB | Fully obfuscated — **other mods cannot call the API**. Never depend on or bundle it |
| `baritone-unoptimized-fabric-*.jar` | 5.1 MB | Unobfuscated debug build |
| `baritone-api-1.20.0.jar` (no loader) | 0.6 MB | Launchwrapper/tweaker variant; not for Fabric |

**Maven:**
- **cabaletta publishes no official Maven artifact.**
- The usable Maven is Meteor's fork: `meteordevelopment:baritone:26.3-SNAPSHOT` at `https://maven.meteordev.org/snapshots` ([metadata](https://maven.meteordev.org/snapshots/meteordevelopment/baritone/maven-metadata.xml)), with a `sources` jar.
  - It is a fork: mod id **`baritone-meteor`**, `chatControl` defaults to `false`, ProGuard keeps every class name, and a mixin plugin turns its own mixins off when a mod named `baritone` is loaded ([commit 1cdb177](https://github.com/MeteorDevelopment/baritone/commit/1cdb177f19)).
- JitPack: the branch's `jitpack.yml` pins JDK 17, but 26.x needs Java 25, so don't rely on it.

**Recommended Gradle setup** (our own wording):
- Vendor the official jar into an in-repo flat maven, e.g. `libs/maven/baritone/baritone-api-fabric/1.20.0/`. CI checks its SHA-256 against the release's `checksums.txt`.
- Declare `compileOnly("baritone:baritone-api-fabric:1.20.0")`. On 26.x, Loom does not remap, so Meteor also uses plain `compileOnly`.
- For one-click Goto, also declare `include("baritone:baritone-api-fabric:1.20.0")` (§D.2).
- Compiling against Meteor's snapshot also works because the API package is identical. Pin a timestamped snapshot if you do.

**fabric.mod.json:**
- `"suggests": { "baritone": ">=1.20.0" }`. Use `suggests`, not `depends` (a hard dependency crashes the game when Baritone is absent) and not `recommends` (which warns).
- `"conflicts": { "baritone-meteor": "*" }`. This only produces a warning; the reason is in §D.2.

**Runtime detection and isolation:**
- `FabricLoader.getInstance().isModLoaded("baritone")`, **or** a `Class.forName("baritone.api.BaritoneAPI")` probe, which is Meteor's approach and also covers the `baritone-meteor` id.
- Keep every `baritone.*` import inside one package (e.g. `…integration.baritone`) that is class-loaded only after the probe passes. Never reference Baritone types from always-loaded classes.
- Gate any mixins that target Baritone classes with an `IMixinConfigPlugin`. Meteor checks both `baritone` and `baritone-meteor` in `MixinPlugin.java`.

### C.3 API surface for a GUI

Everything below is in the `baritone.api` package (unofficial use of other packages is unsupported per the README). Javadocs: <https://baritone.leijurv.com/>.

**Entry points**
| Call | Notes |
|---|---|
| `BaritoneAPI.getProvider().getPrimaryBaritone()` → `IBaritone` | The one to use. The provider also has `getAllBaritones`, `getBaritoneForPlayer`, `createBaritone`, `getWorldScanner`, `getCommandSystem`, `getSchematicSystem` |
| `IBaritone` getters | `getPathingBehavior`, `getCustomGoalProcess`, `getMineProcess`, `getFollowProcess`, `getExploreProcess`, `getFarmProcess`, `getBuilderProcess`, `getGetToBlockProcess`, **`getElytraProcess`**, `getPathingControlManager`, `getInputOverrideHandler`, `getPlayerContext`, `getWorldProvider`, `getGameEventHandler`, `getSelectionManager`, `getCommandManager`, `getLookBehavior`, `openClick()` |

**Processes**
| Process | Methods |
|---|---|
| `ICustomGoalProcess` | `setGoal(Goal)`, `path()`, `setGoalAndPath(Goal)`, `getGoal()`, `mostRecentGoal()` |
| `IMineProcess` | `mine(int qty, BlockOptionalMeta...)`, `mine(int, BlockOptionalMetaLookup)`, `mine(Block...)`, `mineByName(int, String...)`, `cancel()`. `qty` = items wanted; 0 = forever |
| `IFollowProcess` | `follow(Predicate<Entity>)`, `pickup(Predicate<ItemStack>)`, `following()`, `currentFilter()`, `cancel()` |
| `IExploreProcess` | `explore(int x, int z)`, `applyJsonFilter(Path, boolean invert)` |
| `IFarmProcess` | `farm()`, `farm(int range)`, `farm(int range, BlockPos center)` |
| `IGetToBlockProcess` | `getToBlock(Block)`, `getToBlock(BlockOptionalMeta)`, `blacklistClosest()` |
| `IBuilderProcess` | `build(String, ISchematic, Vec3i)`, `build(String, File, Vec3i)`, `build(String file, BlockPos)` (relative to `schematics/`), `buildOpenSchematic()`, **`buildOpenLitematic(int)`** (needs Litematica), `pause()`, `resume()`, `isPaused()`, `clearArea(BlockPos, BlockPos)`, `getApproxPlaceable()`, `getMinLayer()`, `getMaxLayer()`. Formats: `schematic` (MCEdit), `schem` (Sponge), `litematic` |
| **`IElytraProcess`** (present on 26.3) | `pathTo(BlockPos)`, `pathTo(Goal)` (GoalXZ or GoalBlock only), `getPath()`, `currentDestination()`, `resetState()`, `repackChunks()`, `isLoaded()` (always `true` on 26.3 — the pathfinder is pure Java), `isSafeToCancel()`. States: LOCATE_JUMP, PAUSE, GET_TO_JUMP, START_FLYING, FLYING, LANDING. Works in the **Nether**, and in the **Overworld/End above build limit** when `elytraAllowAboveBuildLimit` is on (default `true`; long trips over `elytraLongDistanceThreshold`=500). Gated by `elytraTermsAccepted` |
| `IBaritoneProcess` (custom) | `isActive`, `onTick(calcFailed, isSafeToCancel) → PathingCommand`, `isTemporary`, `onLostControl`, `priority`, `displayName0`. `PathingCommandType`: SET_GOAL_AND_PATH, **REQUEST_PAUSE**, CANCEL_AND_SET_GOAL, REVALIDATE_GOAL_AND_PATH, FORCE_REVALIDATE_GOAL_AND_PATH, DEFER, SET_GOAL_AND_PAUSE |

**Goals** (`pathing.goals`)
| Goal | Meaning |
|---|---|
| `GoalBlock(x,y,z)` | Feet exactly there |
| `GoalGetToBlock(pos)` | Adjacent to the block (Manhattan distance ≤ 1); what Meteor's waypoint Goto uses |
| `GoalNear(pos, r)` | Euclidean distance ≤ r |
| `GoalTwoBlocks` | Feet or head in the block |
| `GoalXZ(x,z)` | Column, any Y |
| `GoalYLevel(y)` | |
| `GoalAxis` | |
| `GoalRunAway(dist, from…)` | |
| `GoalStrictDirection(origin, dir)` | |
| `GoalInverted(g)` | |
| `GoalComposite(g…)` | Any of several goals |

Key point: **GoalBlock, GoalGetToBlock, GoalNear and GoalTwoBlocks implement `IGoalRenderPos`.** With `simplifyUnloadedYCoord` (default `true`), `PathingBehavior.createPathfinder` silently swaps them for a `GoalXZ` while the target column is in an unloaded chunk. So long trips need no special handling.

**Status and pathing**
- `IPathingBehavior`:
  - State: `isPathing()`, `hasPath()`, `getGoal()`
  - Estimates: `estimatedTicksToGoal() : Optional<Double>`, `ticksRemainingInSegment([includeCurrent])`
  - Path access: `getPath() : Optional<IPath>`, `getCurrent()` / `getNext() : IPathExecutor` (`getPath()`, `getPosition()` = index into the path), `getInProgress() : Optional<IPathFinder>` (best path so far, for "calculating" previews)
  - Cancelling: `cancelEverything()`, `forceCancel()`
- `IPath`: `positions() : List<BetterBlockPos>`, `movements()`, `length()`, `getSrc()`/`getDest()`, `ticksRemainingFrom(i)`, `getNumNodesConsidered()`.
- `IPathingControlManager`: `registerProcess(IBaritoneProcess)`, `mostRecentInControl() : Optional<IBaritoneProcess>` (its `displayName0()` gives the status text), `mostRecentCommand()`.

**Pause, resume and cancel**
- No public pause API. Register a temporary `IBaritoneProcess` whose `isActive()` returns your paused flag and whose `onTick` returns `REQUEST_PAUSE`. The built-in `#pause` command and Meteor both work this way.
- Cancel: `getPathingBehavior().cancelEverything()`, or `forceCancel()` when stuck.
- The builder has its own `pause()`/`resume()`.

**Events**
- Register with `getGameEventHandler().registerEventListener(new AbstractGameEventListener(){…})`. Every method on that interface has a default.
- `onPathEvent(PathEvent)`: CALC_STARTED, CALC_FINISHED_NOW_EXECUTING, **CALC_FAILED**, NEXT_SEGMENT_CALC_STARTED, NEXT_SEGMENT_CALC_FINISHED, CONTINUING_ONTO_PLANNED_NEXT, SPLICING_ONTO_NEXT_EARLY, **AT_GOAL**, PATH_FINISHED_NEXT_STILL_CALCULATING, **NEXT_CALC_FAILED**, DISCARD_NEXT, **CANCELED**.
- Also `onTick`, `onRenderPass`, `onWorldEvent`, `onPlayerDeath`, `onBlockChange`, `onChunkEvent`, `onSendChatMessage`, and others.

**Settings** (`BaritoneAPI.getSettings()`)
- `allSettings : List<Setting<?>>`, `byLowerName : Map<String, Setting<?>>`, `settingTypes`.
- `Setting<T>`: public `value`, `defaultValue`, `get()`, `getName()`, `getValueClass()`, `getType()`, `reset()`, `isJavaOnly()`.
- `SettingsUtil`:
  - Load and save: `readAndApply(settings, "settings.txt")`, `save(settings)` (writes only modified settings to `baritone/settings.txt`)
  - Diffing: `modifiedSettings(settings)`
  - Conversion: `settingToString`, `settingValueToString`, `settingDefaultToString`, `settingTypeToString`, `parseAndApply(settings, name, valueString)`, `getParser(type)`
  - Misc: `maybeCensor(coord)`
- **The 26.3 branch has 254 settings.** Value types: 142 Boolean, 44 Integer, 19 Double, 12 Color, 10 Long, 8 Float, 7 `List<Block>`, 2 String, 2 `Map<Block,List<Block>>`, 1 each of `List<Item>`, `List<String>`, Vec3i, Rotation, Mirror. Three are `@JavaOnly` function-valued: `logger`, `notifier`, `toaster`.
- Topic groups (our grouping, counted from the source):

| Group | # | Examples |
|---|---|---|
| Movement permissions & assumptions | 63 | allowBreak, allowPlace, allowParkour, allowSprint, assumeStep, assumeWalkOnWater, maxFallHeightNoWater, acceptableThrowawayItems, blocksToAvoid, blocksToDisallowBreaking, freeLook, antiCheatCompatibility, enterPortal, disconnectOnArrival |
| Pathfinding cost / A* / timeouts | 37 | costHeuristic, blockPlacementPenalty, primaryTimeoutMS, failureTimeoutMS, movementTimeoutTicks, simplifyUnloadedYCoord, cancelOnGoalInvalidation, mobAvoidance* |
| Render & colours | 32 | renderPath, renderGoal, renderGoalXZBeacon, fadePath, renderCachedChunks, color* |
| Builder / schematics | 31 | buildInLayers, buildIgnoreExisting, buildSubstitutes, mapArtMode, schematicOrientation*, buildSchematicRotation/Mirror |
| Elytra | 28 | elytraTermsAccepted, elytraAutoJump, elytraConserveFireworks, elytraMinimumDurability, elytraAllowAboveBuildLimit, elytraNetherSeed, elytraPredictTerrain |
| Chat, logging & notifications | 21 | chatControl, chatControlAnyway, prefixControl, prefix (`#`), echoCommands, useMessageTag, logger, toaster, notifier, desktopNotifications, notificationOn* |
| Mining | 21 | legitMine, minY/maxYLevelWhileMining, allowOnlyExposedOres, preferSilkTouch, mineScanDroppedItems, itemSaver |
| Explore / farm / follow | 13 | exploreMaintainY, replantCrops, farmWaitForGrowth, followRadius, followOffset* |
| Cache & waypoints | 8 | chunkCaching, doDeathWaypoints, doBedWaypoints, cachedChunksExpirySeconds |

Full reference: <https://baritone.leijurv.com/baritone/api/Settings.html> and [Settings.java on branch 26.3](https://github.com/cabaletta/baritone/blob/26.3/src/api/java/baritone/api/Settings.java).

**Commands**
- `getCommandManager().execute("goto 100 64 200")` returns a boolean; there is also `tabComplete(prefix) : Stream<String>`.
- The built-ins in `command/defaults` include: axis, blacklist, build, click, come, elytra, eta, explore, explorefilter, farm, find, follow, forcecancel, gc, goal, goto, help, invert, litematica, mine, path, pause/resume/cancel, pickup, proc, reloadall, render, repack, saveall, schematica, sel, set, surface, thisway, tunnel, version, wp.
- Prefer direct API calls; use `execute` only for a "raw console" box in the GUI.

**Selections and schematics**
- `ISelectionManager`: `addSelection(pos1,pos2)`, `getSelections()`, `getOnlySelection()`, `removeAllSelections()`, `expand/contract/shift(sel, dir, n)`.
- `ISchematicSystem`: `getRegistry()`, `getByFile(File)`, `getFileExtensions()`.
- Schematic transforms: Fill, Walls, Shell, Replace, Mask (Sphere/Cylinder).

**World data**
- `getWorldProvider().getCurrentWorld()` → `IWorldData`:
  - `getCachedWorld().getLocationsOf("nether_portal", max, x, z, r)`. Baritone's cache tracks NETHER_PORTAL, END_PORTAL, ender chests, etc., so it can answer from **unloaded but cached** chunks.
  - `getWaypoints()`, an `IWaypointCollection` tagged HOME, DEATH, BED or USER (auto-filled by `doDeathWaypoints`/`doBedWaypoints`).

**Silencing Baritone's chat and rendering**
| Goal | Setting |
|---|---|
| No raw-chat interception | `chatControl=false`. cabaletta defaults it to **true**, so with chat control on, Baritone treats a chat message like "goto 1 2" as a command |
| No `#` prefix commands | `prefixControl=false`; or keep it and change `prefix` |
| Don't echo ran commands | `echoCommands=false` |
| Redirect Baritone's own output | Replace `settings.logger.value`, a `Consumer<Component>` (also `toaster`, `notifier`). These are `@JavaOnly`, so they are never saved and must be set on every launch |
| Draw paths ourselves | `renderPath=false`, `renderGoal=false`, `renderSelectionBoxes=false`; keep `renderCachedChunks=false` |

### C.4 How Meteor (and others) wrap Baritone — patterns to learn, not copy

**Meteor** (all under `meteorclient/`):

| Area | What Meteor does |
|---|---|
| **`pathing/PathManagers`** | At `@PreInit` it picks the path manager in this order:<br>1. `meteordevelopment.voyager.PathManager` — Meteor's own GPL pathfinder, [voyager](https://github.com/MeteorDevelopment/voyager), dormant since 2023-10<br>2. `BaritonePathManager`, if the class `baritone.api.BaritoneAPI` exists<br>3. `NopPathManager`, which does nothing<br>It sets `BaritoneUtils.IS_AVAILABLE` and logs the choice |
| **`IPathManager` contract** | `getName`, `isPathing`, `pause`/`resume`/`stop`, `moveTo(pos, ignoreY)` (GoalXZ when ignoreY, otherwise GoalGetToBlock), `moveInDirection(yaw)` (a custom Goal that re-targets a point 100 blocks ahead every 20 ticks; drives AutoWalk's "smart" mode), `mine(Block…)`, `follow(Predicate)`, `getTargetYaw/Pitch` (so rotation-sensitive code reads Baritone's intended look), `getSettings()` |
| **Pause** | A registered temporary process. Its `isActive` is the paused flag; `onTick` clears forced keys and returns REQUEST_PAUSE; priority 0; display name "Meteor Client" |
| **Settings tab** (`BaritoneSettings` + `gui/tabs/builtin/PathManagerTab`) | • Reflects over every non-static `Settings` field and wraps each `Settings.Setting` in a Meteor setting, grouped **by type**: Checkboxes, Numbers, Whole Numbers, Strings, Colors, Block Lists, Item Lists<br>• Changes are written straight to `setting.value`<br>• Sliders default to max 10 (a small override map sets `pathCutoffFactor` = 1.0)<br>• **Skipped types:** Map, Vec3i, Rotation, Mirror, `List<String>`<br>• Descriptions are a hand-written name→text map, because Baritone's javadoc is not present at runtime<br>• A filter box sits on top; `SettingsUtil.save` runs on close<br>• The tab only appears if the manager exposes settings |
| **Module couplings** | Jesus, Step and NoFall push Baritone `assume*` / `maxFallHeightNoWater` while enabled and restore them on disable. KillAura, BowAimbot, AutoEat and AutoGap have a "pause-baritone" option. Freecam has click-to-path, and a mixin on `ComeCommand` makes `#come` target the freecam position. StashFinder, Swarm and Locate call goto/follow/mine. Excavator and InfinityMiner exist only with Baritone. BetterChat swaps the `[Baritone]` prefix for an icon head. Starscript has `baritone.*` and a "Baritone" text-HUD preset |
| **Waypoints** | Goto = `stop()` then `moveTo(wp.getPos())`. Cross-dimension is handled only by the ÷8/×8 conversion — **there is no portal routing**. The Goto button is shown even with NopPathManager, where it silently does nothing. There is no path HUD beyond the Starscript text, and no own path renderer (Baritone's is used) |

**Other projects:**
- BaritoneGUI ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/baritonegui)) — per its listing, a settings panel generated at runtime by reflecting over all Settings, plus favourites for goto targets.
- Baritone Bot ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/baritone-bot)) — tabbed GUI whose buttons just send `#…` chat commands. That is fragile; avoid.
- [Jonsman47/baritone-gui](https://github.com/Jonsman47/baritone-gui) — full settings GUI with Waypoints and Settings categories, but for 1.19.4.
- Impact historically embedded Baritone (README: "used in Impact since 4.4").

**Lessons we adopt:**
1. Program against our own small `PathingService` interface, with Baritone and fallback implementations.
2. Call the API, never chat strings.
3. Group settings **by topic**, not by Java type.
4. Cover *all* 254 settings, using a `SettingsUtil` string editor for the odd types.
5. Generate descriptions at build time from Baritone's own javadoc in the sources jar. That text is LGPL, so attribute it, and do not reuse Meteor's map.
6. Hide or relabel Baritone actions when it is absent, instead of shipping dead buttons.

### C.5 Licence notes

#### C.5.1 Bundling unmodified Baritone (LGPL-3.0)

Under LGPL-3.0 §4 ("Combined Works"; <https://www.gnu.org/licenses/lgpl-3.0.html>), every copy we ship must have:
1. A **prominent notice** that Baritone is used and is LGPL-3.0, with copies of the **GPL-3.0 and LGPL-3.0 texts**. Put them in the jar's `META-INF/licenses/` and on the download page.
2. If we show copyright notices at runtime (credits screen), Baritone's notice among them.
3. Under §4(d)(1), the library must be replaceable by the user. A separate nested jar is replaceable: Fabric prefers a `baritone` jar the user drops into `mods/` (§D.2). Do **not** shade or relocate it into our classes.
4. **Corresponding Source for the conveyed Baritone object code.** Publish the exact tag's source archive next to each release (e.g. `baritone-1.20.0-sources.zip` from tag v1.20.0), not only a link. The jar is ProGuard-processed; the reproducible Docker build in SETUP.md is part of "how to rebuild".
5. **Keep the jar unmodified.** Changing even its `fabric.mod.json` makes it a modified library whose source we must publish.

#### C.5.2 Meteor (GPL-3.0)

Read only. Any code ported from it would force GPL-3.0 on the whole client, so re-implement every idea above independently.

---

## D. Proposed screens: Baritone + Waypoints (Sigma Jello style)

**Architecture (ours):**
- `PathingService` interface, with two implementations: `BaritonePathing` (loaded only after the probe) and `GuidePathing` (the fallback, §D.2 (7)).
- `GotoSession` state machine: Idle → Planning → Pathing ⇄ Paused → PortalTransit → Arrived | Failed | Cancelled.
- `WaypointRouter`, the cross-dimension planner.

**Visual style:** Jello visuals throughout — blurred backdrop, white rounded cards, Helvetica-light type, animated panels.

**Entry points:**
- Hub keybind (default `B`).
- Jello TabGUI entry.
- Spotlight commands such as "goto home" or "mine diamonds".
- `.b`, `.goto` and `.wp` chat commands.

### D.1 Screens

"Fallback" = what happens without Baritone:

| # | Screen | Purpose | Main widgets | Backing API calls | Fallback |
|---|---|---|---|---|---|
| 1 | **Baritone Hub** (overlay card) | One-glance status and control | Status pill (process `displayName0()`); goal text; progress ring; ETA (total and segment); path length and index; buttons **Pause/Resume**, **Stop**, Force-stop; recent goals; tiles to screens 2–7 | `mostRecentInControl()`, `getGoal()`, `estimatedTicksToGoal()`, `ticksRemainingInSegment()`, `getPath()`, `getCurrent().getPosition()`; our pause process; `cancelEverything()` / `forceCancel()` | Shows "Guide mode" status (arrow and distance) and a one-line "Baritone not available for MC x" note; tiles 3–7 greyed out |
| 2 | **Goto** | Go to anything | Tabs: **Coords** (X, optional Y, Z), **Waypoint** (searchable list), **Player** (players in range or on the tab list; last seen position), **Block** (block picker: nearest crafting table, portal, bed…), **Direction** (N blocks along yaw). Options: Precision (Exact / Near r / XZ only); "Walk only (no break/place)"; "Fly with elytra if possible" | `setGoalAndPath(GoalBlock/GoalNear/GoalXZ)`; `getGetToBlockProcess().getToBlock(BOM)`; `getElytraProcess().pathTo(goal)`; walk-only = temporarily set `allowBreak`/`allowPlace` false, restored afterwards | Coords, Waypoint and Player tabs drive Guide mode; Block tab hidden |
| 3 | **Mine** | Mine chosen blocks | Searchable block grid with item icons; tag filters (ores, logs, stone…); chip list of chosen blocks; quantity stepper (0 = forever); toggles: legitMine, exposed-only, Y range, silk touch; live count of items gained | `getMineProcess().mine(qty, BlockOptionalMeta…)`; settings `legitMine`, `allowOnlyExposedOres`, `min/maxYLevelWhileMining`, `preferSilkTouch` | Disabled; links to Xray/BlockESP |
| 4 | **Follow** | Follow entities or pick up items | Entity list with heads and icons, distance, filter chips (players / friends / hostile / passive / items); "all players"; radius slider | `getFollowProcess().follow(pred)` / `pickup(pred)`; `following()`; `followRadius` | Disabled |
| 5 | **Explore & Farm** | Area automation | Explore: centre (me / coords / waypoint), filter JSON picker, maintain-Y. Farm: range, centre waypoint, replant, wait for growth | `getExploreProcess().explore(x,z)`, `applyJsonFilter`; `getFarmProcess().farm(range, pos)`; `exploreMaintainY`, `replantCrops`, `farmWaitForGrowth` | Disabled |
| 6 | **Build** | Build schematics or clear areas | File browser of `schematics/`, filtered by `getFileExtensions()` (schematic/schem/litematic); size preview; origin (feet / crosshair / coords / waypoint); rotation and mirror; layer controls; material list; "Build Litematica placement #i" (only if Litematica is loaded); "Clear selection" | `getBuilderProcess().build(name, file, origin)`, `buildOpenLitematic(i)`, `pause/resume/isPaused`, `getApproxPlaceable()`, `clearArea(a,b)`; `getSelectionManager()` | Disabled |
| 7 | **Baritone Settings** | Edit all 254 settings | Search box; "Modified only" toggle; the 9 topic groups from C.3 as collapsible Jello sections. Widget per type: toggle / slider+field with curated ranges / colour picker / block and item list pickers; Map, Vec3i, Rotation, Mirror and `List<String>` use a validated text field. Per-row reset; "Apply safe defaults"; import/export | Iterate `getSettings().allSettings`, skipping `isJavaOnly()`; write `setting.value`; `reset()`; `SettingsUtil.modifiedSettings`, `parseAndApply`, `settingValueToString`, `save()` on close | Hidden |
| 8 | **Waypoints / Maps** (port of Sigma `MapsScreen`) | Manage waypoints | Left: list with search and sort (distance, name, created); filters Dimension (Overworld / Nether / End / All, "show converted") and Tag (user, home, portal, death, logout, stash, shared). Centre: Jello chunk map with pins. Detail card: name, icon, colour, X/Y/Z, dimension, "show in world" beam+label, "show on minimap", max-visible-distance, auto-delete-when-near. Actions: **Go**, **Fly**, Copy, **Share** (shows a preview and asks before sending to chat), Convert (×8/÷8 view), TP (operators only), Delete. Add: at me / at crosshair / from coords / from a chat link | Go: `GotoSession` (§D.2). Fly: `getElytraProcess().pathTo`. Import: `getWorldProvider().getCurrentWorld().getWaypoints().getAllWaypoints()` (Baritone HOME/DEATH/BED/USER) and Sigma's `waypoints.json` (`Waypoint2`: name, x, z, color) | Everything works; Go becomes Guide mode, Fly hidden |
| 9 | **HUD elements** (HUD editor) | Live progress | **Path progress** (process, % bar, ETA); **Goal distance**; **Waypoint compass strip** (Sigma Compass + waypoint ticks); **Guide arrow** (direction and distance to the active target); text placeholders `{path.process}`, `{path.eta}`, `{path.goal_distance}`, `{waypoint.nearest}` | Same as Hub; heuristic `goal.heuristic(feet)` | Arrow, compass and distance work; ETA uses current speed |
| 10 | **In-world renderer** | Our own path and goal rendering | Path line with progress colouring, goal beacon, waypoint beams and labels, death skulls | `getPath().positions()`, `getCurrent().getPosition()`, `getInProgress()`, elytra `getPath()`; we set `renderPath/renderGoal=false` while ours is active | Waypoint beams and labels plus a straight guide line |
| 11 | **Consent and first-run dialogs** | Safety | "Baritone ready — apply recommended settings?"; elytra terms (mirrors Baritone's own warning text; only then sets `elytraTermsAccepted=true`) | settings writes + `SettingsUtil.save` | Install hint |

**Waypoint model:**
- id, name, icon, colour
- x, y, z (y optional)
- dimension key (supports modded dimensions)
- tags, createdAt, source (user / death / portal / logout / stash / baritone-import / sigma-import)
- visible, showOnMap, maxVisibleDistance, nearAction
- linkedPortalId (pairs Overworld↔Nether portals)

Storage is per server address or singleplayer world, in a JSON file under our config folder.

**Death waypoints:**
- On the death screen, save the position (+1 Y) with a skull icon.
- Keep the last N (default 5).
- Auto-delete within 4 blocks, after a cooldown.
- Optional chat line containing the coordinates.

### D.2 One-click Goto: making it "just work"

**Recommended approach:**
1. **Bundle official, unmodified `baritone-api-fabric` as a jar-in-jar.** Each of our releases targets one MC version and includes the matching official Baritone build (v1.20.0 for 26.3).
2. **Waypoint Go** uses `GoalNear(pos, 2)` (or `GoalXZ` when Y is unknown) through `GotoSession`, which adds portal routing, retry, stuck and cancel handling, and Jello notifications.
3. **On first use**, apply a small, reversible set of safe Baritone settings and redirect Baritone's chat output into our notifications.
4. **Without Baritone**, fall back to guide arrow + straight-line auto-walk.

Details follow.

**(1) Bundling via Loom `include` (Fabric jar-in-jar)**
- **Feasibility:** yes. `include("baritone:baritone-api-fabric:1.20.0")` nests the jar under `META-INF/jars/` and adds a `jars` entry to our `fabric.mod.json`. Baritone's Fabric mod id is **`baritone`**; Meteor's fork uses `baritone-meteor`.
- **Load behaviour,** read from Fabric Loader source:
  - Nested mods get load condition **`IF_POSSIBLE`**; root mods in `mods/` get `ALWAYS` ([ModCandidateImpl](https://github.com/FabricMC/fabric-loader/blob/master/src/main/java/net/fabricmc/loader/impl/discovery/ModCandidateImpl.java), [ModLoadCondition](https://github.com/FabricMC/fabric-loader/blob/master/src/main/java/net/fabricmc/loader/impl/discovery/ModLoadCondition.java)). If our nested Baritone's `minecraft ~26.3` is not met (for example on 26.4), it is **silently skipped** and the game still launches.
  - Only one mod per id is loaded. The priority order is **root mods first**, then higher version, then shallower nesting ([ModPrioSorter.compare](https://github.com/FabricMC/fabric-loader/blob/master/src/main/java/net/fabricmc/loader/impl/discovery/ModPrioSorter.java)), and `ModSolver` force-loads one variant of any id that has an `ALWAYS` root.
  - **So if the user also installs a `baritone` jar, theirs wins regardless of version.** If two mods each nest Baritone, the newest compatible one wins (Loader ≥0.12 behaviour; [blog](https://www.fabricmc.net/2021/10/03/loader-0120.html)). This also satisfies LGPL replaceability.
- **Hazard: Meteor's fork.** If the user also has `baritone-meteor`, two different ids both load and duplicate the `baritone.*` classes. Meteor's fork only disables its own mixins when it sees `baritone`.
  - Declare `"conflicts": {"baritone-meteor": "*"}` (a warning only).
  - At runtime, if `baritone-meteor` is loaded, show a Jello alert telling the user to remove one copy, and keep Baritone features off until they do.
- **Licence:** follow §C.5.1 (notices, both licence texts, a source archive per release, unmodified jar).
- **Does Meteor bundle it?** No — "no longer included" ([FAQ](https://meteorclient.com/faq)); `compileOnly` in the build; the fork is a separate download.
- **Version mismatch policy:** when no official build exists for our MC target, ship without the nested jar, and probe at runtime so a user-supplied jar still works.

**(2) Goal choice**
| Case | Goal | Why |
|---|---|---|
| Waypoint with known Y (default) | `GoalNear(pos, 2)` | Robust when the exact block is now occupied, a slab or water. Baritone swaps it for GoalXZ while the column is unloaded (`simplifyUnloadedYCoord`) and back to the precise goal once loaded, so no manual switching is needed |
| "Exact" toggle, or containers and beds | `GoalBlock` / `GoalGetToBlock` | Standing on or next to the exact block |
| Unknown Y (map click, chat link without Y, Sigma `Waypoint2` imports) | `GoalXZ` | On arrival, offer "descend/ascend to surface" |
| Very long trip (≥ `elytraLongDistanceThreshold`, elytra and fireworks present, opted in) | `getElytraProcess().pathTo(GoalXZ or GoalBlock)` | Accepts only XZ or Block goals |

Optional "precise finish": when within 8 blocks and the GoalNear has been reached, re-issue `GoalBlock` once if the user picked Exact.

**(3) Cross-dimension waypoints**

Baritone **cannot** path across dimensions. `CustomGoalProcess` works within the current level only. The `enterPortal` setting (default `true`) just walks all the way into a portal block when that portal is the goal. `WaypointRouter` plans legs instead:

1. **Same dimension:** goto directly.
2. **Overworld ↔ Nether:**
   - Convert the target with `Math.floorDiv(x, 8)` / `x*8`. Meteor's truncating `/` is wrong for negatives.
   - Pick a portal in the current dimension, in this order:
     1. Our `portal`-tagged waypoints. We auto-record both ends whenever the player changes dimension through a portal and link them. Choose the pair minimising leg1 + leg2.
     2. Baritone's cache: `getCachedWorld().getLocationsOf("nether_portal", …)`, or `getGetToBlockProcess().getToBlock(Blocks.NETHER_PORTAL)` for the nearest one.
     3. If neither exists, show a dialog: "No known portal. [Go to where a portal would link (converted coords)] [Show direction only] [Cancel]".
   - Leg 1: path into the portal. Await the dimension-change event; time out after 15 s, then retry entering. Leg 2: goto the waypoint.
3. **The End:**
   - No automatic routing to or from the End. Show "Waypoint is in the End — travel there manually", plus direction info if the player is in the End.
   - Nether-roof targets (y > 127) are flagged: walking cannot reach them; elytra needs `elytraAllowAboveRoof`.

**(4) Arrival, failure, retry, cancel, notifications**
- **Arrival:** `PathEvent.AT_GOAL`, or our tick check `goal.isInGoal(playerFeet)` while `CustomGoalProcess` goes inactive (it calls `onLostControl()` on arrival). Then: Jello alert "Arrived at ⟨name⟩ (3m 12s)", and remove the target if it is a death waypoint.
- **Failure:** `CALC_FAILED` or `NEXT_CALC_FAILED`. `CustomGoalProcess` gives up and clears its state on a failed calculation. Our retry ladder:
  1. Same goal after 2 s.
  2. `GoalNear` with r = 4.
  3. `GoalXZ`.
  4. If the user had "walk only" on, offer to allow breaking and placing.
  5. Fail, with alert actions [Retry] [Guide mode] [Cancel].
- **Stuck:** Baritone already times out each movement (`movementTimeoutTicks`=100). We add: while `isPathing()`, net displacement under 1 block over 15 s triggers `forceCancel()` and a re-issued goal, at most 3 times, then Failed.
- **Cancel or pause triggers** (all configurable):
  - Physical WASD, jump or sneak key-down while pathing: read GLFW key events, not `KeyMapping` state, because Baritone forces those. Default action: **pause**, plus an alert "Paused — press B to resume".
  - Taking damage that is not fall damage at landing: pause, plus an alert.
  - Death: cancel and create a death waypoint.
  - Disconnect or world change: cancel, except during the PortalTransit leg.
  - Opening our GUIs does not cancel.
- **Notifications:** every state change is a Jello toast, and the Hub/HUD mirror it. Baritone's own messages go through our `logger` redirect, filtered to warnings and errors.

**(5) Elytra**
- `IElytraProcess` exists on 26.3 with a pure-Java pathfinder (`isLoaded()` returns `true`). It covers the Nether and, when `elytraAllowAboveBuildLimit` is on, Overworld/End trips above build limit.
- **Show the "Fly" button only when all of these hold:**
  - Baritone is present.
  - Elytra is equipped or swappable (`elytraAutoSwap`) and its durability exceeds `elytraMinimumDurability`.
  - Fireworks ≥ `elytraMinFireworksBeforeLanding`.
  - The user has accepted our terms dialog, which sets `elytraTermsAccepted`.
- **Warnings:**
  - Warn on 2b2t-style servers, as Baritone's own `#elytra` does.
  - Note that `elytraPredictTerrain` needs the correct `elytraNetherSeed`.

**(6) Safe defaults applied on first use**

Applied once, with a marker stored in our config. Only settings the user has not modified are changed (check `SettingsUtil.modifiedSettings`). "Revert" restores Baritone's defaults.

| Setting | Value | Reason |
|---|---|---|
| `chatControl` | **false** (cabaletta default is true) | Stops typed chat being executed as commands; Meteor's fork ships false |
| `prefixControl` | true, prefix `#` (keep) | Power users can still type commands |
| `echoCommands` | false | No echo spam |
| `logger` (runtime, every launch) | → our notification sink | `@JavaOnly`, never saved |
| `toaster`, `notifier` (runtime) | → our notification sink | |
| `desktopNotifications`, `logAsToast`, `chatDebug` | false (defaults) | |
| `renderPath`, `renderGoal` | true until our renderer ships; then false while ours is enabled | Avoid double rendering |
| `freeLook` | true (default) | Camera is not hijacked |
| `antiCheatCompatibility` | true (default) | |
| `allowBreak`, `allowPlace` | true (default), plus a per-goto "Walk only" toggle that sets both false temporarily | Pillaring and tunnelling are often required; walk-only for builds people care about |
| `allowParkour` | false (default) | Reliability |
| `allowInventory` | false (default) | Don't reorganise the hotbar silently |
| `maxFallHeightNoWater` | 3 (default) | No risky drops |
| `allowWaterBucketFall` | true (default) | |
| `assumeWalkOnWater`, `assumeWalkOnLava` | false; synced from Jesus only while it is on | Never path over lava by default |
| `enterPortal` | true (default) | Needed for portal legs |
| `simplifyUnloadedYCoord` | true (default) | Long trips |
| `disconnectOnArrival` | false (default) | |
| `elytraTermsAccepted` | false until the user consents | |

**(7) Baritone unavailable (MC version unsupported, jar missing or conflicting) — Guide mode**
- The Hub shows the reason, and buttons degrade per the "Fallback" column above.
- **Waypoint Go becomes Guide:**
  - HUD arrow and compass strip pointing at the target (Overworld/Nether converted).
  - Distance, plus an ETA from current speed.
  - In-world beam and straight guide line.
- **Optional straight-line auto-walk** (off by default; Sigma AutoWalk plus yaw steering):
  - **It holds:** forward and sprint; yaw is turned toward the target.
  - **It does:** auto-jump single steps.
  - **It stops when:**
    - within the arrival radius;
    - the drop ahead is over 3 blocks, or there is liquid, lava or fire ahead;
    - there is a wall 2 or more blocks high;
    - the player takes damage, or there is any manual input.
  - **It never** breaks or places blocks, and never crosses dimensions.
- Mine, Follow, Explore, Farm, Build and Elytra are hidden; one line explains why.

---

### Sources

**Meteor**
- Repository: <https://github.com/MeteorDevelopment/meteor-client>
- [Modules.java](https://github.com/MeteorDevelopment/meteor-client/blob/master/src/main/java/meteordevelopment/meteorclient/systems/modules/Modules.java)
- [pathing/](https://github.com/MeteorDevelopment/meteor-client/tree/master/src/main/java/meteordevelopment/meteorclient/pathing)
- [Waypoint.java](https://github.com/MeteorDevelopment/meteor-client/blob/master/src/main/java/meteordevelopment/meteorclient/systems/waypoints/Waypoint.java)
- [MeteorStarscript.java](https://github.com/MeteorDevelopment/meteor-client/blob/master/src/main/java/meteordevelopment/meteorclient/utils/misc/MeteorStarscript.java)
- <https://meteorclient.com/>, <https://meteorclient.com/faq>, <https://meteorclient.com/api/stats>

**Baritone**
- Repository: <https://github.com/cabaletta/baritone>
- [README](https://github.com/cabaletta/baritone/blob/26.3/README.md), [USAGE.md](https://github.com/cabaletta/baritone/blob/26.3/USAGE.md), [SETUP.md](https://github.com/cabaletta/baritone/blob/26.3/SETUP.md)
- [v1.20.0 release](https://github.com/cabaletta/baritone/releases/tag/v1.20.0), [PR #5199](https://github.com/cabaletta/baritone/pull/5199)
- Javadocs: <https://baritone.leijurv.com/>
- Meteor's fork: <https://github.com/MeteorDevelopment/baritone>; [Meteor maven metadata](https://maven.meteordev.org/snapshots/meteordevelopment/baritone/maven-metadata.xml)

**Fabric Loader**
- [ModPrioSorter](https://github.com/FabricMC/fabric-loader/blob/master/src/main/java/net/fabricmc/loader/impl/discovery/ModPrioSorter.java), [ModSolver](https://github.com/FabricMC/fabric-loader/blob/master/src/main/java/net/fabricmc/loader/impl/discovery/ModSolver.java)
- [fabric.mod.json spec](https://wiki.fabricmc.net/documentation:fabric_mod_json)

**Licence and other projects**
- [LGPL-3.0](https://www.gnu.org/licenses/lgpl-3.0.html)
- [BaritoneGUI](https://www.curseforge.com/minecraft/mc-mods/baritonegui), [Baritone Bot](https://www.curseforge.com/minecraft/mc-mods/baritone-bot), [Jonsman47/baritone-gui](https://github.com/Jonsman47/baritone-gui)
