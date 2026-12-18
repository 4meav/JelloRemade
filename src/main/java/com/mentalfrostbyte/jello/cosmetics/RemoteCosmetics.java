package com.mentalfrostbyte.jello.cosmetics;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Other players' cosmetics and emotes. Where they come from is Jello Network's business ({@link #install}); without it,
 * nobody else ever wears anything. Client thread and render thread only (they are one).
 */
public final class RemoteCosmetics {
    /** What a player wears and, when one is playing, the emote and when it started (epoch millis). */
    public record Outfit(Map<CosmeticCategory, Cosmetic> worn, @Nullable Emote emote, long emoteStartedAt) {
    }

    /** Answers null for a player with nothing to show. */
    @FunctionalInterface
    public interface Source {
        @Nullable Outfit outfit(UUID player);
    }

    private static final class Remote {
        final CosmeticView view = new CosmeticView(false, new EnumMap<>(CosmeticCategory.class));
        final PetFollower pet = new PetFollower();
        float spread;
        long lastSpread;
        /** The emote start that movement has cancelled. */
        long stopped;
    }

    private static Source source = player -> null;
    private static Consumer<Emote> emoteListener = emote -> {
    };
    private static final Map<UUID, Remote> PLAYERS = new HashMap<>();

    private RemoteCosmetics() {
    }

    public static void install(Source from, Consumer<Emote> localEmotes) {
        source = from;
        emoteListener = localEmotes;
    }

    static void emoteStarted(Emote emote) {
        emoteListener.accept(emote);
    }

    /** The player stopped their emote before it ended. */
    static void emoteStopped() {
        emoteListener.accept(null);
    }

    /** The cape texture another player wears, or null. */
    public static @Nullable Identifier cape(AbstractClientPlayer player) {
        if (player == Minecraft.getInstance().player || !CosmeticsClient.active()) {
            return null;
        }

        Outfit outfit = source.outfit(player.getUUID());
        return outfit == null ? null : CosmeticTextures.cape(outfit.worn().get(CosmeticCategory.CAPES));
    }

    static @Nullable CosmeticView view(int entityId) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return null;
        }

        Entity entity = level.getEntity(entityId);
        if (!(entity instanceof AbstractClientPlayer player)) {
            return null;
        }

        Outfit outfit = source.outfit(player.getUUID());
        if (outfit == null) {
            return null;
        }

        Remote remote = PLAYERS.computeIfAbsent(player.getUUID(), uuid -> new Remote());
        CosmeticView view = remote.view;
        view.wear(outfit.worn());
        boolean open = !player.onGround() && !player.isInWater() && !player.onClimbable();
        long now = System.nanoTime();
        float dt = remote.lastSpread == 0L ? 0.0F : Math.min(0.1F, (now - remote.lastSpread) / 1.0E9F);
        remote.lastSpread = now;
        remote.spread = Mth.approach(remote.spread, open ? 1.0F : 0.0F, dt * 4.0F);
        view.wingSpread = Emote.smooth(remote.spread);
        emote(remote, player, outfit);
        return view;
    }

    private static void emote(Remote remote, AbstractClientPlayer player, Outfit outfit) {
        CosmeticView view = remote.view;
        Emote emote = outfit.emote();
        view.emote = null;
        view.emoteWeight = 0.0F;
        if (emote == null || remote.stopped == outfit.emoteStartedAt()) {
            return;
        }

        double dx = player.getX() - player.xo;
        double dz = player.getZ() - player.zo;
        if (dx * dx + dz * dz > 0.0025 || player.isCrouching() || player.hurtTime > 0) {
            remote.stopped = outfit.emoteStartedAt();
            return;
        }

        float time = Math.max(0L, System.currentTimeMillis() - outfit.emoteStartedAt()) / 1000.0F;
        if (!emote.loops() && time >= emote.seconds) {
            return;
        }

        view.emote = emote;
        view.emoteTime = time;
        view.emoteWeight = emote.weight(time);
    }

    /** Client tick: steps the pets of the Jello users in sight. */
    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !CosmeticsClient.active()) {
            PLAYERS.clear();
            return;
        }

        Set<UUID> here = new HashSet<>();
        for (AbstractClientPlayer player : mc.level.players()) {
            if (player == mc.player) {
                continue;
            }

            Outfit outfit = source.outfit(player.getUUID());
            if (outfit != null) {
                here.add(player.getUUID());
                PLAYERS.computeIfAbsent(player.getUUID(), uuid -> new Remote()).pet
                        .tick(player, outfit.worn().get(CosmeticCategory.PETS));
            }
        }

        PLAYERS.keySet().retainAll(here);
    }

    /** Level render: submits those pets. */
    static void render(LevelSubmitContext context) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || PLAYERS.isEmpty() || !CosmeticsClient.active()) {
            return;
        }

        for (AbstractClientPlayer player : mc.level.players()) {
            Remote remote = PLAYERS.get(player.getUUID());
            Outfit outfit = remote == null ? null : source.outfit(player.getUUID());
            if (outfit != null && !player.isInvisible()) {
                remote.pet.render(context, player, outfit.worn().get(CosmeticCategory.PETS));
            }
        }
    }
}
