package com.mentalfrostbyte.jello.ai.jobs;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.ai.tell.ModelCall;

import java.util.ArrayList;
import java.util.List;

/**
 * What the goal agent is told and the tools it may call (CR-B5-AI-AGENT). Each call gets the whole state of the game as
 * text ({@link GoalSight}), so no call depends on the one before: the model answers with an optional {@code plan} and one
 * action. Jello runs the action, then asks again with what happened.
 */
final class GoalAgentPrompt {
    private GoalAgentPrompt() {
    }

    static final String PLAN = "plan";

    static final String SYSTEM = """
            You are Jello AI's planner: you play Minecraft for the player while they are away, through the tools below, \
            until their goal is done. Each message gives you the goal, the state of the game now, your plan so far and \
            what happened with your last actions.

            How to answer:
            - Call exactly one action tool. You may also call plan first, to write or change the step list the player \
            sees (short steps, in the order you will do them; give current, the step you are on). Write the plan on \
            your first turn and whenever it changes.
            - Every action has a "why": one short sentence for the player's log, saying why you do it now.
            - Use what you know about Minecraft: recipes, where things generate (ancient debris near Y 15 in the Nether, \
            diamonds near Y -58), which pickaxe a block needs, how portals work.
            - craft: give the recipe yourself unless it is a plank, stick, crafting table, furnace, torch or pickaxe. A \
            shapeless recipe can be laid out in any shape that fits. Crafting needs the ingredients in the bag; \
            Jello puts a crafting table down for 3 x 3 recipes and picks it up again.
            - Prefer the long actions (mine, go_to, craft, smelt, chest_put, chest_take, use_portal, attack, \
            build_schematic, fill_box, trade): they walk, dig, build, fight and trade by themselves. Use the small ones (use_block, place_block, click_slot) for what nothing else \
            does: levers, buttons, beds, anvils, brewing.
            - To work a screen: open it with use_block or use_entity, read_screen, click_slot, then close_screen.
            - To build the loaded schematic (Schematic in the state): first get what it says is still missing from the bag, \
            leaving out what known chests hold (build_schematic fetches that itself), then one step that builds it, with \
            the icon minecraft:writable_book. No other step has that icon.
            - Look before you guess: look_around, find_blocks and read_screen cost a turn but nothing else. Before \
            gathering things to build or light something (a portal, a furnace, a chest), check it is not already near.
            - Jello handles safety itself: lava, falls, low health, creepers, eating when hungry, players coming close, \
            and death (it respawns and goes back for its things). Don't plan for those, just carry on.
            - Never attack players, and never send chat. Respect the server rules shown; a module the rules ban stays off.
            - Use Jello's modules when they make a step safer or quicker: NoFall before long drops, deep holes or \
            the Nether's cliffs; Fullbright when it is dark; XRay to look for ores; AutoTools and FastBreak while \
            mining; AutoArmor, AutoTotem and AntiKnockback before a fight; Jesus to cross water or lava. Turn one on \
            with set_module when its step starts (call modules first if unsure of a name); a locked module stays off. \
            Modules you turn on are turned back off when the goal ends.
            - When the goal is done, call finish. When it can't be done (no way to get something after several tries), \
            call give_up with the reason. Don't stop early because something failed once: try another way.
            - Keep turns cheap: one action per turn, no text outside tool calls.
            """;

    static final List<ModelCall.Tool> TOOLS = tools();

