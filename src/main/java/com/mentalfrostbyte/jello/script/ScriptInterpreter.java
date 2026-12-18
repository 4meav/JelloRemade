package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.jello.script.ScriptAst.Expr;
import com.mentalfrostbyte.jello.script.ScriptAst.Stmt;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Runs one block of a checked script. Every expression and statement costs a step; a run over its budget stops at once
 * with {@link Halt}. The only way out to the game is {@link Host}: its reads and its actions.
 */
final class ScriptInterpreter {
    /** The game, or the sandbox's made-up one. */
    interface Host {
        /** A read: Double, Boolean or String. */
        Object read(String name, List<Object> args);

        void act(String name, List<Object> args);
    }

    /** A run stopped early: over its budget, or a value it can't work with (dividing by zero). */
    static final class Halt extends RuntimeException {
        final boolean budget;

        Halt(String message, boolean budget) {
            super(message, null, false, false);
            this.budget = budget;
        }
    }

    /** How a run ended: the {@code if ...: stop} that ended it, if one did. */
    record Run(ScriptAst.@Nullable Guard stoppedBy, int steps) {
    }

    private final Map<String, Object> settings;
    private final Map<String, Object> event;
    private final Host host;
    private final int budget;
    private int steps;
    private ScriptAst.@Nullable Guard stoppedBy;

    private ScriptInterpreter(Map<String, Object> settings, Map<String, Object> event, Host host, int budget) {
        this.settings = settings;
        this.event = event;
        this.host = host;
        this.budget = budget;
    }

    /**
     * Runs {@code handler}'s body. {@code settings} by id; {@code event} the event's values by name ("amount", without
     * "event."). Throws {@link Halt}.
     */
    static Run run(ScriptAst.Handler handler, Map<String, Object> settings, Map<String, Object> event, Host host, int budget) {
        ScriptInterpreter i = new ScriptInterpreter(settings, event, host, budget);
        i.block(handler.body(), new Scope(null));
        return new Run(i.stoppedBy, i.steps);
    }

    private static final class Scope {
        final Map<String, Object> lets = new HashMap<>();
        final @Nullable Scope parent;

        Scope(@Nullable Scope parent) {
            this.parent = parent;
        }

        @Nullable Object get(String name) {
            for (Scope s = this; s != null; s = s.parent) {
                Object v = s.lets.get(name);
                if (v != null) {
                    return v;
                }
            }
            return null;
        }
    }

    /** Runs {@code body}; true when it stopped. */
    private boolean block(List<Stmt> body, Scope scope) {
        for (Stmt s : body) {
            this.step();
            switch (s) {
                case ScriptAst.Let let -> scope.lets.put(let.name(), this.eval(let.value(), scope));
                case ScriptAst.Stop stop -> {
                    return true;
                }
                case ScriptAst.Guard guard -> {
                    if (this.truth(guard.condition(), scope)) {
                        this.stoppedBy = guard;
                        return true;
                    }
                }
                case ScriptAst.If f -> {
                    boolean ran = false;
                    for (ScriptAst.Branch b : f.branches()) {
                        if (this.truth(b.condition(), scope)) {
                            ran = true;
                            if (this.block(b.body(), new Scope(scope))) {
                                return true;
                            }
                            break;
                        }
                    }
                    if (!ran && f.otherwise() != null && this.block(f.otherwise(), new Scope(scope))) {
                        return true;
                    }
                }
                case ScriptAst.Do d -> {
                    List<Object> args = new ArrayList<>(d.call().args().size());
                    for (Expr a : d.call().args()) {
                        args.add(this.eval(a, scope));
                    }
                    this.host.act(d.call().name(), args);
                }
            }
        }
        return false;
    }

    private boolean truth(Expr e, Scope scope) {
        return Boolean.TRUE.equals(this.eval(e, scope));
    }

    private void step() {
        if (++this.steps > this.budget) {
            throw new Halt(ScriptText.overBudget(this.budget), true);
        }
    }

