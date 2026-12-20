package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.action.EventStopUseItem;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * An installed script, as a Jello module: in Click GUI under its category, with its {@code setting} lines as settings.
 * While it is on it watches the game for its events and runs its blocks, within its step budget and its time per tick.
 * One Java class per installed script ({@link ScriptSlots}): Jello keeps its modules by class. The event bus reads only a
 * class's own methods, so each slot class declares the handlers and passes them here.
 */
public abstract class ScriptModule extends Module implements ServerLocks.Ruled {
    /** Ticks after switching on before the time cap counts: the first runs load classes. */
    private static final int WARM_UP = 20;

    final String scriptId;
    final int slot;
    ScriptChecker.Program program;
    final Map<String, Setting<?>> settingsById = new LinkedHashMap<>();
    final ScriptGame game = new ScriptGame(this);
    @Nullable
    volatile String hudLine;

    private long ticks;
    private long nanos;
    private boolean primed;
    private float lastHealth;
    private int lastHunger;
    private @Nullable Screen lastScreen;
    private @Nullable Object lastConnection;
    private @Nullable ResourceKey<Level> lastDimension;
    private final Map<ScriptAst.Handler, Set<UUID>> near = new HashMap<>();

    ScriptModule(ScriptChecker.Program program, int slot) {
        super(category(program.category()), program.name(), description(program));
        this.scriptId = program.id();
        this.slot = slot;
        this.program = program;
        String from = JelloText.t("script.setting.description", "A setting of this script module");
        for (ScriptChecker.SettingInfo s : program.settings().values()) {
            ScriptModules.Setting v = s.view();
            Setting<?> setting = switch (v.kind()) {
                case SLIDER -> new NumberSetting<Float>(v.label(), from, (float) (double) (Double) s.initial(), (float) v.min(), (float) v.max(), (float) v.step());
                case TOGGLE -> new BooleanSetting(v.label(), from, (Boolean) s.initial());
                case CHOICE -> new ModeSetting(v.label(), from, (String) s.initial(), v.choices().toArray(new String[0]));
            };
            this.registerSetting(setting);
            this.settingsById.put(v.id(), setting);
        }
    }

    /**
     * Configs keep each setting under the script's own id ("below"), never its label: the label is in the player's
     * language and changes with it.
     */
    @Override
    public JsonObject buildUpModuleData(JsonObject obj) {
        super.buildUpModuleData(obj);
        JsonElement options = obj.get("options");
        if (options != null && options.isJsonArray()) {
            for (JsonElement option : options.getAsJsonArray()) {
                JsonElement name = option.isJsonObject() ? option.getAsJsonObject().get("name") : null;
                String id = name != null && name.isJsonPrimitive() ? this.idOf(name.getAsString()) : null;
                if (id != null) {
                    option.getAsJsonObject().addProperty("name", id);
                }
            }
        }
        return obj;
    }

    /**
     * A saved setting by its id; one saved before that, by its label (in English, or the language now), read once
     * unless the config also has it by id.
     */
    @Override
    public @Nullable Setting<?> getSettingForSavedName(String savedName, JsonArray savedOptions) {
        Setting<?> byId = this.settingsById.get(savedName);
        if (byId != null) {
            return byId;
        }
        for (Map.Entry<String, ScriptChecker.SettingInfo> e : this.program.settings().entrySet()) {
            ScriptChecker.SettingInfo info = e.getValue();
            if (savedName.equals(info.view().label()) || savedName.equals(info.english())) {
                return hasOption(savedOptions, e.getKey()) ? null : this.settingsById.get(e.getKey());
            }
        }
        return null;
    }

    private @Nullable String idOf(String settingName) {
        for (Map.Entry<String, Setting<?>> e : this.settingsById.entrySet()) {
            if (e.getValue().getName().equals(settingName)) {
                return e.getKey();
            }
        }
        return null;
    }

    private static boolean hasOption(JsonArray options, String name) {
        for (JsonElement option : options) {
            if (option != null && option.isJsonObject()) {
                JsonElement n = option.getAsJsonObject().get("name");
                if (n != null && n.isJsonPrimitive() && name.equals(n.getAsString())) {
                    return true;
                }
            }
        }
        return false;
    }

    static ModuleCategory category(String name) {
        return switch (name) {
            case "Combat" -> ModuleCategory.COMBAT;
            case "Movement" -> ModuleCategory.MOVEMENT;
            case "Render" -> ModuleCategory.RENDER;
            case "World" -> ModuleCategory.WORLD;
            case "Item" -> ModuleCategory.ITEM;
            case "Misc" -> ModuleCategory.MISC;
            default -> ModuleCategory.PLAYER;
        };
    }

    /** "Your health changes: eat a golden apple from your hotbar or inventory". */
    private static String description(ScriptChecker.Program program) {
        List<ScriptModules.Block> blocks = ScriptWords.rows(program.script(), program.settings()).blocks();
        String when = null;
        String what = null;
        for (ScriptModules.Block b : blocks) {
            if (when == null && b.kind() == ScriptModules.Block.Kind.WHEN) {
                when = b.text();
            } else if (when != null && what == null && b.kind() == ScriptModules.Block.Kind.DO) {
                what = b.text();
            }
        }
        if (when == null) {
            return JelloText.t("script.module.plain", "A script module");
        }
        return what == null ? when : JelloText.t("script.module.description", "{0}: {1}", when,
                what.isEmpty() ? what : what.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + what.substring(1));
    }

