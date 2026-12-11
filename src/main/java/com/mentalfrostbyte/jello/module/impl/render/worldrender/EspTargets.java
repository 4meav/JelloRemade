package com.mentalfrostbyte.jello.module.impl.render.worldrender;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.game.player.PlayerUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * The entity filter shared by the ESP modes (old code repeated it in BoxOutlineESP, VanillaESP and TwoDESP): reads
 * the parent's "Show Players / Mobs / Passives / Invisibles" through {@code access()}, skips bots and the local
 * player.
 */
public final class EspTargets {
    private EspTargets() {
    }

    public static boolean isTarget(Module mode, Entity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (entity == mc.player || isBot(entity)) {
            return false;
        }
        Module parent = mode.access();
        PlayerUtil.EntityTypeCategory category = PlayerUtil.getEntityCategory(entity);
        boolean players = category == PlayerUtil.EntityTypeCategory.PLAYER && parent.getBooleanValueFromSettingName("Show Players");
        boolean mobs = category == PlayerUtil.EntityTypeCategory.MONSTER && parent.getBooleanValueFromSettingName("Show Mobs");
        boolean passives = category == PlayerUtil.EntityTypeCategory.NON_PLAYER && parent.getBooleanValueFromSettingName("Show Passives");
        boolean visible = !entity.isInvisible() || parent.getBooleanValueFromSettingName("Show Invisibles");
        return (players || mobs || passives) && visible;
    }

    public static boolean isBot(Entity entity) {
        Client client = Client.getInstance();
        return client.botManager != null && client.botManager.isBot(entity);
    }
}
