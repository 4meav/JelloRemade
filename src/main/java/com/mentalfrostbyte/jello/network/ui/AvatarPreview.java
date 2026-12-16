package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.cosmetics.Cosmetic;
import com.mentalfrostbyte.jello.cosmetics.CosmeticCategory;
import com.mentalfrostbyte.jello.cosmetics.CosmeticTextures;
import com.mentalfrostbyte.jello.cosmetics.CosmeticView;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.PlayerSkin;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** A turning-able 3D model of another player in their loadout, for the profile card. Render thread only. */
final class AvatarPreview {
    private final UUID uuid;
    private final String name;
    private @Nullable CompletableFuture<Optional<PlayerSkin>> skin;

    AvatarPreview(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
    }

    /**
     * Draws the model with its feet at ({@code feetX}, {@code feetY}), {@code perBlock} logical units to a block, turned
     * {@code yaw} degrees from facing the viewer.
     */
    void draw(GuiGraphicsExtractor graphics, float feetX, float feetY, float perBlock, float yaw,
              Map<CosmeticCategory, Cosmetic> worn) {
        AvatarRenderState state = new AvatarRenderState();
        state.entityType = EntityTypes.PLAYER;
        state.boundingBoxWidth = 0.6F;
        state.boundingBoxHeight = 1.8F;
        state.eyeHeight = 1.62F;
        state.showHat = true;
        state.showJacket = true;
        state.showLeftPants = true;
        state.showRightPants = true;
        state.showLeftSleeve = true;
        state.showRightSleeve = true;
        PlayerSkin look = skin();
        Identifier cape = CosmeticTextures.cape(worn.get(CosmeticCategory.CAPES));
        if (cape != null) {
            look = new PlayerSkin(look.body(), new ClientAsset.ResourceTexture(cape, cape), look.elytra(), look.model(),
                    look.secure());
        }

        state.skin = look;
        state.showCape = cape != null || look.cape() != null;
        float seconds = System.currentTimeMillis() % 1_000_000 / 1000.0F;
        state.bodyRot = 180.0F + yaw;
        state.ageInTicks = seconds * 20.0F;
        state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        CosmeticView view = new CosmeticView(true, worn);
        view.time = seconds;
        view.attach(state);

        // The GUI works in its own pixels; convert from logical units.
        float k = Ui6Scale.get() / Ui6Scale.guiScale();
        float x = feetX * k;
        float y = feetY * k;
        float size = perBlock * k;
        float height = 1.8F * size;
        int x0 = (int) Math.floor(x - height);
        int x1 = (int) Math.ceil(x + height);
        int y0 = (int) Math.floor(y - height * 1.5F);
        int y1 = (int) Math.ceil(y + height * 0.5F);
        Vector3f translation = new Vector3f((x - (x0 + x1) / 2.0F) / size, (y - (y0 + y1) / 2.0F) / size, 0.0F);
        graphics.entity(state, size, translation, new Quaternionf().rotateZ((float) Math.PI), null, x0, y0, x1, y1);
    }

    private PlayerSkin skin() {
        Minecraft mc = Minecraft.getInstance();
        if (this.skin == null) {
            // A real account's id (version 4) is worth asking Mojang about; the mock's ids are not.
            this.skin = this.uuid.version() != 4 ? CompletableFuture.completedFuture(Optional.empty())
                    : CompletableFuture.supplyAsync(() -> mc.services().profileResolver().fetchById(this.uuid)
                            .orElseGet(() -> new GameProfile(this.uuid, this.name)),
                    net.minecraft.util.Util.nonCriticalIoPool())
                    .thenCompose(profile -> mc.getSkinManager().get(profile))
                    .exceptionally(error -> Optional.empty());
        }

        return this.skin.getNow(Optional.empty()).orElseGet(() -> DefaultPlayerSkin.get(this.uuid));
    }
}
