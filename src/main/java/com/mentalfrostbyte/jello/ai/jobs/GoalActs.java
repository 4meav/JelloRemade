package com.mentalfrostbyte.jello.ai.jobs;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Turns one of the goal agent's tool calls into what Jello does (CR-B5-AI-AGENT): a job that runs for a while, an answer
 * at once (the look tools, clicks, modules), or the end of the goal. Client thread.
 */
final class GoalActs {
    private GoalActs() {
    }

    sealed interface Act permits Run, Now, End {
    }

    /** A job to run as the goal's child; {@code what} is how it is named to the agent afterwards. */
    record Run(Job job, String what) implements Act {
    }

    /** Done at once: what it told. */
    record Now(String result) implements Act {
    }

    /** The goal ends: done (finish) or not (give_up). */
    record End(boolean done, String text) implements Act {
    }

    static Act act(GoalJob goal, JelloAiEngine ai, String name, JsonObject in, LocalPlayer player) {
        Minecraft mc = Minecraft.getInstance();
        JobSpec spec = goal.spec;
        ResourceKey<Level> here = player.level().dimension();
        String what = name + args(in);
        try {
            return switch (name) {
                case "mine" -> {
                    List<String> blocks = ids(in, "blocks");
                    for (String id : blocks) {
                        if (KnownBlocks.block(id) == null) {
                            yield new Now("Not a block: " + id);
                        }
                    }
                    if (blocks.isEmpty()) {
                        yield new Now("Name the blocks to mine");
                    }
                    int count = Math.max(1, Math.min(2304, num(in, "count", 1)));
                    boolean branch = "branch".equals(GoalAgent.text(in, "way"));
                    int y = in.has("y") ? num(in, "y", 0) : Integer.MIN_VALUE;
                    JobSpec.Mine mine = new JobSpec.Mine(blocks, count, branch && y != Integer.MIN_VALUE ? JobSpec.Pattern.BRANCH
                            : JobSpec.Pattern.NEAREST_KNOWN, branch ? y : Integer.MIN_VALUE, 3, 32, 1, 2, null, false,
                            goal.rules(), goal.goalSpec().label());
                    yield new Run(ai.goalChild(mine), what);
                }
                case "go_to" -> {
                    String place = GoalAgent.text(in, "place");
                    if (place != null && !place.isBlank()) {
                        Waypoint w = place(place);
                        if (w == null) {
                            yield new Now("No saved place called " + place);
                        }
                        if (!w.dim().equals(here)) {
                            yield new Now(place + " is in another dimension: go through a portal first");
                        }
                        yield new Run(ai.goalChild(new JobSpec.GoTo(w.pos(), here, w.yKnown(), w.name(), JobSpec.Precision.NEAR,
                                2, false, false)), what);
                    }
                    if (!in.has("x") || !in.has("z")) {
                        yield new Now("Give x and z, or a place");
                    }
                    boolean yKnown = in.has("y");
                    BlockPos pos = new BlockPos(num(in, "x", 0), yKnown ? num(in, "y", 64) : player.blockPosition().getY(), num(in, "z", 0));
                    yield new Run(ai.goalChild(new JobSpec.GoTo(pos, here, yKnown, GoalSight.xyz(pos),
                            yKnown ? JobSpec.Precision.NEAR : JobSpec.Precision.COLUMN, 2, false, false)), what);
                }
                case "explore" -> new Run(ai.goalChild(new JobSpec.Explore(null, Math.max(32, Math.min(500, num(in, "distance", 160))), "")), what);
                case "craft" -> craft(goal, ai, spec, in, player, what);
                case "smelt" -> {
                    String input = id(GoalAgent.text(in, "input"));
                    if (input == null) {
                        yield new Now("Name what to smelt");
                    }
                    if (GoalSteps.find(player.getInventory(), "minecraft:furnace") < 0) {
                        yield new Now("No furnace in the bag: craft one (8 cobblestone) first");
                    }
                    int have = Workbench.count(player.getInventory(), input);
                    if (have <= 0) {
                        yield new Now("No " + input + " in the bag");
                    }
                    int n = Math.min(have, Math.max(1, num(in, "count", have)));
                    yield new Run(new GoalSteps.SmeltStep(ai, spec, List.of(new Workbench.Smelt(input, n))), what);
                }
                case "attack" -> {
                    int entity = num(in, "entity", -1);
                    if (entity > 0 && player.level().getEntity(entity) instanceof Player) {
                        yield new Now("Jello never attacks players");
                    }
                    String type = GoalAgent.text(in, "type");
                    if (entity <= 0 && (type == null || type.isBlank())) {
                        yield new Now("Give an entity number or a type");
                    }
                    if ("minecraft:player".equals(id(type))) {
                        yield new Now("Jello never attacks players");
                    }
                    yield new Run(new AgentSteps.AttackStep(ai, spec, entity, type, num(in, "count", 1)), what);
                }
                case "use_portal" -> new Run(new AgentSteps.PortalStep(ai, spec, in.has("x") && in.has("y") && in.has("z")
                        ? pos(in) : null), what);
                case "chest_put", "chest_take" -> {
                    BlockPos p = pos(in);
                    JobSpec.Place place = new JobSpec.Place(GoalSight.xyz(p), p, here);
                    yield new Run(new AgentSteps.ChestStep(ai, spec, place, name.equals("chest_take"), ids(in, "items")), what);
                }
                case "use_block" -> new Run(new AgentSteps.UseStep(ai, spec, AgentSteps.UseStep.What.BLOCK, pos(in), -1,
                        id(GoalAgent.text(in, "hold"))), what);
                case "use_entity" -> {
                    int entity = num(in, "entity", -1);
                    Entity e = player.level().getEntity(entity);
                    if (e == null) {
                        yield new Now("No entity #" + entity + " loaded: look_around again");
                    }
                    yield new Run(new AgentSteps.UseStep(ai, spec, AgentSteps.UseStep.What.ENTITY, null, entity,
                            id(GoalAgent.text(in, "hold"))), what);
                }
                case "place_block" -> new Run(new AgentSteps.UseStep(ai, spec, AgentSteps.UseStep.What.PLACE, pos(in), -1,
                        id(GoalAgent.text(in, "item"))), what);
                case "build_schematic" -> {
                    PlacementView view = SchematicManager.get().activeView();
                    yield view == null ? new Now("No schematic is loaded and placed")
                            : new Run(ai.goalChild(new JobSpec.Build(false, view.schematic().name())), what);
                }
                case "fill_box" -> {
                    JobSpec.Fill.Shape shape = switch (String.valueOf(GoalAgent.text(in, "mode"))) {
                        case "walls" -> JobSpec.Fill.Shape.WALLS;
                        case "shell" -> JobSpec.Fill.Shape.SHELL;
                        case "replace" -> JobSpec.Fill.Shape.REPLACE;
                        default -> JobSpec.Fill.Shape.FILL;
                    };
                    String block = id(GoalAgent.text(in, "block"));
                    if (block == null || !FillPlan.placeable(block)) {
                        yield new Now("Not a block that can be placed: " + block);
                    }
                    for (String key : List.of("x1", "y1", "z1", "x2", "y2", "z2")) {
                        if (!in.has(key)) {
                            yield new Now("Give both corners: x1 y1 z1 x2 y2 z2");
                        }
                    }
                    JobSpec.Fill fill = AiGrammar.fillSpec(new BlockPos(num(in, "x1", 0), num(in, "y1", 0), num(in, "z1", 0)),
                            new BlockPos(num(in, "x2", 0), num(in, "y2", 0), num(in, "z2", 0)), shape, block, ids(in, "replace"),
                            in.has("take_out_first") && in.get("take_out_first").getAsBoolean(),
                            in.has("clear_inside") && in.get("clear_inside").getAsBoolean(), true);
                    String no = ai.refuses(fill);
                    yield no != null ? new Now(no) : new Run(ai.goalChild(fill), what);
                }
                case "trade" -> {
                    String action = String.valueOf(GoalAgent.text(in, "action"));
                    if (!action.equals("buy") && !action.equals("sell")) {
                        yield new Now("action has to be buy or sell");
                    }
                    TradeWords.Read read = TradeWords.of(action.equals("buy"), GoalAgent.text(in, "item"),
                            GoalAgent.text(in, "enchantment"), num(in, "level", 0), num(in, "count", 0),
                            in.has("max_price") && num(in, "max_price", 1) < 1 ? -1 : num(in, "max_price", 0),
                            in.has("price_each") && in.get("price_each").getAsBoolean(), in.has("reroll") && in.get("reroll").getAsBoolean());
                    if (read.trade() == null) {
                        yield new Now(String.valueOf(read.error()));
                    }
                    String no = ai.refuses(read.trade());
                    yield no != null ? new Now(no) : new Run(ai.goalChild(read.trade()), what);
                }
                case "sort_storage", "restock" -> {
                    JobSpec job = name.equals("restock") ? new JobSpec.Restock(List.of(), false)
                            : new JobSpec.Sort(com.mentalfrostbyte.jello.ai.storage.Storage.label());
                    String no = ai.refuses(job);
                    yield no != null ? new Now(no) : new Run(ai.goalChild(job), what);
                }
                case "break_block" -> {
                    BlockPos p = pos(in);
                    if (player.level().getBlockState(p).isAir()) {
                        yield new Now("That block is already air");
                    }
                    yield new Run(ai.goalChild(new JobSpec.Area(p, p, JobSpec.AreaOrder.LAYERS, JobSpec.Keep.EVERYTHING, false,
                            true, goal.rules(), GoalSight.xyz(p))), what);
                }
                case "use_item" -> new Run(new AgentSteps.UseItemStep(ai, spec, id(GoalAgent.text(in, "hold"))), what);
                case "hold" -> {
                    String why = AgentSteps.hold(player, id(GoalAgent.text(in, "item")));
                    yield new Now(why != null ? why : "Holding " + GoalSight.stack(player.getMainHandItem()));
                }
                case "drop" -> new Now(drop(goal, player, id(GoalAgent.text(in, "item")), num(in, "count", 0)));
                case "look_around" -> new Now(GoalSight.lookAround(num(in, "radius", 32)));
                case "find_blocks" -> new Now(GoalSight.findBlocks(ids(in, "blocks"), num(in, "radius", 64)));
                case "read_screen" -> new Now(GoalSight.readScreen());
                case "click_slot" -> new Now(click(player, num(in, "slot", -1), GoalAgent.text(in, "mode"), num(in, "button", 0)));
                case "close_screen" -> {
                    if (player.containerMenu != player.inventoryMenu || mc.gui.screen() != null) {
                        player.closeContainer();
                        mc.gui.setScreen(null);
                        yield new Now("Closed");
                    }
                    yield new Now("No screen was open");
                }
                case "modules" -> new Now(GoalSight.modules(GoalAgent.text(in, "category")));
                case "set_module" -> new Now(module(goal, GoalAgent.text(in, "name"), in.has("on") && in.get("on").getAsBoolean()));
                case "wait" -> new Run(new AgentSteps.WaitStep(ai, spec, num(in, "seconds", 10)), what);
                case "finish" -> new End(true, text(in, "summary", JelloText.t("ai.agent.finished", "Done")));
                case "give_up" -> new End(false, text(in, "reason", JelloText.t("ai.agent.gaveUp", "Couldn't do it")));
                default -> new Now("No tool called " + name);
            };
        } catch (RuntimeException e) {
            return new Now("That didn't work (" + e.getClass().getSimpleName() + "): check the arguments");
        }
    }

