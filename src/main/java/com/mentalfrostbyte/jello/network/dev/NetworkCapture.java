package com.mentalfrostbyte.jello.network.dev;

import com.mentalfrostbyte.jello.cosmetics.Cosmetic;
import com.mentalfrostbyte.jello.cosmetics.CosmeticCategory;
import com.mentalfrostbyte.jello.cosmetics.CosmeticStore;
import com.mentalfrostbyte.jello.cosmetics.Emote;
import com.mentalfrostbyte.jello.cosmetics.EmotePlayer;
import com.mentalfrostbyte.jello.cosmetics.WardrobeScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.network.NetModels;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkMock;
import com.mentalfrostbyte.jello.network.ui.FriendsScreen;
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
        NetworkMock.scene(board);
        switch (board) {
            case "friends" -> mc.gui.setScreen(new FriendsScreen());
            case "share" -> NetworkClient.get().shareWaypoint(Waypoint.create("Harbor", mc.player.blockPosition().offset(14, 0, 10),
                    mc.level.dimension(), 0xFF3D99F6, WaypointIcons.PIN, Waypoint.Type.MANUAL));
            case "puppets" -> puppets(mc);
            case "wear" -> wearOutfit();
            case "emote" -> EmotePlayer.play(Emote.WAVE);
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
