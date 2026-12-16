package com.mentalfrostbyte.jello.network.dev;

import com.mentalfrostbyte.jello.cosmetics.Cosmetic;
import com.mentalfrostbyte.jello.cosmetics.CosmeticCategory;
import com.mentalfrostbyte.jello.cosmetics.CosmeticStore;
import com.mentalfrostbyte.jello.cosmetics.Emote;
import com.mentalfrostbyte.jello.cosmetics.EmotePlayer;
import com.mentalfrostbyte.jello.cosmetics.WardrobeScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.network.NetModels;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkMock;
import com.mentalfrostbyte.jello.network.ui.FriendsScreen;
import com.mentalfrostbyte.jello.network.ui.OrbitHubScreen;
import net.minecraft.client.gui.screens.Screen;
import com.mentalfrostbyte.jello.network.ui.ProfileScreen;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import net.minecraft.client.Minecraft;

/**
 * The capture runner's {@code net <board>} command (boards need {@code -Djello.network.mock=true}). Mock or not:
 * {@code net share} shares a pin with the party, {@code net puppets} stands the other members in front of the player,
 * {@code net wear} puts cosmetics on and {@code net emote} waves.
 */
public final class NetworkCapture {
    private NetworkCapture() {
    }

    public static void run(Minecraft mc, String board) {
        if (board.startsWith("page ")) {
            // net page <home|party|privacy|account|profile>: the open hub's page, keeping the scene.
            String page = board.substring(5).trim();
            Screen parent = mc.gui.screen() instanceof OrbitHubScreen ? null : mc.gui.screen();
            if (page.equals("profile")) {
                mc.gui.setScreen(ProfileScreen.self(new OrbitHubScreen(OrbitHubScreen.Page.HOME, parent)));
            } else {
                mc.gui.setScreen(new OrbitHubScreen(OrbitHubScreen.Page.valueOf(page.toUpperCase(java.util.Locale.ROOT)),
                        parent));
            }

            return;
        }

        if (!board.equals("skins") && !board.equals("wardrobe-notjoined")) {
            NetworkMock.scene(board);
        }

        switch (board) {
            case "friends" -> mc.gui.setScreen(new FriendsScreen());
            case "share" -> NetworkClient.get().shareWaypoint(Waypoint.create("Harbor", mc.player.blockPosition().offset(14, 0, 10),
                    mc.level.dimension(), 0xFF3D99F6, WaypointIcons.PIN, Waypoint.Type.MANUAL));
            case "puppets" -> puppets(mc);
            case "wear" -> wearOutfit();
            case "emote" -> EmotePlayer.play(Emote.WAVE);
            // Orbit's button states: the scene only, so the main menu stays open under them.
            case "notjoined", "signingin", "offline", "signedin", "unread", "invite", "nomicrosoft", "down", "signedout" -> {
            }
            // Skins as the hub's tile opens it (the hub comes back when it closes).
            case "skins" -> {
                NetworkEntry.reopenHubAfter(OrbitHubScreen.Page.HOME);
                UxScreens.open(com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinsScreen::new);
            }
            case "wardrobe-notjoined" -> {
                NetworkEntry.reopenHubAfter(OrbitHubScreen.Page.HOME);
                UxScreens.open(WardrobeScreen::new);
            }
            case "hub" -> mc.gui.setScreen(new OrbitHubScreen(OrbitHubScreen.Page.HOME, mc.gui.screen()));
            case "profile" -> mc.gui.setScreen(new ProfileScreen(NetworkMock.profileFriend(), new FriendsScreen()));
            case "wardrobe" -> {
                wearOutfit();
                UxScreens.open(() -> {
                    WardrobeScreen wardrobe = new WardrobeScreen();
                    wardrobe.showCategory(CosmeticCategory.WINGS);
                    return wardrobe;
                });
            }
            default -> mc.gui.setScreen(null);
        }
    }

    /** Client-side stand-ins, so what the other members wear has someone to be drawn on. */
    private static void puppets(Minecraft mc) {
        NetworkClient client = NetworkClient.get();
        NetModels.Party party = client.party();
        if (party == null) {
            return;
        }

        float turn = 0.0F;
        double side = 1.8;
        for (NetModels.Member member : party.members()) {
            if (!client.isMe(member.uuid())) {
                NetworkMock.puppet(mc, new NetModels.UserRef(member.uuid(), member.name()), 3.5, side, turn);
                side = -side;
                turn = 180.0F;
            }
        }
    }

    private static void wearOutfit() {
        wear(CosmeticCategory.WINGS, "dragon");
        wear(CosmeticCategory.HATS, "top_hat");
    }

    private static void wear(CosmeticCategory category, String id) {
        Cosmetic cosmetic = Cosmetic.byId(category, id);
        if (cosmetic != null && !CosmeticStore.isEquipped(cosmetic)) {
            CosmeticStore.toggle(cosmetic);
        }
    }
}
