package com.mentalfrostbyte.jello.cosmetics;

import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.jspecify.annotations.Nullable;

/**
 * Whether a player render state gets Jello cosmetics, and how. Only two kinds do: the local player's own (third
 * person, the inventory, the Info HUD model: matched by entity id, so other players and fake players never wear
 * them), and the Wardrobe preview, which tags its state with a view of its own ({@link #KEY}) that also carries the
 * preview's emote and open wings, apart from the real player.
 */
public final class CosmeticView {
    public static final RenderStateDataKey<CosmeticView> KEY = RenderStateDataKey.create(() -> "sigma:cosmetic_view");
    /** The local player in the world (and the inventory): emote and wings follow the real player. */
    static final CosmeticView PLAYER = new CosmeticView(false);

    public final boolean preview;
    /** Preview only: the emote playing on the preview model, its time in seconds and blend weight. */
    public @Nullable Emote emote;
    public float emoteTime;
    public float emoteWeight;
    /** Preview only: 0 folded wings, 1 open. */
    public float wingSpread = 1.0F;
    /** Preview only: seconds, for the halo's bob, wing flaps and the pet. */
    public float time;

    public CosmeticView(boolean preview) {
        this.preview = preview;
    }

    /** Tags a state built for the Wardrobe preview. */
    public void attach(EntityRenderState state) {
        ((FabricRenderState) (Object) state).setData(KEY, this);
    }

    /** The view for {@code state}, or null when it gets no cosmetics. */
    public static @Nullable CosmeticView of(EntityRenderState state) {
        CosmeticView tagged = ((FabricRenderState) (Object) state).getData(KEY);
        if (tagged != null) {
            return tagged;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && state instanceof AvatarRenderState avatar && avatar.id == player.getId()) {
            return PLAYER;
        }
        return null;
    }
}
