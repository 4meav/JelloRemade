package com.mentalfrostbyte.jello.script;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything a script may name: the events it can wait for, the reads, the actions, and the few plain functions. The
 * checker, the interpreter and the writer's prompt ({@link ScriptModules#catalogue()}) all read this one list.
 */
final class ScriptCatalogue {
    /** A value's type. */
    enum Type {
        NUMBER,
        BOOL,
        TEXT,
        NONE;

        String word() {
            return switch (this) {
                case NUMBER -> "number";
                case BOOL -> "true/false";
                case TEXT -> "text";
                case NONE -> "nothing";
            };
        }
    }

    /**
     * One hook. {@code args} name and type its arguments; an event's arguments are given in {@code on} ({@code on
     * player.near(8)}), and {@code values} are what {@code event.<name>} holds while it runs.
     */
    record Spec(String name, ScriptModules.Hook.Kind kind, List<Arg> args, Type result, Map<String, Type> values,
                String description, boolean flagged) {
        String signature() {
            StringBuilder s = new StringBuilder(this.kind == ScriptModules.Hook.Kind.EVENT ? "on " + this.name : this.name);
            if (!this.args.isEmpty() || this.kind == ScriptModules.Hook.Kind.ACTION) {
                s.append('(');
                for (int i = 0; i < this.args.size(); i++) {
                    s.append(i == 0 ? "" : ", ").append(this.args.get(i).name()).append(": ").append(this.args.get(i).type().word());
                }
                s.append(')');
            }
            if (this.kind == ScriptModules.Hook.Kind.READ) {
                s.append(" → ").append(this.result.word());
            }
            if (!this.values.isEmpty()) {
                s.append("   event values: ");
                int i = 0;
                for (Map.Entry<String, Type> v : this.values.entrySet()) {
                    s.append(i++ == 0 ? "" : ", ").append("event.").append(v.getKey()).append(" (").append(v.getValue().word()).append(')');
                }
            }
            return s.toString();
        }
    }

    record Arg(String name, Type type) {
    }

    /** Categories a script module may go in. */
    static final List<String> CATEGORIES = List.of("Combat", "Movement", "Player", "Render", "World", "Item", "Misc");

    /** Operations one event may take before the module is switched off. */
    static final int OPS_PER_EVENT = 5000;
    /** Time one module may take in a tick, all its events together, before it is switched off. */
    static final long NANOS_PER_TICK = 2_000_000L;
    /** {@code every N ticks}: N from 1 to this (a minute). */
    static final int MAX_EVERY = 1200;
    /** Longest text a script may build or show. */
    static final int MAX_TEXT = 256;
    /** Most {@code setting} lines, and {@code on}/{@code every} blocks, in one script. */
    static final int MAX_SETTINGS = 12;
    static final int MAX_HANDLERS = 16;
    /** Most lines in a script. */
    static final int MAX_LINES = 400;

    private static final Map<String, Spec> SPECS = new LinkedHashMap<>();
    /** Plain functions: no game, no state. */
    private static final Map<String, Spec> FUNCTIONS = new LinkedHashMap<>();

