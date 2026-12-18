package com.mentalfrostbyte.jello.gui.loading;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.HttpUtil;
import net.minecraft.util.Util;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelSummary;
import net.minecraft.world.level.storage.WorldData;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;

/**
 * What the loading screens know that the vanilla screens are not given (lane b5-splash): the server being joined, the
 * resource pack download, where a dimension change comes from, the world being left and how its save goes. Filled by the
 * {@code mixin.b5splash} hooks; plain fields, a few written from the download and server threads (volatile there).
 */
public final class LoadingFacts {
    public enum Pack { NONE, REQUESTING, DOWNLOADING, DONE, FAILED }

    /**
     * A dimension change, read before the game replaces the player: {@code inFromMillis} is how long they were in
     * {@code from} (-1 when unknown), {@code at} when it happened.
     */
    public record Respawn(ResourceKey<Level> from, ResourceKey<Level> to, Vec3 fromPos, boolean dead, boolean portal,
                          long inFromMillis, long at) {
    }

    /** The world or server being left, read as the game starts to disconnect. */
    public record Leaving(boolean singleplayer, String name, @Nullable ServerData server, long sessionMillis, long day,
                          @Nullable GameType gameType, @Nullable Difficulty difficulty, boolean hardcore, @Nullable Path icon,
                          ResourceKey<Level> dimension, int ping, long at) {
    }

    // ---- joining a server
    private static @Nullable ServerData server;
    private static volatile boolean resolved;
    private static boolean packSeen;
    private static volatile Pack pack = Pack.NONE;
    private static volatile long packBytes;
    private static volatile long packTotal = -1L;
    private static volatile boolean serverPackReloadNext;

    // ---- in a world
    private static long sessionStart;
    private static @Nullable ResourceKey<Level> dimension;
    private static long dimensionSince;
    private static @Nullable Respawn respawn;
    private static @Nullable LevelSummary picked;

    // ---- leaving
    private static @Nullable Leaving leaving;
    private static volatile List<ResourceKey<Level>> savingLevels = List.of();
    private static volatile int savingIndex = -1;
    private static volatile long savingSince;

    private LoadingFacts() {
    }

    // ------------------------------------------------------------------------------------------------ joining

    /** {@code ConnectScreen.startConnecting}: a new connection, so everything about the last one is dropped. */
    public static void connecting(@Nullable ServerData data) {
        server = data;
        resolved = false;
        packSeen = false;
        pack = Pack.NONE;
        packBytes = 0L;
        packTotal = -1L;
    }

    /** The connect thread found the server's address. */
    public static void resolved() {
        resolved = true;
    }

    public static boolean isResolved() {
        return resolved;
    }

    public static @Nullable ServerData server() {
        return server;
    }

    /** The server asked about a resource pack. */
    public static void packAsked() {
        packSeen = true;
    }

    /** This connection had a resource pack (asked about or downloaded): its fifth step is "Resource pack". */
    public static boolean packSeen() {
        return packSeen;
    }

    public static Pack pack() {
        return pack;
    }

    public static long packBytes() {
        return packBytes;
    }

    /** The pack's size, or -1 while the server has not said (it may never). */
    public static long packTotal() {
        return packTotal;
    }

    /**
     * Wraps a resource pack download's listener so the joining screen can show it. While that screen shows the download
     * in its bar (L2b), vanilla's toast is left out; anywhere else (a pack sent in game) the toast shows as before.
     */
    public static HttpUtil.DownloadProgressListener track(HttpUtil.DownloadProgressListener inner) {
        return new HttpUtil.DownloadProgressListener() {
            private boolean quiet;

            @Override
            public void requestStart() {
                this.quiet = LoadingScreens.joining();
                packSeen = true;
                packBytes = 0L;
                packTotal = -1L;
                pack = Pack.REQUESTING;
                if (!this.quiet) {
                    inner.requestStart();
                }
            }

            @Override
            public void downloadStart(OptionalLong total) {
                packTotal = total.orElse(-1L);
                pack = Pack.DOWNLOADING;
                if (!this.quiet) {
                    inner.downloadStart(total);
                }
            }

            @Override
            public void downloadedBytes(long bytes) {
                packBytes = bytes;
                if (!this.quiet) {
                    inner.downloadedBytes(bytes);
                }
            }

            @Override
            public void requestFinished(boolean ok) {
                pack = ok ? Pack.DONE : Pack.FAILED;
                if (!this.quiet) {
                    inner.requestFinished(ok);
                }
            }
        };
    }

    /** {@code DownloadedPackSource.startReload}: the next resource reload applies the server's packs. */
    public static void serverPackReloadStarting() {
        serverPackReloadNext = true;
    }

