# Jello client 6.0.0 beta 5.2.1

A small update to beta 5.2 for Minecraft 26.4.1. Any Jello launcher from beta 5 on installs it; the newest is launcher beta 5.2.

## What's new in beta 5.2.1

### Overnight goals

- **Go home across dimensions.** With "When it's done: Go home", a goal that ends in the Nether (or the End) now comes home to the overworld. The AI model is told where your home is and to go back through a portal before it finishes; if it finishes on the far side anyway, Jello goes back through the portal it came by and then walks home. Before, a goal that ended in another dimension than your home just stopped there.
- **Steadier after a portal.** After going through a portal, Jello waits a moment for the blocks around you to load before planning the next walk.
- **Uses Jello's modules when they help.** The AI model is now asked to turn on modules that make a step safer or quicker: NoFall before long drops, Fullbright in the dark, XRay to look for ores, AutoTools and FastBreak while mining, AutoArmor, AutoTotem and AntiKnockBack before a fight, Jesus to cross water or lava. A module this server's rules ban stays off, and every module a goal turns on is turned off again when it ends.

Home is the waypoint with the Home icon (or, if there is none, a waypoint named "home"). Each dimension can have its own.

## What an overnight goal sends

Unchanged from beta 5.2: on every step, your coordinates, your whole bag, what's within 16 blocks (other players' names too), the modules that are on and any open screen go to the AI service you chose. With Ollama nothing leaves your computer. The saved places it sends now include which one is your home.

## Compatible add-ons

The same as beta 5: Sodium, Lithium, FerriteCore, ImmediatelyFast, Entity Texture Features, Nuit and Nuit Interop, each made by its own authors and downloaded by the launcher, unmodified, from the address in `compatible-mods.json`. The full list, with authors, licences and source links, is in the beta 5 notes.

## Known issues

- Overnight goals were tried in singleplayer, with Claude Haiku, only.
- The new text is in English in every language.
- Beta 5.2's known issues still apply.