    private static Act craft(GoalJob goal, JelloAiEngine ai, JobSpec spec, JsonObject in, LocalPlayer player, String what) {
        String item = id(GoalAgent.text(in, "item"));
        if (item == null) {
            return new Now("Name the item to craft");
        }
        int count = Math.max(1, Math.min(576, num(in, "count", 1)));
        Map<String, Integer> wanted = Map.of(item, Workbench.count(player.getInventory(), item) + count);
        JsonElement r = in.get("recipe");
        if (r != null && r.isJsonObject()) {
            JsonObject o = r.getAsJsonObject();
            List<@Nullable String> cells = new ArrayList<>();
            JsonElement c = o.get("cells");
            if (c != null && c.isJsonArray()) {
                for (JsonElement e : c.getAsJsonArray()) {
                    cells.add(e.isJsonPrimitive() ? e.getAsString() : null);
                }
            }
            Workbench.Recipe recipe = Workbench.recipe(item, num(o, "makes", 1), num(o, "width", 3), num(o, "height", 3), cells);
            if (recipe == null) {
                return new Now("That recipe doesn't fit a 3 x 3 grid: width x height cells, row by row");
            }
            if (!recipe.small() && GoalSteps.find(player.getInventory(), "minecraft:crafting_table") < 0
                    && Workbench.count(player.getInventory(), Workbench.Ing.PLANKS) < 4 && Workbench.count(player.getInventory(), Workbench.Ing.LOG) < 1) {
                return new Now("A 3 x 3 recipe needs a crafting table in the bag (or 4 planks to make one)");
            }
            return new Run(new GoalSteps.CraftStep(ai, spec, withTable(wanted, recipe, player), recipe), what);
        }
        if (!Workbench.RECIPES.containsKey(item)) {
            return new Now("Jello doesn't know the recipe for " + item + ": call craft again with recipe");
        }
        return new Run(new GoalSteps.CraftStep(ai, spec, wanted), what);
    }

