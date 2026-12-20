package com.mentalfrostbyte.jello.ai.tell.build;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A stand-in for the script engine in the writer's and session's tests: a small catalogue, a reader for the script
 * shape the board shows, block summaries, and a sandbox that only evaluates the conditions. Installing keeps the script
 * in memory; switching on does nothing.
 */
public final class StubModuleEngine implements ModuleEngine {
    private static final Pattern MODULE = Pattern.compile("^module\\s+\"([^\"]{1,40})\"\\s+in\\s+(\\w+)$");
    private static final Pattern SETTING = Pattern.compile("^setting\\s+(\\w+)\\s*=\\s*(slider|toggle|key)\\((.*)\\)$");
    private static final Pattern ON = Pattern.compile("^on\\s+([\\w.]+)\\s*\\{$");
    private static final Pattern IF_STOP = Pattern.compile("^if\\s+(.+?)\\s*:\\s*stop$");
    private static final Pattern COMPARE = Pattern.compile("^([\\w.]+)\\s*(<=|>=|==|!=|<|>)\\s*([\\w.]+)$");
    private static final Pattern ACTION = Pattern.compile("^([\\w.]+)\\((.*)\\)$");

    /** A hook: when it fires, as a label and a card row. */
    private record Hook(String label, String row) {
    }

    /** A number to compare, or a yes/no; {@code no} is the row when it must be false ("no menu is open"). */
    private record Value(String label, boolean number, String yes, String no, double max) {
    }

    private static final Map<String, Hook> HOOKS = new LinkedHashMap<>();
    private static final Map<String, Value> VALUES = new LinkedHashMap<>();
    private static final Map<String, String> ACTIONS = new LinkedHashMap<>();

    static {
        HOOKS.put("health.changed", new Hook("Health changes", "Your health changes"));
        HOOKS.put("food.changed", new Hook("Food changes", "Your food bar changes"));
        HOOKS.put("player.near", new Hook("A player comes near", "Another player comes within 16 blocks"));
        HOOKS.put("jump.double", new Hook("You double-tap jump", "You double-tap jump"));
        HOOKS.put("hurt", new Hook("You get hurt", "You take damage"));
        HOOKS.put("tick", new Hook("Every tick", "Every game tick"));
        VALUES.put("player.health", new Value("Health", true, "", "", 20));
        VALUES.put("player.food", new Value("Food", true, "", "", 20));
        VALUES.put("screen.open", new Value("Menu open", false, "A menu is open", "No menu is open", 1));
        VALUES.put("player.inWater", new Value("In water", false, "You're in water", "Not in water", 1));
        VALUES.put("player.onGround", new Value("On the ground", false, "You're on the ground", "In the air", 1));
        VALUES.put("player.sneaking", new Value("Sneaking", false, "You're sneaking", "Not sneaking", 1));
        ACTIONS.put("inventory.eat", "Eat");
        ACTIONS.put("chat.notify", "Show a notice");
        ACTIONS.put("player.jump", "Jump");
        ACTIONS.put("player.fly", "Start flying");
    }

    private final Map<String, String> installed = new LinkedHashMap<>();
    private final Map<String, Boolean> on = new LinkedHashMap<>();
    /** An action this "server" blocks, for the not-allowed state; null allows everything. */
    private volatile @Nullable String blockedAction;

    /** Makes this server's rules block {@code action} ("player.fly"); null allows everything again. */
    public void block(@Nullable String action) {
        this.blockedAction = action;
    }

    @Override
    public String catalogue() {
        StringBuilder out = new StringBuilder("""
                Language
                - First line: module "Name" in Category
                - Settings, one a line: setting <id> = slider(default, min, max) | toggle(true or false) | key()
                - Handlers: on <hook> { ... } with one statement a line inside
                - if <condition>: stop  leaves the handler when the condition is true
                - <action>(<arguments>) does something; item ids go in quotes ("golden_apple")
                - Conditions: <value> <op> <value or setting> with < <= > >= == !=, or a yes/no value

                Hooks (WHEN)
                """);
        HOOKS.forEach((id, hook) -> out.append("- ").append(id).append(": ").append(hook.row().toLowerCase(Locale.ROOT)).append('\n'));
        out.append("\nValues (IF)\n");
        VALUES.forEach((id, value) -> out.append("- ").append(id).append(": ")
                .append(value.number() ? value.label().toLowerCase(Locale.ROOT) + ", 0 to " + (int) value.max()
                        + (id.equals("player.health") ? " (2 a heart)" : "") : "yes when " + value.yes().toLowerCase(Locale.ROOT))
                .append('\n'));
        out.append("\nActions (DO)\n");
        out.append("- inventory.eat(\"item_id\"): eats that food from the hotbar or inventory\n");
        out.append("- chat.notify(\"text\"): a notice only you see\n");
        out.append("- player.jump(): jumps\n");
        out.append("- player.fly(): starts flying where the server allows it\n");
        out.append("\nNot in Jello yet: turning your view or aiming, attacking, moving to a place, typing in chat.\n");
        return out.toString();
    }

