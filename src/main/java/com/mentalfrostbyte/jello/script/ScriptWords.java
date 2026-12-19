package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.script.ScriptAst.Expr;
import com.mentalfrostbyte.jello.script.ScriptAst.Stmt;
import com.mentalfrostbyte.jello.script.ScriptModules.Block;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The script in plain English: the When/If/Do rows of the card ("Your health changes", "Health is below 6 and no menu is
 * open", "Eat a golden apple from your hotbar or inventory") and the settings' labels ("Health below").
 */
final class ScriptWords {
    // Around a value while a row is built ({@link #mark}): start, the setting's id, separator, the value, end. Private use
    // characters, so they pass through t()'s templates; {@link #row} takes them out and keeps where the values are.
    private static final char START = 0xE000;
    private static final char SEP = 0xE001;
    private static final char END = 0xE002;
    // Around the "and" that joins an IF row's conditions ({@link #joint}): where one condition ends and the next starts.
    private static final char CUT = 0xE003;
    private static final char CUT_END = 0xE004;

    private final Map<String, ScriptChecker.SettingInfo> settings;
    private final boolean marking;
    private final List<Block> rows = new ArrayList<>();
    private final Map<Integer, String> actions = new LinkedHashMap<>();
    private ScriptAst.@Nullable Handler handler;

    private ScriptWords(Map<String, ScriptChecker.SettingInfo> settings, boolean marking) {
        this.settings = settings;
        this.marking = marking;
    }

    /** The card's rows, and the action of each row that does one ("inventory.eat"), by the row's index. */
    record Rows(List<Block> blocks, Map<Integer, String> actions) {
    }

    /** The rows, in source order: each setting, then each block's WHEN and what it does. */
    static Rows rows(ScriptAst.Script script, Map<String, ScriptChecker.SettingInfo> settings) {
        ScriptWords words = new ScriptWords(settings, true);
        for (ScriptChecker.SettingInfo s : settings.values()) {
            // "Health below 6 · 3 hearts": the chip is the value, the hearts stay words.
            String shown = s.view().shown();
            String value = ScriptValues.display(s.initial());
            String chip = shown.startsWith(value) ? words.mark(value, s.view().id()) + shown.substring(value.length())
                    : words.mark(shown, s.view().id());
            words.rows.add(row(Block.Kind.SETTING, s.view().label() + " " + chip, s.view().line(), 0));
        }
        for (ScriptAst.Handler h : script.handlers()) {
            words.handler = h;
            words.rows.add(row(Block.Kind.WHEN, words.whenText(h), h.pos().line(), 0));
            words.body(h.body(), 0);
        }
        return new Rows(List.copyOf(words.rows), words.actions);
    }

    /** One condition in words, as it reads inside {@code handler}: lower case. */
    static String condition(Map<String, ScriptChecker.SettingInfo> settings, ScriptAst.Handler handler, Expr e, boolean negate) {
        ScriptWords words = new ScriptWords(settings, false);
        words.handler = handler;
        return words.condition(e, negate);
    }

    /** What a reading is, as a noun ("health"), inside {@code handler}. */
    static String noun(Map<String, ScriptChecker.SettingInfo> settings, ScriptAst.Handler handler, Expr e) {
        ScriptWords words = new ScriptWords(settings, false);
        words.handler = handler;
        return words.noun(e);
    }

    // ---- values ----------------------------------------------------------------------------------------------------

    /** {@code text} marked as a value (of {@code setting}, or written in the script) while rows are built. */
    private String mark(String text, @Nullable String setting) {
        if (!this.marking || text.isEmpty()) {
            return text;
        }
        return START + (setting == null ? "" : setting) + SEP + text + END;
    }

    /** A row from marked text: the marks out, the values and an IF row's conditions with where they are. */
    private static Block row(Block.Kind kind, String marked, int line, int depth) {
        StringBuilder out = new StringBuilder(marked.length());
        List<Block.Value> values = new ArrayList<>();
        List<Block.Span> conditions = new ArrayList<>();
        int condition = 0;
        int start = -1;
        String setting = null;
        for (int i = 0; i < marked.length(); i++) {
            char c = marked.charAt(i);
            if (c == CUT) {
                conditions.add(new Block.Span(condition, out.length()));
            } else if (c == CUT_END) {
                condition = out.length();
            } else if (c == START) {
                int sep = marked.indexOf(SEP, i + 1);
                if (sep < 0) {
                    continue;
                }
                if (start < 0) {
                    String id = marked.substring(i + 1, sep);
                    setting = id.isEmpty() ? null : id;
                    start = out.length();
                }
                i = sep;
            } else if (c == END) {
                if (start >= 0 && out.length() > start) {
                    values.add(new Block.Value(out.substring(start), setting, start, out.length()));
                }
                start = -1;
                setting = null;
            } else if (c != SEP) {
                out.append(c);
            }
        }
        if (kind == Block.Kind.IF) {
            conditions.add(new Block.Span(condition, out.length()));
        } else {
            conditions.clear();
        }
        return new Block(kind, out.toString(), line, depth, values, conditions);
    }

    /** What has to be true for {@code e} (false, when {@code negate}), each part that must hold on its own: in words, joined. */
    private String conditions(Expr e, boolean negate) {
        return String.join(this.joint(), this.conjuncts(e, negate));
    }

    /** The parts of {@code e} that must all hold: "a and b" (or "not (a or b)") is two; "a or b" is one. */
    private List<String> conjuncts(Expr e, boolean negate) {
        List<String> out = new ArrayList<>();
        if (e instanceof ScriptAst.Binary b && (b.op().equals("and") || b.op().equals("or")) && b.op().equals("and") != negate) {
            out.addAll(this.conjuncts(b.left(), negate));
            out.addAll(this.conjuncts(b.right(), negate));
        } else if (e instanceof ScriptAst.Unary u && u.op().equals("not")) {
            out.addAll(this.conjuncts(u.operand(), !negate));
        } else {
            out.add(this.condition(e, negate));
        }
        return out;
    }

    /** The "and" between an IF row's conditions, marked so {@link #row} knows where each one is. */
    private String joint() {
        return this.marking ? CUT + and() + CUT_END : and();
    }

    /** A text literal's value, without the characters {@link #mark} uses. */
    private static String lit(ScriptAst.Text t) {
        String v = t.value();
        for (char c = START; c <= CUT_END; c++) {
            v = v.replace(String.valueOf(c), "");
        }
        return v;
    }

    // ---- WHEN ------------------------------------------------------------------------------------------------------

    static String when(ScriptAst.Handler h) {
        return new ScriptWords(Map.of(), false).whenText(h);
    }

    private String whenText(ScriptAst.Handler h) {
        if (h.isEvery()) {
            if (h.every() == 20) {
                return JelloText.t("script.when.everySecond", "Every second");
            }
            if (h.every() % 20 == 0) {
                return JelloText.t("script.when.everySeconds", "Every {0} seconds", this.mark(String.valueOf(h.every() / 20), null));
            }
            return h.every() == 1 ? JelloText.t("script.when.tick", "Every tick")
                    : JelloText.t("script.when.everyTicks", "Every {0} ticks", this.mark(String.valueOf(h.every()), null));
        }
        String arg = h.args().isEmpty() ? "" : plainArg(h.args().get(0));
        return switch (h.event()) {
            case "tick" -> JelloText.t("script.when.tick", "Every tick");
            case "health.changed" -> JelloText.t("script.when.health", "Your health changes");
            case "hunger.changed" -> JelloText.t("script.when.hunger", "Your hunger changes");
            case "damage.taken" -> JelloText.t("script.when.damage", "You take damage");
            case "key.pressed" -> JelloText.t("script.when.key", "You press {0}",
                    this.mark(arg.length() == 1 ? arg.toUpperCase(Locale.ROOT) : arg.replace('_', ' '), null));
            case "chat.received" -> JelloText.t("script.when.chat", "A chat message arrives");
            case "screen.opened" -> JelloText.t("script.when.screenOpened", "A menu opens");
            case "screen.closed" -> JelloText.t("script.when.screenClosed", "A menu closes");
            case "world.joined" -> JelloText.t("script.when.joined", "You join a world or server");
            case "dimension.changed" -> JelloText.t("script.when.dimension", "You change dimension");
            case "player.near" -> JelloText.t("script.when.near", "A player comes within {0} blocks", this.mark(arg, null));
            default -> h.event();
        };
    }

    private static String plainArg(Expr e) {
        return switch (e) {
            case ScriptAst.Text t -> lit(t);
            case ScriptAst.Num n -> ScriptValues.display(n.value());
            default -> "";
        };
    }

    // ---- statements ------------------------------------------------------------------------------------------------

    private void body(List<Stmt> body, int depth) {
        int i = 0;
        // Leading guards make one IF row: what has to be true for the rest to run.
        List<String> leading = new ArrayList<>();
        int firstLine = -1;
        while (i < body.size() && (body.get(i) instanceof ScriptAst.Guard || body.get(i) instanceof ScriptAst.Let)) {
            if (body.get(i) instanceof ScriptAst.Guard g) {
                leading.addAll(this.conjuncts(g.condition(), true));
                if (firstLine < 0) {
                    firstLine = g.pos().line();
                }
            }
            i++;
        }
        if (!leading.isEmpty()) {
            this.rows.add(row(Block.Kind.IF, ScriptValues.capitalise(String.join(this.joint(), leading)), firstLine, depth));
        }
        for (; i < body.size(); i++) {
            Stmt s = body.get(i);
            switch (s) {
                case ScriptAst.Guard g -> this.rows.add(row(Block.Kind.IF,
                        JelloText.t("script.if.onlyIf", "Then only if {0}", this.conditions(g.condition(), true)), g.pos().line(), depth));
                case ScriptAst.Let let -> {
                }
                case ScriptAst.Stop stop -> this.rows.add(row(Block.Kind.DO, JelloText.t("script.do.stop", "Stop"), stop.pos().line(), depth));
                case ScriptAst.Do d -> {
                    this.actions.put(this.rows.size(), d.call().name());
                    this.rows.add(row(Block.Kind.DO, this.action(d.call()), d.pos().line(), depth));
                }
                case ScriptAst.If f -> {
                    for (int b = 0; b < f.branches().size(); b++) {
                        ScriptAst.Branch branch = f.branches().get(b);
                        String c = this.conditions(branch.condition(), false);
                        this.rows.add(row(Block.Kind.IF, b == 0 ? ScriptValues.capitalise(c)
                                : JelloText.t("script.if.otherwiseIf", "Otherwise, if {0}", c), branch.pos().line(), depth));
                        this.body(branch.body(), depth + 1);
                    }
                    if (f.otherwise() != null) {
                        int line = f.otherwise().isEmpty() ? f.pos().line() : f.otherwise().get(0).pos().line();
                        this.rows.add(row(Block.Kind.ELSE, JelloText.t("script.if.otherwise", "Otherwise"), line, depth));
                        this.body(f.otherwise(), depth + 1);
                    }
                }
            }
        }
    }

    private static String and() {
        return JelloText.t("script.words.and", " and ");
    }

    // ---- conditions ------------------------------------------------------------------------------------------------

    /** {@code e} in words, or what must be true for it to be false when {@code negate}. Starts lower case. */
    String condition(Expr e, boolean negate) {
        switch (e) {
            case ScriptAst.Binary b when b.op().equals("and") || b.op().equals("or") -> {
                boolean and = b.op().equals("and") != negate;
                return this.condition(b.left(), negate) + (and ? and() : JelloText.t("script.words.or", " or "))
                        + this.condition(b.right(), negate);
            }
            case ScriptAst.Unary u when u.op().equals("not") -> {
                return this.condition(u.operand(), !negate);
            }
            case ScriptAst.Binary b when isComparison(b.op()) -> {
                return this.comparison(b, negate);
            }
            case ScriptAst.Bool b -> {
                return b.value() != negate ? JelloText.t("script.words.always", "always") : JelloText.t("script.words.never", "never");
            }
            default -> {
            }
        }
        String yes = null;
        String no = null;
        if (e instanceof ScriptAst.Name n) {
            switch (n.name()) {
                case "screen.open" -> {
                    yes = JelloText.t("script.cond.menuOpen", "a menu is open");
                    no = JelloText.t("script.cond.noMenu", "no menu is open");
                }
                case "player.on_ground" -> {
                    yes = JelloText.t("script.cond.onGround", "you're on the ground");
                    no = JelloText.t("script.cond.offGround", "you're off the ground");
                }
                case "player.in_water" -> {
                    yes = JelloText.t("script.cond.inWater", "you're in water");
                    no = JelloText.t("script.cond.notInWater", "you're out of water");
                }
                case "player.sneaking" -> {
                    yes = JelloText.t("script.cond.sneaking", "you're sneaking");
                    no = JelloText.t("script.cond.notSneaking", "you're not sneaking");
                }
                default -> {
                    ScriptChecker.SettingInfo s = this.settings.get(n.name());
                    String noun = s != null ? s.view().label() : n.name().replace('_', ' ');
                    yes = JelloText.t("script.cond.isOn", "{0} is on", noun);
                    no = JelloText.t("script.cond.isOff", "{0} is off", noun);
                }
            }
        } else if (e instanceof ScriptAst.Call c && c.name().equals("contains") && c.args().size() == 2) {
            yes = JelloText.t("script.cond.contains", "{0} contains “{1}”", this.noun(c.args().get(0)), this.valueText(c.args().get(1)));
            no = JelloText.t("script.cond.notContains", "{0} doesn't contain “{1}”", this.noun(c.args().get(0)), this.valueText(c.args().get(1)));
        }
        if (yes != null) {
            return negate ? no : yes;
        }
        String source = this.source(e);
        return negate ? JelloText.t("script.cond.not", "not {0}", source) : source;
    }

    private static boolean isComparison(String op) {
        return switch (op) {
            case "==", "!=", "<", "<=", ">", ">=" -> true;
            default -> false;
        };
    }

    private String comparison(ScriptAst.Binary b, boolean negate) {
        Expr left = b.left();
        Expr right = b.right();
        String op = b.op();
        // The thing measured goes first: "6 > player.health" reads as "health is below 6".
        if (this.isValue(left) && !this.isValue(right)) {
            Expr t = left;
            left = right;
            right = t;
            op = mirror(op);
        }
        if (negate) {
            op = negation(op);
        }
        String noun = this.noun(left);
        String value = this.value(right);
        return switch (op) {
            case "<" -> JelloText.t("script.cmp.below", "{0} is below {1}", noun, value);
            case "<=" -> JelloText.t("script.cmp.atMost", "{0} is {1} or less", noun, value);
            case ">" -> JelloText.t("script.cmp.above", "{0} is above {1}", noun, value);
            case ">=" -> JelloText.t("script.cmp.atLeast", "{0} is {1} or more", noun, value);
            case "==" -> JelloText.t("script.cmp.is", "{0} is {1}", noun, value);
            default -> JelloText.t("script.cmp.isNot", "{0} isn't {1}", noun, value);
        };
    }

    static String mirror(String op) {
        return switch (op) {
            case "<" -> ">";
            case "<=" -> ">=";
            case ">" -> "<";
            case ">=" -> "<=";
            default -> op;
        };
    }

    static String negation(String op) {
        return switch (op) {
            case "<" -> ">=";
            case "<=" -> ">";
            case ">" -> "<=";
            case ">=" -> "<";
            case "==" -> "!=";
            default -> "==";
        };
    }

    /** A literal or a setting: what a reading is compared against. */
    private boolean isValue(Expr e) {
        return e instanceof ScriptAst.Num || e instanceof ScriptAst.Text || e instanceof ScriptAst.Bool
                || e instanceof ScriptAst.Name n && this.settings.containsKey(n.name());
    }

    /** What a reading is compared against: numbers as they are, a setting as its value now. */
    private String value(Expr e) {
        return switch (e) {
            case ScriptAst.Num n -> this.mark(ScriptValues.display(n.value()), null);
            case ScriptAst.Text t -> ScriptText.quoted(this.mark(lit(t), null));
            case ScriptAst.Bool b -> this.mark(b.value() ? "true" : "false", null);
            case ScriptAst.Name n when this.settings.containsKey(n.name()) -> this.mark(ScriptValues.display(this.settings.get(n.name()).initial()), n.name());
            default -> this.noun(e);
        };
    }

    /** What a value is, as a noun: "health", "your golden apple count", "ping". Lower case. */
    String noun(Expr e) {
        if (e instanceof ScriptAst.Name n) {
            ScriptChecker.SettingInfo s = this.settings.get(n.name());
            if (s != null) {
                return s.view().label().toLowerCase(Locale.ROOT);
            }
            String event = this.handler == null ? "" : this.handler.event();
            return switch (n.name()) {
                case "player.health" -> JelloText.t("script.noun.health", "health");
                case "player.max_health" -> JelloText.t("script.noun.maxHealth", "full health");
                case "player.hunger" -> JelloText.t("script.noun.hunger", "hunger");
                case "player.armor" -> JelloText.t("script.noun.armor", "armour");
                case "player.x" -> "x";
                case "player.y" -> JelloText.t("script.noun.y", "your height");
                case "player.z" -> "z";
                case "player.dimension" -> JelloText.t("script.noun.dimension", "the dimension");
                case "player.held_item" -> JelloText.t("script.noun.held", "the item in your hand");
                case "world.time" -> JelloText.t("script.noun.time", "the time of day");
                case "server.ping" -> JelloText.t("script.noun.ping", "ping");
                case "event.new" -> event.equals("hunger.changed") ? JelloText.t("script.noun.hunger", "hunger") : JelloText.t("script.noun.health", "health");
                case "event.old" -> event.equals("hunger.changed") ? JelloText.t("script.noun.hungerBefore", "hunger before")
                        : JelloText.t("script.noun.healthBefore", "health before");
                case "event.amount" -> JelloText.t("script.noun.damage", "the damage");
                case "event.key" -> JelloText.t("script.noun.key", "the key");
                case "event.message" -> JelloText.t("script.noun.message", "the message");
                case "event.screen" -> JelloText.t("script.noun.screen", "the menu");
                case "event.server" -> JelloText.t("script.noun.server", "the server");
                case "event.dimension" -> JelloText.t("script.noun.dimension", "the dimension");
                case "event.player" -> JelloText.t("script.noun.player", "the player");
                case "event.distance" -> JelloText.t("script.noun.distance", "their distance");
                default -> n.name().replace('_', ' ');
            };
        }
        if (e instanceof ScriptAst.Call c) {
            if (c.name().equals("inventory.count") && c.args().size() == 1) {
                return JelloText.t("script.noun.count", "your {0} count", this.item(c.args().get(0)));
            }
            if (c.name().equals("players.nearby") && c.args().size() == 1) {
                return JelloText.t("script.noun.nearby", "players within {0} blocks", this.value(c.args().get(0)));
            }
        }
        return this.source(e);
    }

    // ---- actions ---------------------------------------------------------------------------------------------------

    String action(ScriptAst.Call c) {
        List<Expr> a = c.args();
        ScriptCatalogue.Spec spec = ScriptCatalogue.spec(c.name());
        if (spec == null || spec.args().size() != a.size()) {
            return this.source(c);
        }
        return switch (c.name()) {
            case "inventory.eat" -> ScriptValues.an(this.item(a.get(0)))
                    ? JelloText.t("script.do.eatAn", "Eat an {0} from your hotbar or inventory", this.itemChip(a.get(0)))
                    : JelloText.t("script.do.eat", "Eat a {0} from your hotbar or inventory", this.itemChip(a.get(0)));
            case "inventory.use" -> ScriptValues.an(this.item(a.get(0)))
                    ? JelloText.t("script.do.useAn", "Use an {0} from your hotbar or inventory", this.itemChip(a.get(0)))
                    : JelloText.t("script.do.use", "Use a {0} from your hotbar or inventory", this.itemChip(a.get(0)));
            case "hotbar.select" -> JelloText.t("script.do.select", "Select hotbar slot {0}", this.value(a.get(0)));
            case "chat.local" -> JelloText.t("script.do.chatLocal", "Show “{0}” in your chat, just for you", this.text(a.get(0)));
            case "toast" -> JelloText.t("script.do.toast", "Show a notification: “{0}”", this.text(a.get(0)));
            case "hud.text" -> JelloText.t("script.do.hud", "Show “{0}” on your HUD", this.text(a.get(0)));
            case "hud.clear" -> JelloText.t("script.do.hudClear", "Clear its line on your HUD");
            case "module.on" -> JelloText.t("script.do.moduleOn", "Switch {0} on", this.valueText(a.get(0)));
            case "module.off" -> JelloText.t("script.do.moduleOff", "Switch {0} off", this.valueText(a.get(0)));
            case "ai.go_to" -> JelloText.t("script.do.goTo", "Ask Jello AI to walk to {0} {1} {2}", this.value(a.get(0)), this.value(a.get(1)), this.value(a.get(2)));
            case "ai.stop" -> JelloText.t("script.do.aiStop", "Stop Jello AI");
            case "chat.send" -> JelloText.t("script.do.chatSend", "Send “{0}” in chat, for everyone", this.text(a.get(0)));
            default -> this.source(c);
        };
    }

    /** The item's name ("golden apple"), a value when the script names the item. */
    private String itemChip(Expr e) {
        return e instanceof ScriptAst.Text ? this.mark(this.item(e), null) : this.item(e);
    }

    /** A text argument that is a value (a module's name, what a message must contain): marked when written in the script. */
    private String valueText(Expr e) {
        return e instanceof ScriptAst.Text t ? this.mark(lit(t), null) : this.text(e);
    }

    /** An item argument as a name: "golden apple". */
    private String item(Expr e) {
        return e instanceof ScriptAst.Text t ? ScriptValues.itemName(lit(t)) : this.source(e);
    }

    /** A text argument as it will read: literals as they are, values in brackets ("Ping: [ping]"). */
    private String text(Expr e) {
        return switch (e) {
            case ScriptAst.Text t -> lit(t);
            case ScriptAst.Num n -> ScriptValues.show(n.value());
            case ScriptAst.Binary b when b.op().equals("+") && (textual(b.left()) || textual(b.right())) -> this.text(b.left()) + this.text(b.right());
            default -> "[" + this.noun(e) + "]";
        };
    }

    private static boolean textual(Expr e) {
        return e instanceof ScriptAst.Text || e instanceof ScriptAst.Binary b && b.op().equals("+") && (textual(b.left()) || textual(b.right()));
    }

    private String source(Expr e) {
        return switch (e) {
            case ScriptAst.Num n -> ScriptValues.show(n.value());
            case ScriptAst.Text t -> ScriptText.quoted(lit(t));
            case ScriptAst.Bool b -> b.value() ? "true" : "false";
            case ScriptAst.Name n -> n.name();
            case ScriptAst.Call c -> {
                StringBuilder s = new StringBuilder(c.name()).append('(');
                for (int i = 0; i < c.args().size(); i++) {
                    s.append(i == 0 ? "" : ", ").append(this.source(c.args().get(i)));
                }
                yield s.append(')').toString();
            }
            case ScriptAst.Unary u -> u.op().equals("not") ? "not " + this.source(u.operand()) : "-" + this.source(u.operand());
            case ScriptAst.Binary b -> this.source(b.left()) + " " + b.op() + " " + this.source(b.right());
        };
    }

    // ---- settings --------------------------------------------------------------------------------------------------

    /** "below" → "Below", "min_health" → "Min health". */
    static String label(String id) {
        return ScriptValues.capitalise(id.replace('_', ' '));
    }

    static String onOff(boolean on) {
        return on ? JelloText.t("script.words.on", "on") : JelloText.t("script.words.off", "off");
    }

    /** How a setting is used, for its label: the read it is compared with and the comparison, as the module acts on it. */
    record Use(String read, String op) {
    }

    /** The first comparison of a reading with setting {@code id}, as the module acts ({@code if x >= below: stop} is "below"). */
    static @Nullable Use use(ScriptAst.Script script, String id) {
        for (ScriptAst.Handler h : script.handlers()) {
            Use u = use(h.body(), id, h.event());
            if (u != null) {
                return u;
            }
        }
        return null;
    }

    private static @Nullable Use use(List<Stmt> body, String id, String event) {
        for (Stmt s : body) {
            Use u = switch (s) {
                case ScriptAst.Guard g -> use(g.condition(), id, true, event);
                case ScriptAst.If f -> {
                    Use found = null;
                    for (ScriptAst.Branch b : f.branches()) {
                        found = use(b.condition(), id, false, event);
                        if (found == null) {
                            found = use(b.body(), id, event);
                        }
                        if (found != null) {
                            break;
                        }
                    }
                    if (found == null && f.otherwise() != null) {
                        found = use(f.otherwise(), id, event);
                    }
                    yield found;
                }
                default -> null;
            };
            if (u != null) {
                return u;
            }
        }
        return null;
    }

    private static @Nullable Use use(Expr e, String id, boolean negate, String event) {
        return switch (e) {
            case ScriptAst.Unary u when u.op().equals("not") -> use(u.operand(), id, !negate, event);
            case ScriptAst.Binary b when b.op().equals("and") || b.op().equals("or") -> {
                Use l = use(b.left(), id, negate, event);
                yield l != null ? l : use(b.right(), id, negate, event);
            }
            case ScriptAst.Binary b when isComparison(b.op()) -> {
                String op = b.op();
                Expr reading;
                if (b.right() instanceof ScriptAst.Name n && n.name().equals(id)) {
                    reading = b.left();
                } else if (b.left() instanceof ScriptAst.Name n && n.name().equals(id)) {
                    reading = b.right();
                    op = mirror(op);
                } else {
                    yield null;
                }
                String read = switch (reading) {
                    case ScriptAst.Name n when n.name().equals("event.new") || n.name().equals("event.old") ->
                            event.equals("hunger.changed") ? "player.hunger" : "player.health";
                    case ScriptAst.Name n -> n.name();
                    case ScriptAst.Call c -> c.name();
                    default -> null;
                };
                yield read == null ? null : new Use(read, negate ? negation(op) : op);
            }
            default -> null;
        };
    }

    /** "Health below" for a setting the module compares health with; null when there is no plain way to say it. */
    static @Nullable String derivedLabel(Use use, boolean english) {
        // In English too (english): configs from before settings were kept by id have the English label. The English
        // stays written next to each t() so en.json keeps its keys.
        String noun = switch (use.read()) {
            case "player.health" -> english ? "Health" : JelloText.t("script.label.health", "Health");
            case "player.hunger" -> english ? "Hunger" : JelloText.t("script.label.hunger", "Hunger");
            case "player.armor" -> english ? "Armour" : JelloText.t("script.label.armor", "Armour");
            case "server.ping" -> english ? "Ping" : JelloText.t("script.label.ping", "Ping");
            case "world.time" -> english ? "Time" : JelloText.t("script.label.time", "Time");
            case "player.y" -> english ? "Height" : JelloText.t("script.label.height", "Height");
            case "event.amount" -> english ? "Damage" : JelloText.t("script.label.damage", "Damage");
            case "event.distance" -> english ? "Distance" : JelloText.t("script.label.distance", "Distance");
            case "inventory.count" -> english ? "Count" : JelloText.t("script.label.count", "Count");
            case "players.nearby" -> english ? "Players" : JelloText.t("script.label.players", "Players");
            default -> null;
        };
        if (noun == null) {
            return null;
        }
        return switch (use.op()) {
            case "<" -> english ? JelloText.format("{0} below", noun) : JelloText.t("script.label.below", "{0} below", noun);
            case "<=" -> english ? JelloText.format("{0} at most", noun) : JelloText.t("script.label.atMost", "{0} at most", noun);
            case ">" -> english ? JelloText.format("{0} above", noun) : JelloText.t("script.label.above", "{0} above", noun);
            case ">=" -> english ? JelloText.format("{0} at least", noun) : JelloText.t("script.label.atLeast", "{0} at least", noun);
            default -> noun;
        };
    }

    /** "6 · 3 hearts" for a health setting, else the value as it is. */
    static String shown(Object value, @Nullable Use use) {
        String shown = ScriptValues.display(value);
        if (use != null && value instanceof Double d && (use.read().equals("player.health") || use.read().equals("player.max_health"))) {
            double hearts = d / 2.0;
            String h = hearts == 1.0 ? JelloText.t("script.words.heart", "1 heart")
                    : JelloText.t("script.words.hearts", "{0} hearts", ScriptValues.display(hearts));
            return shown + " · " + h;
        }
        return shown;
    }
}
