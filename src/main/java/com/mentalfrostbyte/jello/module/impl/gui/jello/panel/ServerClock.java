package com.mentalfrostbyte.jello.module.impl.gui.jello.panel;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayDeque;

/**
 * How the server is doing, for ServerInfo, the graphs and the text panel: its ticks per second and how long it has been
 * silent. It listens whether or not those modules are on, so their first reading is already right.
 */
public final class ServerClock {
    /** World-time samples kept for the average (about 5 s of server time). */
    private static final int SAMPLES = 5;
    private static final ServerClock INSTANCE = new ServerClock();
    private static boolean listening;

    /** Real-time nanos and game time of recent world-time packets; written on the IO thread. */
    private final ArrayDeque<long[]> samples = new ArrayDeque<>();
    private volatile long lastPacket;

    private ServerClock() {
    }

    public static void start() {
        if (!listening) {
            listening = true;
            EventBus.register(INSTANCE);
        }
    }

    @EventTarget
    public void onPacket(EventReceivePacket event) {
        this.lastPacket = System.nanoTime();
        if (event.getPacket() instanceof ClientboundSetTimePacket packet) {
            synchronized (this.samples) {
                this.samples.addLast(new long[]{System.nanoTime(), packet.gameTime()});
                while (this.samples.size() > SAMPLES + 1) {
                    this.samples.removeFirst();
                }
            }
        }
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        synchronized (this.samples) {
            this.samples.clear();
        }
        this.lastPacket = 0L;
    }

    /** Estimated TPS, or NaN before there is anything to go on. */
    public static float tps() {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) {
            float tickRate = server.tickRateManager().tickrate();
            float mspt = server.getCurrentSmoothedTickTime();
            return mspt <= 0.0F ? tickRate : Math.min(tickRate, 1000.0F / mspt);
        }
        synchronized (INSTANCE.samples) {
            if (INSTANCE.samples.size() < 2) {
                return Float.NaN;
            }
            long[] first = INSTANCE.samples.peekFirst();
            long[] last = INSTANCE.samples.peekLast();
            double seconds = (last[0] - first[0]) / 1.0E9;
            long ticks = last[1] - first[1];
            if (seconds <= 0.0 || ticks < 0) {
                return Float.NaN;
            }
            return (float) Math.min(20.0, ticks / seconds);
        }
    }

    /** Seconds since the server last sent anything; 0 while the game is paused or before the first packet. */
    public static float silence() {
        long last = INSTANCE.lastPacket;
        Minecraft mc = Minecraft.getInstance();
        if (last == 0L || mc.getConnection() == null || mc.isPaused()) {
            return 0.0F;
        }
        return (float) ((System.nanoTime() - last) / 1.0E9);
    }
}
