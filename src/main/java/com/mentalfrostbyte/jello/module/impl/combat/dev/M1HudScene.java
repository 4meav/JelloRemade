package com.mentalfrostbyte.jello.module.impl.combat.dev;

import com.mentalfrostbyte.jello.hooks.BreakHold;
import com.mentalfrostbyte.jello.module.impl.gui.info.LookInfo;
import com.mentalfrostbyte.jello.module.impl.gui.info.MiniInventory;
import com.mentalfrostbyte.jello.module.impl.gui.info.ScoreboardRestyle;
import com.mentalfrostbyte.jello.module.impl.gui.info.TitlesRestyle;
import com.mentalfrostbyte.mixin.misc.MultiPlayerGameModeAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;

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

    private M1HudScene() {
    }

    static void plan() {
        Minecraft mc = Minecraft.getInstance();
        BreakHold.add(() -> holdBreak);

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

        // ---- Block info on an ore: diamond ore at eye level, two blocks ahead. ----
        M1DevCheck.add("place ore", () -> {
            BlockPos at = mc.player.blockPosition();
            target = at.offset(0, 1, 2);
            setblock(target, "diamond_ore");
        }, null, 40, false);
        shot("Block info on an ore", () -> mc.hitResult instanceof BlockHitResult hit && mc.level.getBlockState(hit.getBlockPos()).is(Blocks.DIAMOND_ORE));

        // ---- Break ring: iron ore with a stone pickaxe (about 1.2 s), shot past half way, then when it breaks. ----
        M1DevCheck.add("start mining", () -> {
            setblock(target, "iron_ore");
            mc.player.getInventory().setSelectedSlot(1);
        }, null, 10, false);
        M1DevCheck.add("mine past half", () -> {
            holdBreak = true;
            mc.gameMode.startDestroyBlock(target, Direction.NORTH);
        }, () -> {
            mine(mc);
            return progress(mc) >= 0.62F;
        }, 120, false);
        shot("Break ring mid-break", () -> mc.gameMode.isDestroying() && progress(mc) > 0.3F);
        M1DevCheck.add("mine to the end", null_(), () -> {
            if (!mc.level.getBlockState(target).isAir()) {
                mine(mc);
            }
            return mc.level.getBlockState(target).isAir();
        }, 120, false);
        M1DevCheck.add("let the ring turn green", null_(), null, 6, false);
        shot("Break ring done", () -> mc.level.getBlockState(target).isAir());
        M1DevCheck.add("stop mining", () -> {
            holdBreak = false;
            mc.player.getInventory().setSelectedSlot(0);
        }, null, 30, false);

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
        M1DevCheck.add("restyle scoreboard", () -> M1DevCheck.enable(ScoreboardRestyle.class), null, 40, false);
        shot("Scoreboard restyle", () -> mc.level.getScoreboard().getObjective("sw") != null);

        // ---- Titles: vanilla, then restyled (the restyle follows the server's fade times). ----
        M1DevCheck.add("vanilla title", () -> M1DevCheck.cmd("title @s times 10 100 20",
                "title @s subtitle {\"text\":\"You were the last one standing · 3 kills\"}",
                "title @s title {\"text\":\"VICTORY!\",\"color\":\"gold\",\"bold\":true}"), null, 30, false);
        shot("Title vanilla", () -> true);
        M1DevCheck.add("restyled title", () -> {
            M1DevCheck.cmd("title @s clear");
            M1DevCheck.enable(TitlesRestyle.class);
            M1DevCheck.cmd("title @s times 10 100 20", "title @s subtitle {\"text\":\"You were the last one standing · 3 kills\"}",
                    "title @s title {\"text\":\"Victory\"}");
        }, null, 40, false);
        shot("Title restyle", () -> true);

        M1DevCheck.add("end", () -> M1DevCheck.record(mc, M1DevCheck.listenerErrors.isEmpty(),
                "No event listener threw during the HUD scene" + M1DevCheck.listenerErrorText()), null, 40, false);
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
