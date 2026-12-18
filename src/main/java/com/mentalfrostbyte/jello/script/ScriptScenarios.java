package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.script.ScriptAst.Expr;
import com.mentalfrostbyte.jello.script.ScriptAst.Stmt;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Test scenarios at the edges of a script's conditions: one where it should act, then one per condition turned the
 * other way, where it shouldn't ("Health drops to 5, no menu open" → acts; "Health 5, inventory open" and "Health 6" →
 * don't).
 */
final class ScriptScenarios {
    private static final int MAX_PER_BLOCK = 6;
    private static final int MAX = 8;

    /** One thing that has to hold for the block to act: a reading against a value. */
    private record Condition(String key, String read, String op, Object value, @Nullable String item) {
    }

    private ScriptScenarios() {
    }

    static List<ScriptModules.Scenario> of(ScriptChecker.Program program) {
        List<ScriptModules.Scenario> out = new ArrayList<>();
        int blocks = 0;
        for (ScriptAst.Handler h : program.script().handlers()) {
            List<Condition> path = new ArrayList<>();
            if (!path(h.body(), program, path)) {
                continue;
            }
            List<ScriptModules.Scenario> mine = forBlock(h, program, path);
            for (ScriptModules.Scenario s : mine) {
                if (out.size() < MAX) {
                    out.add(s);
                }
            }
            if (++blocks == 2 || out.size() >= MAX) {
                break;
            }
        }
        return List.copyOf(out);
    }

    // ---- what has to hold ------------------------------------------------------------------------------------------

    /** The conditions on the way to the first action in {@code body}; false when there is no action. */
    private static boolean path(List<Stmt> body, ScriptChecker.Program program, List<Condition> path) {
        for (Stmt s : body) {
            switch (s) {
                case ScriptAst.Guard g -> conditions(g.condition(), true, program, path);
                case ScriptAst.Do d -> {
                    return true;
                }
                case ScriptAst.If f -> {
                    for (ScriptAst.Branch b : f.branches()) {
                        List<Condition> inner = new ArrayList<>(path);
                        conditions(b.condition(), false, program, inner);
                        if (path(b.body(), program, inner)) {
                            path.clear();
                            path.addAll(inner);
                            return true;
                        }
                    }
                    if (f.otherwise() != null && f.branches().size() == 1) {
                        List<Condition> inner = new ArrayList<>(path);
                        conditions(f.branches().get(0).condition(), true, program, inner);
                        if (path(f.otherwise(), program, inner)) {
                            path.clear();
                            path.addAll(inner);
                            return true;
                        }
                    }
                }
                default -> {
                }
            }
        }
        return false;
    }

    /** What must hold for {@code e} to be true (or false, {@code negate}), as far as it splits into plain conditions. */
    private static void conditions(Expr e, boolean negate, ScriptChecker.Program program, List<Condition> out) {
        switch (e) {
            case ScriptAst.Unary u when u.op().equals("not") -> conditions(u.operand(), !negate, program, out);
            case ScriptAst.Binary b when b.op().equals("and") && !negate || b.op().equals("or") && negate -> {
                conditions(b.left(), negate, program, out);
                conditions(b.right(), negate, program, out);
            }
            case ScriptAst.Binary b when isComparison(b.op()) -> {
                Expr reading = b.left();
                Expr value = b.right();
                String op = b.op();
                if (constant(reading, program) != null && constant(value, program) == null) {
                    reading = b.right();
                    value = b.left();
                    op = ScriptWords.mirror(op);
                }
                Object v = constant(value, program);
                String key = key(reading);
                if (v == null || key == null) {
                    return;
                }
                if (negate) {
                    op = ScriptWords.negation(op);
                }
                if (v instanceof String && !op.equals("==") && !op.equals("!=")) {
                    return;
                }
                out.add(new Condition(key, read(reading), op, v, item(reading)));
            }
            case ScriptAst.Name n when isBoolRead(n.name()) -> out.add(new Condition(n.name(), n.name(), "==", !negate, null));
            default -> {
            }
        }
    }

