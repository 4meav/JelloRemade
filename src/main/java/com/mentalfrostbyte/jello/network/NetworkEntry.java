package com.mentalfrostbyte.jello.network;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.cosmetics.CosmeticsClient;
import com.mentalfrostbyte.jello.cosmetics.EmoteWheel;
import com.mentalfrostbyte.jello.features.BuiltInFeature;
import com.mentalfrostbyte.jello.hud.party.PartyHud;
import com.mentalfrostbyte.jello.gui.impl.jello.mainmenu.MainMenuScreen;
import com.mentalfrostbyte.jello.network.ping.Pings;
import com.mentalfrostbyte.jello.network.ui.OrbitHubScreen;
import com.mentalfrostbyte.jello.network.ui.NetworkOverlay;
import com.mentalfrostbyte.jello.network.ui.Toasts;
import java.util.HashSet;
import java.util.Set;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;
import com.mentalfrostbyte.Client;

/**
 * The one way into Orbit (the client's name for Jello Network): the Friends key (Y), the HUD, the toasts and the tags all ask
 * {@link #active()} first. Y opens Friends in a world and the Orbit hub in the main menu.
 * <p>
 * The player can turn Orbit off in Jello Settings ({@link BuiltInFeature#ORBIT}): then {@link #active()} is false, so
 * this game signs out of Orbit, Y does nothing (it stays bound), and the tags, toasts, party feed, Spotlight entries,
 * welcome step and the main menu's Orbit button go; the party list leaves the HUD editor. Friends, party and
 * messages stay on the server, and {@code network.json} and the session file stay.
 */
public final class NetworkEntry {
    private static final KeyMapping FRIENDS = new KeyMapping("key.sigma.jello_friends", InputConstants.Type.KEYBOARD,
            InputConstants.KEY_Y, EmoteWheel.CATEGORY);

    /** Set while Skins or the Wardrobe is open from the hub: the hub opens again on this page when they close. */
    private static OrbitHubScreen.@Nullable Page reopen;
    /** Servers asked about (or found decided) in this game, so the Legit ask comes once. */
    private static final Set<String> ASKED = new HashSet<>();

    private NetworkEntry() {
    }

    /** Opens the hub again on {@code page} once the screen about to open closes to the menu or the game. */
    public static void reopenHubAfter(OrbitHubScreen.Page page) {
        reopen = page;
    }

    public static KeyMapping friendsMapping() {
        return FRIENDS;
    }

    /** The friends key, as the old menus report keys (GLFW key codes). */
    public static boolean isFriendsKey(int keyCode) {
        if (FRIENDS.isUnbound()) {
            return false;
        }

        InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(FRIENDS);
        return key.getType() == InputConstants.Type.KEYBOARD && key.getValue() == keyCode;
    }

    /**
     * Jello mode, in either style, with Orbit on: the style only changes how the Network looks. Nothing is sent before
     * joining.
     */
    public static boolean active() {
        return CosmeticsClient.active() && BuiltInFeature.ORBIT.isEnabled();
    }

    public static void init() {
        KeyMappingHelper.registerKeyMapping(FRIENDS);
        NetworkCosmetics.install();
        NetworkOverlay.register();
        PartyHud.register();
        BuiltInFeature.ORBIT.addListener(PartyHud::setAvailable);
        NetworkPartyFeed.install();
        Pings.register();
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
        Pings.tick(mc);
        if (active) {
            askLegit(mc, client);
        }

        while (FRIENDS.consumeClick()) {
            if (active && mc.player != null && mc.gui.screen() == null) {
                JelloHub.go(HubPage.FRIENDS);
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

    /**
     * Jello Legit, in a party on a server not decided yet: asks once ("Share party positions here?"), unless the player
     * turned the ask off. A server in {@link ServerRules}' list is noted as off by its rules and not asked about.
     */
    private static void askLegit(Minecraft mc, NetworkClient client) {
        NetModels.Party party = client.party();
        NetModels.ServerRef server = NetworkClient.currentServer();
        if (!NetworkClient.legit() || mc.level == null || party == null || party.members().size() < 2
                || client.status() != NetworkClient.Status.ONLINE || server == null || server.address().isEmpty()) {
            return;
        }

        String address = server.address();
        if (!ASKED.add(LegitServers.host(address))) {
            return;
        }

        if (ServerRules.restricted(address)) {
            if (!LegitServers.decided(address)) {
                LegitServers.set(address, false, LegitServers.How.RULES);
            }
        } else if (!LegitServers.decided(address) && LegitServers.ask()) {
            Toasts.askPositions(address);
        }
    }

    /** For dev shots: ask again on every server. */
    public static void forgetAsked() {
        ASKED.clear();
    }
}
