package com.mentalfrostbyte.jello.network;

import com.mentalfrostbyte.jello.cosmetics.Cosmetic;
import com.mentalfrostbyte.jello.cosmetics.CosmeticCategory;
import com.mentalfrostbyte.jello.cosmetics.RemoteCosmetics;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/** Hands the loadouts and emotes the service sends to {@code jello/cosmetics}, which draws them on those players. */
public final class NetworkCosmetics {
    private NetworkCosmetics() {
    }

    /** The loadout's cosmetics; ids this version does not have are left out. */
    public static Map<CosmeticCategory, Cosmetic> worn(NetModels.@Nullable Loadout loadout) {
        Map<CosmeticCategory, Cosmetic> worn = new EnumMap<>(CosmeticCategory.class);
        if (loadout != null) {
            put(worn, CosmeticCategory.CAPES, loadout.cape());
            put(worn, CosmeticCategory.WINGS, loadout.wings());
            put(worn, CosmeticCategory.HATS, loadout.hat());
            put(worn, CosmeticCategory.HALOS, loadout.halo());
            put(worn, CosmeticCategory.PETS, loadout.pet());
        }

        return worn;
    }

    private static void put(Map<CosmeticCategory, Cosmetic> worn, CosmeticCategory category, @Nullable String id) {
        Cosmetic cosmetic = Cosmetic.byId(category, id);
        if (cosmetic != null) {
            worn.put(category, cosmetic);
        }
    }

    static void install() {
        NetworkClient client = NetworkClient.get();
        RemoteCosmetics.install(player -> outfit(client, player), client::emotePlayed);
    }

    private static RemoteCosmetics.@Nullable Outfit outfit(NetworkClient client, UUID player) {
        if (!NetworkEntry.active() || client.status() == NetworkClient.Status.OFF) {
            return null;
        }

        NetModels.Loadout loadout = client.loadoutOf(player);
        NetworkClient.RemoteEmote emote = client.emote(player);
        if (loadout == null && emote == null) {
            return null;
        }

        return new RemoteCosmetics.Outfit(worn(loadout), emote == null ? null : emote.emote(),
                emote == null ? 0L : emote.startedAt());
    }
}
