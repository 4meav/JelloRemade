# Jello client 6.0.0 beta 5.3

Beta 5.3 teaches Jello AI to build, to fetch from and store in chests, and to follow plain instructions without an AI model. It is for Minecraft Java Edition 26.4.1.

This is a beta. Expect rough edges, and keep a backup of worlds you care about. Any Jello launcher from beta 5 on installs it; the newest is launcher beta 5.2.

## What's new in beta 5.3

### Building

- **Schematics**: Jello AI builds the schematic you placed, layer by layer, with its own engine. The card says what is missing from your bag, and it goes on by itself once you have more of it. A Baritone you installed can still do the building instead (Settings).
- **Fill, walls, shell and replace**: The Area screen now builds as well as clears, with a block picker. In chat: `.ai fill`, `.ai walls`, `.ai shell` and `.ai replace`.
- **Pick corners in the world**: Click select, look at a block and click it for each corner. The whole selection is drawn before anything runs, and the mouse wheel goes through what to do with it.
- **Clear area clears everything**: No more blocks left behind in pits, hollow houses and thin walls. Containers and blocks that can't be broken stay.

### Chests

- **Materials from chests**: Jobs and goals take tools, food and materials from chests whose contents Jello has seen, before gathering them.
- **Put and take**: `.ai put 13 cobblestone`, `.ai take 10 torches`, or just say it in Tell Jello.
- **A full bag** goes into a chest it knows with room, if there is one.

### Tell Jello without a model

- Pick "Built in · no model" as the provider. Clear English instructions become the same job cards, by rules: nothing is sent and nothing is paid. What it can't read makes no job, and it says which part. Goals that need real planning, and building a module, still need a model.

### Safer digging and moving

- **The right tool**: It no longer digs on by hand when the pickaxe is worn out or out of hand. It takes the tool back, fetches one from a chest, or stops and says so.
- **Junk**: "Drop junk" now only throws out what the job itself picked up. The dirt and cobblestone you were carrying stay in your bag. If there's nothing else to drop, the job stops and says the bag is full.
- **Long drops**: Routes can count on NoFall, or land with a water bucket (never in the Nether), and cross water with Jesus.
- **Elytra in the Nether**: The autopilot can fly under the Nether's roof as well ("Inside too"). It lands and walks when it finds no way through.

## What Jello remembers and sends

- What's inside the containers you or Jello AI open is now remembered on your computer for Jello AI, even with ContainerSearch off. Switching off ContainerSearch's "Remember containers" turns that off.
- A goal planned by an AI model now also tells the model about the schematic you have placed: its name, where it is, how far it is built, what is missing, and how much of that is in chests Jello knows. Everything else is as described in the beta 5.2 notes. With Ollama or "Built in" nothing leaves your computer.

## Known issues

- All of this was tried in singleplayer, not on servers.
- A goal that uses the building tools by itself, and a very large swap from start to end, haven't been tried.
- The Nether autopilot doesn't always get there by air: in our simulated mazes about 3 in 4 flights arrived, and the rest landed and walked.
- Built in reads English only, and the new text is in English in every language.
- Earlier known issues still apply.

## Compatible add-ons

The same as beta 5: Sodium, Lithium, FerriteCore, ImmediatelyFast, Entity Texture Features, Nuit and Nuit Interop, each made by its own authors and downloaded by the launcher, unmodified, from the address in `compatible-mods.json`. The full list, with authors, licences and source links, is in the beta 5 notes.