    /** A 3 × 3 recipe with no table in the bag: the table is made first, in the bag's grid. */
    private static Map<String, Integer> withTable(Map<String, Integer> wanted, Workbench.Recipe recipe, LocalPlayer player) {
        if (recipe.small() || GoalSteps.find(player.getInventory(), "minecraft:crafting_table") >= 0) {
            return wanted;
        }
        Map<String, Integer> out = new java.util.LinkedHashMap<>();
        out.put("minecraft:crafting_table", 1);
        out.putAll(wanted);
        return out;
    }

    private static String click(LocalPlayer player, int slot, @Nullable String mode, int button) {
        AbstractContainerMenu menu = player.containerMenu;
        String m = mode == null ? "pickup" : mode.toLowerCase(Locale.ROOT);
        if (m.equals("trade")) {
            if (!(menu instanceof MerchantMenu merchant)) {
                return "No villager screen is open";
            }
            int offer = button > 0 ? button : Math.max(0, slot);
            if (offer >= merchant.getOffers().size()) {
                return "No offer " + offer;
            }
            merchant.setSelectionHint(offer);
            merchant.tryMoveItems(offer);
            player.connection.send(new ServerboundSelectTradePacket(offer));
            return "Picked offer " + offer + ": the price went into the slots; take the result from slot 2 (quick_move)";
        }
        if (slot < 0 || slot >= menu.slots.size()) {
            return "No slot " + slot + " (0 to " + (menu.slots.size() - 1) + ")";
        }
        ContainerInput input = switch (m) {
            case "quick_move" -> ContainerInput.QUICK_MOVE;
            case "throw" -> ContainerInput.THROW;
            case "swap" -> ContainerInput.SWAP;
            case "clone" -> ContainerInput.CLONE;
            default -> ContainerInput.PICKUP;
        };
        ItemModuleUtil.click(menu.containerId, slot, m.equals("swap") ? Math.max(0, Math.min(8, button)) : Math.max(0, Math.min(1, button)), input);
        ItemStack now = menu.getSlot(slot).getItem();
        return "Clicked slot " + slot + ": it holds " + (now.isEmpty() ? "nothing" : GoalSight.stack(now))
                + (menu.getCarried().isEmpty() ? "" : "; on the cursor: " + GoalSight.stack(menu.getCarried()));
    }

