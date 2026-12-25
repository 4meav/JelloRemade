# Jello client 6.0.0 beta 5.4

Beta 5.4 puts Jello's in-game screens into one window, the Jello Hub, and teaches Jello AI to design buildings, sort a storage room, trade with villagers and write you a report. It is for Minecraft Java Edition 26.4.1.

This is a beta. Expect rough edges, and keep a backup of worlds you care about. Any Jello launcher from beta 5 on installs it; the newest is launcher beta 5.2.

## What's new in beta 5.4

### Jello Hub

- **One window**: Home, Jello AI, Map, Friends, Library, Wardrobe, Plugins and Settings are now pages of one window. The pause menu has one Jello button in place of four. The Click GUI and the main menu's own screens stay as they were.
- **Keys**: **J** opens and closes the hub. **Y** opens Friends, or Orbit from the main menu. If you still had both old default keys, they change once by themselves; keys you picked yourself stay. "Next job" on a Jello AI card is now **U**. M, Left Alt and Right Shift work as before.

### Design a build

- **Say what you want**: "A small oak cabin with a porch" becomes a building you can turn and zoom, made of its real blocks. Ask for changes, or undo them. Nothing is placed until you press Build. In chat: `.ai design`.
- Without an AI model, Jello draws seven simple shapes of its own: cabin, house, tower, wall, bridge, pen and platform.

### Schematics

- **New screen**: Place, swap blocks (a whole wood type at once, too), repeat in a row or grid, mirror every other copy, and see the materials.
- **Get materials first**: Jello AI gets what is missing from chests it knows, by mining, crafting and smelting, and says what it can't get.

### Storage

- **A storage room that sorts itself**: Mark the room once. Jello AI shows its plan with the reasons, then puts every kind of item in its chest. It follows your rules, signs and item frames.
- **Keep on me**: Say what you always want to carry, and Jello AI fetches it. It can also restock before or during long jobs (both off until you switch them on).

### Trading

- **Buy and sell**: `.ai buy`, `.ai sell`, the Trade screen, or one sentence in Tell Jello. It picks the best villager it knows, never pays more than your highest price, and can reroll a librarian for a book.

### Reports

- **What it did while you were away**: Each job gets a report with what it got, what went wrong, pictures, and its way on the map. A short summary shows when you come back.
- **Discord**: Jello can send a message when a job is done, is stuck, or you died. Off until you add your own webhook.

### Plugin store

- Find, install, update and remove Jello plugins inside the game. The store's list comes from the internet and isn't online yet, so the store is empty for now. Seed Cracker is still available in the launcher, under Mods.

### Fixed

- A fall or low health no longer stops a Jello AI job for good. It eats, heals and goes on by itself.
- Mining looks again before it says there is no more ore, and picks up what its ores dropped.
- Climbing off a chest no longer opens it.

## What Jello remembers and sends

- **Reports and pictures** of Jello AI's jobs are kept on your computer, the last 100 for each world. The pictures are taken by themselves while a job runs. You can switch them off, or keep fewer reports, in the hub under Jello AI › Setup › Reports.
- **Discord messages** go to the webhook you add, and nowhere else. They say what the job was, what it got and how it ended. Coordinates, the server or world name, player names and pictures are left out unless you switch each one on. The webhook's address is stored like Jello's other keys.
- **Design a build** with an AI model sends your words and the design so far to the provider you picked. With Ollama or "Built in" nothing leaves your computer.
- Your storage room, its rules and what you keep on you are saved on your computer.

## Known issues

- All of this was tried in singleplayer, not on servers. The Friends pages of the hub were tried with a stand-in for the Orbit server, and no message has been sent to a real Discord channel yet.
- Installing a plugin from the store hasn't been tried with a real download.
- Materials only come from chests you have opened or marked as storage. A chest nearby that was never opened is ignored.
- Sorting, restocking, trading and getting materials don't work in Jello Legit.
- Built in reads English only, and the new text is in English in every language.
- Earlier known issues still apply.

## Compatible add-ons

The same as beta 5: Sodium, Lithium, FerriteCore, ImmediatelyFast, Entity Texture Features, Nuit and Nuit Interop, each made by its own authors and downloaded by the launcher, unmodified, from the address in `compatible-mods.json`. The full list, with authors, licences and source links, is in the beta 5 notes.