    Object eval(Expr e, Scope scope) {
        this.step();
        return switch (e) {
            case ScriptAst.Num n -> n.value();
            case ScriptAst.Text t -> t.value();
            case ScriptAst.Bool b -> b.value();
            case ScriptAst.Name n -> this.name(n.name(), scope);
            case ScriptAst.Call c -> this.call(c, scope);
            case ScriptAst.Unary u -> u.op().equals("not") ? !Boolean.TRUE.equals(this.eval(u.operand(), scope))
                    : -num(this.eval(u.operand(), scope));
            case ScriptAst.Binary b -> this.binary(b, scope);
        };
    }

    private Object name(String name, Scope scope) {
        Object let = scope.get(name);
        if (let != null) {
            return let;
        }
        Object setting = this.settings.get(name);
        if (setting != null) {
            return setting;
        }
        if (name.startsWith("event.")) {
            Object v = this.event.get(name.substring("event.".length()));
            return v != null ? v : "";
        }
        return this.host.read(name, List.of());
    }

    private Object call(ScriptAst.Call c, Scope scope) {
        List<Object> args = new ArrayList<>(c.args().size());
        for (Expr a : c.args()) {
            args.add(this.eval(a, scope));
        }
        return switch (c.name()) {
            case "round" -> (double) Math.round(num(args.get(0)));
            case "abs" -> Math.abs(num(args.get(0)));
            case "min" -> Math.min(num(args.get(0)), num(args.get(1)));
            case "max" -> Math.max(num(args.get(0)), num(args.get(1)));
            case "contains" -> ScriptValues.text(args.get(0)).toLowerCase(Locale.ROOT).contains(ScriptValues.text(args.get(1)).toLowerCase(Locale.ROOT));
            default -> this.host.read(c.name(), args);
        };
    }

    private Object binary(ScriptAst.Binary b, Scope scope) {
        switch (b.op()) {
            case "and" -> {
                return this.truth(b.left(), scope) && this.truth(b.right(), scope);
            }
            case "or" -> {
                return this.truth(b.left(), scope) || this.truth(b.right(), scope);
            }
            default -> {
            }
        }
        Object l = this.eval(b.left(), scope);
        Object r = this.eval(b.right(), scope);
        return switch (b.op()) {
            case "==" -> same(l, r);
            case "!=" -> !same(l, r);
            case "<" -> num(l) < num(r);
            case "<=" -> num(l) <= num(r);
            case ">" -> num(l) > num(r);
            case ">=" -> num(l) >= num(r);
            case "+" -> {
                if (l instanceof String || r instanceof String) {
                    String s = ScriptValues.text(l) + ScriptValues.text(r);
                    yield s.length() > ScriptCatalogue.MAX_TEXT ? s.substring(0, ScriptCatalogue.MAX_TEXT) : s;
                }
                yield num(l) + num(r);
            }
            case "-" -> num(l) - num(r);
            case "*" -> num(l) * num(r);
            case "/" -> {
                double d = num(r);
                if (d == 0) {
                    throw new Halt(ScriptText.divideByZero(), false);
                }
                yield num(l) / d;
            }
            case "%" -> {
                double d = num(r);
                if (d == 0) {
                    throw new Halt(ScriptText.divideByZero(), false);
                }
                yield num(l) % d;
            }
            default -> throw new IllegalStateException(b.op());
        };
    }

    /** Text compares ignoring case; numbers by value. */
    private static boolean same(Object l, Object r) {
        if (l instanceof String a && r instanceof String b) {
            return a.equalsIgnoreCase(b);
        }
        if (l instanceof Double a && r instanceof Double b) {
            return Math.abs(a - b) < 1e-9;
        }
        return l.equals(r);
    }

    private static double num(Object v) {
        if (v instanceof Double d) {
            return d;
        }
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        return 0;
    }
}
