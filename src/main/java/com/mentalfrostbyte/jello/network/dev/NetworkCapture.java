package com.mentalfrostbyte.jello.network.dev;

import com.mentalfrostbyte.jello.cosmetics.Cosmetic;
import com.mentalfrostbyte.jello.cosmetics.CosmeticCategory;
import com.mentalfrostbyte.jello.cosmetics.CosmeticStore;
import com.mentalfrostbyte.jello.cosmetics.WardrobeScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkMock;
import com.mentalfrostbyte.jello.network.ui.FriendsScreen;
import com.mentalfrostbyte.jello.network.ui.ProfileScreen;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import net.minecraft.client.Minecraft;

/**
 * The capture runner's {@code net <board>} command (boards need {@code -Djello.network.mock=true}); {@code net share} shares
 * a pin with the party, mock or not.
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
            case "profile" -> mc.gui.setScreen(new ProfileScreen(NetworkMock.profileFriend(), new FriendsScreen()));
            case "wardrobe" -> {
                wear(CosmeticCategory.WINGS, "dragon");
                wear(CosmeticCategory.HATS, "top_hat");
                UxScreens.open(() -> {
                    WardrobeScreen wardrobe = new WardrobeScreen();
                    wardrobe.showCategory(CosmeticCategory.WINGS);
                    return wardrobe;
                });
            }
            default -> mc.gui.setScreen(null);
        }
    }

    private static void wear(CosmeticCategory category, String id) {
        Cosmetic cosmetic = Cosmetic.byId(category, id);
        if (cosmetic != null && !CosmeticStore.isEquipped(cosmetic)) {
            CosmeticStore.toggle(cosmetic);
        }
    }
}