    @Override
    public Check check(String source) {
        Parsed parsed = parse(source);
        if (!parsed.problems.isEmpty()) {
            return new Check(parsed.problems, null, null);
        }
        String blocked = this.blockedAction;
        if (blocked != null) {
            for (int i = 0; i < parsed.blocks.size(); i++) {
                if (blocked.equals(parsed.blockIds.get(i))) {
                    return new Check(List.of(), new Blocked("MCC Island", "MCC Island's rules ban flying",
                            "MCC Island's rules ban flying. Modules you build can't fly for you here.",
                            "It can run where flying is allowed.", List.of(i)), parsed.summary());
                }
            }
        }
        return new Check(List.of(), null, parsed.summary());
    }

    @Override
    public List<Scenario> defaultScenarios(String source) {
        Parsed parsed = parse(source);
        List<Scenario> out = new ArrayList<>();
        if (!parsed.problems.isEmpty() || parsed.conditions.isEmpty() && parsed.actions.isEmpty()) {
            return out;
        }
        String act = parsed.actions.isEmpty() ? "Nothing" : parsed.actions.get(0);
        out.add(new Scenario("all", describe(parsed, -1), act));
        for (int i = 0; i < parsed.conditions.size(); i++) {
            out.add(new Scenario("flip" + i, describe(parsed, i), "Nothing"));
        }
        return out;
    }

    @Override
    public TestRun test(String source, List<Scenario> scenarios) {
        Parsed parsed = parse(source);
        List<Outcome> out = new ArrayList<>();
        for (Scenario s : scenarios) {
            if (s.name().equals("all")) {
                String did = parsed.effects.isEmpty() ? "Did nothing" : parsed.effects.get(0);
                out.add(new Outcome(s, parsed.problems.isEmpty(), did));
            } else if (s.name().startsWith("flip")) {
                int i = Integer.parseInt(s.name().substring(4));
                boolean menu = i < parsed.conditionIds.size() && !VALUES.getOrDefault(parsed.conditionIds.get(i), VALUES.get("player.food")).number();
                out.add(new Outcome(s, parsed.problems.isEmpty(), menu ? "Waited" : "Did nothing"));
            } else {
                out.add(new Outcome(s, parsed.problems.isEmpty(), s.expect()));
            }
        }
        return new TestRun(out);
    }

    @Override
    public Installed install(String source) throws EngineException {
        Parsed parsed = parse(source);
        if (!parsed.problems.isEmpty() || parsed.name == null) {
            throw new EngineException("The script doesn't pass the check");
        }
        this.installed.put(parsed.name, source);
        this.on.put(parsed.name, false);
        return new Installed(parsed.name, parsed.category);
    }

    @Override
    public void remove(String name) {
        this.installed.remove(name);
        this.on.remove(name);
    }

    @Override
    public @Nullable String setOn(String name, boolean on) {
        if (!this.installed.containsKey(name)) {
            return "No module called " + name;
        }
        this.on.put(name, on);
        return null;
    }

    public boolean isOn(String name) {
        return this.on.getOrDefault(name, false);
    }

    public @Nullable String installed(String name) {
        return this.installed.get(name);
    }

    // ---- Reading -----------------------------------------------------------------------------------------------

    private static final class Parsed {
        @Nullable String name;
        String category = "Misc";
        final List<Problem> problems = new ArrayList<>();
        final List<Block> blocks = new ArrayList<>();
        final List<String> blockIds = new ArrayList<>();
        final List<Setting> settings = new ArrayList<>();
        final Map<String, Double> settingValues = new LinkedHashMap<>();
        final List<String> conditions = new ArrayList<>();
        final List<String> conditionIds = new ArrayList<>();
        final List<String> actions = new ArrayList<>();
        final List<String> effects = new ArrayList<>();
        int lines;

