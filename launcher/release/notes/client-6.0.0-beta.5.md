Jello client 6.0.0 beta 5 is the biggest Jello 6 beta yet, and the first for Minecraft Java Edition 26.4.1. Jello AI walks and mines for you, Elytra Autopilot flies you there, and Orbit pings, proxies, new loading screens and more than 20 new modules come with it.

This is a beta. Expect rough edges, and keep a backup of worlds you care about. There was no public beta 3 or 4: this release follows beta 2.

The easiest way to play is the Jello Launcher (its releases are tagged `launcher-v...`): it installs this client and its add-ons when you press Play. This client needs launcher beta 5, which comes out just before it. An older launcher keeps the client you have until it is updated.

Your profiles stay on Minecraft 26.3 and keep Jello client beta 2, so nothing changes until you move them. New profiles start on 26.4.1. To bring a profile over, pick 26.4.1 in the launcher's version menu: "Make a 26.4.1 copy" leaves the original as it was.

The client jar is a standard Fabric mod for Minecraft 26.4.1. To use it without the launcher, put `jello-6.0.0-beta.5.jar` in the mods folder of a Fabric install for 26.4.1, with Fabric API, on Java 25. Microsoft alts in Jello's alt manager then need MinecraftAuth and the two lenni0451 libraries on the game's classpath, listed under `libraries` in `compatible-mods.json`; everything else works without them. It has not been tested on a real Mac or Linux PC yet.

`jello-release.json` lists the jar with its SHA-256, the Minecraft version (26.4.1) and the oldest launcher that can install it (6.0.0 beta 5). `compatible-mods.json` lists the add-ons below and the libraries.

## What's new in beta 5

### Minecraft 26.4.1

- **Jello on 26.4.1**: Jello now runs on Minecraft 26.4.1.
- **Vulkan or OpenGL**: On 26.4.1, Jello draws with Vulkan by default. Jello Settings › Performance › Graphics picks Default, Vulkan or OpenGL, and a launcher profile can choose for you.
- **Add-ons for 26.4.1**: Sodium, Lithium, FerriteCore, ImmediatelyFast, Entity Texture Features, Nuit and Nuit Interop. Baritone, Continuity, ViaFabricPlus and ViaFabric are not out for 26.4.1 yet (see Known issues).
- **Nothing extra sent on join**: Minecraft 26.4 sends servers a list of mods when you join. Jello leaves it empty, as vanilla does.

### Jello AI

