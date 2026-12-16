package com.mentalfrostbyte.jello.network;

import com.mentalfrostbyte.jello.cosmetics.CosmeticsClient;
import com.mentalfrostbyte.jello.cosmetics.EmoteWheel;
import com.mentalfrostbyte.jello.hud.party.PartyHud;
import com.mentalfrostbyte.jello.gui.impl.jello.mainmenu.MainMenuScreen;
import com.mentalfrostbyte.jello.network.ui.OrbitHubScreen;
import com.mentalfrostbyte.jello.network.ui.NetworkOverlay;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;
import com.mentalfrostbyte.Client;

/**
 * The one way into Orbit (the client's name for Jello Network): the J key, the HUD, the toasts and the tags all ask
 * {@link #active()} first. J opens the Orbit hub, in a world and in the main menu.
 */
public final class NetworkEntry {
    private static final KeyMapping FRIENDS = new KeyMapping("key.sigma.jello_friends", InputConstants.Type.KEYBOARD,
            InputConstants.KEY_J, EmoteWheel.CATEGORY);

    /** Set while Skins or the Wardrobe is open from the hub: the hub opens again on this page when they close. */
    private static OrbitHubScreen.@Nullable Page reopen;

    private NetworkEntry() {
    }

    /** Opens the hub again on {@code page} once the screen about to open closes to the menu or the game. */
    public static void reopenHubAfter(OrbitHubScreen.Page page) {
        reopen = page;
    }

    /** The friends key, as the old menus report keys (GLFW key codes). */
    public static boolean isFriendsKey(int keyCode) {
        if (FRIENDS.isUnbound()) {
            return false;
        }

        InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(FRIENDS);
        return key.getType() == InputConstants.Type.KEYBOARD && key.getValue() == keyCode;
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
                mc.gui.setScreen(new OrbitHubScreen(OrbitHubScreen.Page.HOME, null));
            }
        }

        if (reopen != null) {
            boolean menu = mc.level == null && Client.getInstance().guiManager != null
                    && Client.getInstance().guiManager.getScreen() instanceof MainMenuScreen;
            boolean game = mc.level != null && mc.gui.screen() == null;
            if (!active) {
                reopen = null;
            } else if (menu || game) {
                OrbitHubScreen.Page page = reopen;
                reopen = null;
                mc.gui.setScreen(new OrbitHubScreen(page, mc.gui.screen()));
            }
        }
    }
}
