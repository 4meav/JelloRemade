package com.mentalfrostbyte.jello.module.impl.combat.antibot;

import com.mentalfrostbyte.jello.managers.util.combat.AntiBotBase;
import com.mentalfrostbyte.jello.managers.util.combat.BotRecognitionTechnique;
import net.minecraft.world.entity.Entity;

import java.util.Objects;

/**
 * AntiBot "Hypixel": name-format checks (P2, verify on Hypixel).
 * <p>
 * Ported as upstream. The checks look for literal {@code §} codes in {@code getString()}, which only exist when the
 * server (or a protocol translator) puts legacy codes into the text itself; styled components have none. Kept as is
 * because the heuristics are empirical; re-tune against a 26.x Hypixel session. The "custom name" variable reads the
 * display name, as upstream did.
 */
public class HypixelAntiBot extends AntiBotBase {
    public HypixelAntiBot() {
        super("Hypixel", "Detects bots on Hypixel based on entity names", BotRecognitionTechnique.SERVER);
    }

    @Override
    public boolean isBot(Entity entity) {
        if (entity == null || mc.player == null) {
            return false;
        }

        String displayName = entity.getDisplayName().getString();
        String customName = entity.getCustomName() != null ? entity.getDisplayName().getString() : null;
        String name = entity.getName().getString();

        if (entity.isInvisible() && !displayName.startsWith("§c") && displayName.endsWith("§r")
                && (customName == null || customName.equals(name))) {
            double dx = Math.abs(entity.getX() - mc.player.getX());
            double dy = Math.abs(entity.getY() - mc.player.getY());
            double dz = Math.abs(entity.getZ() - mc.player.getZ());
            double horizontal = Math.sqrt(dx * dx + dz * dz);
            if (dy < 13.0 && dy > 10.0 && horizontal < 3.0) {
                return true;
            }
        }

        if (!displayName.startsWith("§") && displayName.endsWith("§r")) {
            return true;
        } else if (entity.isInvisible() && name.equals(displayName) && Objects.equals(customName, name + "§r")) {
            return true;
        } else if (customName != null && !customName.isEmpty()
                && displayName.toLowerCase().contains("§c") && displayName.toLowerCase().contains("§r")) {
            return true;
        } else {
            return displayName.contains("§8[NPC]") || !displayName.contains("§c") && customName != null && !customName.isEmpty();
        }
    }

    @Override
    public boolean isNotBot(Entity entity) {
        return true;
    }
}