- **Jello AI**: Jello's own walking and mining. It doesn't need Baritone, so Go to and mining work on 26.4.1. Y opens it, H goes to what you look at, Alt H mines that kind of block, N pauses and Alt N stops; change the keys under Jello AI in Controls.
- **Go to**: The Go to screen opens on the map, with one field for anything: a place, coordinates, what you look at, a player, a block, a direction, or a pin you drop and drag on the map. The trip card shows the distance, the time and a timeline of walking, bridging, breaking and swimming. Enter goes, Shift Enter adds it to the queue, P previews it in the world.
- **Mining**: Mine setup picks the ores, how many, and the pattern: Nearest known, Strip, Tunnel or Branch, with a hint for the best Y. A tunnel can dig a set length, for example `.ai tunnel 2 1 10`. Mining rules cover a full inventory, Fortune, Silk touch, Never break a tool, torches, eating, and what to do when done.
- **Auto farm**: Jello AI harvests ripe crops and plants them back: wheat, carrots, potatoes, beetroot, nether wart, sugar cane, melons, pumpkins, cocoa and sweet berries. It never jumps on farmland and never breaks anything unripe. When the bag is full it puts the harvest in a chest and keeps the seeds it still needs. If a spot stays bare, the end line says so. Farm once round or keep farming as crops grow; bone meal is optional. Farm in Jello AI opens its setup: around you or a box, which crops, which chest, bone meal, and once or keep farming, with a map of the fields it found. Or drag the box on the Atlas, right-click it for Farm an area here, type `.ai farm wheat here 32 keep`, or type "farm wheat" in the Spotlight. The HUD card counts the harvest, and the next crops and the spots to replant are marked in the world. Without Baritone, `.b farm` runs Jello AI's farm. If it gets stuck while it keeps farming, it skips the crops it can't reach after 30 seconds and says so.
- **More jobs**: Area clears a box you set by its corners or drag on the Atlas. Before it says done, it looks at the box again and digs blocks the server put back, and it tells you if any are left. Follow follows a player or a mob, and the PlayerMenu ring has "Follow this player". Jobs queue one after another, and the history runs past jobs again. If a Go to can't get there, the queue waits and asks: try again, next job or stop.
- **Swimming**: Jello AI swims when it's quicker than going round. It sprint-swims, comes up for air on long stretches, and goes round long stretches under a ceiling with no air. If that's the only way, it doesn't start and says "No way there with air to breathe". When it can't get to a place's height it says so, for example "No way down: stopped 86 blocks above". "Keep out of water" in Settings keeps it dry unless there's no other way; with a boat, it takes the boat instead of swimming.
- **Safety stops**: Jello AI pauses a job when something goes wrong and says why. Mining fills water before it breaks into it, so tunnels stay dry, and under water with little air left it stops and swims you up.
- **Keeps going**: A running job no longer stops when you open the map, the game menu, chat or any Jello screen, or when you switch to another window. Singleplayer still pauses as usual with no job running, or while the job is paused or waiting for your answer. With Freecam on, your keys fly the camera while Jello AI keeps walking.
- **Boats**: With a boat or raft in your inventory (in Jello Legit, your hotbar), Jello AI crosses wide water by boat when that's faster than swimming, then picks the boat up again. It only uses the boat it placed. If the boat fails it swims, or goes round when "Keep out of water" is on. Settings › Use a boat turns this off.
- **Mobs**: Jello AI walks around dangerous mobs and carries on. It hits back only when a mob attacks you or stands in the only way, and then goes back to the job. It never hits players, pets, villagers or creepers, and backs away from creepers. At low health it gets away from mobs first, then stops. If one follows, it keeps getting away until you press a movement key, except on servers that ban auto walking. It goes further from mobs that shoot. Jello Legit only goes around and gets away, and so does Jello on servers that ban combat automation. Settings has Go around mobs and Fight back.
- **On screen**: A HUD card shows the next move, or why a job does something else, and toasts say when a job is done or stuck, or why a trip didn't get there. Settings › Look and path picks the path in the world: Waymarks on the ground (the default) or a Ribbon. The Trip strip, off by default, puts the trip under the compass. MiniMap 2 shows the route too. On the Atlas, right-click for Go here, Add waypoint, Preview path, Mine an area here and Farm an area here. Every map's right-click menu has Add waypoint, the route planner's too.
- **Commands and Spotlight**: `.ai` opens Jello AI, and `.ai goto`, `.ai mine`, `.ai area`, `.ai follow`, `.ai stop` and others run jobs; "then" queues the next one. The Spotlight understands "mine 32 diamonds", "go to" a place and "follow" a player.
- **Server rules**: Three new rule groups: Bots and auto walking, Auto mining, and Auto farming, which now holds AutoFarm too. Hypixel, MCC Island and Complex ban them; elsewhere, unless the server's rules say otherwise, Jello asks you once. Jello AI › Settings › Server rules shows the verdict and your answers.
- **Jello Legit**: Jello AI keeps to Legit limits: it mines only ores you have seen, turns at human speed and uses tools from your hotbar. Where a server's rules ban bots, it only guides you: a line to walk along, and marks on the ripe crops for you to harvest. Mining is off there.
- **Baritone**: Build still needs Baritone, so it waits for a Baritone for 26.4.1. When one comes out, Jello AI › Settings › Engine can hand jobs to it.

### Tell Jello

