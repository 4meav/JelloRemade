package com.mentalfrostbyte.jello.module.impl.combat.dev;

import com.mentalfrostbyte.jello.containersearch.ChestCard;
import com.mentalfrostbyte.jello.hooks.BreakHold;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.gui.ChestContents;
import com.mentalfrostbyte.jello.module.impl.gui.info.DayCounter;
import com.mentalfrostbyte.jello.module.impl.gui.info.LookInfo;
import com.mentalfrostbyte.jello.module.impl.gui.info.MiniInventory;
import com.mentalfrostbyte.jello.module.impl.gui.info.Speedometer;
import com.mentalfrostbyte.jello.module.impl.gui.info.ToggleSneak;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementKeys;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.ScoreboardTweaks;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.TitlesTweaks;
import com.mentalfrostbyte.mixin.misc.MultiPlayerGameModeAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

/**
 * The round-2 HUD screenshot scene ({@code SIGMA_M1_TEST=hud}, run by {@link M1DevCheck}): Block info on an ore and on
 * a mob, the Break ring mid-break and done, the Mini Inventory, the Scoreboard Restyle next to vanilla's sidebar (a
 * fake one from /scoreboard) and a /title, vanilla then restyled. Each shot is a PASS line with a screenshot; the check
 * is only that the scene is what the shot claims (e.g. the crosshair is on the ore).
 */
final class M1HudScene {
    /** The block the scene mines; the harness keeps vanilla from cancelling the mining while it holds this. */
    private static BlockPos target = BlockPos.ZERO;
    private static boolean holdBreak;
    private static BlockPos chest = BlockPos.ZERO;

    private M1HudScene() {
    }

    static void plan() {
        Minecraft mc = Minecraft.getInstance();
        BreakHold.add(() -> holdBreak);
        setup(mc);

        // ---- Block info on an ore: diamond ore at eye level, two blocks ahead. ----
        M1DevCheck.add("place ore", () -> {
            BlockPos at = mc.player.blockPosition();
            target = at.offset(0, 1, 2);
            setblock(target, "diamond_ore");
        }, null, 40, false);
        shot("Block info on an ore", () -> mc.hitResult instanceof BlockHitResult hit && mc.level.getBlockState(hit.getBlockPos()).is(Blocks.DIAMOND_ORE));

        // ---- Break ring: iron ore with a stone pickaxe (about 1.2 s), shot past half way, then when it breaks. ----
        breakRing(mc, "");

        // ---- Block info on a mob: a zombie 2.5 blocks ahead, under a slab so the sun does not burn it. ----
        M1DevCheck.add("summon zombie", () -> {
            BlockPos at = mc.player.blockPosition();
            setblock(at.offset(0, 2, 2), "smooth_stone_slab[type=top]");
            M1DevCheck.cmd("summon zombie " + (at.getX() + 0.5) + " " + at.getY() + " " + (at.getZ() + 2.5)
                    + " {NoAI:1b,Silent:1b,Health:14f,Rotation:[180f,0f]}");
        }, null, 45, false);
        shot("Block info on a mob", () -> mc.hitResult instanceof EntityHitResult);
        M1DevCheck.add("remove zombie", () -> {
            M1DevCheck.cmd("kill @e[type=zombie]");
            setblock(mc.player.blockPosition().offset(0, 2, 2), "air");
        }, null, 40, false);

        // ---- Mini inventory, looking at nothing. ----
        shot("Mini inventory", () -> !mc.player.getInventory().getItem(9).isEmpty());

        // ---- Scoreboard: a fake sidebar, vanilla first, then restyled. ----
        M1DevCheck.add("fake sidebar", () -> M1DevCheck.cmd(
                "scoreboard objectives add sw dummy {\"text\":\"SKYWARS\",\"color\":\"yellow\"}",
                "scoreboard objectives setdisplay sidebar sw",
                "scoreboard players set kills sw 5",
                "scoreboard players display name kills sw [{\"text\":\"Kills: \"},{\"text\":\"3\",\"color\":\"green\"}]",
                "scoreboard players set left sw 4",
                "scoreboard players display name left sw {\"text\":\"Players left: 6\"}",
                "scoreboard players set map sw 3",
                "scoreboard players display name map sw {\"text\":\"Map: Siege\"}",
                "scoreboard players set site sw 1",
                "scoreboard players display name site sw {\"text\":\"play.example.net\",\"color\":\"yellow\"}"), null, 30, false);
        shot("Scoreboard vanilla", () -> mc.level.getScoreboard().getObjective("sw") != null);
        M1DevCheck.add("restyle scoreboard", () -> {
            M1DevCheck.module(ScoreboardTweaks.class).setSetting("Style", "Jello"); // beta 5: Scoreboard's Jello style
            M1DevCheck.enable(ScoreboardTweaks.class);
        }, null, 40, false);
        shot("Scoreboard restyle", () -> mc.level.getScoreboard().getObjective("sw") != null);

        // ---- Titles: vanilla, then restyled (the restyle follows the server's fade times). ----
        M1DevCheck.add("vanilla title", () -> M1DevCheck.cmd("title @s times 10 100 20",
                "title @s subtitle {\"text\":\"You were the last one standing · 3 kills\"}",
                "title @s title {\"text\":\"VICTORY!\",\"color\":\"gold\",\"bold\":true}"), null, 30, false);
        shot("Title vanilla", () -> true);
        M1DevCheck.add("restyled title", () -> {
            M1DevCheck.cmd("title @s clear");
            M1DevCheck.module(TitlesTweaks.class).setSetting("Style", "Jello"); // beta 5: Titles' Jello style
            M1DevCheck.enable(TitlesTweaks.class);
            M1DevCheck.cmd("title @s times 10 100 20", "title @s subtitle {\"text\":\"You were the last one standing · 3 kills\"}",
                    "title @s title {\"text\":\"Victory\"}");
        }, null, 40, false);
        shot("Title restyle", () -> true);

        M1DevCheck.add("end", () -> M1DevCheck.record(mc, M1DevCheck.listenerErrors.isEmpty(),
                "No event listener threw during the HUD scene" + M1DevCheck.listenerErrorText()), null, 40, false);
    }

