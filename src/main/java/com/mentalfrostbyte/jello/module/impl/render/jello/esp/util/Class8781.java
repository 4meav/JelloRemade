package com.mentalfrostbyte.jello.module.impl.render.jello.esp.util;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.PlayerTeam;

/**
 * Team colour helpers (NameTags strip colour). 26.x: {@code Team.getColor()} is an {@code Optional} with {@code rgb()}.
 */
public class Class8781 {
    public static boolean method31662(Player player) {
        return method31663(Minecraft.getInstance().player) == method31663(player);
    }

    /** Team colour RGB, white (0xFFFFFF) without a coloured team. */
    public static int method31663(Player player) {
        if (player == null) {
            return 16777215;
        }
        PlayerTeam team = player.getTeam();
        return team != null && team.getColor().isPresent() ? team.getColor().get().rgb() : 16777215;
    }
}