- **Tell Jello**: Type what you want in the box at the top of Jello AI (press Tab), for example "mine 20 iron then go home". Jello turns it into jobs and shows them as cards first. Nothing runs until you press Run, Run all or Add to queue, and every card is checked against the server's rules. In the Spotlight, type your words and pick "Tell Jello".
- **Your own AI key**: Tell Jello uses an AI service you choose and pay for: Anthropic with your own API key (Haiku 5.5 by default), any OpenAI-compatible service, or Ollama running on your own computer. Jello doesn't provide a key or charge anything; your provider bills your account. Ollama is free, and Jello never downloads a model for it. Tell Jello is off until you turn it on.
- **Spending cap**: Tell Jello stops sending once this game session's requests reach your cap: $1.00 by default. Raise it, or choose No cap, from the box or in Settings › Tell Jello, which also shows each request's tokens and what this session cost. Costs are estimates from list prices. For an OpenAI-compatible service, enter its prices; without them the cost shows as unknown and doesn't count toward the cap.
- **What is sent**: What you type (200 characters at most), the names of your saved places in this dimension and of recent places, which dimension you're in, and a short inventory summary (best pickaxe, free slots, torches and food). You can turn the summary off. Never sent: coordinates, your name, UUID or skin, the server address, chat, other players' names unless you type them, and the world seed.
- **Your key**: Kept in Windows Credential Manager, and sent only to the provider you chose.

### Build a module

- **Build a module**: Ask Tell Jello for a module in your own words, for example "eat a golden apple when my health is low". It writes the module as a Jello script and shows each part in plain words before you add it. The new module sits in the Click GUI under its category, with its own settings and keybind, and you can turn it off or delete it like any other. It uses your own AI key and counts toward your spending cap; each build shows its requests and cost.
- **From the Click GUI**: Each category except Gui has a "+" in its title bar. It opens Build a module and puts the new module in that category.
- **What was sent**: When a build ends, a link opens the text of every request it sent to your AI service, read only, with a Copy button.
- **When a build doesn't work out**: Jello says why and what you can do: build the part it can, keep a module switched off when the server's rules ban it, set up an AI service, or try again. Show script shows the finished script.
- **Jello scripts**: A module is a small text file in Jello's modules folder. Edit one by hand and it reloads straight away. A script can show text on the HUD and toasts, eat, use an item, pick a hotbar slot, turn modules on and off, and send chat (one message every 3 seconds, never a command). A module that acts for you stays off on servers whose rules ban automation, in Jello and Jello Legit: the Click GUI shows a lock and why, and it comes back on when you leave. Modules that only show something keep working. A script that runs too long is switched off with a notification.

### Elytra Autopilot

- **Elytra Autopilot** (Jello only): A new module that flies you to a place with your elytra and lands you there. Set its target, type `.fly <x> <z>` or `.fly <waypoint>`, or choose Fly there in Go to.
- **How it flies**: It climbs, cruises at your Cruise height (40 blocks by default), fires rockets when it needs to, and lands on dry ground near the target. It only uses normal controls: where you look, jump and rockets. Sneak takes over. It says why when it can't start, and warns when your elytra or rockets may not last.
- **Landing**: After a water landing it keeps you afloat until you move, and after touchdown the view levels out.
- **On screen**: A flight card on the HUD follows the flight, and a ribbon in the sky shows the course. Fly there in Go to shows about how long the flight takes and how many rockets it needs.
- **Settings**: Jello AI › Settings › Elytra has Cruise height, Nether (Refuse or Above roof only), Allow fireworks, Keep spare, Swap spare elytra and Land below.
- **Fly there in Go to**: Take off from where you are, or walk to a high spot first. Preview the flight in the world, fly now, or add it to the Jello AI queue. If the flight comes down short of the place, the same job walks the rest of the way. While it's on the ground, the job's title says where it's walking ("Walking to Home", "Walking to the take-off spot"). One toast says how the trip ended.
- **Stopping in the air**: Stop a flight in mid-air, from Jello AI or the module's switch, and the autopilot first lands you on dry ground nearby, then lets go. Sneak still takes over at once. A queued job waits for the landing.

### Jello Atlas