    /** True once after {@link #serverPackReloadStarting}: the reload being started is the server pack's. */
    public static boolean takeServerPackReload() {
        boolean next = serverPackReloadNext;
        serverPackReloadNext = false;
        return next;
    }

    // ------------------------------------------------------------------------------------------------ in a world

    /** The game-phase login: a session starts (a server, or a singleplayer world). */
    public static void joined(@Nullable ResourceKey<Level> level) {
        LoadingBackdrop.install();
        long now = Util.getMillis();
        sessionStart = now;
        dimension = level;
        dimensionSince = now;
        respawn = null;
    }

    /** Before {@code handleRespawn} replaces the player: where they were. */
    public static void respawning(ResourceKey<Level> to, @Nullable LocalPlayer old) {
        if (old == null) {
            respawn = null;
            return;
        }
        ResourceKey<Level> from = old.level().dimension();
        BlockState in = old.level().getBlockState(old.blockPosition());
        BlockState under = old.level().getBlockState(BlockPos.containing(old.getX(), old.getY() + 0.5, old.getZ()));
        boolean portal = old.portalProcess != null || isPortal(in) || isPortal(under);
        respawn = new Respawn(from, to, old.position(), old.isDeadOrDying(), portal,
                from.equals(dimension) ? Util.getMillis() - dimensionSince : -1L, Util.getMillis());
    }

    private static boolean isPortal(BlockState state) {
        return state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_GATEWAY);
    }

    /** The level screen after a respawn closed: the player is in the new dimension from now. */
    public static void levelScreenClosed() {
        Respawn done = respawn;
        if (done != null) {
            dimension = done.to();
            dimensionSince = Util.getMillis();
            respawn = null;
        }
    }

    public static @Nullable Respawn respawn() {
        return respawn;
    }

    /** How long this session has run, in ms (0 outside one). */
    public static long sessionMillis() {
        return sessionStart == 0L ? 0L : Util.getMillis() - sessionStart;
    }

    /** The world picked in the world list (its summary has the last-played time); kept until the next pick. */
    public static void picked(LevelSummary summary) {
        picked = summary;
    }

    public static @Nullable LevelSummary picked() {
        return picked;
    }

    // ------------------------------------------------------------------------------------------------ leaving

    /**
     * {@code Minecraft.disconnect}: the world or server being left, read while the level is still there. Outside a
     * world (the disconnect before a new connection) it is cleared, so no screen names a world that was not left.
     */
    public static void disconnecting(Minecraft minecraft) {
        savingLevels = List.of();
        savingIndex = -1;
        respawn = null;
        if (minecraft.level == null) {
            leaving = null;
            return;
        }
        IntegratedServer local = minecraft.getSingleplayerServer();
        long day = minecraft.level.getOverworldClockTime() / 24000L;
        GameType gameType = minecraft.gameMode != null ? minecraft.gameMode.getPlayerMode() : null;
        ResourceKey<Level> in = minecraft.level.dimension();
        long now = Util.getMillis();
        if (local != null) {
            WorldData data = local.getWorldData();
            leaving = new Leaving(true, data.getLevelName(), null, sessionMillis(), day, gameType, data.getDifficulty(),
                    data.isHardcore(), local.getWorldScreenshotFile().orElse(null), in, 0, now);
        } else {
            ServerData current = minecraft.getCurrentServer();
            String name = current != null ? current.name : "";
            int ping = 0;
            ClientPacketListener connection = minecraft.getConnection();
            if (connection != null && minecraft.player != null) {
                PlayerInfo info = connection.getPlayerInfo(minecraft.player.getUUID());
                ping = info != null ? info.getLatency() : 0;
            }
            if (ping <= 0 && current != null) {
                ping = (int) current.ping;
            }
            leaving = new Leaving(false, name, current, sessionMillis(), day, gameType, null, false, null, in, ping, now);
        }
        sessionStart = 0L;
    }

    public static @Nullable Leaving leaving() {
        return leaving;
    }

    /** {@code MinecraftServer.saveAllChunks} starts: the dimensions it will save, in its order. */
    public static void savingStarted(Iterable<ResourceKey<Level>> levels) {
        List<ResourceKey<Level>> order = new ArrayList<>();
        levels.forEach(order::add);
        savingLevels = List.copyOf(order);
        savingIndex = -1;
    }

    /** One dimension's save starts. */
    public static void saving(ResourceKey<Level> level) {
        savingIndex = Math.max(savingIndex, savingLevels.indexOf(level));
        savingSince = Util.getMillis();
    }

    public static List<ResourceKey<Level>> savingLevels() {
        return savingLevels;
    }

    /** The dimension being saved (its index in {@link #savingLevels}), or -1 before the save starts. */
    public static int savingIndex() {
        return savingIndex;
    }

    public static long savingSince() {
        return savingSince;
    }
}
