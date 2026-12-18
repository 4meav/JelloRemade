package com.mentalfrostbyte.jello.cosmetics;

import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * Whether a player render state gets Jello cosmetics, and how. Three kinds do: the local player's own (third
 * person, the inventory, the Info HUD model: matched by entity id, so fake players never wear them), a preview, which
 * tags its state with a view of its own ({@link #KEY}) that also carries the preview's emote and open wings, apart from
 * the real player, and another Jello user whose loadout the Network knows ({@link RemoteCosmetics}).
 */
public final class CosmeticView {
    public static final RenderStateDataKey<CosmeticView> KEY = RenderStateDataKey.create(() -> "sigma:cosmetic_view");
    /** The local player in the world (and the inventory): emote and wings follow the real player. */
    static final CosmeticView PLAYER = new CosmeticView(false);

    public final boolean preview;
    /** What this player wears; null means the local player's own choice. */
    private @Nullable Map<CosmeticCategory, Cosmetic> outfit;
    /** Preview only: the emote playing on the preview model, its time in seconds and blend weight. */
    public @Nullable Emote emote;
    public float emoteTime;
    public float emoteWeight;
    /** Preview only: 0 folded wings, 1 open. */
    public float wingSpread = 1.0F;
    /** Preview only: seconds, for the halo's bob, wing flaps and the pet. */
    public float time;
    /** How this player's wings move. */
    final WingMotion wings = new WingMotion();
    private long wingNanos;
    /** The parts submitted each frame, reused. */
    final CosmeticJob hatJob = new CosmeticJob();
    final CosmeticJob haloJob = new CosmeticJob();
    final CosmeticJob glowJob = new CosmeticJob();
    final CosmeticJob wingJob = new CosmeticJob();

    public CosmeticView(boolean preview) {
        this.preview = preview;
    }

    /** A view of someone else's loadout. */
    public CosmeticView(boolean preview, Map<CosmeticCategory, Cosmetic> outfit) {
        this.preview = preview;
        this.outfit = outfit;
    }

    /** Seconds since the wings were last stepped (0 the first time). */
    float wingStep() {
        long now = System.nanoTime();
        float dt = this.wingNanos == 0L ? 0.0F : Math.min(0.1F, (now - this.wingNanos) / 1.0E9F);
        this.wingNanos = now;
        return dt;
    }

    void wear(Map<CosmeticCategory, Cosmetic> worn) {
        this.outfit = worn;
    }

    @Nullable Cosmetic worn(CosmeticCategory category) {
        return this.outfit == null ? CosmeticStore.equipped(category) : this.outfit.get(category);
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
        if (player != null && state instanceof AvatarRenderState avatar) {
            return avatar.id == player.getId() ? PLAYER : RemoteCosmetics.view(avatar.id);
        }
        return null;
    }
}