    private static String drop(GoalJob goal, LocalPlayer player, @Nullable String item, int count) {
        if (item == null) {
            return "Name the item to drop";
        }
        if (player.containerMenu != player.inventoryMenu) {
            return "Close the screen first";
        }
        int left = count <= 0 ? Integer.MAX_VALUE : count;
        int dropped = 0;
        boolean kept = false;
        Map<Integer, Integer> own = goal.ownJunk(player.getInventory(), item);
        for (int i = 0; i < Bag.SLOTS && left > 0; i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.isEmpty() || !Bag.id(s).equals(item)) {
                continue;
            }
            int n = Math.min(left, own == null ? s.getCount() : Math.min(s.getCount(), Bag.Had.left(own, s)));
            kept |= n < Math.min(left, s.getCount());
            if (n == 0) {
                continue;
            }
            if (own != null) {
                Bag.Had.take(own, s, n);
            }
            int slot = i < 9 ? 36 + i : i;
            if (n == s.getCount()) {
                ItemModuleUtil.click(player.inventoryMenu.containerId, slot, 1, ContainerInput.THROW);
            } else {
                for (int k = 0; k < n; k++) {
                    ItemModuleUtil.click(player.inventoryMenu.containerId, slot, 0, ContainerInput.THROW);
                }
            }
            left -= n;
            dropped += n;
        }
        if (kept) {
            return "Dropped " + dropped + " " + item + "; the rest was the player's before the goal and stays in the bag (it can go into a chest)";
        }
        return dropped == 0 ? "No " + item + " in the bag" : "Dropped " + dropped + " " + item;
    }

    private static String module(GoalJob goal, @Nullable String name, boolean on) {
        if (name == null || Client.getInstance().moduleManager == null) {
            return "Name the module";
        }
        Module module = null;
        for (Module m : Client.getInstance().moduleManager.getModules()) {
            if (m.getName().equalsIgnoreCase(name.trim()) || m.getName().replace(" ", "").equalsIgnoreCase(name.replace(" ", ""))) {
                module = m;
                break;
            }
        }
        if (module == null) {
            return "No module called " + name + " (call modules)";
        }
        if (on && ServerLocks.locked(module)) {
            return module.getName() + " is locked by this server's rules: it stays off";
        }
        if (module.isEnabled() == on) {
            return module.getName() + " was already " + (on ? "on" : "off");
        }
        goal.rememberModule(module);
        module.setEnabled(on);
        return module.getName() + " is " + (module.isEnabled() ? "on" : "off") + " now";
    }

    private static @Nullable Waypoint place(String name) {
        Waypoint partial = null;
        for (Waypoint w : WaypointStore.current().all()) {
            if (w.name().equalsIgnoreCase(name.trim())) {
                return w;
            }
            if (partial == null && w.name().toLowerCase(Locale.ROOT).contains(name.trim().toLowerCase(Locale.ROOT))) {
                partial = w;
            }
        }
        return partial;
    }

    // ---- arguments ----

    static BlockPos pos(JsonObject in) {
        if (!in.has("x") || !in.has("y") || !in.has("z")) {
            throw new IllegalArgumentException("x y z");
        }
        return new BlockPos(num(in, "x", 0), num(in, "y", 0), num(in, "z", 0));
    }

    static int num(JsonObject in, String key, int fallback) {
        JsonElement e = in.get(key);
        if (e == null || !e.isJsonPrimitive()) {
            return fallback;
        }
        try {
            return (int) Math.round(e.getAsDouble());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static String text(JsonObject in, String key, String fallback) {
        String t = GoalAgent.text(in, key);
        return t == null || t.isBlank() ? fallback : GoalAgent.clip(t, 160);
    }

    static @Nullable String id(@Nullable String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String t = text.trim().toLowerCase(Locale.ROOT);
        return t.contains(":") ? t : "minecraft:" + t;
    }

    static List<String> ids(JsonObject in, String key) {
        List<String> out = new ArrayList<>();
        JsonElement e = in.get(key);
        if (e != null && e.isJsonArray()) {
            JsonArray a = e.getAsJsonArray();
            for (JsonElement x : a) {
                String id = x.isJsonPrimitive() ? id(x.getAsString()) : null;
                if (id != null) {
                    out.add(id);
                }
            }
        } else if (e != null && e.isJsonPrimitive()) {
            String id = id(e.getAsString());
            if (id != null) {
                out.add(id);
            }
        }
        return out;
    }

    /** The arguments as the history shows them: " x=12 y=64 z=-30", without why. */
    static String args(JsonObject in) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, JsonElement> e : in.entrySet()) {
            if (e.getKey().equals("why") || e.getKey().equals("recipe")) {
                continue;
            }
            String v = e.getValue().isJsonPrimitive() ? e.getValue().getAsString() : e.getValue().toString();
            b.append(' ').append(e.getKey()).append('=').append(GoalAgent.clip(v, 60));
        }
        return b.toString();
    }
}
