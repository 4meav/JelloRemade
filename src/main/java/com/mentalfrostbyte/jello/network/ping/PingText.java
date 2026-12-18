package com.mentalfrostbyte.jello.network.ping;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.NetModels.PartyPing;
import com.mentalfrostbyte.jello.network.NetworkClient;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/** A ping in words: "Loot · Chest", "Mira_Fox · 5 m", "in the Nether". */
public final class PingText {
    private PingText() {
    }

    /** "Kind · what", or the kind alone when the ping is on the ground. */
    public static String title(PartyPing ping) {
        String what = what(ping);
        return what == null ? ping.kind().label() : ping.kind().label() + " · " + what;
    }

    /** What the ping is on, in the game's own words, or null for a place. */
    public static @Nullable String what(PartyPing ping) {
        PingTarget target = ping.target();
        if (ping.kind() == PingKind.OMW) {
            PartyPing joined = ping.joins() == null ? null : NetworkClient.get().pingBook().get(ping.joins());
            return joined == null ? null : JelloText.t("orbit.ping.to", "to {0}", Pings.nameOf(joined.from()));
        }
        if (target == null || target.key() == null) {
            return null;
        }
        try {
            Identifier id = Identifier.parse(target.key());
            return switch (target.what()) {
                case BLOCK -> BuiltInRegistries.BLOCK.getOptional(id).map(b -> b.getName().getString()).orElse(null);
                case ITEM -> BuiltInRegistries.ITEM.getOptional(id)
                        .map(i -> i.getDefaultInstance().getHoverName().getString() + (target.count() > 1 ? " ×" + target.count() : "")).orElse(null);
                case ENTITY -> BuiltInRegistries.ENTITY_TYPE.getOptional(id).map(t -> t.getDescription().getString()).orElse(null);
                case PLAYER -> player(target);
                case PING, SELF -> null;
            };
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static @Nullable String player(PingTarget target) {
        Minecraft mc = Minecraft.getInstance();
        if (target.uuid() == null) {
            return null;
        }
        if (mc.level != null) {
            var player = mc.level.getPlayerByUUID(target.uuid());
            if (player != null) {
                return player.getGameProfile().name();
            }
        }
        String party = Pings.nameOf(target.uuid());
        return "?".equals(party) ? null : party;
    }

    /** Where it is when not here: "in the Nether", "on another server"; empty when it is in this world. */
    public static String where(PartyPing ping) {
        Minecraft mc = Minecraft.getInstance();
        if (!NetworkClient.get().sameWorld(ping.server())) {
            return JelloText.t("orbit.ping.where.server", "on another server");
        }
        if (ping.dimension().equals(PingAim.dimension(mc))) {
            return "";
        }
        return switch (ping.dimension()) {
            case "minecraft:the_nether" -> JelloText.t("orbit.ping.where.nether", "in the Nether");
            case "minecraft:the_end" -> JelloText.t("orbit.ping.where.end", "in the End");
            case "minecraft:overworld" -> JelloText.t("orbit.ping.where.overworld", "in the Overworld");
            default -> JelloText.t("orbit.ping.where.other", "in another dimension");
        };
    }

    /** Blocks from the player to the ping (or to the entity it follows), or -1 when it is not in this world. */
    public static double distance(PartyPing ping) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !where(ping).isEmpty()) {
            return -1;
        }
        Entity followed = PingAim.followed(mc, ping);
        Vec3 at = followed != null ? followed.position() : new Vec3(ping.x(), ping.y(), ping.z());
        return mc.player.position().distanceTo(at);
    }

    /** "5 m", "1.1 km", or "≈ 1.1 km" for a ping found on the Atlas map. */
    public static String distance(double blocks, boolean far) {
        String text = blocks < 1000 ? Math.round(blocks) + " m" : String.format(Locale.ROOT, "%.1f km", blocks / 1000.0);
        return far ? "≈ " + text : text;
    }
}
