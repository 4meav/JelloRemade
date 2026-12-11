package com.mentalfrostbyte.jello.gui.base.elements.impl.altmanager;

import com.mentalfrostbyte.compat.gl.GuiBridge;
import com.mentalfrostbyte.jello.debug.capture.CaptureRunner;
import com.mentalfrostbyte.jello.gui.combined.AnimatedIconPanel;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.managers.util.account.microsoft.Account;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.PlayerSkin;
import org.joml.Quaternionf;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The alt manager's 3D player model of the selected alt.
 * <p>PORT: upstream built a fake {@code UIClientPlayerEntity} in a dummy {@code ClientWorld} and drew it with
 * {@code InventoryScreen.drawEntityOnScreen(0, 390, 160, 0, 0, entity)} under raw GL. 26.3 draws GUI entities as
 * picture-in-picture render states, so this builds the player's render state without an entity or level and draws it
 * through {@link GuiBridge#drawEntityState}, with the same pose, placement and size:
 * <ul>
 *   <li>1.16 rotated the model 180 degrees about the vertical axis and tilted it by {@code -pitch} about x and
 *       {@code -yaw} about y, at (panel centre x, panel y - height / 4); the inventory call then put the feet 390 down
 *       and 50 towards the viewer, at 160 units per block. Sigma's frame showed the far side of that model, which is
 *       the front, so the alt looked away from the mouse. That is the model drawn front-on with
 *       {@code rotateX(-pitch).rotateY(yaw)}, mirrored left to right; the mirror is dropped so skins read the right way
 *       round (the default skins are symmetric).</li>
 *   <li>The entity was never ticked or worn anything: age 1 tick, no hat, jacket, sleeve or trouser layers (its model
 *       part flags were 0), no cape, no name tag; limbs swung by {@code sin(time % 1750 / 278.52) * 0.5} at limb swing
 *       0.</li>
 *   <li>The skin is the account's, from its profile (1.16 fetched it through {@code NetworkPlayerInfo}), else the
 *       game's default skin for the UUID, which is 26.3's set of default skins.</li>
 * </ul>
 */
public class Head extends AnimatedIconPanel {
    public static ColorHelper field20821 = new ColorHelper(
            ClientColors.DEEP_TEAL.getColor(),
            ClientColors.DEEP_TEAL.getColor(),
            ClientColors.DEEP_TEAL.getColor(),
            ClientColors.DEEP_TEAL.getColor(),
            FontSizeAdjust.field14488,
            FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2
    );
    /** Fetched skins by profile id; empty when the profile has none or could not be fetched (default skin). */
    private static final Map<UUID, CompletableFuture<Optional<PlayerSkin>>> SKINS = new ConcurrentHashMap<>();
    private static final UUID STEVE = UUID.fromString("8667ba71-b85a-4004-af54-457a9734eed7");

    public String skin = null;
    public Account account;
    private final AvatarRenderState state = new AvatarRenderState();

    public Head(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6, String skinName) {
        super(var1, var2, var3, var4, var5, var6, field20821, false);
        this.skin = skinName;
        this.state.entityType = EntityTypes.PLAYER;
        this.state.boundingBoxWidth = 0.6F;
        this.state.boundingBoxHeight = 1.8F;
        this.state.eyeHeight = 1.62F;
        this.state.ageInTicks = 1.0F;
        this.state.bodyRot = 180.0F;
        this.state.showHat = false;
        this.state.showJacket = false;
        this.state.showLeftPants = false;
        this.state.showRightPants = false;
        this.state.showLeftSleeve = false;
        this.state.showRightSleeve = false;
        this.state.showCape = false;
    }

    @Override
    public void draw(float partialTicks) {
        if (this.account != null) {
            int windowW = Minecraft.getInstance().getWindow().getScreenWidth();
            int windowH = Minecraft.getInstance().getWindow().getScreenHeight();
            // upstream: getWidthO() is the mouse y and getHeightO() the mouse x (see updatePanelDimensions)
            float var4 = (float) (windowH - this.getWidthO() - windowH / 2);
            float var5 = (float) (windowW - this.getHeightO() - windowW / 2);
            double pitch = Math.toRadians((float) Math.atan(var4 / (float) (windowH / 2)) * 20.0F);
            double yaw = Math.toRadians((float) Math.atan(var5 / (float) (windowW / 2)) * 20.0F);
            float swing = (float) Math.sin((float) (SigmaClock.millis() % 1750L) / 278.52115F);
            this.state.skin = skinOf(uuidOf(this.account));
            this.state.walkAnimationPos = 0.0F;
            this.state.walkAnimationSpeed = swing * 0.5F;
            float feetX = (float) (this.xA + this.widthA / 2) + (float) (50.0 * Math.sin(yaw));
            float feetY = (float) (this.yA - this.heightA / 4) + (float) (390.0 * Math.cos(pitch) + 50.0 * Math.cos(yaw) * Math.sin(pitch));
            Quaternionf tilt = new Quaternionf().rotateX((float) -pitch).rotateY((float) yaw);
            GuiBridge.drawEntityState(feetX, feetY, 160.0F, this.state, this.state.boundingBoxHeight, tilt);
        }
    }

    public void handleSelectedAccount(Account var1) {
        this.account = var1;
    }

    private static UUID uuidOf(Account account) {
        try {
            return UUID.fromString(account.getUUID());
        } catch (IllegalArgumentException | NullPointerException e) {
            return STEVE;
        }
    }

    private static PlayerSkin skinOf(UUID uuid) {
        PlayerSkin fallback = DefaultPlayerSkin.get(uuid);
        if (CaptureRunner.ENABLED) {
            // as the old capture fork, whose network is off
            return fallback;
        }

        return SKINS.computeIfAbsent(uuid, Head::fetchSkin).getNow(Optional.empty()).orElse(fallback);
    }

    private static CompletableFuture<Optional<PlayerSkin>> fetchSkin(UUID uuid) {
        Minecraft mc = Minecraft.getInstance();
        return CompletableFuture.supplyAsync(() -> mc.services().profileResolver().fetchById(uuid), Util.nonCriticalIoPool())
                .thenComposeAsync(profile -> profile.map(mc.getSkinManager()::get)
                        .orElseGet(() -> CompletableFuture.completedFuture(Optional.empty())), mc)
                .exceptionally(failure -> Optional.empty());
    }
}