        Summary summary() {
            return new Summary(this.name == null ? "" : this.name, this.category, this.blocks, this.settings, this.lines);
        }
    }

    private static Parsed parse(String source) {
        Parsed p = new Parsed();
        String[] lines = source.replace("\r", "").split("\n");
        boolean inHandler = false;
        List<Block> settingBlocks = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            int n = i + 1;
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            p.lines++;
            Matcher m;
            if ((m = MODULE.matcher(line)).matches()) {
                p.name = m.group(1);
                String cat = m.group(2);
                p.category = ModulePlan.CATEGORIES.stream().filter(c -> c.equalsIgnoreCase(cat)).findFirst().orElse(null);
                if (p.category == null) {
                    p.problems.add(new Problem(n, cat + " isn't a Click GUI category"));
                    p.category = "Misc";
                }
            } else if ((m = SETTING.matcher(line)).matches()) {
                String id = m.group(1);
                String type = m.group(2);
                String[] args = m.group(3).split(",");
                if (type.equals("slider")) {
                    try {
                        double def = Double.parseDouble(args[0].strip());
                        double min = Double.parseDouble(args[1].strip());
                        double max = Double.parseDouble(args[2].strip());
                        if (def < min || def > max) {
                            p.problems.add(new Problem(n, "slider's default must be between its min and max"));
                        }
                        p.settingValues.put(id, def);
                        p.settings.add(new Setting(id, human(id), SettingType.SLIDER, def, min, max, number(def)));
                    } catch (RuntimeException e) {
                        p.problems.add(new Problem(n, "slider needs three numbers: default, min, max"));
                    }
                } else if (type.equals("toggle")) {
                    boolean v = args[0].strip().equals("true");
                    p.settingValues.put(id, v ? 1.0 : 0.0);
                    p.settings.add(new Setting(id, human(id), SettingType.TOGGLE, v ? 1 : 0, 0, 1, v ? "On" : "Off"));
                } else {
                    p.settings.add(new Setting(id, human(id), SettingType.KEY, 0, 0, 0, "None"));
                }
            } else if ((m = ON.matcher(line)).matches()) {
                Hook hook = HOOKS.get(m.group(1));
                if (hook == null) {
                    p.problems.add(new Problem(n, m.group(1) + " isn't a Jello hook"));
                } else {
                    p.blocks.add(new Block(Kind.WHEN, hook.row(), hook.label(), List.of()));
                    p.blockIds.add(m.group(1));
                }
                inHandler = true;
            } else if (line.equals("}")) {
                if (!inHandler) {
                    p.problems.add(new Problem(n, "} without an on block"));
                }
                inHandler = false;
            } else if ((m = IF_STOP.matcher(line)).matches()) {
                if (!inHandler) {
                    p.problems.add(new Problem(n, "if must be inside an on block"));
                    continue;
                }
                condition(p, m.group(1).strip(), n);
            } else if ((m = ACTION.matcher(line)).matches()) {
                if (!inHandler) {
                    p.problems.add(new Problem(n, "actions must be inside an on block"));
                    continue;
                }
                action(p, m.group(1), m.group(2).strip(), n);
            } else {
                p.problems.add(new Problem(n, "Jello can't read this line"));
            }
        }
        if (inHandler) {
            p.problems.add(new Problem(lines.length, "an on block isn't closed with }"));
        }
        if (p.name == null) {
            p.problems.add(new Problem(1, "the first line must be module \"Name\" in Category"));
        }
        if (p.blocks.stream().noneMatch(b -> b.kind() == Kind.WHEN)) {
            p.problems.add(new Problem(0, "a module needs an on block"));
        }
        for (Setting s : p.settings) {
            settingBlocks.add(new Block(Kind.SETTING, s.label() + ": " + s.shown(), s.label() + ": " + number(s.value()),
                    List.of(number(s.value()))));
        }
        p.blocks.addAll(settingBlocks);
        return p;
    }

    private static void condition(Parsed p, String cond, int n) {
        Matcher m = COMPARE.matcher(cond);
        if (m.matches()) {
            Value value = VALUES.get(m.group(1));
            if (value == null || !value.number()) {
                p.problems.add(new Problem(n, m.group(1) + " isn't a number Jello knows"));
                return;
            }
            String limit = m.group(3);
            String shown;
            if (p.settingValues.containsKey(limit)) {
                shown = number(p.settingValues.get(limit));
                // The setting's label follows the value it limits ("Health below").
                for (int i = 0; i < p.settings.size(); i++) {
                    Setting s = p.settings.get(i);
                    if (s.id().equals(limit)) {
                        String label = value.label() + " " + human(limit).toLowerCase(Locale.ROOT);
                        String extra = m.group(1).equals("player.health") ? " · " + number(s.value() / 2) + " hearts" : "";
                        p.settings.set(i, new Setting(s.id(), label, s.type(), s.value(), s.min(), s.max(), s.shown() + extra));
                    }
                }
            } else if (limit.matches("\\d+(\\.\\d+)?")) {
                shown = limit;
            } else {
                p.problems.add(new Problem(n, limit + " isn't a number or a setting"));
                return;
            }
            // "if X >= limit: stop" runs while X is below limit.
            String keep = switch (m.group(2)) {
                case ">=" -> "is below";
                case ">" -> "is at most";
                case "<=" -> "is above";
                case "<" -> "is at least";
                case "==" -> "isn't";
                default -> "is";
            };
            String shortKeep = switch (m.group(2)) {
                case ">=" -> "below";
                case ">" -> "at most";
                case "<=" -> "above";
                case "<" -> "at least";
                case "==" -> "not";
                default -> "";
            };
            p.blocks.add(new Block(Kind.IF, value.label() + " " + keep + " " + shown,
                    value.label() + " " + shortKeep + " " + shown, List.of(shown)));
            p.blockIds.add(m.group(1));
            p.conditions.add(value.label() + " " + shortKeep + " " + shown);
            p.conditionIds.add(m.group(1));
            return;
        }
        boolean negated = cond.startsWith("not ");
        String id = negated ? cond.substring(4).strip() : cond;
        Value value = VALUES.get(id);
        if (value == null || value.number()) {
            p.problems.add(new Problem(n, cond + " isn't a yes/no Jello knows"));
            return;
        }
        String row = negated ? value.yes() : value.no();
        String label = negated ? value.yes() : value.no().replace(" is open", " open");
        p.blocks.add(new Block(Kind.IF, row, label, List.of()));
        p.blockIds.add(id);
        p.conditions.add(label);
        p.conditionIds.add(id);
    }

    private static void action(Parsed p, String id, String args, int n) {
        String verb = ACTIONS.get(id);
        if (verb == null) {
            p.problems.add(new Problem(n, id + " isn't a Jello action"));
            return;
        }
        if (id.equals("inventory.eat")) {
            if (!args.matches("\"[a-z0-9_]+\"")) {
                p.problems.add(new Problem(n, "eat needs an item in quotes, like \"golden_apple\""));
                return;
            }
            String item = args.substring(1, args.length() - 1).replace('_', ' ');
            String a = "aeiou".indexOf(item.charAt(0)) >= 0 ? "an " : "a ";
            p.blocks.add(new Block(Kind.DO, "Eat " + a + item + " from your hotbar or inventory", "Eat " + a + item, List.of()));
            p.actions.add("Eats " + a + item);
            p.effects.add("Ate " + a + item);
        } else {
            p.blocks.add(new Block(Kind.DO, verb, verb, List.of()));
            p.actions.add(verb);
            p.effects.add(verb);
        }
        p.blockIds.add(id);
    }

    private static String describe(Parsed p, int flipped) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < p.conditionIds.size(); i++) {
            String id = p.conditionIds.get(i);
            Value v = VALUES.get(id);
            boolean flip = i == flipped;
            if (v != null && v.number()) {
                parts.add(flip ? v.label() + " 14" : v.label() + " drops to 5");
            } else if (v != null) {
                parts.add(flip ? v.yes().replace("A menu is open", "inventory open") : v.no().toLowerCase(Locale.ROOT).replace(" is open", " open"));
            }
        }
        if (parts.isEmpty()) {
            return "It fires";
        }
        String text = String.join(", ", parts);
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static String human(String id) {
        String spaced = id.replaceAll("([a-z])([A-Z])", "$1 $2").replace('_', ' ');
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }

    private static String number(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }
}
