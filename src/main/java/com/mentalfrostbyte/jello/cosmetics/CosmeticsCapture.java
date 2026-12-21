package com.mentalfrostbyte.jello.cosmetics;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

import java.util.EnumMap;
import java.util.Map;

/**
 * The capture runner's {@code cosmetics ...} command (dev only), so a scenario can dress the player and other players
 * and look at them from outside:
 * <ul>
 *   <li>{@code cosmetics wear <id>...}: puts these on (one per category, as the Wardrobe does)</li>
 *   <li>{@code cosmetics clear}: takes everything off</li>
 *   <li>{@code cosmetics others <id>...}: every other player wears these (the capture's fake players)</li>
 *   <li>{@code cosmetics camera first|back|front}: the F5 view</li>
 *   <li>{@code cosmetics fov <degrees>}: the field of view, to frame the player</li>
 *   <li>{@code cosmetics fly on|off}: creative flight, for the wings' flying stroke</li>
 * </ul>
 */
public final class CosmeticsCapture {
    /**
     * TODO(release-remove): while set, {@link CosmeticJob} draws hats and halos through the old paths (built every frame,
     * vanilla's pose-based vertex calls), for the world bench's in-run pixel check of the cached geometry.
     */
    public static boolean devOldPaths;

    private CosmeticsCapture() {
    }

    public static void run(String arg) {
        String[] a = arg.trim().split("\\s+");
        Minecraft mc = Minecraft.getInstance();
        switch (a[0]) {
            case "wear" -> {
                for (int i = 1; i < a.length; i++) {
                    Cosmetic cosmetic = find(a[i]);
                    if (!CosmeticStore.isEquipped(cosmetic)) {
                        CosmeticStore.toggle(cosmetic);
                    }
                }
                CosmeticsClient.applyCape();
            }
            case "clear" -> {
                for (CosmeticCategory category : CosmeticCategory.values()) {
                    CosmeticStore.unequip(category);
                }
                CosmeticsClient.applyCape();
            }
            case "others" -> {
                Map<CosmeticCategory, Cosmetic> worn = new EnumMap<>(CosmeticCategory.class);
                for (int i = 1; i < a.length; i++) {
                    Cosmetic cosmetic = find(a[i]);
                    worn.put(cosmetic.category(), cosmetic);
                }
                RemoteCosmetics.Outfit outfit = new RemoteCosmetics.Outfit(worn, null, 0L);
                RemoteCosmetics.install(player -> mc.player != null && player.equals(mc.player.getUUID()) ? null : outfit, emote -> {
                });
            }
            case "camera" -> mc.options.setCameraType(switch (a[1]) {
                case "back" -> CameraType.THIRD_PERSON_BACK;
                case "front" -> CameraType.THIRD_PERSON_FRONT;
                default -> CameraType.FIRST_PERSON;
            });
            case "fov" -> mc.options.fov().set(Integer.parseInt(a[1]));
            case "fly" -> {
                if (mc.player != null) {
                    mc.player.getAbilities().flying = a[1].equals("on");
                    mc.player.onUpdateAbilities();
                }
            }
            default -> throw new IllegalArgumentException("cosmetics " + arg);
        }
    }

    private static Cosmetic find(String id) {
        for (CosmeticCategory category : CosmeticCategory.values()) {
            Cosmetic cosmetic = Cosmetic.byId(category, id);
            if (cosmetic != null) {
                return cosmetic;
            }
        }
        throw new IllegalArgumentException("no cosmetic " + id);
    }
}
