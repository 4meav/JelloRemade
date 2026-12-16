package com.mentalfrostbyte.jello.atlas.party;

import com.mentalfrostbyte.jello.atlas.AtlasPartyFeed;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A made-up party around where the player stands, for screenshots and trying the screens without a server
 * ({@code -Djello.atlas.demo=true} or the capture command).
 */
public final class DemoPartyFeed implements AtlasPartyFeed {
    private static final long PING_MS = 10_000L;

    private final BlockPos origin;
    private final List<Ping> pings = new ArrayList<>();
    private final List<Shared> shared = new ArrayList<>();
    private final BufferedImage[] faces = {
            face(0xC89B7A, 0x3A2A1E, 0x2F6FB0), face(0x8A5A3A, 0x2A1A10, 0x4A8A3A),
            face(0xE3B68F, 0xC8922E, 0x7A4AA8), face(0xD7A06E, 0x202026, 0xB03A3A)};

    public DemoPartyFeed(BlockPos origin) {
        this.origin = origin;
        this.add("Spawn Market", -92, -58, 0xFF3D99F6, WaypointIcons.STAR, "AltBuilder", 0);
        this.add("Mega Farm", 128, 74, 0xFF1FA463, WaypointIcons.FLAG, "Mossy", 1);
        this.add("Harbor", -40, 118, 0xFF14998A, WaypointIcons.PIN, "you", -1);
    }

    private void add(String name, int dx, int dz, int color, String icon, String owner, int member) {
        Waypoint waypoint = Waypoint.create(name, this.origin.offset(dx, 0, dz), Level.OVERWORLD, color, icon, Waypoint.Type.MANUAL);
        this.shared.add(new Shared(waypoint, member < 0 ? id("you") : id(owner), owner));
    }

    private static UUID id(String name) {
        return UUID.nameUUIDFromBytes(("demo:" + name).getBytes(StandardCharsets.UTF_8));
    }

    private static BufferedImage face(int skin, int hair, int eyes) {
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < 8; x++) {
            for (int y = 0; y < 8; y++) {
                int color = y < 2 || y == 2 && (x == 0 || x == 7) ? hair : skin;
                if (y == 4 && (x == 1 || x == 6)) {
                    color = 0xFFFFFF;
                } else if (y == 4 && (x == 2 || x == 5)) {
                    color = eyes;
                } else if (y == 6 && x >= 2 && x <= 5) {
                    color = 0x7A4A36;
                }
                image.setRGB(x, y, 0xFF000000 | color);
            }
        }
        return image;
    }

    @Override
    public boolean connected() {
        return true;
    }

    @Override
    public String providerName() {
        return "Jello Network";
    }

    @Override
    public List<Member> members() {
        double drift = Math.sin(System.currentTimeMillis() / 4000.0) * 3;
        return List.of(
                this.member("AltBuilder", 78, -34, drift, Level.OVERWORLD, "building", 0xFF3D99F6, 0),
                this.member("Mossy", -66, 62, -drift, Level.OVERWORLD, "farming", 0xFF1FA463, 1),
                this.member("Dune_Walker", -108, -12, drift, Level.OVERWORLD, "exploring", 0xFFD9A21B, 2),
                this.member("CatKnight", -13, 41, 0, Level.NETHER, "in a fortress", 0xFF8E3FE0, 3));
    }

    private Member member(String name, int dx, int dz, double drift, ResourceKey<Level> dimension, String status, int color, int face) {
        BlockPos base = this.origin;
        if (dimension.equals(Level.NETHER)) {
            base = new BlockPos(Math.floorDiv(base.getX(), 8), 64, Math.floorDiv(base.getZ(), 8));
        }
        return new Member(id(name), name, true, dimension, base.offset((int) Math.round(dx + drift), 0, dz), status, color, this.faces[face]);
    }

    @Override
    public List<Folder> folders() {
        return List.of(new Folder("party", "Shared with party", List.copyOf(this.shared)));
    }

    @Override
    public List<Ping> pings() {
        long now = System.currentTimeMillis();
        this.pings.removeIf(p -> p.expiresAtMillis() < now);
        return List.copyOf(this.pings);
    }

    @Override
    public @Nullable Ping ping(BlockPos pos, ResourceKey<Level> dimension) {
        Ping ping = new Ping(UUID.randomUUID(), null, "You", dimension, pos, System.currentTimeMillis(),
                System.currentTimeMillis() + PING_MS);
        this.pings.add(ping);
        return ping;
    }

    /** A ping from another member, for shots. */
    public void memberPing(int dx, int dz, long lastsMs) {
        this.pings.add(new Ping(UUID.randomUUID(), id("AltBuilder"), "AltBuilder", Level.OVERWORLD,
                this.origin.offset(dx, 0, dz), System.currentTimeMillis(), System.currentTimeMillis() + lastsMs));
    }

    @Override
    public void undoPing(UUID id) {
        this.pings.removeIf(p -> p.id().equals(id));
    }

    @Override
    public void share(Waypoint waypoint) {
        if (this.shared.stream().noneMatch(s -> s.waypoint().id().equals(waypoint.id()))) {
            this.shared.add(new Shared(waypoint, id("you"), "you"));
        }
    }

    @Override
    public void invite() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Demo party: inviting needs Jello Network."));
        }
    }
}