    static {
        // events
        event("tick", List.of(), Map.of(), "Every game tick, 20 a second. Prefer every N ticks for anything that needn't run that often.");
        event("health.changed", List.of(), values("old", Type.NUMBER, "new", Type.NUMBER), "Your health went up or down (20 is full, 2 a heart).");
        event("hunger.changed", List.of(), values("old", Type.NUMBER, "new", Type.NUMBER), "Your hunger bar went up or down (20 is full).");
        event("damage.taken", List.of(), values("amount", Type.NUMBER), "You took damage; event.amount is how much health it cost.");
        event("key.pressed", List.of(new Arg("key", Type.TEXT)), values("key", Type.TEXT),
                "You pressed this key (a letter, a digit, or a name: \"space\", \"tab\", \"f6\"), with no menu open.");
        event("chat.received", List.of(), values("message", Type.TEXT), "A chat line arrived from the server; event.message is its plain text.");
        event("screen.opened", List.of(), values("screen", Type.TEXT),
                "A menu opened; event.screen is \"inventory\", \"chest\", \"chat\", \"pause\", \"death\" or \"other\".");
        event("screen.closed", List.of(), Map.of(), "The menu closed.");
        event("world.joined", List.of(), values("server", Type.TEXT), "You joined a world or server; event.server is its address, or \"singleplayer\".");
        event("dimension.changed", List.of(), values("dimension", Type.TEXT), "You changed dimension: \"overworld\", \"nether\" or \"end\".");
        event("player.near", List.of(new Arg("blocks", Type.NUMBER)), values("player", Type.TEXT, "distance", Type.NUMBER),
                "Another player came within this many blocks (1 to 64); once each time they come near.");

        // reads
        read("player.health", Type.NUMBER, "Your health, 0 to 20 (2 a heart; more with extra hearts).");
        read("player.max_health", Type.NUMBER, "Your full health, usually 20.");
        read("player.hunger", Type.NUMBER, "Your hunger bar, 0 to 20.");
        read("player.armor", Type.NUMBER, "Your armour points, 0 to 20.");
        read("player.x", Type.NUMBER, "Where you are: x.");
        read("player.y", Type.NUMBER, "Where you are: y (height).");
        read("player.z", Type.NUMBER, "Where you are: z.");
        read("player.dimension", Type.TEXT, "\"overworld\", \"nether\" or \"end\".");
        read("player.on_ground", Type.BOOL, "True while you stand on the ground.");
        read("player.in_water", Type.BOOL, "True while you are in water.");
        read("player.sneaking", Type.BOOL, "True while you sneak.");
        read("player.held_item", Type.TEXT, "The item in your main hand, as its id (\"golden_apple\"), or \"\" for none.");
        readFn("inventory.count", List.of(new Arg("item", Type.TEXT)), Type.NUMBER, "How many of this item (an id: \"golden_apple\") your inventory holds.");
        read("screen.open", Type.BOOL, "True while any menu is open (inventory, chest, chat, pause...).");
        readFn("players.nearby", List.of(new Arg("blocks", Type.NUMBER)), Type.NUMBER, "How many other players are within this many blocks (1 to 64).");
        read("world.time", Type.NUMBER, "Time of day, 0 to 23999 (0 sunrise, 6000 noon, 13000 night).");
        read("server.ping", Type.NUMBER, "Your ping to the server in milliseconds; 0 in single player.");

        // actions
        action("inventory.eat", List.of(new Arg("item", Type.TEXT)), "Eat or drink this item (an id) from your hotbar or inventory; nothing if you have none or are already eating.", false);
        action("inventory.use", List.of(new Arg("item", Type.TEXT)), "Use this item (an id) once from your hotbar or inventory, as a right click.", false);
        action("hotbar.select", List.of(new Arg("slot", Type.NUMBER)), "Select hotbar slot 1 to 9.", false);
        action("chat.local", List.of(new Arg("text", Type.TEXT)), "Show a chat line only you can see.", false);
        action("toast", List.of(new Arg("text", Type.TEXT)), "Show a Jello notification.", false);
        action("hud.text", List.of(new Arg("text", Type.TEXT)), "Show a small line of text on your HUD until it changes.", false);
        action("hud.clear", List.of(), "Remove this module's HUD line.", false);
        action("module.on", List.of(new Arg("name", Type.TEXT)), "Switch another Jello module on, by its name.", false);
        action("module.off", List.of(new Arg("name", Type.TEXT)), "Switch another Jello module off, by its name.", false);
        action("ai.go_to", List.of(new Arg("x", Type.NUMBER), new Arg("y", Type.NUMBER), new Arg("z", Type.NUMBER)), "Ask Jello AI to walk to x y z.", false);
        action("ai.stop", List.of(), "Stop what Jello AI is doing.", false);
        action("chat.send", List.of(new Arg("text", Type.TEXT)), "Send a chat message to the server for everyone to see; at most once every 3 seconds.", true);

        // plain functions
        fn("round", List.of(new Arg("x", Type.NUMBER)), Type.NUMBER, "x rounded to a whole number.");
        fn("abs", List.of(new Arg("x", Type.NUMBER)), Type.NUMBER, "x without its sign.");
        fn("min", List.of(new Arg("a", Type.NUMBER), new Arg("b", Type.NUMBER)), Type.NUMBER, "The smaller of a and b.");
        fn("max", List.of(new Arg("a", Type.NUMBER), new Arg("b", Type.NUMBER)), Type.NUMBER, "The larger of a and b.");
        fn("contains", List.of(new Arg("text", Type.TEXT), new Arg("part", Type.TEXT)), Type.BOOL, "True when text contains part, ignoring case.");
    }

    private ScriptCatalogue() {
    }

    static @Nullable Spec spec(String name) {
        return SPECS.get(name);
    }

    static @Nullable Spec function(String name) {
        return FUNCTIONS.get(name);
    }

