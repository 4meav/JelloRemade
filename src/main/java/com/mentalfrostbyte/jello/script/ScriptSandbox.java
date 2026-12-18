package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs a checked script against a made-up player and world ({@link ScriptModules.Scenario}). Nothing in the game is read
 * or changed; actions change the made-up state ("Ate a golden apple · health 5 → 9").
 */
final class ScriptSandbox implements ScriptInterpreter.Host {
    /** Food: hunger it fills, health it gives back, and whether you can eat it full. */
    private record Food(int hunger, int health, boolean always) {
    }

    private static final Map<String, Food> FOOD = new HashMap<>();

    static {
        FOOD.put("golden_apple", new Food(4, 4, true));
        FOOD.put("enchanted_golden_apple", new Food(4, 8, true));
        FOOD.put("chorus_fruit", new Food(4, 0, true));
        FOOD.put("honey_bottle", new Food(6, 0, true));
        FOOD.put("milk_bucket", new Food(0, 0, true));
        FOOD.put("potion", new Food(0, 0, true));
        FOOD.put("cooked_beef", new Food(8, 0, false));
        FOOD.put("cooked_porkchop", new Food(8, 0, false));
        FOOD.put("pumpkin_pie", new Food(8, 0, false));
        FOOD.put("rabbit_stew", new Food(10, 0, false));
        FOOD.put("cooked_chicken", new Food(6, 0, false));
        FOOD.put("cooked_mutton", new Food(6, 0, false));
        FOOD.put("cooked_salmon", new Food(6, 0, false));
        FOOD.put("golden_carrot", new Food(6, 0, false));
        FOOD.put("mushroom_stew", new Food(6, 0, false));
        FOOD.put("beetroot_soup", new Food(6, 0, false));
        FOOD.put("bread", new Food(5, 0, false));
        FOOD.put("baked_potato", new Food(5, 0, false));
        FOOD.put("cooked_cod", new Food(5, 0, false));
        FOOD.put("apple", new Food(4, 0, false));
        FOOD.put("carrot", new Food(3, 0, false));
        FOOD.put("cookie", new Food(2, 0, false));
        FOOD.put("melon_slice", new Food(2, 0, false));
        FOOD.put("sweet_berries", new Food(2, 0, false));
        FOOD.put("dried_kelp", new Food(1, 0, false));
        FOOD.put("potato", new Food(1, 0, false));
        FOOD.put("beetroot", new Food(1, 0, false));
    }

    private final Map<String, Object> values;
    private final List<String> lines = new ArrayList<>();

    private ScriptSandbox(Map<String, Object> values) {
        this.values = values;
    }

    static ScriptModules.TestRun test(ScriptChecker.Program program, List<ScriptModules.Scenario> scenarios) {
        List<ScriptModules.Result> results = new ArrayList<>();
        for (ScriptModules.Scenario scenario : scenarios) {
            results.add(run(program, scenario));
        }
        return new ScriptModules.TestRun(List.copyOf(results), List.of());
    }

    static ScriptModules.Result run(ScriptChecker.Program program, ScriptModules.Scenario scenario) {
        Map<String, Object> values = new LinkedHashMap<>(scenario.values());
        Map<String, Object> event = eventValues(scenario, values);
        ScriptSandbox box = new ScriptSandbox(values);
        Map<String, Object> settings = new HashMap<>();
        program.settings().forEach((id, s) -> settings.put(id, s.initial()));

        boolean matched = false;
        ScriptAst.Guard stoppedBy = null;
        ScriptAst.Handler stoppedIn = null;
        String problem = null;
        for (ScriptAst.Handler h : program.script().handlers()) {
            if (!matches(h, scenario, event)) {
                continue;
            }
            matched = true;
            try {
                ScriptInterpreter.Run run = ScriptInterpreter.run(h, settings, event, box, ScriptCatalogue.OPS_PER_EVENT);
                if (run.stoppedBy() != null && stoppedBy == null) {
                    stoppedBy = run.stoppedBy();
                    stoppedIn = h;
                }
            } catch (ScriptInterpreter.Halt halt) {
                problem = halt.getMessage();
                break;
            }
        }

        List<String> actions = List.copyOf(box.lines);
        String outcome;
        if (problem != null) {
            outcome = problem;
        } else if (!actions.isEmpty()) {
            outcome = String.join("; ", actions);
        } else if (!matched) {
            outcome = JelloText.t("script.test.noBlock", "Nothing in the script runs on this");
        } else if (stoppedBy != null && stoppedBy.condition() instanceof ScriptAst.Name n && n.name().equals("screen.open")) {
            outcome = JelloText.t("script.test.waited", "Waited · a menu is open");
        } else if (stoppedBy != null) {
            outcome = JelloText.t("script.test.didNothingBecause", "Did nothing · {0}",
                    ScriptWords.condition(program.settings(), stoppedIn, stoppedBy.condition(), false));
        } else {
            outcome = JelloText.t("script.test.didNothing", "Did nothing");
        }
        boolean passed = problem == null && (scenario.expectAction() == null || scenario.expectAction() == !actions.isEmpty());
        return new ScriptModules.Result(scenario, outcome, actions, passed, problem);
    }

