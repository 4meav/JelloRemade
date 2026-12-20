package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.atlas.AtlasPartyFeed;
import com.mentalfrostbyte.jello.atlas.party.AtlasParty;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The places Jello AI screens offer: the waypoints of the player's dimension, then the party's shared ones. */
public final class AiPlaces {
    static final int MANUAL = 0;
    static final int HOME = 1;
    public static final int PORTAL = 2;
    public static final int DEATH = 3;
    static final int PARTY = 4;
    static final int STASH = 5;
    private static final int[] PIN_COLORS = {0xFF3D99F6, 0xFF34C759, 0xFFF5A524, 0xFF8E3FE0, 0xFFE5534B, 0xFF14998A, 0xFFE8508F};

    private AiPlaces() {
    }

    /** A place; {@code kind} is one of the constants above. */
    public record Place(String name, BlockPos pos, ResourceKey<Level> dim, boolean yKnown, int color, int kind) {
        public JobSpec.Place spec() {
            return new JobSpec.Place(this.name, this.pos, this.dim);
        }
    }

    public static List<Place> all() {
        List<Place> out = new ArrayList<>();
        if (!W2Services.inWorld()) {
            return out;
        }

        ResourceKey<Level> here = W2Services.playerDimension();
        int i = 0;
        for (Waypoint w : W2Services.waypoints().all()) {
            if (!w.dim().equals(here)) {
                continue;
            }

            int kind = w.type() == Waypoint.Type.DEATH ? DEATH
                    : w.type() == Waypoint.Type.STASH || WaypointIcons.STASH.equals(w.icon()) ? STASH
                    : w.type() == Waypoint.Type.PORTAL || WaypointIcons.PORTAL.equals(w.icon()) ? PORTAL
                    : WaypointIcons.HOME.equals(w.icon()) || w.name().toLowerCase(Locale.ROOT).contains("home") ? HOME
                    : MANUAL;
            int color = w.color() != 0 ? w.color() | 0xFF000000 : PIN_COLORS[i % PIN_COLORS.length];
            out.add(new Place(w.name(), w.pos(), w.dim(), w.yKnown(), kind == DEATH ? AiLook.danger() : color, kind));
            i++;
        }

        AtlasPartyFeed party = AtlasParty.current();
        if (party != null && party.connected()) {
            for (AtlasPartyFeed.Folder folder : party.folders()) {
                for (AtlasPartyFeed.Shared shared : folder.waypoints()) {
                    Waypoint w = shared.waypoint();
                    if (w.dim().equals(here)) {
                        out.add(new Place(w.name(), w.pos(), w.dim(), w.yKnown(), w.color() | 0xFF000000, PARTY));
                    }
                }
            }
        }

        return out;
    }

    /** Home: a waypoint with the home icon or called Home. */
    public static @Nullable Place home() {
        for (Place p : all()) {
            if (p.kind() == HOME) {
                return p;
            }
        }

        return null;
    }

    /** Where to stash: stash waypoints first, then the rest. */
    public static List<Place> stashes() {
        List<Place> out = new ArrayList<>();
        for (Place p : all()) {
            if (p.kind() == STASH || p.name().toLowerCase(Locale.ROOT).contains("storage")) {
                out.add(p);
            }
        }

        for (Place p : all()) {
            if (!out.contains(p) && p.kind() != DEATH) {
                out.add(p);
            }
        }

        return out;
    }
}
