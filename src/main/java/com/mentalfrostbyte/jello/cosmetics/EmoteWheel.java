package com.mentalfrostbyte.jello.cosmetics;

import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The emote wheel's key: "Emote wheel" in Controls (Jello category), B by default. Held for a moment with no screen
 * open, it opens {@link EmoteWheelScreen}; releasing over an emote plays it. It only does anything once the player has
 * put an emote on the wheel in the Wardrobe (the wheel starts empty), so a fresh client behaves as before.
 * <p>
 * B is also the Baritone Hub's default Sigma bind. While the wheel has emotes, a press of the wheel key is held back
 * from Sigma's binds ({@link KeyManager#pressInterceptor}): a quick tap (under {@link #HOLD_MS}) then replays it, so
 * the Baritone Hub (or whatever is bound) still opens on a tap, and a hold opens the wheel instead.
 */
public final class EmoteWheel {
    /** How long the key must stay down to open the wheel rather than count as a tap. */
    static final long HOLD_MS = 200L;
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("sigma", "jello"));
    public static final KeyMapping KEY = new KeyMapping("key.sigma.emote_wheel", InputConstants.Type.KEYBOARD, InputConstants.KEY_B, CATEGORY);

    private static @Nullable String pendingKey;
    private static long pressedAt;
    private static boolean replaying;

    private EmoteWheel() {
    }

    static void register() {
        KeyMappingHelper.registerKeyMapping(KEY);
        KeyManager.pressInterceptor = EmoteWheel::intercept;
    }

    /** The wheel key's name ("key.keyboard.b"), as Sigma's binds name keys. */
    public static String keyName() {
        return KeyMappingHelper.getBoundKeyOf(KEY).getName();
    }

    public static boolean isWheelKey(String keyName) {
        return !KEY.isUnbound() && keyName.equals(keyName());
    }

    /** The wheel has emotes and the game can show it. */
    public static boolean available() {
        Minecraft mc = Minecraft.getInstance();
        return CosmeticsClient.active() && mc.player != null && !CosmeticStore.wheel().isEmpty();
    }

    /** {@link KeyManager#pressInterceptor}: holds back the wheel key's press until it is known to be a tap. */
    private static boolean intercept(String keyName, boolean ctrl) {
        if (replaying || ctrl || !isWheelKey(keyName) || !available() || Minecraft.getInstance().gui.screen() != null) {
            return false;
        }
        pendingKey = keyName;
        pressedAt = System.currentTimeMillis();
        return true;
    }

    /** Client tick: a held key opens the wheel, a released one counts as a tap. */
    static void tick() {
        String key = pendingKey;
        if (key == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null || mc.player == null) {
            pendingKey = null;
            return;
        }
        if (!KEY.isDown()) {
            pendingKey = null;
            replaying = true;
            try {
                KeyManager.dispatchPress(key);
            } finally {
                replaying = false;
            }
        } else if (System.currentTimeMillis() - pressedAt >= HOLD_MS) {
            pendingKey = null;
            open();
        }
    }

    /** Opens the wheel (also for the dev harness). */
    public static void open() {
        UxScreens.open(EmoteWheelScreen::new);
    }
}