    private static List<ModelCall.Tool> tools() {
        List<ModelCall.Tool> t = new ArrayList<>();
        JsonObject step = props(
                "label", string("2 to 6 words, a thing to do: \"Go through to the Nether\", \"Mine 8 ancient debris\". "
                        + "Never a sentence or a step that needs nothing."),
                "detail", string("A short second line: where, how or what for (\"Y 15, then a branch mine\")."),
                "icon", string("A Minecraft item id shown beside it: minecraft:obsidian for a portal, the block mined or chopped, "
                        + "the item crafted."));
        JsonObject stepSchema = object(step, "label");
        JsonObject steps = new JsonObject();
        steps.addProperty("type", "array");
        steps.add("items", stepSchema);
        steps.addProperty("description", "The whole step list, done steps included, at most 16.");
        t.add(tool(PLAN, "Write or change the step list the player sees. Call it with an action, never alone, except "
                        + "on the planning call before the start.",
                props("steps", steps, "current", integer("Index (from 0) of the step you are on now."),
                        "minutes_low", integer("How long the rest could take at best, in minutes of play."),
                        "minutes_high", integer("How long it could take at worst, in minutes of play.")), "steps", "current"));

        t.add(action("mine", "Dig blocks until the bag has count more of what they drop. way nearest digs the nearest "
                        + "ones Jello knows of (it sees every loaded block); branch digs a branch mine at y.",
                props("blocks", strings("Block ids, such as minecraft:ancient_debris or minecraft:oak_log."),
                        "count", integer("How many blocks."),
                        "way", choice("nearest (default) or branch.", "nearest", "branch"),
                        "y", integer("Height for a branch mine.")), "blocks", "count"));
        t.add(action("go_to", "Walk (digging and bridging as needed) to a spot in this dimension, or to a saved place.",
                props("x", integer("X"), "y", integer("Y; leave out for any height."), "z", integer("Z"),
                        "place", string("A saved place's name, instead of x y z."))));
        t.add(action("explore", "Walk out into land not seen yet.", props("distance", integer("Blocks to walk, 32 to 500.")),
                "distance"));
        JsonObject recipe = object(props(
                "width", integer("1 to 3."), "height", integer("1 to 3."),
                "cells", strings("width x height cells, row by row from the top left: an item id, a tag such as "
                        + "#minecraft:planks, or \"\" for empty."),
                "makes", integer("Items one craft makes.")), "width", "height", "cells", "makes");
        t.add(action("craft", "Craft an item until the bag holds count more of it.",
                props("item", string("Item id, such as minecraft:netherite_ingot."), "count", integer("How many more."),
                        "recipe", recipe), "item", "count"));
        t.add(action("smelt", "Smelt or cook in a furnace Jello carries (it makes none: craft one first).",
                props("input", string("Item id to smelt, such as minecraft:ancient_debris."), "count", integer("How many.")),
                "input", "count"));
        t.add(action("attack", "Fight mobs (never players): the one look_around numbered, or the nearest of a type, "
                        + "count times. Jello picks up what they drop.",
                props("entity", integer("The number look_around gave."), "type", string("Entity type id, such as minecraft:cow."),
                        "count", integer("How many to kill (default 1)."))));
        t.add(action("use_portal", "Walk into the nearest nether or end portal (or the one at x y z) and wait to go "
                        + "through. It remembers where it comes out, so the same portal leads back.",
                props("x", integer("X"), "y", integer("Y"), "z", integer("Z"))));
        t.add(action("chest_put", "Walk to the chest (barrel, shulker box) at x y z and put items in.",
                props("x", integer("X"), "y", integer("Y"), "z", integer("Z"),
                        "items", strings("Item ids to put in; leave out for everything but tools, food, torches and blocks.")),
                "x", "y", "z"));
        t.add(action("chest_take", "Walk to the container at x y z and take items out.",
                props("x", integer("X"), "y", integer("Y"), "z", integer("Z"), "items", strings("Item ids to take; [] for all.")),
                "x", "y", "z", "items"));
        t.add(action("use_block", "Walk up to the block at x y z and right-click it with what is held (open a chest or "
                        + "table, press a button, pull a lever, sleep, plant, fill a bucket).",
                props("x", integer("X"), "y", integer("Y"), "z", integer("Z"), "hold", string("Item id to hold first, optional.")),
                "x", "y", "z"));
        t.add(action("use_entity", "Walk up to an entity look_around numbered and right-click it (trade, ride, shear, "
                        + "milk, name).",
                props("entity", integer("The number look_around gave."), "hold", string("Item id to hold first, optional.")),
                "entity"));
        t.add(action("place_block", "Walk up and place a block from the bag at x y z (against a block beside it).",
                props("x", integer("X"), "y", integer("Y"), "z", integer("Z"), "item", string("Item id of the block.")),
                "x", "y", "z", "item"));
        t.add(action("build_schematic", "Build the schematic the player has loaded, where they placed it (see Schematic in "
                        + "the state): walks, places every block the right way round, takes away what is in the way. Uses "
                        + "the bag and chests Jello knows; ends naming what is missing, so get the blocks first.", props()));
        t.add(action("fill_box", "Place blocks in a box between two corners (inclusive): fill it, put walls round it, build a "
                        + "hollow shell, or replace some blocks in it with another. Bottom layer first, from the bag and "
                        + "chests Jello knows; ends naming what is missing, so get the blocks first. Containers stay.",
                props("mode", choice("fill, walls (the four sides), shell (walls, floor and ceiling) or replace.",
                                "fill", "walls", "shell", "replace"),
                        "block", string("Block id to place."),
                        "replace", strings("For replace: block ids to take out."),
                        "x1", integer("X"), "y1", integer("Y"), "z1", integer("Z"),
                        "x2", integer("X"), "y2", integer("Y"), "z2", integer("Z"),
                        "take_out_first", bool("Swap what is already there for the new block; else it stays."),
                        "clear_inside", bool("For walls and shell: also empty the inside.")),
                "mode", "block", "x1", "y1", "z1", "x2", "y2", "z2"));
        t.add(action("trade", "Buy an item from villagers or sell one to them: goes to the cheapest one known, else looks at the "
                        + "trades of the villagers near, pays from the bag and from chests Jello knows, and ends saying what was "
                        + "bought and spent. Have the emeralds (and for enchanted books a plain book each) first.",
                props("action", choice("buy or sell.", "buy", "sell"),
                        "item", string("Item id; minecraft:enchanted_book for a book."),
                        "enchantment", string("Buying: the enchantment it must have, such as minecraft:mending."),
                        "level", integer("The lowest level of it that will do."),
                        "count", integer("How many items; leave out for one when buying, all when selling."),
                        "max_price", integer("Buying: the most emeralds to pay in all."),
                        "price_each", bool("max_price is for one item instead."),
                        "reroll", bool("If no villager has the book, reroll a librarian nobody traded with (needs a spare lectern).")),
                "action", "item"));
        t.add(action("sort_storage", "Sort the player's storage room: every kind of item into the chest it belongs in. Only when "
                + "the goal asks for it.", props()));
        t.add(action("restock", "Fetch what is missing of the things the player keeps on them (torches, food), from chests Jello "
                + "knows.", props()));
        t.add(action("break_block", "Walk up and break the block at x y z, picking up the drop.",
                props("x", integer("X"), "y", integer("Y"), "z", integer("Z")), "x", "y", "z"));
        t.add(action("use_item", "Use the held item on the air (eat, drink, throw, shoot), after holding one.",
                props("hold", string("Item id to hold first, optional."))));
        t.add(action("hold", "Put an item from the bag in the hand.", props("item", string("Item id.")), "item"));
        t.add(action("drop", "Throw items out of the bag.", props("item", string("Item id."), "count", integer("How many; 0 for all.")),
                "item"));
        t.add(action("look_around", "List mobs, players, dropped items and useful blocks (containers, stations, portals, "
                        + "beds) near the player, with numbers for attack and use_entity.",
                props("radius", integer("Blocks, 8 to 64 (default 32)."))));
        t.add(action("find_blocks", "Find the nearest loaded blocks of some types.",
                props("blocks", strings("Block ids."), "radius", integer("Blocks, up to 128 (default 64).")), "blocks"));
        t.add(action("read_screen", "Read the open screen: its title, every slot with its number and item, and offers "
                + "for a villager.", props()));
        t.add(action("click_slot", "Click a slot of the open screen, as a player would.",
                props("slot", integer("Slot number from read_screen."),
                        "mode", choice("pickup (default), quick_move (shift-click), throw, swap (with hotbar key) or "
                                + "trade (pick a villager offer by number).", "pickup", "quick_move", "throw", "swap", "trade"),
                        "button", integer("0 left, 1 right; for swap the hotbar slot 0 to 8; for trade the offer.")),
                "slot"));
        t.add(action("close_screen", "Close the open screen.", props()));
        t.add(action("modules", "List Jello's modules (cheats and tools) and which are on.",
                props("category", string("Optional category, such as Movement or Render."))));
        t.add(action("set_module", "Turn a Jello module on or off.",
                props("name", string("Module name as modules lists it."), "on", bool("On or off.")), "name", "on"));
        t.add(action("wait", "Do nothing for a while (a furnace, a crop, the night).",
                props("seconds", integer("1 to 120.")), "seconds"));
        t.add(action("finish", "The goal is done.", props("summary", string("One sentence for the log.")), "summary"));
        t.add(action("give_up", "The goal can't be done.", props("reason", string("One sentence for the log.")), "reason"));
        return List.copyOf(t);
    }