    /**
     * The small-window fixes ({@code SIGMA_M1_TEST=window}): at 854 x 480 and at 1920 x 1080 (GUI scale auto), the Mini
     * inventory, the Break ring mid-break and done, and a remembered chest with Look Info and Chest Contents both on
     * (Block info hands over to the chest card).
     */
    static void planWindows() {
        Minecraft mc = Minecraft.getInstance();
        BreakHold.add(() -> holdBreak);
        setup(mc);

        // A chest three blocks ahead on the floor, filled, opened and closed so Chest Contents remembers it.
        M1DevCheck.add("place chest", () -> {
            chest = mc.player.blockPosition().offset(0, 0, 3);
            setblock(chest, "chest[facing=north]");
            M1DevCheck.enable(ChestContents.class);
        }, null, 10, false);
        M1DevCheck.add("fill chest", () -> {
            String[] items = {"diamond 5", "iron_ingot 32", "gold_ingot 12", "emerald 9", "redstone 48", "coal 64", "leather 21",
                    "book 3", "experience_bottle 16", "golden_apple 4", "ender_pearl 12", "cooked_beef 40", "arrow 64"};
            for (int i = 0; i < items.length; i++) {
                M1DevCheck.cmd("item replace block " + chest.getX() + " " + chest.getY() + " " + chest.getZ() + " container." + (i * 2)
                        + " with " + items[i]);
            }
        }, null, 10, false);
        M1DevCheck.add("open chest", () -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(chest), Direction.UP, chest, false)), null, 15, false);
        M1DevCheck.add("close chest", () -> mc.player.closeContainer(), null, 10, false);

        for (int[] size : new int[][]{{854, 480}, {1920, 1080}}) {
            String label = size[0] + "x" + size[1];
            M1DevCheck.add("window " + label, () -> {
                mc.getWindow().setWindowed(size[0], size[1]);
                mc.options.guiScale().set(0);
                mc.resizeGui();
                look(mc, 0.0F);
            }, null, 40, false);
            // An action bar message, which the grid must not cover (beta 5).
            M1DevCheck.add("action bar " + label, () -> M1DevCheck.cmd("title @s actionbar {\"text\":\"Action bar: 3 coins collected\"}"),
                    null, 10, false);
            shot(label + " Mini inventory", () -> mc.getWindow().getWidth() == size[0] && mc.getWindow().getHeight() == size[1]);
            breakRing(mc, label + " ");
            M1DevCheck.add("look at the chest " + label, () -> look(mc, 22.0F), null, 30, false);
            shot(label + " chest with Look Info and Chest Contents", () -> mc.hitResult instanceof BlockHitResult hit
                    && hit.getBlockPos().equals(chest) && ChestCard.showingCard());
            // Over the chest, at its tag (1.45 above the floor, 3 blocks ahead): the tag must not sit on the crosshair (beta 5).
            M1DevCheck.add("look over the chest " + label, () -> look(mc, 3.2F), null, 30, false);
            shot(label + " Chest Contents tag at the crosshair", () -> !(mc.hitResult instanceof BlockHitResult hit
                    && hit.getType() == HitResult.Type.BLOCK));
            M1DevCheck.add("look up " + label, () -> look(mc, 0.0F), null, 20, false);
        }

        M1DevCheck.add("end", () -> M1DevCheck.record(mc, M1DevCheck.listenerErrors.isEmpty(),
                "No event listener threw during the window scene" + M1DevCheck.listenerErrorText()), null, 40, false);
    }

    /** HUD ids of the small items, in the order of {@link #planSmallItems}. */
    private static final List<String> SMALL_ITEMS = List.of("sigma.speedometer", "sigma.daycounter", "sigma.direction", "sigma.togglesneak");
    private static BlockPos start = BlockPos.ZERO;

    /**
     * The small HUD items ({@code SIGMA_M1_TEST=small}): at 854 x 480 and 1920 x 1080 (GUI scale auto), Speedometer, Day
     * Counter (day 142), Direction and Toggle Sneak (toggled on) on the HUD while sneak-walking north, then the HUD
     * editor with them. The check: each item's box is inside the window and the four do not overlap.
     */
    static void planSmallItems() {
        Minecraft mc = Minecraft.getInstance();
        M1DevCheck.add("small items setup", () -> {
            start = mc.player.blockPosition();
            M1DevCheck.cmd("time set 3414000", "weather clear", "kill @e[type=!player]", "clear @s", "gamemode survival", "effect clear @s",
                    "item replace entity @s hotbar.0 with diamond_pickaxe", "item replace entity @s hotbar.1 with cobblestone 64",
                    "item replace entity @s hotbar.2 with bread 12");
            mc.player.getInventory().setSelectedSlot(0);
            for (Class<? extends Module> type : List.of(Speedometer.class, DayCounter.class,
                    com.mentalfrostbyte.jello.module.impl.gui.info.Direction.class, ToggleSneak.class)) {
                M1DevCheck.enable(type);
            }
        }, null, 20, false);
        // A tap the harness cannot press: set the module's state as a tap would (after its first tick saw the world).
        M1DevCheck.add("toggle sneak on", () -> setField(M1DevCheck.module(ToggleSneak.class), "toggled", true), null, 20, false);

        for (int[] size : new int[][]{{854, 480}, {1920, 1080}}) {
            String label = size[0] + "x" + size[1];
            M1DevCheck.add("window " + label, () -> {
                mc.getWindow().setWindowed(size[0], size[1]);
                mc.options.guiScale().set(0);
                mc.resizeGui();
                M1DevCheck.cmd("tp @s " + (start.getX() + 0.5) + " " + start.getY() + " " + (start.getZ() + 0.5) + " 180 0");
            }, null, 30, false);
            M1DevCheck.add("walk north " + label, () -> MovementKeys.setDown(mc.options.keyUp, true), null, 30, false);
            shot(label + " small HUD items", () -> mc.getWindow().getWidth() == size[0] && mc.player.isShiftKeyDown() && smallItemsFit());
            M1DevCheck.add("stop " + label, () -> MovementKeys.release(mc.options.keyUp), null, 10, false);
            M1DevCheck.add("open HUD editor " + label, Ui6HudEditorScreen::open, null, 30, false);
            shot(label + " HUD editor with the small items", () -> mc.gui.screen() != null && smallItemsFit());
            M1DevCheck.add("close HUD editor " + label, () -> mc.gui.setScreen(null), null, 20, false);
        }

        M1DevCheck.add("end", () -> M1DevCheck.record(mc, M1DevCheck.listenerErrors.isEmpty(),
                "No event listener threw during the small items scene" + M1DevCheck.listenerErrorText()), null, 40, false);
    }

    /** Each small item is on, inside the window, and clear of the other three (where the HUD pass draws them). */
    private static boolean smallItemsFit() {
        int width = HudState.width();
        int height = HudState.height();
        List<Rectangle> boxes = new ArrayList<>();
        for (String id : SMALL_ITEMS) {
            SigmaHudElement element = HudRegistry.get(id);
            if (element == null || !element.isVisible()) {
                return false;
            }
            HudLayout layout = HudLayoutStore.get(element);
            SigmaHudElement.Size size = element.size();
            Rectangle box = new Rectangle(layout.resolveX(width, size.width()), layout.resolveY(height, size.height()),
                    Math.round(size.width() * layout.scale()), Math.round(size.height() * layout.scale()));
            if (box.x < 0 || box.y < 0 || box.x + box.width > width || box.y + box.height > height) {
                return false;
            }
            for (Rectangle other : boxes) {
                if (other.intersects(box)) {
                    return false;
                }
            }
            boxes.add(box);
        }
        return true;
    }

    private static void setField(Object target, String name, boolean value) {
        try {
            java.lang.reflect.Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.setBoolean(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Back on the start block's centre (the setup's), facing the scene at {@code pitch}. */
    private static void look(Minecraft mc, float pitch) {
        BlockPos at = chest.equals(BlockPos.ZERO) ? mc.player.blockPosition() : chest.offset(0, 0, -3);
        M1DevCheck.cmd("tp @s " + (at.getX() + 0.5) + " " + at.getY() + " " + (at.getZ() + 0.5) + " 0 " + pitch);
    }

    private static void setup(Minecraft mc) {
        M1DevCheck.add("hud setup", () -> {
            M1DevCheck.cmd("time set day", "weather clear", "kill @e[type=!player]", "clear @s", "gamemode survival", "effect clear @s");
            BlockPos at = mc.player.blockPosition();
            M1DevCheck.cmd("tp @s " + (at.getX() + 0.5) + " " + at.getY() + " " + (at.getZ() + 0.5) + " 0 0");
            M1DevCheck.cmd("item replace entity @s hotbar.0 with diamond_pickaxe",
                    "item replace entity @s hotbar.0 with diamond_pickaxe[enchantments={fortune:3}]",
                    "item replace entity @s hotbar.1 with stone_pickaxe");
            String[] backpack = {"cobblestone 64", "stone 64", "dirt 37", "torch 48", "coal 22", "", "iron_ingot 14", "", "bread 12",
                    "oak_planks 64", "oak_log 20", "gravel 64", "deepslate 41", "", "redstone 17", "diamond 5", "emerald 3", "arrow 33",
                    "ender_pearl 8", "golden_apple 2", "", "water_bucket", "", "bow", "", "cooked_beef 24", ""};
            for (int i = 0; i < backpack.length; i++) {
                if (!backpack[i].isEmpty()) {
                    M1DevCheck.cmd("item replace entity @s inventory." + i + " with " + backpack[i]);
                }
            }
            mc.player.getInventory().setSelectedSlot(0);
            M1DevCheck.enable(LookInfo.class);
            M1DevCheck.enable(MiniInventory.class);
        }, null, 40, false);
    }

    /** Iron ore at eye level two blocks ahead, mined with the stone pickaxe (about 1.2 s): shot past half way, then broken. */
    private static void breakRing(Minecraft mc, String prefix) {
        M1DevCheck.add(prefix + "start mining", () -> {
            target = mc.player.blockPosition().offset(0, 1, 2);
            setblock(target, "iron_ore");
            mc.player.getInventory().setSelectedSlot(1);
        }, null, 10, false);
        M1DevCheck.add(prefix + "mine past half", () -> {
            holdBreak = true;
            mc.gameMode.startDestroyBlock(target, Direction.NORTH);
        }, () -> {
            mine(mc);
            return progress(mc) >= 0.62F;
        }, 120, false);
        shot(prefix + "Break ring mid-break", () -> mc.gameMode.isDestroying() && progress(mc) > 0.3F);
        M1DevCheck.add(prefix + "mine to the end", null_(), () -> {
            if (!mc.level.getBlockState(target).isAir()) {
                mine(mc);
            }
            return mc.level.getBlockState(target).isAir();
        }, 120, false);
        M1DevCheck.add(prefix + "let the ring turn green", null_(), null, 6, false);
        shot(prefix + "Break ring done", () -> mc.level.getBlockState(target).isAir());
        M1DevCheck.add(prefix + "stop mining", () -> {
            holdBreak = false;
            mc.player.getInventory().setSelectedSlot(0);
        }, null, 30, false);
    }

    /** A step that takes the screenshot; PASS when {@code check} holds. */
    private static void shot(String name, java.util.function.BooleanSupplier check) {
        Minecraft mc = Minecraft.getInstance();
        // Clears chat (command feedback) and toasts a few ticks before the shot, so the screenshot shows the HUD.
        M1DevCheck.add("clear chat", () -> {
            mc.gui.hud.getChat().clearMessages(false);
            mc.gui.toastManager().clear();
        }, null, 3, false);
        M1DevCheck.add(name, () -> {
            boolean pass;
            try {
                pass = check.getAsBoolean();
            } catch (RuntimeException e) {
                pass = false;
            }
            M1DevCheck.record(mc, pass, name);
        }, null, 3, false);
    }

    private static Runnable null_() {
        return () -> {
        };
    }

    private static void setblock(BlockPos pos, String block) {
        M1DevCheck.cmd("setblock " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " " + block);
    }

    private static void mine(Minecraft mc) {
        mc.gameMode.continueDestroyBlock(target, Direction.NORTH);
    }

    private static float progress(Minecraft mc) {
        return ((MultiPlayerGameModeAccessor) mc.gameMode).sigmaMisc$getDestroyProgress();
    }
}
