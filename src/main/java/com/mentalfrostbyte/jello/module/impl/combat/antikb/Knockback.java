package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;

/**
 * Knockback packet helpers for the AntiKB modes. 26.x packets are records, so scaling builds a new packet for
 * {@code EventReceivePacket.setPacket} (upstream mutated the packet's fields).
 */
final class Knockback {
    private static final Minecraft mc = Minecraft.getInstance();

    private Knockback() {
    }

    /** True for a velocity packet aimed at the local player. Safe on the Netty thread (reads the id only). */
    static boolean isSelf(ClientboundSetEntityMotionPacket packet) {
        return mc.player != null && packet.id() == mc.player.getId();
    }

    static ClientboundSetEntityMotionPacket scale(ClientboundSetEntityMotionPacket packet, double horizontal, double vertical) {
        Vec3 motion = packet.movement();
        return new ClientboundSetEntityMotionPacket(packet.id(), new Vec3(motion.x * horizontal, motion.y * vertical, motion.z * horizontal));
    }

    /** Scales only the knockback the explosion gives the local player; the explosion itself is kept. */
    static ClientboundExplodePacket scale(ClientboundExplodePacket packet, double horizontal, double vertical) {
        return new ClientboundExplodePacket(
                packet.center(),
                packet.radius(),
                packet.blockCount(),
                packet.playerKnockback().map(kb -> new Vec3(kb.x * horizontal, kb.y * vertical, kb.z * horizontal)),
                packet.explosionParticle(),
                packet.explosionSound(),
                packet.blockParticles(),
                packet.playSound());
    }
}