    /** The event's values ("amount"), from the scenario's "event.amount", with health and hunger events filled in. */
    private static Map<String, Object> eventValues(ScriptModules.Scenario scenario, Map<String, Object> values) {
        Map<String, Object> event = new HashMap<>();
        values.forEach((k, v) -> {
            if (k.startsWith("event.")) {
                event.put(k.substring("event.".length()), v);
            }
        });
        String read = switch (scenario.event()) {
            case "health.changed" -> "player.health";
            case "hunger.changed" -> "player.hunger";
            default -> null;
        };
        if (read != null) {
            Object now = values.containsKey(read) ? values.get(read) : event.get("new");
            double n = now instanceof Double d ? d : 20.0;
            values.putIfAbsent(read, n);
            event.putIfAbsent("new", n);
            event.putIfAbsent("old", n < 20 ? 20.0 : n - 1);
        }
        if (scenario.event().equals("damage.taken")) {
            event.putIfAbsent("amount", 2.0);
        }
        return event;
    }

    private static boolean matches(ScriptAst.Handler h, ScriptModules.Scenario scenario, Map<String, Object> event) {
        if (scenario.event().equals("every")) {
            return h.isEvery();
        }
        if (h.isEvery() || !h.event().equals(scenario.event())) {
            return false;
        }
        if (h.event().equals("key.pressed") && event.get("key") instanceof String key && h.args().get(0) instanceof ScriptAst.Text t) {
            return key.equalsIgnoreCase(t.value());
        }
        if (h.event().equals("player.near") && event.get("distance") instanceof Double d && h.args().get(0) instanceof ScriptAst.Num n) {
            return d <= n.value();
        }
        return true;
    }

    // ---- reads -----------------------------------------------------------------------------------------------------

    static String key(String name, List<Object> args) {
        if (args.isEmpty()) {
            return name;
        }
        StringBuilder k = new StringBuilder(name).append('(');
        for (int i = 0; i < args.size(); i++) {
            Object a = args.get(i);
            k.append(i == 0 ? "" : ",").append(name.equals("inventory.count") ? ScriptValues.itemId(ScriptValues.text(a)) : ScriptValues.text(a));
        }
        return k.append(')').toString();
    }

    @Override
    public Object read(String name, List<Object> args) {
        Object v = this.values.get(key(name, args));
        return v != null ? v : fallback(name);
    }

    /** What a read is when the scenario doesn't say: full health, no menu, 64 of every item, alone, noon. */
    static Object fallback(String name) {
        return switch (name) {
            case "player.health", "player.max_health", "player.hunger" -> 20.0;
            case "player.armor", "player.x", "player.z", "players.nearby", "server.ping" -> 0.0;
            case "player.y" -> 64.0;
            case "player.dimension" -> "overworld";
            case "player.on_ground" -> true;
            case "player.in_water", "player.sneaking", "screen.open" -> false;
            case "player.held_item" -> "";
            case "inventory.count" -> 64.0;
            case "world.time" -> 6000.0;
            default -> 0.0;
        };
    }

    private double number(String key, String name) {
        Object v = this.values.get(key);
        return v instanceof Double d ? d : (Double) fallback(name);
    }

    // ---- actions ---------------------------------------------------------------------------------------------------