    private static boolean isComparison(String op) {
        return switch (op) {
            case "==", "!=", "<", "<=", ">", ">=" -> true;
            default -> false;
        };
    }

    private static boolean isBoolRead(String name) {
        return name.equals("screen.open") || name.equals("player.on_ground") || name.equals("player.in_water") || name.equals("player.sneaking");
    }

    /** A literal or a setting's value now; null for anything that has to be read. */
    private static @Nullable Object constant(Expr e, ScriptChecker.Program program) {
        return switch (e) {
            case ScriptAst.Num n -> n.value();
            case ScriptAst.Text t -> t.value();
            case ScriptAst.Name n when program.settings().containsKey(n.name()) -> program.settings().get(n.name()).initial();
            default -> null;
        };
    }

    /** The scenario value's key for a reading: "player.health", "event.amount", "inventory.count(golden_apple)". */
    private static @Nullable String key(Expr reading) {
        return switch (reading) {
            case ScriptAst.Name n -> n.name().startsWith("event.") || ScriptCatalogue.spec(n.name()) != null ? n.name() : null;
            case ScriptAst.Call c when ScriptCatalogue.spec(c.name()) != null && c.args().size() == 1 && c.args().get(0) instanceof ScriptAst.Text t ->
                    ScriptSandbox.key(c.name(), List.of(t.value()));
            case ScriptAst.Call c when ScriptCatalogue.spec(c.name()) != null && c.args().size() == 1 && c.args().get(0) instanceof ScriptAst.Num num ->
                    ScriptSandbox.key(c.name(), List.of(num.value()));
            default -> null;
        };
    }

    private static String read(Expr reading) {
        return reading instanceof ScriptAst.Call c ? c.name() : ((ScriptAst.Name) reading).name();
    }

    private static @Nullable String item(Expr reading) {
        return reading instanceof ScriptAst.Call c && c.args().size() == 1 && c.args().get(0) instanceof ScriptAst.Text t ? t.value()
                : reading instanceof ScriptAst.Call c2 && c2.args().size() == 1 && c2.args().get(0) instanceof ScriptAst.Num n ? ScriptValues.show(n.value()) : null;
    }

    // ---- scenarios -------------------------------------------------------------------------------------------------

    private static List<ScriptModules.Scenario> forBlock(ScriptAst.Handler h, ScriptChecker.Program program, List<Condition> path) {
        String event = h.isEvery() ? "every" : h.event();
        List<ScriptModules.Scenario> out = new ArrayList<>();
        Map<String, Object> acting = new LinkedHashMap<>();
        for (Condition c : path) {
            acting.putIfAbsent(c.key(), satisfy(c, path));
        }
        eventArgs(h, acting);

        if (path.isEmpty()) {
            out.add(new ScriptModules.Scenario(ScriptWords.when(h), event, Map.copyOf(acting), true));
            return out;
        }

        List<String> words = new ArrayList<>();
        for (Condition c : path) {
            if (words.size() < 3 && acting.containsKey(c.key()) && !alreadySaid(c, path, words.size())) {
                words.add(phrase(c, acting.get(c.key()), event, true));
            }
        }
        out.add(new ScriptModules.Scenario(sentence(words), event, Map.copyOf(acting), true));

        // Each condition the other way, the rest as when it acts: switches first ("inventory open"), then numbers.
        List<Condition> order = new ArrayList<>();
        path.stream().filter(c -> c.value() instanceof Boolean).forEach(order::add);
        path.stream().filter(c -> !(c.value() instanceof Boolean)).forEach(order::add);
        for (int k = 0; k < order.size() && out.size() < MAX_PER_BLOCK; k++) {
            Condition c = order.get(k);
            int i = path.indexOf(c);
            if (firstFor(c, path) != i) {
                continue;
            }
            Object other = other(c);
            if (other == null) {
                continue;
            }
            Map<String, Object> values = new LinkedHashMap<>(acting);
            values.put(c.key(), other);
            if (c.value() instanceof Boolean) {
                // A flipped switch reads best with the rest of the situation: "Health 5, inventory open".
                List<String> w = new ArrayList<>();
                for (Condition d : path) {
                    if (firstFor(d, path) == path.indexOf(d) && w.size() < 3) {
                        w.add(phrase(d, values.get(d.key()), event, false));
                    }
                }
                out.add(new ScriptModules.Scenario(sentence(w), event, Map.copyOf(values), false));
            } else {
                out.add(new ScriptModules.Scenario(sentence(List.of(phrase(c, other, event, false))), event, Map.copyOf(values), false));
            }
        }
        return out;
    }