    static List<Spec> specs() {
        return List.copyOf(SPECS.values());
    }

    static List<Spec> functions() {
        return List.copyOf(FUNCTIONS.values());
    }

    /** The facade's view, with the reference text the writer's prompt is built from. */
    static ScriptModules.Catalogue catalogue() {
        List<ScriptModules.Hook> hooks = new ArrayList<>();
        for (Spec s : SPECS.values()) {
            hooks.add(new ScriptModules.Hook(s.name(), s.kind(), s.signature(), s.description(), s.flagged()));
        }
        StringBuilder text = new StringBuilder(LANGUAGE);
        text.append("\nCategories: ").append(String.join(", ", CATEGORIES)).append(".\n");
        section(text, "Events (on <event> { ... })", ScriptModules.Hook.Kind.EVENT);
        section(text, "Reads (use in expressions)", ScriptModules.Hook.Kind.READ);
        section(text, "Actions (statements)", ScriptModules.Hook.Kind.ACTION);
        text.append("\nFunctions:\n");
        for (Spec f : FUNCTIONS.values()) {
            text.append("- ").append(f.signature()).append(" → ").append(f.result().word()).append(": ").append(f.description()).append('\n');
        }
        return new ScriptModules.Catalogue(LANGUAGE, CATEGORIES, List.copyOf(hooks), text.toString());
    }

    private static void section(StringBuilder text, String title, ScriptModules.Hook.Kind kind) {
        text.append('\n').append(title).append(":\n");
        for (Spec s : SPECS.values()) {
            if (s.kind() == kind) {
                text.append("- ").append(s.signature()).append(": ").append(s.description()).append(s.flagged() ? " (named in the safety checks)" : "").append('\n');
            }
        }
    }

    static final String LANGUAGE = """
            Jello script: a small language for Jello modules. A script can only use the events, reads, actions and
            functions listed below; there are no files, network, processes, loops, imports or Java.

            module "Name" in Category              the first line; the name is shown in Click GUI
            setting id = slider(default, min, max) a number setting (whole numbers unless a value has a decimal point)
            setting id = toggle(true)              an on/off setting
            setting id = choice("A", "B", "C")     a choice; the first is the default
            on <event> { ... }                     runs when the event happens; on player.near(8) { ... } takes its value
            every N ticks { ... }                  runs every N ticks (20 ticks = 1 second; N from 1 to 1200)
            let name = expression                  a name for a value, inside a block
            if condition: stop                     ends this run of the block
            if condition { ... } else if condition { ... } else { ... }
            action(arguments)                      an action, as its own line: inventory.eat("golden_apple")
            # a comment, to the end of the line

            Expressions: numbers (6, 0.5), "text" (\\" and \\\\ inside), true, false, settings and let names by name,
            reads (player.health, inventory.count("golden_apple")), event values (event.amount), + - * / %%,
            == != < <= > >=, and, or, not, ( ). + joins text: "Ping: " + server.ping.
            Item ids are Minecraft's without "minecraft:" ("golden_apple", "cooked_beef").
            Each run has a budget of %d steps; a module that runs too long is switched off. Actions are rate-limited;
            chat.send at most once every 3 seconds.
            """.formatted(OPS_PER_EVENT);

    // ---- building the list -----------------------------------------------------------------------------------------

    private static Map<String, Type> values(Object... pairs) {
        Map<String, Type> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], (Type) pairs[i + 1]);
        }
        return map;
    }

    private static void event(String name, List<Arg> args, Map<String, Type> values, String description) {
        SPECS.put(name, new Spec(name, ScriptModules.Hook.Kind.EVENT, args, Type.NONE, values, description, false));
    }

    private static void read(String name, Type result, String description) {
        SPECS.put(name, new Spec(name, ScriptModules.Hook.Kind.READ, List.of(), result, Map.of(), description, false));
    }

    private static void readFn(String name, List<Arg> args, Type result, String description) {
        SPECS.put(name, new Spec(name, ScriptModules.Hook.Kind.READ, args, result, Map.of(), description, false));
    }

    private static void action(String name, List<Arg> args, String description, boolean flagged) {
        SPECS.put(name, new Spec(name, ScriptModules.Hook.Kind.ACTION, args, Type.NONE, Map.of(), description, flagged));
    }

    private static void fn(String name, List<Arg> args, Type result, String description) {
        FUNCTIONS.put(name, new Spec(name, ScriptModules.Hook.Kind.READ, args, result, Map.of(), description, false));
    }
}