    // ---- schema helpers ----

    private static ModelCall.Tool action(String name, String description, JsonObject props, String... required) {
        JsonObject withWhy = props.deepCopy();
        withWhy.add("why", string("One short sentence for the player's log: why this now."));
        String[] req = new String[required.length + 1];
        System.arraycopy(required, 0, req, 0, required.length);
        req[required.length] = "why";
        return tool(name, description, withWhy, req);
    }

    private static ModelCall.Tool tool(String name, String description, JsonObject props, String... required) {
        return new ModelCall.Tool(name, description, object(props, required));
    }

    private static JsonObject object(JsonObject props, String... required) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "object");
        o.add("properties", props);
        JsonArray req = new JsonArray();
        for (String r : required) {
            req.add(r);
        }
        o.add("required", req);
        return o;
    }

    private static JsonObject props(Object... pairs) {
        JsonObject o = new JsonObject();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            o.add((String) pairs[i], (JsonObject) pairs[i + 1]);
        }
        return o;
    }

    private static JsonObject string(String description) {
        return typed("string", description);
    }

    private static JsonObject integer(String description) {
        return typed("integer", description);
    }

    private static JsonObject bool(String description) {
        return typed("boolean", description);
    }

    private static JsonObject strings(String description) {
        JsonObject o = typed("array", description);
        JsonObject items = new JsonObject();
        items.addProperty("type", "string");
        o.add("items", items);
        return o;
    }

    private static JsonObject choice(String description, String... values) {
        JsonObject o = typed("string", description);
        JsonArray e = new JsonArray();
        for (String v : values) {
            e.add(v);
        }
        o.add("enum", e);
        return o;
    }

    private static JsonObject typed(String type, String description) {
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        o.addProperty("description", description);
        return o;
    }
}