- **Smaller, faster maps**: Maps take about 29% less space on disk, the far zoom draws 6 to 24 times faster, and the map no longer reads or saves on the game thread, so it doesn't cause hitches.
- **Safe saving**: A damaged map file is set aside and never written over, and a map from a newer Jello is only read.
- **Your old maps move over by themselves**: The first time you open a world, its map is converted in the background and checked chunk by chunk. The old files stay for 14 days and 3 opens, so beta 2 can still read them, then they're removed.
- **Storage**: Click "Saved for this world" (or server) at the foot of the Atlas to see what the map and caves take. Keep caves (Everywhere, Near my places or Off), Forget caves, Clear this map, and Remove now for the old files. All worlds lists every map. Jello tells you once when your maps pass 1 GB, never clears a map by itself, and asks before it removes anything.
- **Predicted land**: Know a world's seed? Click Predicted land in Layers, type the seed, and the Atlas shows the land you haven't explored yet, in grey with stripes, in the Overworld, the Nether and the End. Trees and buildings aren't predicted. It's off until you turn it on, and the seed stays on your computer.
- **Checked against your map**: Jello compares the seed with the land you explored and says whether it fits. If it doesn't, predicted land stays hidden. It works for worlds made by Minecraft 1.18 or newer: Jello suggests the version the server runs, and you can pick another. Predicted structures need a world made by 26.3 or newer. Amplified worlds, large biomes and worlds changed by data packs don't fit.
- **Predicted structures**: Dashed pins show where villages, fortresses, End cities and others should be. They have their own switch. On servers that add or move structures, they can be wrong.
- **Jello Legit**: Predicted land is off on servers that don't allow minimaps.

### Jello Orbit

- **Pings**: Look at something and press Z. Jello picks the kind: Danger for hostile mobs and other players, Loot for chests, ores and items, Look for party members, Go here for anything else. Hold Z for the wheel, tap twice for Danger, tap a party member's ping to say On my way, and tap your own to take it back.
- **Where pings show**: In the world, on the compass, on MiniMap 2 and the Atlas, as arrows at the edge of the screen, and in a feed under the party list. Orbit › Pings sets the wheel, the reach, the arrows, the sound and the feed. The key is "Orbit ping" in Controls.
- **Party or solo**: Pings go to your party. With no party, while you appear offline, or where a server's rules keep positions private, only you see them. In Jello Legit, pings reach only as far as your render distance.
- **Blocks**: Nothing passes between two party members when one has blocked the other. This needs the Orbit server from this release.

### Loading screens and modes

- **Loading screens**: Connecting to a server, a server's resource pack question, loading a world, changing dimension, saving, leaving a server, and Disconnected (with Auto Reconnect's countdown) all have new screens, in both the Jello 6 and Jello 5 styles, in Jello and Jello Legit. No Addons keeps vanilla's screens.
- **Mode screen**: The three cards show the Minecraft versions each mode can join. "Remember my choice" starts Jello straight in that mode next time; hold Ctrl while Jello loads to choose again. You can pick with the keyboard, and a Last used tag marks your last mode. The screen starts on your launcher profile's mode.

### Proxies

- **A proxy per account or per server**: Add SOCKS5, SOCKS4 or HTTP proxies in Jello Settings › Proxies, and Test shows the address servers will see. Give an account its proxy in the Alt Manager, or a server its own in Jello Multiplayer. The server's choice comes first, then the account's, then a direct connection. Passwords are kept in Windows Credential Manager.
- **Everything goes through it**: The connection, Minecraft's login check and the server list's ping use the same proxy. With Proxy DNS, server names are looked up through the proxy too.
- **No surprise direct joins**: If the proxy fails, Jello never connects directly. The Disconnected screen says why and has Edit proxy, and the server list says "Proxy:" and the reason. No Addons mode asks before a join that would skip your proxy.

### Wardrobe

- **A new Wardrobe**: The Wardrobe is redesigned, in the Jello 6 and Jello 5 styles.
- **Real wings and halos**: Feather, Leaf, Frost, Ember, Dragon and Butterfly wings are jointed and animated, and Ember is now a flame. The Gold, Ice and Rose halos are now 3D. Every tile is drawn from the real model.

