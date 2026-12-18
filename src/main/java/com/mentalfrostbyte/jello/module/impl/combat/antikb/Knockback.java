package com.mentalfrostbyte.jello.module.impl.combat.antikb;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundAddEntityMotionPacket;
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

    /**
     * True for explosion knockback aimed at the local player. 26.4 moved the knockback out of the explode packet into
     * this one (the explosion's sound and particles still come in {@code ClientboundExplodePacket}); the server also
     * sends it for a vehicle the player controls, with the vehicle's id, which this leaves alone, as 26.3 had no
     * client-side vehicle knockback. Safe on the Netty thread (reads the id only).
     */
    static boolean isSelf(ClientboundAddEntityMotionPacket packet) {
        return mc.player != null && packet.id() == mc.player.getId();
    }

    /** Scales the explosion knockback the local player gets. */
    static ClientboundAddEntityMotionPacket scale(ClientboundAddEntityMotionPacket packet, double horizontal, double vertical) {
        Vec3 impulse = packet.impulse();
        return new ClientboundAddEntityMotionPacket(packet.id(), new Vec3(impulse.x * horizontal, impulse.y * vertical, impulse.z * horizontal));
    }
}
