package com.mentalfrostbyte.jello.debug.capture;

import com.mentalfrostbyte.mixin.hud.KeyMappingAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

import java.util.Comparator;
import java.util.function.BiConsumer;

/**
 * Capture commands for the combat HUD shots:
 * <ul>
 *   <li>{@code combat cooldown <item> <ticks>}: your client starts that item's cooldown</li>
 *   <li>{@code combat hit <damage> [crit]}: you hit the nearest mob for that much, as a melee hit, on the server; leave
 *       half a second between hits or the mob's hurt immunity swallows them</li>
 *   <li>{@code combat fall <blocks>}: you have fallen that far (give yourself no gravity, so you stay in the air)</li>
 *   <li>{@code combat click}: one left click, as the mouse would</li>
 * </ul>
 */
final class CombatCapture {
    private CombatCapture() {
    }

    static void run(Minecraft mc, String arg) {
        String[] a = arg.trim().split("\\s+");
        switch (a[0]) {
            case "cooldown" -> mc.player.getCooldowns().addCooldown(
                    new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(a[1])).orElseThrow()), Integer.parseInt(a[2]));
            case "hit" -> onServer(mc, (level, player) -> {
                Mob target = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(8.0)).stream()
                        .min(Comparator.comparingDouble((LivingEntity e) -> e.distanceToSqr(player))).orElseThrow();
                target.hurtServer(level, level.damageSources().playerAttack(player), Float.parseFloat(a[1]));
                if (a.length > 2) {
                    player.crit(target);
                }
            });
            case "fall" -> mc.player.fallDistance = Double.parseDouble(a[1]);
            case "click" -> KeyMapping.click(((KeyMappingAccessor) mc.options.keyAttack).sigma$getKey());
            default -> throw new IllegalArgumentException("combat " + arg);
        }
    }

    private static void onServer(Minecraft mc, BiConsumer<ServerLevel, ServerPlayer> action) {
        IntegratedServer server = mc.getSingleplayerServer();
        if (server == null) {
            throw new IllegalStateException("no integrated server");
        }
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(mc.player.getUUID());
            if (player != null) {
                action.accept((ServerLevel) player.level(), player);
            }
        });
    }
}