### Spotify

- **Spotify (experimental)**: Jello can show and control the Spotify app on your PC, phone or speaker: in Now Playing, the Click GUI music panel (Search, Liked Songs, Recently Played and your playlists), the HUD corner, the status pill and toasts. It is off when Jello's Spotify switch is off.
- **Setup**: You connect your own free Spotify app once, in Jello Settings › Music. Playing from Jello needs Spotify Premium; with Spotify Free you can still see what's playing.
- **Jello Music**: YouTube music in Jello is now called Jello Music. Only one of the two plays at a time.
- **Computer sound** (Windows): The music bars at the bottom of the screen can follow whatever your computer plays, in any app. Turn it on in Jello Settings › Music; it is off by default. Minecraft's own sound is left out on Windows 10 version 2004 and later. Jello only listens while the bars are on screen, and never saves or sends the sound.
- **Game music**: While Spotify plays, Minecraft's own music stops. Jukeboxes still play.
- **Spotlight**: Type "spotify" for the Spotify rows. Play rows are hidden for Free accounts.

### New modules

- **HUD**: **Charge Meter** draws an arc by the crosshair while a bow, crossbow, trident or spear charges. **Captions** shows sound subtitles in the Jello look, with a colour per kind and filters, and in Jello a ring that points to each sound. **Flight HUD** shows speed, height, a pitch ladder and elytra wear while you glide.
- **Screens**: **DeathRecap** shows who killed you, your last hits and where, on the death screen. **TradeFinder** remembers villagers' trades and finds them from the trading screen. **PlayerMenu**: hold comma on a player for a ring of actions.
- **Chat**: **ChatTabs** adds tabs (All, Party, Private, Server, or your own words, with a tab editor), search, and coordinates you can click. **CoordGuard** warns before your coordinates go to public chat.
- **World**: **PortalLinker** shows where a Nether portal will take you and which of your portals catches it. **RedstoneLens** shows signal strength on redstone dust and the delays of repeaters, comparators and observers. **AutoLight** (Jello) places a torch where mobs could spawn.
- **Items**: **QuickMove** means fewer clicks: shift-drag across slots, the scroll wheel moves one item, and Ctrl+Shift click moves all of a kind. **Kits** (Jello) saves your inventory as a kit; one key (R) puts it back and refills it.
- **Combat** (Jello): **AutoAccept** accepts party, teleport and duel requests from friends. **HoleGuard** covers your hole when an enemy could drop a bed or anvil in. **AutoShield** raises your shield at arrows and swings. **AntiFireball** hits fireballs flying at you back.
- **Render**: **SkinLayers3D** draws the outer skin layer of nearby players in 3D. **EntityCulling** skips drawing mobs and block entities hidden behind walls, for more FPS. It is on by default.
- **Settings and profiles**: **GuiScale** gives inventory screens and the hotbar their own size. **ServerProfiles** loads a profile per server as you join, and turns modules off when you die, the world changes or the server pulls you back.
- **Config codes**: Click GUI › Profiles › "+" has Copy code and Paste code, to share a profile as text (also `.config code` and `.config import`). A code holds only switches and settings: never free text such as names, messages, API keys, server lists or friends. Keybinds go in only with "Codes include keybinds" ticked. Pasting shows a preview, and Add profile adds it as a new profile, never over one.

### Module changes

- **Merged**: BossBar takes in BossBarStack, Scoreboard takes in Scoreboard Restyle, and Titles takes in Titles Restyle. SpawnProofing gets a Look setting, and Chat gets ChatCleaner's filter as "Spam filter". Profiles that used the old modules keep their settings.
- **Chat**: Player heads show the real sender, and "Indent other lines" is on by default.
- **Clutch**: AutoMLG is now Clutch. Without a water bucket, or in the Nether, it breaks a fall with powder snow, slime, a hay bale, a cobweb, a wind charge or a ladder, and over the void it places a block under you. Each has a setting.
- **More in Jello Legit**: Marker, SmoothCamera, AspectRatio, TotemPopNotify, Biome HUD, Keybinds HUD, Text HUD, Graphs and Portals.
- **Smaller changes**: Projectiles gets an Others setting and Search a Hidden blocks setting, both off by default. AutoSprint and ToggleSprint turn each other off, as do Sneak and Toggle Sneak. Unfinished modes are hidden. Disabler is gone.

