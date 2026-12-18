package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.jello.script.ScriptAst.Expr;
import com.mentalfrostbyte.jello.script.ScriptAst.Pos;
import com.mentalfrostbyte.jello.script.ScriptAst.Stmt;
import com.mentalfrostbyte.jello.script.ScriptCatalogue.Spec;
import com.mentalfrostbyte.jello.script.ScriptCatalogue.Type;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Checks a parsed script against {@link ScriptCatalogue}: every name resolves, every value has the right type, the limits
 * hold. What it finds is a {@link Program}: the script with its settings, hooks and actions, ready for the interpreter.
 */
final class ScriptChecker {
    static final int MAX_NAME = 32;
    static final int MAX_NEAR = 64;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9 ]+");
    private static final Set<String> RESERVED = Set.of("event", "player", "inventory", "screen", "players", "world", "server",
            "hotbar", "chat", "toast", "hud", "module", "ai", "round", "abs", "min", "max", "contains");
    /** Key names {@code on key.pressed("...")} takes besides a letter or a digit. */
    static final Set<String> KEYS = Set.of("space", "tab", "enter", "backspace", "escape", "left_shift", "right_shift",
            "left_control", "right_control", "left_alt", "right_alt", "up", "down", "left", "right", "insert", "delete",
            "home", "end", "page_up", "page_down", "caps_lock", "grave_accent", "minus", "equal", "left_bracket",
            "right_bracket", "backslash", "semicolon", "apostrophe", "comma", "period", "slash",
            "f1", "f2", "f3", "f4", "f5", "f6", "f7", "f8", "f9", "f10", "f11", "f12");

    /** A checked setting: its facade view and its value when the script starts. */
    /**
     * A setting: what the card and Click GUI show, its starting value, and its label in English. Configs keep a setting
     * by its id; before they did, by its label, which was English for most players ({@link ScriptModule} reads that once).
     */
    record SettingInfo(ScriptModules.Setting view, Object initial, String english) {
        SettingInfo(ScriptModules.Setting view, Object initial) {
            this(view, initial, view.label());
        }
    }

    /** A checked script. {@code settings} keep source order. */
    record Program(ScriptAst.Script script, String id, String name, String category, Map<String, SettingInfo> settings,
                   List<String> hooks, List<String> actions) {
    }

    private final List<ScriptModules.Problem> problems;
    private final Map<String, SettingInfo> settings = new LinkedHashMap<>();
    private final Set<String> hooks = new LinkedHashSet<>();
    private final Set<String> actions = new LinkedHashSet<>();
    @Nullable
    private String moduleName;

    private ScriptChecker(List<ScriptModules.Problem> problems) {
        this.problems = problems;
    }

    /** Parses and checks; null when there are problems (they are added to {@code problems}). */
    static @Nullable Program check(String source, List<ScriptModules.Problem> problems) {
        ScriptAst.Script script = ScriptParser.parse(source, problems);
        ScriptChecker checker = new ScriptChecker(problems);
        Program program = checker.program(script);
        sort(problems);
        return problems.isEmpty() ? program : null;
    }

    /** The parts of a script that check, for the card, even when other parts don't. */
    record Partial(ScriptAst.Script script, @Nullable String id, @Nullable String name, @Nullable String category,
                   Map<String, SettingInfo> settings, List<String> hooks, List<String> actions) {
    }

    static Partial partial(String source, List<ScriptModules.Problem> problems) {
        ScriptAst.Script script = ScriptParser.parse(source, problems);
        ScriptChecker checker = new ScriptChecker(problems);
        Program program = checker.program(script);
        sort(problems);
        if (program != null) {
            return new Partial(script, program.id(), program.name(), program.category(), program.settings(), program.hooks(), program.actions());
        }
        String name = script.module() == null ? null : script.module().name().strip();
        String category = script.module() == null ? null : category(script.module().category());
        return new Partial(script, name == null || name.isEmpty() ? null : id(name), name, category,
                Collections.unmodifiableMap(new LinkedHashMap<>(checker.settings)), List.copyOf(checker.hooks), List.copyOf(checker.actions));
    }

    /** In reading order: line, then column (the lexer's come first otherwise). */
    private static void sort(List<ScriptModules.Problem> problems) {
        problems.sort(java.util.Comparator.comparingInt(ScriptModules.Problem::line).thenComparingInt(ScriptModules.Problem::column));
    }

    /** "Auto Apple" → "auto_apple". */
    static String id(String name) {
        String id = name.strip().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
        id = id.replaceAll("^_+|_+$", "");
        return id.isEmpty() ? "module" : id;
    }

    /** The category as Click GUI names it, or null when scripts can't go there. */
    static @Nullable String category(String typed) {
        for (String c : ScriptCatalogue.CATEGORIES) {
            if (c.equalsIgnoreCase(typed)) {
                return c;
            }
        }
        return null;
    }

    // ---- the script ------------------------------------------------------------------------------------------------

    private @Nullable Program program(ScriptAst.Script script) {
        int lines = script.source().split("\n", -1).length;
        if (lines > ScriptCatalogue.MAX_LINES) {
            this.problem(0, 0, ScriptText.tooLong(ScriptCatalogue.MAX_LINES));
        }
        String name = null;
        String category = null;
        if (script.module() != null) {
            ScriptAst.ModuleDecl m = script.module();
            name = m.name().strip();
            if (name.isEmpty()) {
                this.problem(m.pos(), ScriptText.nameBlank());
            } else if (name.length() > MAX_NAME) {
                this.problem(m.pos(), ScriptText.nameTooLong(MAX_NAME));
            } else if (!NAME.matcher(name).matches()) {
                this.problem(m.pos(), ScriptText.nameCharacters());
            }
            category = category(m.category());
            if (category == null) {
                this.problem(m.pos(), ScriptText.unknownCategory(m.category(), String.join(", ", ScriptCatalogue.CATEGORIES)));
            }
            this.moduleName = name;
        }

        if (script.settings().size() > ScriptCatalogue.MAX_SETTINGS) {
            this.problem(script.settings().get(ScriptCatalogue.MAX_SETTINGS).pos(), ScriptText.tooMany(ScriptText.settingsWord(), ScriptCatalogue.MAX_SETTINGS));
        }
        for (ScriptAst.SettingDecl s : script.settings()) {
            this.setting(s, script.source());
        }

        if (script.handlers().isEmpty() && script.module() != null) {
            this.problem(script.module().pos(), ScriptText.doesNothing());
        }
        if (script.handlers().size() > ScriptCatalogue.MAX_HANDLERS) {
            this.problem(script.handlers().get(ScriptCatalogue.MAX_HANDLERS).pos(), ScriptText.tooMany(ScriptText.blocksWord(), ScriptCatalogue.MAX_HANDLERS));
        }
        for (ScriptAst.Handler h : script.handlers()) {
            this.handler(h);
        }

        this.relabel(script);
        if (!this.problems.isEmpty() || name == null || category == null) {
            return null;
        }
        return new Program(script, id(name), name, category, Collections.unmodifiableMap(new LinkedHashMap<>(this.settings)),
                List.copyOf(this.hooks), List.copyOf(this.actions));
    }

    // ---- settings --------------------------------------------------------------------------------------------------

    private void setting(ScriptAst.SettingDecl s, String source) {
        String id = s.id();
        if (RESERVED.contains(id) || ScriptLexer.KEYWORDS.contains(id)) {
            this.problem(s.pos(), ScriptText.reservedName(id));
            return;
        }
        if (this.settings.containsKey(id)) {
            this.problem(s.pos(), ScriptText.duplicateSetting(id));
            return;
        }
        String label = s.label() != null ? s.label() : ScriptWords.label(id);
        switch (s.kind()) {
            case "slider" -> {
                Double d = s.args().size() == 3 ? number(s.args().get(0)) : null;
                Double min = s.args().size() == 3 ? number(s.args().get(1)) : null;
                Double max = s.args().size() == 3 ? number(s.args().get(2)) : null;
                if (d == null || min == null || max == null) {
                    this.problem(s.pos(), ScriptText.slider());
                    return;
                }
                if (!(min < max) || d < min || d > max) {
                    this.problem(s.pos(), ScriptText.sliderRange());
                    return;
                }
                boolean whole = whole(d) && whole(min) && whole(max) && !decimal(s, source);
                double step = whole ? 1.0 : decimal(s, source) && on(d, 0.1) && on(min, 0.1) && on(max, 0.1) ? 0.1 : stepOf(d, min, max);
                this.settings.put(id, new SettingInfo(new ScriptModules.Setting(id, label, ScriptModules.Setting.Kind.SLIDER,
                        ScriptValues.show(d), min, max, step, List.of(), ScriptValues.show(d), s.pos().line()), d));
            }
            case "toggle" -> {
                if (s.args().size() != 1 || !(s.args().get(0) instanceof ScriptAst.Bool b)) {
                    this.problem(s.pos(), ScriptText.toggle());
                    return;
                }
                this.settings.put(id, new SettingInfo(new ScriptModules.Setting(id, label, ScriptModules.Setting.Kind.TOGGLE,
                        Boolean.toString(b.value()), 0, 1, 1, List.of(), ScriptWords.onOff(b.value()), s.pos().line()), b.value()));
            }
            case "choice" -> {
                List<String> choices = new ArrayList<>();
                for (Expr e : s.args()) {
                    if (!(e instanceof ScriptAst.Text t) || t.value().isBlank() || choices.contains(t.value())) {
                        this.problem(s.pos(), ScriptText.choice());
                        return;
                    }
                    choices.add(t.value());
                }
                if (choices.size() < 2) {
                    this.problem(s.pos(), ScriptText.choice());
                    return;
                }
                this.settings.put(id, new SettingInfo(new ScriptModules.Setting(id, label, ScriptModules.Setting.Kind.CHOICE,
                        choices.get(0), 0, choices.size() - 1, 1, List.copyOf(choices), choices.get(0), s.pos().line()), choices.get(0)));
            }
            default -> this.problem(s.pos(), ScriptText.settingKindUnknown(s.kind()));
        }
    }

    /** Labels from how each setting is used ("Health below"), and the card's value ("6 · 3 hearts"). */
    private void relabel(ScriptAst.Script script) {
        Set<String> used = new java.util.HashSet<>();
        Set<String> usedInEnglish = new java.util.HashSet<>();
        for (ScriptAst.SettingDecl decl : script.settings()) {
            SettingInfo info = this.settings.get(decl.id());
            if (info == null) {
                continue;
            }
            ScriptWords.Use use = ScriptWords.use(script, decl.id());
            String derived = use == null ? null : ScriptWords.derivedLabel(use, false);
            String label = unique(used, decl.label() != null ? decl.label() : derived != null ? derived : info.view().label(), decl.id());
            String derivedEnglish = use == null ? null : ScriptWords.derivedLabel(use, true);
            String english = unique(usedInEnglish, decl.label() != null ? decl.label() : derivedEnglish != null ? derivedEnglish
                    : info.view().label(), decl.id());
            String shown = info.view().kind() == ScriptModules.Setting.Kind.SLIDER ? ScriptWords.shown(info.initial(), use) : info.view().shown();
            ScriptModules.Setting v = info.view();
            this.settings.put(decl.id(), new SettingInfo(new ScriptModules.Setting(v.id(), label, v.kind(), v.defaultValue(), v.min(), v.max(),
                    v.step(), v.choices(), shown, v.line()), info.initial(), english));
        }
    }

    /** Click GUI keeps a module's settings by name: a label already used gets the setting's id. */
    private static String unique(Set<String> used, String label, String id) {
        if (used.add(label.toLowerCase(Locale.ROOT))) {
            return label;
        }
        String withId = label + " (" + id + ")";
        used.add(withId.toLowerCase(Locale.ROOT));
        return withId;
    }

    private static @Nullable Double number(Expr e) {
        return e instanceof ScriptAst.Num n ? n.value() : null;
    }

    private static boolean whole(double d) {
        return d == Math.rint(d);
    }

    /** A slider written with a decimal point ({@code slider(0.5, 0, 2)} or {@code slider(1.0, 0, 5)}) steps in tenths. */
    private static boolean decimal(ScriptAst.SettingDecl s, String source) {
        for (Expr e : s.args()) {
            Pos p = e.pos();
            if (p.start() >= 0 && p.end() <= source.length() && source.substring(p.start(), p.end()).contains(".")) {
                return true;
            }
        }
        return false;
    }

    private static double stepOf(double d, double min, double max) {
        for (double step : new double[]{0.5, 0.25, 0.1, 0.05, 0.01}) {
            if (on(d, step) && on(min, step) && on(max, step)) {
                return step;
            }
        }
        return 0.01;
    }

    private static boolean on(double v, double step) {
        double k = v / step;
        return Math.abs(k - Math.rint(k)) < 1e-9;
    }

    // ---- handlers --------------------------------------------------------------------------------------------------

    private void handler(ScriptAst.Handler h) {
        Spec event = null;
        if (!h.isEvery()) {
            Spec spec = ScriptCatalogue.spec(h.event());
            if (spec == null) {
                this.problem(h.pos(), ScriptText.unknownEvent(h.event(), this.hint(h.event(), ScriptModules.Hook.Kind.EVENT)));
            } else if (spec.kind() != ScriptModules.Hook.Kind.EVENT) {
                this.problem(h.pos(), ScriptText.notAnEvent(h.event()));
            } else {
                event = spec;
                this.hooks.add(spec.name());
                this.eventArgs(h, spec);
            }
        } else {
            this.hooks.add("every");
        }
        Scope scope = new Scope(event, h.isEvery());
        this.body(h.body(), scope);
    }

    private void eventArgs(ScriptAst.Handler h, Spec spec) {
        if (spec.args().size() != h.args().size()) {
            this.problem(h.pos(), spec.args().isEmpty() ? ScriptText.noArgs(spec.name()) : ScriptText.argCount(spec.name(), spec.args().size()));
            return;
        }
        if (spec.name().equals("key.pressed")) {
            if (!(h.args().get(0) instanceof ScriptAst.Text t)) {
                this.problem(h.args().get(0).pos(), ScriptText.constantArg(spec.name()));
            } else if (!validKey(t.value())) {
                this.problem(t.pos(), ScriptText.unknownKey(t.value()));
            }
        } else if (spec.name().equals("player.near")) {
            Double n = number(h.args().get(0));
            if (n == null) {
                this.problem(h.args().get(0).pos(), ScriptText.constantArg(spec.name()));
            } else if (n < 1 || n > MAX_NEAR) {
                this.problem(h.args().get(0).pos(), ScriptText.nearRange());
            }
        }
    }

    static boolean validKey(String key) {
        String k = key.toLowerCase(Locale.ROOT);
        return k.length() == 1 && (Character.isLetterOrDigit(k.charAt(0))) || KEYS.contains(k);
    }

    /** Names a block can see: its event and its lets (inner blocks see outer lets, not the other way). */
    private static final class Scope {
        final @Nullable Spec event;
        final boolean every;
        final Map<String, Type> lets = new HashMap<>();
        final @Nullable Scope parent;

        Scope(@Nullable Spec event, boolean every) {
            this.event = event;
            this.every = every;
            this.parent = null;
        }

        private Scope(Scope parent) {
            this.event = parent.event;
            this.every = parent.every;
            this.parent = parent;
        }

        Scope child() {
            return new Scope(this);
        }

        @Nullable Type let(String name) {
            for (Scope s = this; s != null; s = s.parent) {
                Type t = s.lets.get(name);
                if (t != null) {
                    return t;
                }
            }
            return null;
        }
    }

    private void body(List<Stmt> body, Scope scope) {
        boolean stopped = false;
        for (Stmt s : body) {
            if (stopped) {
                this.problem(s.pos(), ScriptText.afterStop());
                return;
            }
            switch (s) {
                case ScriptAst.Let let -> {
                    if (RESERVED.contains(let.name()) || this.settings.containsKey(let.name()) || scope.let(let.name()) != null) {
                        this.problem(let.pos(), ScriptText.letTaken(let.name()));
                    }
                    Type t = this.type(let.value(), scope);
                    scope.lets.put(let.name(), t == null ? Type.NONE : t);
                }
                case ScriptAst.Stop stop -> stopped = true;
                case ScriptAst.Guard guard -> this.condition(guard.condition(), scope);
                case ScriptAst.If i -> {
                    for (ScriptAst.Branch b : i.branches()) {
                        this.condition(b.condition(), scope);
                        this.body(b.body(), scope.child());
                    }
                    if (i.otherwise() != null) {
                        this.body(i.otherwise(), scope.child());
                    }
                }
                case ScriptAst.Do d -> this.action(d.call(), scope);
            }
        }
    }

    private void condition(Expr e, Scope scope) {
        Type t = this.type(e, scope);
        if (t != null && t != Type.BOOL) {
            this.problem(e.pos(), ScriptText.conditionType());
        }
    }

    private void action(ScriptAst.Call call, Scope scope) {
        Spec spec = ScriptCatalogue.spec(call.name());
        if (spec == null || spec.kind() != ScriptModules.Hook.Kind.ACTION) {
            if (spec != null || ScriptCatalogue.function(call.name()) != null) {
                this.problem(call.pos(), ScriptText.notAnAction(call.name()));
            } else {
                this.problem(call.pos(), ScriptText.unknownName(call.name(), this.hint(call.name(), ScriptModules.Hook.Kind.ACTION)));
            }
            return;
        }
        this.actions.add(spec.name());
        this.arguments(call, spec, scope);
        if (spec.name().equals("chat.send") && !call.args().isEmpty() && call.args().get(0) instanceof ScriptAst.Text t
                && t.value().stripLeading().startsWith("/")) {
            this.problem(call.args().get(0).pos(), ScriptText.commandInChat());
        }
        if ((spec.name().equals("module.on") || spec.name().equals("module.off")) && !call.args().isEmpty()
                && call.args().get(0) instanceof ScriptAst.Text t && this.moduleName != null && t.value().equalsIgnoreCase(this.moduleName)) {
            this.problem(call.args().get(0).pos(), ScriptText.itself());
        }
    }

    private void arguments(ScriptAst.Call call, Spec spec, Scope scope) {
        if (call.args().size() != spec.args().size()) {
            this.problem(call.pos(), spec.args().isEmpty() ? ScriptText.noArgs(spec.name()) : ScriptText.argCount(spec.name(), spec.args().size()));
            return;
        }
        for (int i = 0; i < call.args().size(); i++) {
            Expr arg = call.args().get(i);
            Type want = spec.args().get(i).type();
            Type got = this.type(arg, scope);
            // Text arguments take numbers too ("Ping " + 5 is text already; toast(server.ping) shows the number).
            if (got != null && got != want && !(want == Type.TEXT && got == Type.NUMBER)) {
                this.problem(arg.pos(), ScriptText.argType(spec.name(), spec.args().get(i).name(), ScriptText.type(want)));
            }
            if (arg instanceof ScriptAst.Text t && t.value().length() > ScriptCatalogue.MAX_TEXT) {
                this.problem(arg.pos(), ScriptText.textTooLong(ScriptCatalogue.MAX_TEXT));
            }
        }
        if (spec.name().equals("players.nearby") && call.args().get(0) instanceof ScriptAst.Num n && (n.value() < 1 || n.value() > MAX_NEAR)) {
            this.problem(call.args().get(0).pos(), ScriptText.nearRange());
        }
    }

    // ---- types -----------------------------------------------------------------------------------------------------

    /** The type of {@code e}, or null when it has a problem (already reported). */
    private @Nullable Type type(Expr e, Scope scope) {
        return switch (e) {
            case ScriptAst.Num n -> Type.NUMBER;
            case ScriptAst.Text t -> {
                if (t.value().length() > ScriptCatalogue.MAX_TEXT) {
                    this.problem(t.pos(), ScriptText.textTooLong(ScriptCatalogue.MAX_TEXT));
                }
                yield Type.TEXT;
            }
            case ScriptAst.Bool b -> Type.BOOL;
            case ScriptAst.Name n -> this.name(n, scope);
            case ScriptAst.Call c -> this.call(c, scope);
            case ScriptAst.Unary u -> {
                Type t = this.type(u.operand(), scope);
                if (t == null) {
                    yield null;
                }
                if (u.op().equals("not")) {
                    if (t != Type.BOOL) {
                        this.problem(u.pos(), ScriptText.logic("not"));
                        yield null;
                    }
                    yield Type.BOOL;
                }
                if (t != Type.NUMBER) {
                    this.problem(u.pos(), ScriptText.arithmetic("-"));
                    yield null;
                }
                yield Type.NUMBER;
            }
            case ScriptAst.Binary b -> this.binary(b, scope);
        };
    }

    private @Nullable Type binary(ScriptAst.Binary b, Scope scope) {
        Type l = this.type(b.left(), scope);
        Type r = this.type(b.right(), scope);
        if (l == null || r == null) {
            return switch (b.op()) {
                case "and", "or", "==", "!=", "<", "<=", ">", ">=" -> Type.BOOL;
                default -> null;
            };
        }
        switch (b.op()) {
            case "and", "or" -> {
                if (l != Type.BOOL || r != Type.BOOL) {
                    this.problem(b.pos(), ScriptText.logic(b.op()));
                }
                return Type.BOOL;
            }
            case "==", "!=" -> {
                if (l != r) {
                    this.problem(b.pos(), ScriptText.compareTypes());
                }
                return Type.BOOL;
            }
            case "<", "<=", ">", ">=" -> {
                if (l != Type.NUMBER || r != Type.NUMBER) {
                    this.problem(b.pos(), ScriptText.orderNumbers());
                }
                return Type.BOOL;
            }
            case "+" -> {
                if (l == Type.TEXT || r == Type.TEXT) {
                    if (l == Type.BOOL || r == Type.BOOL) {
                        this.problem(b.pos(), ScriptText.arithmetic("+"));
                        return null;
                    }
                    return Type.TEXT;
                }
                if (l != Type.NUMBER || r != Type.NUMBER) {
                    this.problem(b.pos(), ScriptText.arithmetic("+"));
                    return null;
                }
                return Type.NUMBER;
            }
            default -> {
                if (l != Type.NUMBER || r != Type.NUMBER) {
                    this.problem(b.pos(), ScriptText.arithmetic(b.op()));
                    return null;
                }
                return Type.NUMBER;
            }
        }
    }

    private @Nullable Type name(ScriptAst.Name n, Scope scope) {
        String name = n.name();
        Type let = scope.let(name);
        if (let != null) {
            return let == Type.NONE ? null : let;
        }
        SettingInfo setting = this.settings.get(name);
        if (setting != null) {
            return switch (setting.view().kind()) {
                case SLIDER -> Type.NUMBER;
                case TOGGLE -> Type.BOOL;
                case CHOICE -> Type.TEXT;
            };
        }
        if (name.startsWith("event.")) {
            String value = name.substring("event.".length());
            if (scope.every || scope.event == null) {
                this.problem(n.pos(), ScriptText.eventValueOutside());
                return null;
            }
            Type t = scope.event.values().get(value);
            if (t == null) {
                this.problem(n.pos(), ScriptText.eventValue(value, scope.event.name()));
                return null;
            }
            return t;
        }
        Spec spec = ScriptCatalogue.spec(name);
        if (spec != null) {
            if (spec.kind() == ScriptModules.Hook.Kind.ACTION) {
                this.problem(n.pos(), ScriptText.isAnAction(name));
                return null;
            }
            if (spec.kind() == ScriptModules.Hook.Kind.EVENT) {
                this.problem(n.pos(), ScriptText.unknownName(name, ""));
                return null;
            }
            if (!spec.args().isEmpty()) {
                this.problem(n.pos(), ScriptText.needsArgs(name));
                return null;
            }
            this.hooks.add(spec.name());
            return spec.result();
        }
        if (ScriptCatalogue.function(name) != null) {
            this.problem(n.pos(), ScriptText.needsArgs(name));
            return null;
        }
        this.problem(n.pos(), ScriptText.unknownName(name, this.hint(name, ScriptModules.Hook.Kind.READ)));
        return null;
    }

    private @Nullable Type call(ScriptAst.Call c, Scope scope) {
        Spec spec = ScriptCatalogue.spec(c.name());
        if (spec == null) {
            spec = ScriptCatalogue.function(c.name());
            if (spec == null) {
                this.problem(c.pos(), ScriptText.unknownName(c.name(), this.hint(c.name(), ScriptModules.Hook.Kind.READ)));
                return null;
            }
        } else if (spec.kind() == ScriptModules.Hook.Kind.ACTION) {
            this.problem(c.pos(), ScriptText.isAnAction(c.name()));
            return null;
        } else if (spec.kind() == ScriptModules.Hook.Kind.EVENT) {
            this.problem(c.pos(), ScriptText.unknownName(c.name(), ""));
            return null;
        } else {
            this.hooks.add(spec.name());
        }
        if (spec.args().isEmpty()) {
            this.problem(c.pos(), ScriptText.noArgs(c.name()));
            return null;
        }
        this.arguments(c, spec, scope);
        return spec.result();
    }

    // ---- problems --------------------------------------------------------------------------------------------------

    /** ": did you mean x?" for the closest known name, or "". */
    private String hint(String name, ScriptModules.Hook.Kind kind) {
        String best = null;
        int bestDistance = Integer.MAX_VALUE;
        List<String> names = new ArrayList<>();
        for (Spec s : ScriptCatalogue.specs()) {
            if (s.kind() == kind) {
                names.add(s.name());
            }
        }
        if (kind == ScriptModules.Hook.Kind.READ) {
            for (Spec s : ScriptCatalogue.functions()) {
                names.add(s.name());
            }
            names.addAll(this.settings.keySet());
        }
        for (String candidate : names) {
            int d = distance(name.toLowerCase(Locale.ROOT), candidate);
            if (d < bestDistance) {
                bestDistance = d;
                best = candidate;
            }
        }
        // Also a right last part under the wrong first ("health" → player.health).
        if (bestDistance > 2) {
            for (String candidate : names) {
                if (candidate.endsWith("." + name)) {
                    return ScriptText.didYouMean(candidate);
                }
            }
        }
        return best != null && bestDistance <= Math.max(2, name.length() / 3) ? ScriptText.didYouMean(best) : "";
    }

    static int distance(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }

    private void problem(Pos pos, String message) {
        this.problem(pos.line(), pos.column(), message);
    }

    private void problem(int line, int column, String message) {
        this.problems.add(new ScriptModules.Problem(line, column, message));
    }
}