    @Override
    public void act(String name, List<Object> args) {
        String text = args.isEmpty() ? "" : ScriptValues.text(args.get(0));
        switch (name) {
            case "inventory.eat" -> this.eat(ScriptValues.itemId(text));
            case "inventory.use" -> {
                String id = ScriptValues.itemId(text);
                String item = ScriptValues.itemName(id);
                boolean an = ScriptValues.an(item);
                if (Boolean.TRUE.equals(this.values.get("screen.open"))) {
                    this.lines.add(an ? JelloText.t("script.test.menuUseAn", "Couldn't use an {0} with a menu open", item)
                            : JelloText.t("script.test.menuUse", "Couldn't use a {0} with a menu open", item));
                    return;
                }
                String key = "inventory.count(" + id + ")";
                double count = this.number(key, "inventory.count");
                if (count < 1) {
                    this.lines.add(JelloText.t("script.test.noneToUse", "Had no {0} to use", ScriptValues.itemName(id)));
                    return;
                }
                this.values.put(key, count - 1);
                this.lines.add(an ? JelloText.t("script.test.usedAn", "Used an {0}", item) : JelloText.t("script.test.used", "Used a {0}", item));
            }
            case "hotbar.select" -> {
                double slot = args.get(0) instanceof Double d ? d : 0;
                if (slot < 1 || slot > 9 || slot != Math.rint(slot)) {
                    this.lines.add(JelloText.t("script.test.noSlot", "There is no hotbar slot {0}: slots are 1 to 9", ScriptValues.display(slot)));
                } else {
                    this.lines.add(JelloText.t("script.test.selected", "Selected hotbar slot {0}", ScriptValues.display(slot)));
                }
            }
            case "chat.local" -> this.lines.add(JelloText.t("script.test.chatLocal", "Showed “{0}” in your chat", text));
            case "toast" -> this.lines.add(JelloText.t("script.test.toast", "Showed a notification: “{0}”", text));
            case "hud.text" -> this.lines.add(JelloText.t("script.test.hud", "Showed “{0}” on your HUD", text));
            case "hud.clear" -> this.lines.add(JelloText.t("script.test.hudClear", "Cleared its line on your HUD"));
            case "module.on" -> this.lines.add(JelloText.t("script.test.moduleOn", "Switched {0} on", text));
            case "module.off" -> this.lines.add(JelloText.t("script.test.moduleOff", "Switched {0} off", text));
            case "ai.go_to" -> this.lines.add(JelloText.t("script.test.goTo", "Asked Jello AI to walk to {0} {1} {2}",
                    ScriptValues.display(args.get(0)), ScriptValues.display(args.get(1)), ScriptValues.display(args.get(2))));
            case "ai.stop" -> this.lines.add(JelloText.t("script.test.aiStop", "Stopped Jello AI"));
            case "chat.send" -> this.lines.add(JelloText.t("script.test.chatSend", "Sent “{0}” in chat", text));
            default -> this.lines.add(name);
        }
    }

    private void eat(String id) {
        String item = ScriptValues.itemName(id);
        boolean an = ScriptValues.an(item);
        if (Boolean.TRUE.equals(this.values.get("screen.open"))) {
            this.lines.add(an ? JelloText.t("script.test.menuEatAn", "Couldn't eat an {0} with a menu open", item)
                    : JelloText.t("script.test.menuEat", "Couldn't eat a {0} with a menu open", item));
            return;
        }
        String key = "inventory.count(" + id + ")";
        double count = this.number(key, "inventory.count");
        if (count < 1) {
            this.lines.add(JelloText.t("script.test.noneToEat", "Had no {0} to eat", ScriptValues.itemName(id)));
            return;
        }
        Food food = FOOD.get(id);
        double hunger = this.number("player.hunger", "player.hunger");
        if (food != null && !food.always() && hunger >= 20) {
            this.lines.add(an ? JelloText.t("script.test.notHungryAn", "Wasn't hungry enough to eat an {0}", item)
                    : JelloText.t("script.test.notHungry", "Wasn't hungry enough to eat a {0}", item));
            return;
        }
        this.values.put(key, count - 1);
        if (food == null) {
            this.lines.add(ate(item, an));
            return;
        }
        double health = this.number("player.health", "player.health");
        double max = this.number("player.max_health", "player.max_health");
        double newHealth = Math.min(max, health + food.health());
        double newHunger = Math.min(20, hunger + food.hunger());
        this.values.put("player.health", newHealth);
        this.values.put("player.hunger", newHunger);
        String was;
        String now;
        if (newHealth != health) {
            was = ScriptValues.display(health);
            now = ScriptValues.display(newHealth);
            this.lines.add(an ? JelloText.t("script.test.ateHealthAn", "Ate an {0} · health {1} → {2}", item, was, now)
                    : JelloText.t("script.test.ateHealth", "Ate a {0} · health {1} → {2}", item, was, now));
        } else if (newHunger != hunger) {
            was = ScriptValues.display(hunger);
            now = ScriptValues.display(newHunger);
            this.lines.add(an ? JelloText.t("script.test.ateHungerAn", "Ate an {0} · hunger {1} → {2}", item, was, now)
                    : JelloText.t("script.test.ateHunger", "Ate a {0} · hunger {1} → {2}", item, was, now));
        } else {
            this.lines.add(ate(item, an));
        }
    }

    private static String ate(String item, boolean an) {
        return an ? JelloText.t("script.test.ateAn", "Ate an {0}", item) : JelloText.t("script.test.ate", "Ate a {0}", item);
    }

    /** For tests: a value after the run. */
    @Nullable Object value(String key) {
        return this.values.get(key);
    }
}
