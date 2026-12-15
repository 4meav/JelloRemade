package com.mentalfrostbyte.jello.atlas.hud.party;

import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/**
 * A made-up party and a few waypoints for screenshots of the capture world (seed 4242). Installed only when the
 * environment variable {@code SIGMA_ATLASHUD_DEMO} is set.
 */
public final class DemoParty implements PartySource {
    private static final UUID BUILDER = UUID.fromString("00000000-0000-0000-0000-00000000a701");
    private static final UUID MOSSY = UUID.fromString("00000000-0000-0000-0000-00000000a702");

    private long pingedAt;

    public static boolean requested() {
        return System.getenv("SIGMA_ATLASHUD_DEMO") != null;
    }

    @Override
    public List<Member> members() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return List.of();
        }
        this.addWaypoints();
        return List.of(new Member(BUILDER, "AltBuilder", onGround(21, 17), mc.level.dimension()),
                new Member(MOSSY, "mossy_", onGround(-68, 90), mc.level.dimension()));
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
        return List.of(new Ping(BUILDER, "AltBuilder", onGround(10, 16), mc.level.dimension(), this.pingedAt));
    }

    private void addWaypoints() {
        WaypointStore store = WaypointStore.current();
        for (Waypoint waypoint : store.all()) {
            if (waypoint.name().equals("Lake Camp")) {
                return;
            }
        }
        add(store, "Lake Camp", 96, 145, 0xFF14998A, WaypointIcons.PIN, Waypoint.Type.MANUAL);
        add(store, "Base", 30, -250, 0xFFE8508F, WaypointIcons.FLAG, Waypoint.Type.MANUAL);
        add(store, "Gate", -40, 52, 0xFF9B59D0, WaypointIcons.PORTAL, Waypoint.Type.PORTAL);
    }

    private static void add(WaypointStore store, String name, int x, int z, int color, String icon, Waypoint.Type type) {
        store.add(new Waypoint(UUID.randomUUID(), name, new BlockPos(x, 64, z), false,
                Minecraft.getInstance().level.dimension(), color, icon, type, true));
    }

    private static Vec3 onGround(int x, int z) {
        Minecraft mc = Minecraft.getInstance();
        int y = mc.level != null && mc.level.hasChunk(x >> 4, z >> 4)
                ? mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : 64;
        return new Vec3(x + 0.5, y, z + 0.5);
    }
}
