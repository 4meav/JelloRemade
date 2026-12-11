package com.mentalfrostbyte.jello.module.impl.misc.protect;

import com.mentalfrostbyte.Client;
import com.mojang.serialization.Lifecycle;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.PacketType;
import net.minecraft.network.protocol.common.CommonPacketTypes;
import net.minecraft.network.protocol.configuration.ConfigurationPacketTypes;
import net.minecraft.network.protocol.cookie.CookiePacketTypes;
import net.minecraft.network.protocol.game.GamePacketTypes;
import net.minecraft.network.protocol.handshake.HandshakePacketTypes;
import net.minecraft.network.protocol.login.LoginPacketTypes;
import net.minecraft.network.protocol.ping.PingPacketTypes;
import net.minecraft.network.protocol.status.StatusPacketTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Every vanilla packet type, as a client-side {@link Registry} so {@link PacketCanceller}'s list uses the ClickGUI's
 * searchable registry picker. Built once from the static {@link PacketType} fields of the protocol tables.
 * <p>Keys: {@code minecraft:in/<id>} for clientbound (received) and {@code minecraft:out/<id>} for serverbound
 * (sent) packets, since both directions share ids such as {@code keep_alive} and {@code custom_payload}.
 */
public final class PacketTypeRegistry {
    private static final Class<?>[] TABLES = {
            GamePacketTypes.class, CommonPacketTypes.class, ConfigurationPacketTypes.class, CookiePacketTypes.class,
            PingPacketTypes.class, LoginPacketTypes.class, StatusPacketTypes.class, HandshakePacketTypes.class
    };

    private static Registry<PacketType<?>> registry;

    private PacketTypeRegistry() {
    }

    public static synchronized Registry<PacketType<?>> get() {
        if (registry == null) {
            registry = build();
        }
        return registry;
    }

    /** The registry key of {@code packet}'s type: {@code minecraft:in/...} or {@code minecraft:out/...}. */
    public static Identifier keyOf(PacketType<?> type) {
        String direction = type.flow() == PacketFlow.CLIENTBOUND ? "in/" : "out/";
        return Identifier.fromNamespaceAndPath(type.id().getNamespace(), direction + type.id().getPath());
    }

    public static Identifier keyOf(Packet<?> packet) {
        return keyOf(packet.type());
    }

    private static Registry<PacketType<?>> build() {
        Map<Identifier, PacketType<?>> types = new LinkedHashMap<>();
        for (Class<?> table : TABLES) {
            for (Field field : table.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) || field.getType() != PacketType.class) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    PacketType<?> type = (PacketType<?>) field.get(null);
                    if (type != null) {
                        types.putIfAbsent(keyOf(type), type);
                    }
                } catch (ReflectiveOperationException | RuntimeException e) {
                    Client.logger.warn("PacketCanceller: cannot read {}.{}", table.getSimpleName(), field.getName(), e);
                }
            }
        }

        MappedRegistry<PacketType<?>> result = new MappedRegistry<>(
                ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("sigma", "packet_type")), Lifecycle.stable());
        types.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.comparing(Identifier::toString)))
                .forEach(entry -> Registry.register(result, entry.getKey(), entry.getValue()));
        result.freeze();
        return result;
    }
}
