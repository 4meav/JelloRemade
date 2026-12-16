package com.mentalfrostbyte.jello.network;

import com.mentalfrostbyte.jello.cosmetics.CosmeticsClient;
import com.mentalfrostbyte.jello.cosmetics.EmoteWheel;
import com.mentalfrostbyte.jello.hud.party.PartyHud;
import com.mentalfrostbyte.jello.network.ui.FriendsScreen;
import com.mentalfrostbyte.jello.network.ui.NetworkOverlay;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;

/** The one way into Jello Network: the J key, the HUD, the toasts and the tags all ask {@link #active()} first. */
public final class NetworkEntry {
    private static final KeyMapping FRIENDS = new KeyMapping("key.sigma.jello_friends", InputConstants.Type.KEYBOARD,
            InputConstants.KEY_J, EmoteWheel.CATEGORY);

    private NetworkEntry() {
    }

    /** Jello mode, in either style: the style only changes how the Network looks. Nothing is sent before joining. */
    public static boolean active() {
        return CosmeticsClient.active();
    }

    public static void init() {
        KeyMappingHelper.registerKeyMapping(FRIENDS);
        NetworkCosmetics.install();
        NetworkOverlay.register();
        PartyHud.register();
        NetworkPartyFeed.install();
        if (Boolean.getBoolean("jello.network.mock")) {
            NetworkMock.install();
        }

        ClientTickEvents.END_CLIENT_TICK.register(NetworkEntry::tick);
    }

    public static boolean isFriendsKey(KeyEvent event) {
        return FRIENDS.matches(event);
    }

    public static String friendsKeyLabel() {
        return FRIENDS.isUnbound() ? "" : FRIENDS.getTranslatedKeyMessage().getString();
    }

    private static void tick(Minecraft mc) {
        boolean active = active();
        NetworkClient client = NetworkClient.get();
        if (active) {
            client.start();
        }

        client.tick(mc, active);
        while (FRIENDS.consumeClick()) {
            if (active && mc.player != null && mc.gui.screen() == null) {
                mc.gui.setScreen(new FriendsScreen());
            }
        }
    }
}
