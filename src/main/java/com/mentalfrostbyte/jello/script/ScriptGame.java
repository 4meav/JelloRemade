package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Origin;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.gui.impl.others.ChatUtil;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The game, as one script module sees it: its reads, and its actions with their rate limits and Jello Legit's limits.
 * Client thread only.
 */
final class ScriptGame implements ScriptInterpreter.Host {
    private static final Minecraft mc = Minecraft.getInstance();
    private static final int OFFHAND = 40;
    private static final int NONE = -1;
    /** Food takes 32 ticks; give up on one that hasn't finished by then. */
    private static final int MAX_EAT_TICKS = 60;

    private final ScriptModule module;
    /** Last time each limited action ran, in ms. */
    private final Map<String, Long> last = new HashMap<>();
    private boolean eating;
    private int eatTicks;
    private int previousSlot = NONE;

    ScriptGame(ScriptModule module) {
        this.module = module;
    }

    // ---- reads -----------------------------------------------------------------------------------------------------

    @Override
    public Object read(String name, List<Object> args) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            return ScriptSandbox.fallback(name);
        }
        return switch (name) {
            case "player.health" -> (double) p.getHealth();
            case "player.max_health" -> (double) p.getMaxHealth();
            case "player.hunger" -> (double) p.getFoodData().getFoodLevel();
            case "player.armor" -> (double) p.getArmorValue();
            case "player.x" -> Math.floor(p.getX());
            case "player.y" -> Math.floor(p.getY());
            case "player.z" -> Math.floor(p.getZ());
            case "player.dimension" -> dimension(mc.level.dimension());
            case "player.on_ground" -> p.onGround();
            case "player.in_water" -> p.isInWater();
            case "player.sneaking" -> p.isShiftKeyDown();
            case "player.held_item" -> p.getMainHandItem().isEmpty() ? "" : id(p.getMainHandItem());
            case "inventory.count" -> (double) count(p, ScriptValues.itemId(ScriptValues.text(args.get(0))));
            case "screen.open" -> mc.gui.screen() != null;
            case "players.nearby" -> (double) nearby(p, args.get(0) instanceof Double d ? d : 0);
            case "world.time" -> (double) Math.floorMod(mc.level.getDefaultClockTime(), 24000L);
            case "server.ping" -> (double) ping(p);
            default -> ScriptSandbox.fallback(name);
        };
    }

    static String dimension(ResourceKey<Level> key) {
        if (key == Level.OVERWORLD) {
            return "overworld";
        }
        if (key == Level.NETHER) {
            return "nether";
        }
        if (key == Level.END) {
            return "end";
        }
        return key.identifier().getPath();
    }

    private static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
    }

    private static boolean is(ItemStack stack, String id) {
        return !stack.isEmpty() && id(stack).equals(id);
    }

    private static int count(LocalPlayer p, String id) {
        Inventory inv = p.getInventory();
        int n = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            if (is(inv.getItem(i), id)) {
                n += inv.getItem(i).getCount();
            }
        }
        if (is(p.getOffhandItem(), id)) {
            n += p.getOffhandItem().getCount();
        }
        return n;
    }

    static int nearby(LocalPlayer p, double blocks) {
        int n = 0;
        double r2 = blocks * blocks;
        for (Player other : mc.level.players()) {
            if (other != p && !other.isSpectator() && other.distanceToSqr(p) <= r2) {
                n++;
            }
        }
        return n;
    }

    private static int ping(LocalPlayer p) {
        if (mc.getConnection() == null || mc.isLocalServer()) {
            return 0;
        }
        PlayerInfo info = mc.getConnection().getPlayerInfo(p.getUUID());
        return info == null ? 0 : Math.max(0, info.getLatency());
    }

    /** "inventory", "chest", "chat", "pause", "death" or "other". */
    static String screenKind(Screen screen) {
        if (screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen) {
            return "inventory";
        }
        if (screen instanceof AbstractContainerScreen<?>) {
            return "chest";
        }
        if (screen instanceof ChatScreen) {
            return "chat";
        }
        if (screen instanceof PauseScreen) {
            return "pause";
        }
        if (screen instanceof DeathScreen) {
            return "death";
        }
        return "other";
    }

    // ---- actions ---------------------------------------------------------------------------------------------------

    /** Time the last run spent in actions: it doesn't count against the module's time per tick. */
    long actionNanos;

    @Override
    public void act(String name, List<Object> args) {
        long start = System.nanoTime();
        try {
            this.perform(name, args);
        } finally {
            this.actionNanos += System.nanoTime() - start;
        }
    }

    private void perform(String name, List<Object> args) {
        LocalPlayer p = mc.player;
        String text = args.isEmpty() ? "" : clip(ScriptValues.text(args.get(0)));
        switch (name) {
            case "inventory.eat" -> {
                if (p != null && !this.eating && mc.gui.screen() == null && this.limit(name, 250)) {
                    this.eat(p, ScriptValues.itemId(text));
                }
            }
            case "inventory.use" -> {
                if (p != null && !this.eating && mc.gui.screen() == null && this.limit(name, 250)) {
                    this.use(p, ScriptValues.itemId(text));
                }
            }
            case "hotbar.select" -> {
                double slot = args.get(0) instanceof Double d ? d : 0;
                if (p != null && !this.eating && slot >= 1 && slot <= 9 && this.limit(name, 250)) {
                    p.getInventory().setSelectedSlot((int) slot - 1);
                }
            }
            case "chat.local" -> {
                if (this.limit(name, 1000)) {
                    ChatUtil.printMessage(JelloText.t("script.chatLocal", "{0} › {1}", this.module.getName(), text));
                }
            }
            case "toast" -> {
                if (this.limit(name, 1000)) {
                    Client.getInstance().notificationManager.send(this.module.getName(), text);
                }
            }
            case "hud.text" -> this.module.hudLine = text.isEmpty() ? null : text;
            case "hud.clear" -> this.module.hudLine = null;
            case "module.on", "module.off" -> {
                if (this.limit("module", 250)) {
                    this.switchModule(text, name.equals("module.on"));
                }
            }
            case "ai.go_to" -> {
                if (p != null && mc.level != null && this.limit("ai", 1000)) {
                    BlockPos pos = BlockPos.containing(number(args.get(0)), number(args.get(1)), number(args.get(2)));
                    JobSpec.GoTo spec = new JobSpec.GoTo(pos, mc.level.dimension(), true, this.module.getName(), JobSpec.Precision.NEAR, 1, false, false);
                    StartResult result = JelloAi.get().start(spec, Origin.agent(this.module.getName()));
                    if (!result.accepted() && result.reason() != null) {
                        this.module.tell(result.reason());
                    }
                }
            }
            case "ai.stop" -> {
                if (this.limit("ai", 1000)) {
                    JelloAi.get().stop();
                }
            }
            case "chat.send" -> {
                if (mc.getConnection() != null && !text.isBlank() && !text.stripLeading().startsWith("/") && this.limit(name, 3000)) {
                    ScriptSafety.Rule rule = safetyContext().rule(ScriptSafety.CHAT_GROUP);
                    if (rule == null || !rule.locks()) {
                        mc.getConnection().sendChat(text);
                    }
                }
            }
            default -> {
            }
        }
    }

    private static String clip(String s) {
        return s.length() > ScriptCatalogue.MAX_TEXT ? s.substring(0, ScriptCatalogue.MAX_TEXT) : s;
    }

    private static double number(Object v) {
        return v instanceof Double d ? d : 0;
    }

    /** True, and remembered, when {@code action} last ran at least {@code ms} ago. */
    private boolean limit(String action, long ms) {
        long now = System.currentTimeMillis();
        Long then = this.last.get(action);
        if (then != null && now - then < ms) {
            return false;
        }
        this.last.put(action, now);
        return true;
    }

    private void switchModule(String name, boolean on) {
        if (Client.getInstance().moduleManager == null) {
            return;
        }
        Module target = Client.getInstance().moduleManager.getModuleByName(name);
        if (target == null) {
            for (Module m : Client.getInstance().moduleManager.getModules()) {
                if (m.getName().equalsIgnoreCase(name.strip())) {
                    target = m;
                    break;
                }
            }
        }
        if (target == null || target == this.module || target.isEnabled() == on || on && ServerLocks.locked(target)) {
            return;
        }
        target.setEnabled(on);
    }

    // ---- items -----------------------------------------------------------------------------------------------------

    /** Where {@code id} is: the offhand, a hotbar slot, or (not in Jello Legit) a slot of the inventory. */
    private int find(LocalPlayer p, String id) {
        Inventory inv = p.getInventory();
        if (is(inv.getItem(inv.getSelectedSlot()), id)) {
            return inv.getSelectedSlot();
        }
        if (is(p.getOffhandItem(), id)) {
            return OFFHAND;
        }
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            if (is(inv.getItem(i), id)) {
                return i;
            }
        }
        if (legit()) {
            return NONE;
        }
        for (int i = Inventory.getSelectionSize(); i < Inventory.INVENTORY_SIZE; i++) {
            if (is(inv.getItem(i), id)) {
                return i;
            }
        }
        return NONE;
    }

    /** {@code slot} as a hotbar slot or the offhand, moving it from the inventory into the hotbar first if it must. */
    private int toHand(LocalPlayer p, int slot) {
        if (slot == OFFHAND || slot < Inventory.getSelectionSize()) {
            return slot;
        }
        if (!ItemModuleUtil.canUseInventory(ItemModuleUtil.MODE_BASIC) || ItemModuleUtil.ticksSinceClick() < 1) {
            return NONE;
        }
        int hotbar = ItemModuleUtil.leastValuableHotbarSlot();
        ItemModuleUtil.swap(p.inventoryMenu, ItemModuleUtil.inventoryIndexToMenuSlot(slot), hotbar);
        return hotbar;
    }

    private void eat(LocalPlayer p, String id) {
        int slot = this.find(p, id);
        if (slot == NONE || mc.gameMode == null) {
            return;
        }
        ItemStack stack = slot == OFFHAND ? p.getOffhandItem() : p.getInventory().getItem(slot);
        FoodProperties food = stack.get(DataComponents.FOOD);
        boolean drink = food == null && stack.has(DataComponents.CONSUMABLE);
        if (!drink && (food == null || !p.canEat(food.canAlwaysEat()))) {
            return;
        }
        int hand = this.toHand(p, slot);
        if (hand == NONE) {
            return;
        }
        InteractionHand which = hand == OFFHAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        if (hand != OFFHAND && p.getInventory().getSelectedSlot() != hand) {
            this.previousSlot = p.getInventory().getSelectedSlot();
            p.getInventory().setSelectedSlot(hand);
        }
        this.eating = true;
        this.eatTicks = 0;
        mc.gameMode.useItem(p, which);
    }

    private void use(LocalPlayer p, String id) {
        int slot = this.find(p, id);
        if (slot == NONE || mc.gameMode == null) {
            return;
        }
        int hand = this.toHand(p, slot);
        if (hand == NONE) {
            return;
        }
        if (hand == OFFHAND) {
            mc.gameMode.useItem(p, InteractionHand.OFF_HAND);
            return;
        }
        int before = p.getInventory().getSelectedSlot();
        p.getInventory().setSelectedSlot(hand);
        mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
        p.getInventory().setSelectedSlot(before);
    }

    /** Each tick while eating: done when the item is finished (or never started), then the old slot comes back. */
    void tickEating() {
        if (!this.eating) {
            return;
        }
        LocalPlayer p = mc.player;
        this.eatTicks++;
        if (p == null || this.eatTicks > MAX_EAT_TICKS || this.eatTicks > 2 && !p.isUsingItem()) {
            this.stopEating();
        }
    }

    boolean eating() {
        return this.eating;
    }

    void stopEating() {
        if (this.eating && this.previousSlot != NONE && mc.player != null) {
            mc.player.getInventory().setSelectedSlot(this.previousSlot);
        }
        this.eating = false;
        this.previousSlot = NONE;
    }

    // ---- where it runs ---------------------------------------------------------------------------------------------

    static boolean legit() {
        return Client.getInstance().clientMode == ClientMode.LEGIT;
    }

    /** The safety checks' view of the game now: the mode and the server's rules on file. */
    static ScriptSafety.Context safetyContext() {
        ServerData data = mc.getCurrentServer();
        boolean onServer = data != null && !mc.isLocalServer();
        ServerRules.Server server = onServer ? ServerRules.server(data.ip) : null;
        String name = onServer ? (data.name == null || data.name.isBlank() ? data.ip : data.name) : "";
        boolean legit = legit();
        return new ScriptSafety.Context() {
            @Override
            public boolean legit() {
                return legit;
            }

            @Override
            public boolean onServer() {
                return onServer;
            }

            @Override
            public String server() {
                return name;
            }

            @Override
            public boolean rulesOnFile() {
                return server != null && !server.unchecked();
            }

            @Override
            public ScriptSafety.@Nullable Rule rule(String group) {
                if (server == null) {
                    return null;
                }
                if (server.unchecked()) {
                    return new ScriptSafety.Rule(false, true, JelloText.t("script.safety.unchecked", "its rules on client mods weren't checked"));
                }
                ServerRules.Verdict v = server.rules().get(group);
                if (v == null) {
                    if (server.fallback() == ServerRules.Kind.ALLOWED) {
                        return null;
                    }
                    v = new ServerRules.Verdict(server.fallback(), JelloText.t("script.safety.notListed", "its rules don't list this"), false);
                }
                boolean stale = v.kind() == ServerRules.Kind.BANNED && ServerRules.book().stale(server, LocalDate.now());
                ServerRules.Verdict w = stale ? new ServerRules.Verdict(v.kind(), v.why(), true) : v;
                return w.locks() || w.warns() ? new ScriptSafety.Rule(w.locks(), w.warns(), w.why()) : null;
            }
        };
    }
}
