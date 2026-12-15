package com.mentalfrostbyte.jello.atlas.hud.party;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/**
 * A made-up party for screenshots: two members and a ping around where the player first stood. Installed only when the
 * environment variable {@code SIGMA_ATLASHUD_DEMO} is set.
 */
public final class DemoParty implements PartySource {
    public static final UUID BUILDER = UUID.fromString("00000000-0000-0000-0000-00000000a701");
    public static final UUID MOSSY = UUID.fromString("00000000-0000-0000-0000-00000000a702");

    private Vec3 origin;
    private long pingedAt;

    public static boolean requested() {
        return System.getenv("SIGMA_ATLASHUD_DEMO") != null;
    }

    private Vec3 origin() {
        Minecraft mc = Minecraft.getInstance();
        if (this.origin == null && mc.player != null) {
            this.origin = mc.player.position();
        }
        return this.origin == null ? Vec3.ZERO : this.origin;
    }

    @Override
    public List<Member> members() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return List.of();
        }
        Vec3 at = this.origin();
        return List.of(new Member(BUILDER, "AltBuilder", this.onGround(at.add(18, 0, 22)), mc.level.dimension()),
                new Member(MOSSY, "mossy_", this.onGround(at.add(-74, 0, 96)), mc.level.dimension()));
    }

    @Override
    public List<Ping> pings() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        if (now - this.pingedAt > Ping.SHOW_MS + 2000L) {
            this.pingedAt = now;
        }
        return List.of(new Ping(BUILDER, "AltBuilder", this.onGround(this.origin().add(-9, 0, 24)),
                mc.level.dimension(), this.pingedAt));
    }

    private Vec3 onGround(Vec3 pos) {
        Minecraft mc = Minecraft.getInstance();
        int x = (int) Math.floor(pos.x);
        int z = (int) Math.floor(pos.z);
        if (mc.level == null || !mc.level.hasChunk(x >> 4, z >> 4)) {
            return pos;
        }
        int y = mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return new Vec3(pos.x, y, pos.z);
    }
}