    /**
     * A live reload with the same name, category and settings: the new blocks run from now on. On a server whose rules ban
     * what it does now, it locks at once; one that was locked and no longer does what they ban comes back on.
     */
    void reload(ScriptChecker.Program program) {
        this.program = program;
        this.near.clear();
        if (this.isEnabled()) {
            this.lockHere();
        } else if (ServerLocks.wanted(this) && !ServerLocks.locked(this)) {
            ServerLocks.release(this);
            this.setState(true);
        }
    }

    /** The settings' values now, by id: Double, Boolean or String. */
    private Map<String, Object> values() {
        Map<String, Object> values = new HashMap<>();
        this.settingsById.forEach((id, s) -> {
            Object v = s.getCurrentValue();
            values.put(id, v instanceof Number n ? (Object) n.doubleValue() : v);
        });
        return values;
    }

    // ---- on and off ------------------------------------------------------------------------------------------------

    @Override
    public void onEnable() {
        this.primed = false;
        this.ticks = 0;
        this.near.clear();
    }

    /** Why it can't be on where the player is now (the safety check's line), or null when it can. */
    @Nullable String offHere() {
        ScriptModules.Safety failing = ScriptSafety.failing(ScriptSafety.check(this.program.actions(), ScriptGame.safetyContext()));
        return failing == null ? null : failing.reason();
    }

    @Override
    public ServerRules.@Nullable Verdict serverVerdict(ServerRules.Server server) {
        ScriptSafety.Ban ban = this.ban(server);
        return ban == null ? null : new ServerRules.Verdict(ServerRules.Kind.BANNED, ban.reason().apply(server.name()), false);
    }

    private ScriptSafety.@Nullable Ban ban(ServerRules.Server server) {
        return ScriptSafety.ban(this.program.actions(), ScriptSafety.on(server.name(), server, ScriptGame.legit(), LocalDate.now()));
    }

    /** "Auto Apple is off here", "Hypixel's rules ban automation": it fits a notification; the ClickGUI's note says more. */
    private void tellOffHere() {
        ServerRules.Server server = ServerLocks.joined();
        ScriptSafety.Ban ban = server == null ? null : this.ban(server);
        if (ban != null && Client.getInstance().notificationManager != null) {
            Client.getInstance().notificationManager.send(JelloText.t("script.offHere", "{0} is off here", this.getName()), ban.ban().apply(server.name()));
        }
    }

    /** On a server whose rules ban what it does: off and locked until the player leaves, and says why. True when it is. */
    private boolean lockHere() {
        if (!ServerLocks.locked(this)) {
            return false;
        }
        ServerLocks.lock(this);
        this.tellOffHere();
        return true;
    }

    /** Switching it on where it is locked (its key, a command) does nothing but say why: only what was on comes back on. */
    @Override
    public void setEnabled(boolean on) {
        if (on && ServerLocks.locked(this)) {
            this.tellOffHere();
            return;
        }
        super.setEnabled(on);
    }

    @Override
    public void setState(boolean on) {
        if (!on || !ServerLocks.locked(this)) {
            super.setState(on);
        }
    }

    @Override
    public void onDisable() {
        this.game.stopEating();
        this.hudLine = null;
        this.near.clear();
        this.primed = false;
    }

    /** Switches off and says why, in a notification. */
    void switchOff(String why) {
        ScriptLibrary.get().problem(this.scriptId, why);
        this.setState(false);
        this.tell(JelloText.t("script.off", "Switched off: {0}", why));
    }

    void tell(String text) {
        if (Client.getInstance().notificationManager != null) {
            Client.getInstance().notificationManager.send(this.getName(), text);
        }
    }

    // ---- events ----------------------------------------------------------------------------------------------------

    /** Each tick while on (the slot class's handler). Switched on from the config, it starts here: no onEnable then. */
    void update(EventUpdate event) {
        if (!this.isEnabled() || this.lockHere() || mc.player == null || mc.level == null) {
            return;
        }
        this.nanos = 0;
        this.ticks++;
        this.game.tickEating();
        LocalPlayer p = mc.player;
        if (!this.primed) {
            this.prime(p);
        } else {
            this.poll(p);
        }
        for (ScriptAst.Handler h : this.program.script().handlers()) {
            if (h.isEvery() && this.ticks % h.every() == 0 && this.isEnabled()) {
                this.run(h, Map.of());
            }
        }
        this.fire("tick", Map.of());
    }

    /** The state as it is when switched on: what changes after this is an event. */
    private void prime(LocalPlayer p) {
        this.primed = true;
        ScriptLibrary.get().problem(this.scriptId, null);
        this.lastHealth = p.getHealth();
        this.lastHunger = p.getFoodData().getFoodLevel();
        this.lastScreen = mc.gui.screen();
        this.lastConnection = mc.getConnection();
        this.lastDimension = mc.level.dimension();
        for (ScriptAst.Handler h : this.program.script().handlers()) {
            if (!h.isEvery() && h.event().equals("player.near")) {
                this.near.put(h, this.within(p, h));
            }
        }
    }