    /** {@code on key.pressed("r")} and {@code on player.near(8)} get their event filled in. */
    private static void eventArgs(ScriptAst.Handler h, Map<String, Object> values) {
        if (h.isEvery() || h.args().isEmpty()) {
            return;
        }
        if (h.event().equals("key.pressed") && h.args().get(0) instanceof ScriptAst.Text t) {
            values.putIfAbsent("event.key", t.value());
        } else if (h.event().equals("player.near") && h.args().get(0) instanceof ScriptAst.Num n) {
            values.putIfAbsent("event.distance", Math.max(1, n.value() - 1));
            values.putIfAbsent("event.player", "Steve");
        }
    }

    private static int firstFor(Condition c, List<Condition> path) {
        for (int i = 0; i < path.size(); i++) {
            if (path.get(i).key().equals(c.key())) {
                return i;
            }
        }
        return -1;
    }

    private static boolean alreadySaid(Condition c, List<Condition> path, int said) {
        return firstFor(c, path) != path.indexOf(c);
    }

    /** A value that meets every condition on this reading. */
    private static Object satisfy(Condition first, List<Condition> path) {
        if (!(first.value() instanceof Double)) {
            Object v = first.value();
            if (first.op().equals("!=")) {
                return other(first);
            }
            return v;
        }
        double lo = Double.NEGATIVE_INFINITY;
        double hi = Double.POSITIVE_INFINITY;
        Double exact = null;
        Double not = null;
        for (Condition c : path) {
            if (!c.key().equals(first.key()) || !(c.value() instanceof Double v)) {
                continue;
            }
            switch (c.op()) {
                case "<" -> hi = Math.min(hi, v - step(v));
                case "<=" -> hi = Math.min(hi, v);
                case ">" -> lo = Math.max(lo, v + step(v));
                case ">=" -> lo = Math.max(lo, v);
                case "==" -> exact = v;
                default -> not = v;
            }
        }
        if (exact != null) {
            return exact;
        }
        double value;
        if (lo != Double.NEGATIVE_INFINITY && hi != Double.POSITIVE_INFINITY) {
            value = lo <= hi ? (hi - lo >= 2 ? Math.floor((lo + hi) / 2) : hi) : hi;
        } else if (hi != Double.POSITIVE_INFINITY) {
            value = hi;
        } else if (lo != Double.NEGATIVE_INFINITY) {
            value = lo;
        } else {
            value = not != null ? not + 1 : 0;
        }
        if (not != null && value == not) {
            value += 1;
        }
        return value;
    }

    private static double step(double v) {
        return v == Math.rint(v) ? 1 : 0.5;
    }

    /** The value that turns this condition the other way, at its edge: "below 6" → 6. */
    private static @Nullable Object other(Condition c) {
        if (c.value() instanceof Boolean b) {
            return !b;
        }
        if (c.value() instanceof String s) {
            if (c.op().equals("!=")) {
                return s;
            }
            if (c.read().equals("player.dimension") || c.read().equals("event.dimension")) {
                return s.equalsIgnoreCase("overworld") ? "nether" : "overworld";
            }
            return s.isEmpty() ? "other" : "";
        }
        double v = (Double) c.value();
        return switch (c.op()) {
            case "<" -> v;
            case "<=" -> v + step(v);
            case ">" -> v;
            case ">=" -> v - step(v);
            case "==" -> v + 1;
            default -> v;
        };
    }