### Settings

- **Made by Jello**: Jello Settings › Plugins can turn off Jello Studio, Jello Orbit or Spotify. Turning one off takes away what it adds at once.
- **Safe mode**: In safe mode (hold Shift while Jello starts), Studio, Orbit and Spotify are off for that start too, as well as plugins.
- **Plugins can do more**: A plugin can now open its own screens in Jello's look, show notifications, run work in the background, keep secrets, bring its own translations, draw on the Jello Atlas map and offer or check a world seed. Its screens are listed in Jello Settings › Plugins and in Spotlight. Plugins made for beta 2 still work.
- **Language**: Jello Settings › Interface has a Language row with nine languages: English, German, Spanish, French, Brazilian Portuguese, Polish, Russian, Simplified Chinese and Japanese. The eight besides English are drafts, marked "Draft · N% reviewed", and words not translated yet show in English. Module names, commands and "Tell Jello" stay English. Polish, Russian, Chinese and Japanese download a matching font (Inter, Noto Sans SC or Noto Sans JP) the first time you pick them; until it arrives, your computer's own font is used.
- **Compass**: The compass moves down under boss bars.
- **Player list**: While you hold Tab, the compass, Look Info, BlockInfo and the status pill hide so the player list is clear.
- **Look Info**: Its card, and BlockInfo's, slide below the compass and the status pill instead of covering them. A card you placed yourself in the HUD editor stays there.
- **Jello's folder**: In a 26.4.1 profile, Jello's settings are now in a folder called `jello`. Your old folder is renamed the first time you start, with everything in it. 26.3 profiles keep theirs as it was.
- **On a Mac and Linux**: ⌘ shortcuts work on a Mac in text fields, Screenshots and Studio. Jello shows your computer's own name instead of "This PC", and finds ffmpeg from Homebrew on a Mac.

### Faster

- **Starts sooner**: Jello's own part of loading takes about 1 second instead of 2.4.
- **Fewer hitches**: The HUD, Click GUI, main menu, Jello Atlas, the minimap, ESP and Jello AI make much less short-lived memory, so the game stops less often to clean up. The Click GUI draws almost twice as fast, and Atlas's work while you fly takes about a fifth of the time.
- **Lighter in the background**: While the game is minimized, Computer sound stops listening and Jello AI stops looking around. Studio keeps the 3 songs you used last ready instead of every song, and screenshot thumbnails you haven't seen for 5 minutes are freed until you look again.

## Fixed

- Freecam left out most of the caves when you flew it underground. It now draws everything around you there, with Sodium too.
- Freecam no longer shows the inside of your own head when it starts or when you fly back into it.
- XRay's ores were almost black deep underground. They now show at full brightness.
- The HUD kept its Jello 5 look only until you opened the inventory, a chest or a furnace. It now keeps it over every screen.
- A damaged Atlas map file, or one from a newer Jello, was overwritten on the next save. It is now set aside.
- Two worlds with the same name shared one Atlas map. Each world now has its own.
- Reading and saving the map caused short hitches while you played.
- The mode cards said "1.8 - 1.16", and the chosen mode was never saved.
- Switching modes left copies of a few modules running: an old AutoLog with Smart Enable could log you out, and LongJump's NCP mode could jump a tick early.
- A server ping that failed at its proxy said only "Can't reach server". It now gives the proxy's reason.
- The Old Hypixel, Old Minemenclub and Old Vulcan presets fixed the time of day, so the world could stay dark at noon.
- Mini Inventory's default place covered the action bar, and a Chest Contents tag could cover the crosshair.
- The compact Click GUI cut module rows in half at small window sizes. Each category now shows whole rows.
- Pack Display never listed any resource pack. It now lists your active packs, highest priority first.

