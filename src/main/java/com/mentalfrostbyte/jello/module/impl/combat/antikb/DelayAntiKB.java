package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Holds the player's velocity packets (and explosion knockback) for "Delay" ticks, then applies them scaled.
 * <p>
 * Changes from upstream: the queue is filled on the Netty thread and drained on the main thread, so it is concurrent
 * now (upstream used an ArrayList from both threads); held packets are applied when the mode is turned off instead of
 * being lost, and dropped on world change (they belong to the old level). Since 26.4 the explosion's knockback comes in
 * its own packet, so only that is held: the explosion's sound and particles now play on time.
 */
public class DelayAntiKB extends Module {
    private final Queue<Packet<?>> held = new ConcurrentLinkedQueue<>();
    private final AtomicInteger delay = new AtomicInteger();

    public DelayAntiKB() {
        super(ModuleCategory.COMBAT, "Delay", "For anticheats with \"good\" velocity checks");
        this.registerSetting(new NumberSetting<>("Delay", "Ticks delay", 7.0F, 1.0F, 20.0F, 1.0F));
        this.registerSetting(new NumberSetting<>("H-Multiplier", "Horizontal velocity multiplier", 0.0F, 0.0F, 1.0F, 0.01F));
        this.registerSetting(new NumberSetting<>("V-Multiplier", "Vertical velocity multiplier", 0.0F, 0.0F, 1.0F, 0.01F));
    }

    @Override
    public void onDisable() {
        this.release();
        this.delay.set(0);
    }

    /** Netty thread. */
    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        if (event.getPacket() instanceof ClientboundAddEntityMotionPacket packet && Knockback.isSelf(packet)) {
            this.held.add(packet);
            event.cancelled = true;
        } else if (event.getPacket() instanceof ClientboundSetEntityMotionPacket packet && Knockback.isSelf(packet)) {
            this.held.add(packet);
            event.cancelled = true;
            this.delay.compareAndSet(0, (int) this.getNumberValueBySettingName("Delay"));
        }
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.held.clear();
        this.delay.set(0);
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (this.delay.get() > 0) {
            this.delay.decrementAndGet();
        } else {
            this.release();
        }
    }

    /** Main thread: applies the held packets, scaled. Re-handling does not fire EventReceivePacket again. */
    private void release() {
        ClientPacketListener connection = mc.getConnection();
        if (connection == null || mc.player == null) {
            this.held.clear();
            return;
        }

        float horizontal = this.getNumberValueBySettingName("H-Multiplier");
        float vertical = this.getNumberValueBySettingName("V-Multiplier");
        Packet<?> packet;
        while ((packet = this.held.poll()) != null) {
            if (packet instanceof ClientboundSetEntityMotionPacket motion) {
                handle(Knockback.scale(motion, horizontal, vertical), connection);
            } else if (packet instanceof ClientboundAddEntityMotionPacket explosion) {
                handle(Knockback.scale(explosion, horizontal, vertical), connection);
            }
        }
    }

    private static void handle(Packet<ClientGamePacketListener> packet, ClientPacketListener connection) {
        packet.handle(connection);
    }
}