    private void poll(LocalPlayer p) {
        float health = p.getHealth();
        if (health != this.lastHealth) {
            double old = this.lastHealth;
            this.lastHealth = health;
            this.fire("health.changed", Map.of("old", old, "new", (double) health));
            if (health < old) {
                this.fire("damage.taken", Map.of("amount", old - health));
            }
        }
        int hunger = p.getFoodData().getFoodLevel();
        if (hunger != this.lastHunger) {
            double old = this.lastHunger;
            this.lastHunger = hunger;
            this.fire("hunger.changed", Map.of("old", old, "new", (double) hunger));
        }
        Screen screen = mc.gui.screen();
        if (screen != this.lastScreen) {
            boolean closed = this.lastScreen != null && screen == null;
            this.lastScreen = screen;
            if (closed) {
                this.fire("screen.closed", Map.of());
            } else if (screen != null) {
                this.fire("screen.opened", Map.of("screen", ScriptGame.screenKind(screen)));
            }
        }
        Object connection = mc.getConnection();
        ResourceKey<Level> dimension = mc.level.dimension();
        if (connection != this.lastConnection) {
            this.lastConnection = connection;
            this.lastDimension = dimension;
            boolean remote = mc.getCurrentServer() != null && !mc.isLocalServer();
            this.fire("world.joined", Map.of("server", remote ? mc.getCurrentServer().ip : "singleplayer"));
        } else if (dimension != this.lastDimension) {
            this.lastDimension = dimension;
            this.fire("dimension.changed", Map.of("dimension", ScriptGame.dimension(dimension)));
        }
        for (ScriptAst.Handler h : this.program.script().handlers()) {
            if (h.isEvery() || !h.event().equals("player.near")) {
                continue;
            }
            Set<UUID> now = this.within(p, h);
            Set<UUID> before = this.near.getOrDefault(h, Set.of());
            for (Player other : mc.level.players()) {
                if (now.contains(other.getUUID()) && !before.contains(other.getUUID()) && this.isEnabled()) {
                    this.run(h, Map.of("player", other.getGameProfile().name(), "distance", (double) Math.round(other.distanceTo(p))));
                }
            }
            this.near.put(h, now);
        }
    }

    private Set<UUID> within(LocalPlayer p, ScriptAst.Handler h) {
        double blocks = h.args().get(0) instanceof ScriptAst.Num n ? n.value() : 8;
        Set<UUID> in = new HashSet<>();
        for (Player other : mc.level.players()) {
            if (other != p && !other.isSpectator() && other.distanceToSqr(p) <= blocks * blocks) {
                in.add(other.getUUID());
            }
        }
        return in;
    }

    void key(EventKeyPress event) {
        if (!this.isEnabled() || event.isPressed()) {
            return;
        }
        for (ScriptAst.Handler h : this.program.script().handlers()) {
            if (!h.isEvery() && h.event().equals("key.pressed") && h.args().get(0) instanceof ScriptAst.Text t
                    && KeyManager.toGlfwKey(keyName(t.value())) == event.getKey() && this.isEnabled()) {
                this.run(h, Map.of("key", t.value()));
            }
        }
    }

    /** "r" → "key.keyboard.r", "left_shift" → "key.keyboard.left.shift". */
    static String keyName(String key) {
        return "key.keyboard." + key.toLowerCase(java.util.Locale.ROOT).replace('_', '.');
    }

    /** Vanilla lets go of the use key every tick it isn't held: keep eating what the script started. */
    void stopUse(EventStopUseItem event) {
        if (this.isEnabled() && this.game.eating() && mc.player != null && mc.player.isUsingItem()) {
            event.setCancelled(true);
        }
    }

    /** A chat line arrived ({@link ScriptLibrary}'s listener). */
    void onChat(String message) {
        if (this.isEnabled() && this.primed) {
            this.fire("chat.received", Map.of("message", message));
        }
    }

    private void fire(String event, Map<String, Object> values) {
        for (ScriptAst.Handler h : this.program.script().handlers()) {
            if (!h.isEvery() && h.event().equals(event) && this.isEnabled()) {
                this.run(h, values);
            }
        }
    }

    private void run(ScriptAst.Handler h, Map<String, Object> values) {
        long start = System.nanoTime();
        this.game.actionNanos = 0;
        try {
            ScriptInterpreter.run(h, this.values(), values, this.game, ScriptCatalogue.OPS_PER_EVENT);
        } catch (ScriptInterpreter.Halt halt) {
            if (halt.budget) {
                this.switchOff(halt.getMessage());
                return;
            }
            ScriptLibrary.get().problem(this.scriptId, halt.getMessage());
        }
        this.nanos += System.nanoTime() - start - this.game.actionNanos;
        if (this.nanos > ScriptCatalogue.NANOS_PER_TICK && this.ticks > WARM_UP) {
            this.switchOff(ScriptText.overTime());
        }
    }
}
