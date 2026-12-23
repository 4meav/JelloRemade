Jello client 6.0.0 beta 5.2 brings overnight goals to Jello AI: tell Jello what you want done, and it works out the steps itself, from what's in your bag to the last block. It follows beta 5 and is for Minecraft Java Edition 26.4.1.

This is a beta. Expect rough edges, and keep a backup of worlds you care about.

The easiest way to play is the Jello Launcher (tagged `launcher-v...`): it installs this client when you press Play. Any launcher from beta 5 on can install it; the newest is launcher beta 5.2.

`jello-release.json` lists the jar with its SHA-256, the Minecraft version (26.4.1) and the oldest launcher that can install it (6.0.0 beta 5). `compatible-mods.json` lists the add-ons below and the libraries. To use the jar without the launcher, see the beta 5 notes: nothing about that changed.

## What's new in beta 5.2

### Overnight goals

- **Goals**: Tell Jello a goal in your own words, for example "mine 128 diamonds, put them in the chest and log off", or "mine 8 ancient debris, bring it back to the overworld and log off". The goal card shows the steps before anything runs, and Run overnight starts it.
- **Worked out from your bag**: Before each step Jello looks at what you have and skips what you don't need. With nothing in the bag it starts from wood, then a pickaxe, stone, a furnace, coal and iron.
- **Planned by your AI model**: With Tell Jello set up, the model you picked writes the plan when the card opens (Planning, then the steps, an estimate and who planned it), then decides each next step from what just happened, so the plan changes when something goes wrong. It can mine, craft, smelt, use chests, go through portals, deal with mobs, work screens such as furnaces and villagers' trades, and turn your modules on and off; modules it turns on go off again when the goal ends. It never sends chat and never attacks players. Lava, falls, low health, creepers, eating and deaths are still handled by Jello itself.
- **While you're away**: The card sets what happens when it's done (log off, go home or stay), if it dies, if a player hurts it or comes close, if it keeps getting stuck, and an optional time to stop by.
- **In the Hub**: The running goal shows its steps, what comes next, how often the model was asked and what it cost, and a log of the night with the model's reason under each line.
- **Cost**: Each step is one short request. A test goal of 8 ancient debris took 6 or 7 requests with Haiku 5.5, about half a cent. A goal stops after 200 requests, and your spending cap still applies.

### What an overnight goal sends

Typing into Tell Jello sends what it always did. A running goal sends more, on every step, to the AI service you picked (nothing leaves your computer with Ollama):

- your coordinates, the dimension, biome and game time, your health, food and armour;
- your whole bag and what you wear, even with Inventory summary off;
- the blocks, mobs, items and players within 16 blocks, including other players' names and named mobs;
- your saved places and the goal's chest, with their coordinates;
- the modules you have on, whether this is singleplayer or multiplayer, and the contents of a screen it opens.

Still never sent: your name, UUID or skin, the server address, chat, the world seed and screenshots. The goal card and Settings › Tell Jello say this too.

### Jello AI

- **Junk while mining**: When the bag rule is to drop junk, Jello throws out netherrack, cobblestone and the like as they pile up, instead of carrying them until the bag is full. It keeps one stack for bridging and throws the rest the way it came, so it doesn't walk over them again.
- **Gives up on blocks it can't reach**: Mining ends after five known blocks in a row it can't get to and says so, instead of trying the next one for hours.

## Known issues

- Overnight goals were tried in singleplayer only, with Haiku 5.5, mostly on the ancient debris goal. Other models and long goals on servers have not been tried.
- The text added in this release is in English in every language.
- Everything listed under Known issues in the beta 5 notes still applies.

## Compatible add-ons

The same as beta 5: Sodium, Lithium, FerriteCore, ImmediatelyFast, Entity Texture Features, Nuit and Nuit Interop, each made by its own authors and downloaded by the launcher, unmodified, from the address in `compatible-mods.json`. The full list, with authors, licences and source links, is in the beta 5 notes. ViaFabricPlus, ViaFabric and Continuity for 26.4.1 come through the launcher's online add-on list (launcher beta 5.1 and newer), not this file.