    // ---- words -----------------------------------------------------------------------------------------------------

    private static String sentence(List<String> words) {
        return ScriptValues.capitalise(String.join(", ", words));
    }

    /** One condition's value in a scenario's name: "health drops to 5", "no menu open", "2 × golden apple". */
    private static String phrase(Condition c, Object value, String event, boolean acting) {
        if (value instanceof Boolean b) {
            return switch (c.read()) {
                case "screen.open" -> b ? JelloText.t("script.scn.menu", "inventory open") : JelloText.t("script.scn.noMenu", "no menu open");
                case "player.on_ground" -> b ? JelloText.t("script.scn.ground", "on the ground") : JelloText.t("script.scn.air", "in the air");
                case "player.in_water" -> b ? JelloText.t("script.scn.water", "in water") : JelloText.t("script.scn.noWater", "out of water");
                case "player.sneaking" -> b ? JelloText.t("script.scn.sneak", "sneaking") : JelloText.t("script.scn.noSneak", "not sneaking");
                default -> c.read() + " " + b;
            };
        }
        String v = ScriptValues.display(value);
        if (value instanceof Double d) {
            String read = c.read();
            if ((read.equals("player.health") || read.equals("event.new")) && !event.equals("hunger.changed")) {
                return acting && event.equals("health.changed") && d < 20 ? JelloText.t("script.scn.healthDrops", "health drops to {0}", v)
                        : JelloText.t("script.scn.health", "health {0}", v);
            }
            if (read.equals("player.hunger") || read.equals("event.new")) {
                return acting && event.equals("hunger.changed") && d < 20 ? JelloText.t("script.scn.hungerDrops", "hunger drops to {0}", v)
                        : JelloText.t("script.scn.hunger", "hunger {0}", v);
            }
            return switch (read) {
                case "player.armor" -> JelloText.t("script.scn.armor", "armour {0}", v);
                case "player.max_health" -> JelloText.t("script.scn.maxHealth", "full health {0}", v);
                case "server.ping" -> JelloText.t("script.scn.ping", "ping {0} ms", v);
                case "world.time" -> JelloText.t("script.scn.time", "time of day {0}", v);
                case "player.y" -> JelloText.t("script.scn.height", "height {0}", v);
                case "player.x" -> "x " + v;
                case "player.z" -> "z " + v;
                case "inventory.count" -> JelloText.t("script.scn.count", "{0} × {1}", v, ScriptValues.itemName(c.item() == null ? "" : c.item()));
                case "players.nearby" -> JelloText.t("script.scn.nearby", "{0} players within {1} blocks", v, c.item() == null ? "" : c.item());
                case "event.amount" -> JelloText.t("script.scn.damage", "{0} damage", v);
                case "event.distance" -> JelloText.t("script.scn.distance", "a player {0} blocks away", v);
                case "event.old" -> JelloText.t("script.scn.before", "{0} before", v);
                default -> c.read() + " " + v;
            };
        }
        return switch (c.read()) {
            case "player.dimension", "event.dimension" -> JelloText.t("script.scn.dimension", "in the {0}", v);
            case "player.held_item" -> v.isEmpty() ? JelloText.t("script.scn.emptyHand", "empty hand")
                    : ScriptValues.an(ScriptValues.itemName(v)) ? JelloText.t("script.scn.holdingAn", "holding an {0}", ScriptValues.itemName(v))
                    : JelloText.t("script.scn.holding", "holding a {0}", ScriptValues.itemName(v));
            case "event.message" -> JelloText.t("script.scn.message", "chat says “{0}”", v);
            case "event.screen" -> JelloText.t("script.scn.screen", "{0} opens", v);
            default -> JelloText.t("script.scn.textValue", "{0} {1}", c.read(), ScriptText.quoted(v));
        };
    }
}