## Known issues

Beta 5 is for Minecraft 26.4.1 only. Profiles on 26.3 keep Jello client beta 2.

Baritone, Continuity, ViaFabricPlus and ViaFabric are not out for Minecraft 26.4.1 yet. Without Baritone, Jello AI walks, mines and farms, but Build waits for it. Without ViaFabricPlus or ViaFabric, this client joins 26.4.1 servers only, and the mode screen says so.

Jello AI is new. So far it was tried in game in singleplayer only: walking, mining, farming, swimming, boats on still water, flying and a few kinds of mobs. Lava, multiplayer servers, the Nether and the End, and most of Jello Legit's limits were not. Several mobs at once can still kill you, above all without armour.

In Jello Legit, a job that walks into ground you haven't seen while the game is minimized can wait until you open the game again.

Tell Jello and Build a module haven't been tried with a real API key or a real Ollama yet.

On macOS and Linux, Tell Jello keys, proxy passwords and the Spotify sign-in are kept only until Jello closes, so you enter them again each start.

The eight languages besides English are drafts that no native speaker has checked yet. Jello's bold font lacks some Polish and Cyrillic letters, and on a PC without a Chinese or Japanese font those language names show as boxes.

Once the old map files are removed (14 days and 3 opens after a world converts), going back to beta 2 starts that world's map from empty.

A 26.3 profile's graphics setting goes back to Default on its first 26.4.1 start. Pick again in Jello Settings › Performance › Graphics.

There is no official Jello Orbit server yet. To try Orbit and pings, run your own: the server's source and setup steps are in the `network` folder of this repository. Pings need the server from this release.

Spotify in Jello is experimental and hasn't been tried with a real Spotify account yet. Until Spotify's own logo files are added, Jello shows plain placeholders in their place.

Computer sound works on Windows only for now. It was tried on one Windows 11 PC; changing speakers or headphones while it listens, and older Windows versions, were not.

## Compatible add-ons

These mods are made by their own authors and are not part of Jello. Jello doesn't need any of them to run; they are add-ons it is known to work with. The launcher downloads each one, unmodified, from the address in `compatible-mods.json`, checks it against the SHA-256 listed there, and lets you switch most of them on or off per profile.

- **Sodium** 0.9.4 by JellySquid and contributors (CaffeineMC), PolyForm Shield 1.0.0: https://modrinth.com/mod/sodium
- **Lithium** 0.27.1 by JellySquid and 2No2Name (CaffeineMC), LGPL-3.0: https://modrinth.com/mod/lithium, source https://github.com/CaffeineMC/lithium/tree/mc26.4-0.27.1
- **FerriteCore** 9.0.0 by malte0811, MIT: https://modrinth.com/mod/ferrite-core
- **ImmediatelyFast** 1.18.0 by RK_01 (RaphiMC), LGPL-3.0: https://modrinth.com/mod/immediatelyfast, source https://github.com/RaphiMC/ImmediatelyFast/tree/v1.18.0
- **Entity Texture Features** 7.2.10 by Traben, LGPL-3.0: https://modrinth.com/mod/entitytexturefeatures, source https://github.com/Traben-0/Entity_Texture_Features/tree/v7.2.10
- **Nuit** 1.0.0 by FlashyReese, MIT: https://modrinth.com/mod/nuit
- **Nuit Interop** 1.0.2 by FlashyReese, MIT: https://modrinth.com/mod/nuit-interop

Not out for Minecraft 26.4.1 yet, so not listed for this client: **Baritone**, **Continuity**, **ViaFabricPlus** and **ViaFabric** (with ViaVersion and ViaBackwards). The launcher shows them as not out yet and keeps your switches, and they still work in 26.3 profiles with client beta 2.

Jello does not redistribute these files: each download comes from its authors, and the LGPL-3.0 mods' corresponding source is at the links above.
