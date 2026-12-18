package com.mentalfrostbyte.jello.cosmetics;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;

/**
 * Jello cosmetics and emotes (the Wardrobe): the render layer on player renderers, the pet in the world, the emote
 * wheel's key, the Spotlight's "Wardrobe" and the cape hand-off to vanilla's cape path. All of it is local, and other
 * players see the normal skin, unless the player has joined Jello Network ({@link RemoteCosmetics}). Runs in Jello mode
 * only.
 */
public final class CosmeticsClient implements ClientModInitializer {
    /** How long after a hit given or taken from a player the pet stays hidden. */
    private static final long COMBAT_MS = 10_000L;
    private static long lastCombatMs = -COMBAT_MS;
    private static boolean started;

    @Override
    public void onInitializeClient() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> avatar) {
                helper.register(new CosmeticsLayer(avatar));
            }
        });
        LevelRenderEvents.COLLECT_SUBMITS.register(PetFollower::renderLocal);
        LevelRenderEvents.COLLECT_SUBMITS.register(RemoteCosmetics::render);
        ClientTickEvents.END_CLIENT_TICK.register(CosmeticsClient::tick);
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() && entity instanceof Player) {
                lastCombatMs = System.currentTimeMillis();
            }
            return InteractionResult.PASS;
        });
        EmoteWheel.register();
        PaletteIndex.registerAction(() -> PaletteIndex.screen("open:wardrobe", JelloText.t("wardrobe.title", "Wardrobe"),
                JelloText.t("wardrobe.palette.sub", "Capes, wings, hats, halos, pets and emotes"),
                UxIcons.FRIEND, WardrobeScreen::open));
    }

    /** Jello mode, where cosmetics show and the emote key works. */
    public static boolean active() {
        Client client = Client.getInstance();
        return client != null && client.clientMode != null && client.clientMode.isJello();
    }

    /** True for ten seconds after hitting a player or being hit by one. */
    public static boolean inCombat() {
        return System.currentTimeMillis() - lastCombatMs < COMBAT_MS;
    }

    /** The Wardrobe cape for vanilla's cape path; the Cape module's own texture wins while it is on. */
    static void applyCape() {
        if (!started) {
            return;
        }
        VisualsHooks.wardrobeCapeTexture = active() ? CosmeticTextures.cape(CosmeticStore.equipped(CosmeticCategory.CAPES)) : null;
    }

    private static void tick(Minecraft mc) {
        if (!started) {
            started = true;
            CosmeticStore.load();
        }
        applyCape();
        LocalPlayer player = mc.player;
        if (player != null && player.hurtTime > 0) {
            DamageSource source = player.getLastDamageSource();
            if (source != null && source.getEntity() instanceof Player attacker && attacker != player) {
                lastCombatMs = System.currentTimeMillis();
            }
        }
        PetFollower.tickLocal();
        RemoteCosmetics.tick();
        EmotePlayer.tick();
        EmoteWheel.tick();
    }
}
