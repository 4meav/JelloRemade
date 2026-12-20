package com.mentalfrostbyte.jello.atlas.seed;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedWorld;
import com.mentalfrostbyte.jello.module.impl.world.seed.StructureLocator;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

/**
 * Where the seed puts villages, temples and the rest, worked out area by area around what the map shows. Only starts the
 * game itself would accept count. Kept in memory. Methods are for the render thread.
 */
public final class SeedStructures {
    /** What gets a pin, the rarest first: that is the one shown where pins would overlap. */
    public enum Kind {
        END_CITY("end_city"), MANSION("mansion"), ANCIENT_CITY("ancient_city"), STRONGHOLD("stronghold"), BASTION("bastion_remnant"),
        FORTRESS("fortress"), MONUMENT("monument"), TRIAL_CHAMBERS("trial_chambers"), VILLAGE("village"), OUTPOST("pillager_outpost"),
        DESERT_TEMPLE("desert_pyramid"), JUNGLE_TEMPLE("jungle_pyramid"), WITCH_HUT("swamp_hut"), IGLOO("igloo"), TRAIL_RUINS("trail_ruins"),
        CAMP("abandoned_camp"), RUINED_PORTAL("ruined_portal"), SHIPWRECK("shipwreck"), OCEAN_RUIN("ocean_ruin");

        private final String path;

        Kind(String path) {
            this.path = path;
        }

        /** The kind of a structure by its name: {@code village_plains} is a village. Null for what gets no pin. */
        static @Nullable Kind of(String structure) {
            for (Kind kind : values()) {
                if (structure.equals(kind.path) || structure.startsWith(kind.path + "_")) {
                    return kind;
                }
            }
            return null;
        }

        public String label() {
            return switch (this) {
                case END_CITY -> JelloText.t("atlas.seed.structure.endCity", "End city");
                case MANSION -> JelloText.t("atlas.seed.structure.mansion", "Woodland mansion");
                case ANCIENT_CITY -> JelloText.t("atlas.seed.structure.ancientCity", "Ancient city");
                case STRONGHOLD -> JelloText.t("atlas.seed.structure.stronghold", "Stronghold");
                case BASTION -> JelloText.t("atlas.seed.structure.bastion", "Bastion");
                case FORTRESS -> JelloText.t("atlas.seed.structure.fortress", "Fortress");
                case MONUMENT -> JelloText.t("atlas.seed.structure.monument", "Ocean monument");
                case TRIAL_CHAMBERS -> JelloText.t("atlas.seed.structure.trialChambers", "Trial chambers");
                case VILLAGE -> JelloText.t("atlas.seed.structure.village", "Village");
                case OUTPOST -> JelloText.t("atlas.seed.structure.outpost", "Pillager outpost");
                case DESERT_TEMPLE -> JelloText.t("atlas.seed.structure.desertTemple", "Desert temple");
                case JUNGLE_TEMPLE -> JelloText.t("atlas.seed.structure.jungleTemple", "Jungle temple");
                case WITCH_HUT -> JelloText.t("atlas.seed.structure.witchHut", "Witch hut");
                case IGLOO -> JelloText.t("atlas.seed.structure.igloo", "Igloo");
                case TRAIL_RUINS -> JelloText.t("atlas.seed.structure.trailRuins", "Trail ruins");
                case CAMP -> JelloText.t("atlas.seed.structure.camp", "Abandoned camp");
                case RUINED_PORTAL -> JelloText.t("atlas.seed.structure.ruinedPortal", "Ruined portal");
                case SHIPWRECK -> JelloText.t("atlas.seed.structure.shipwreck", "Shipwreck");
                case OCEAN_RUIN -> JelloText.t("atlas.seed.structure.oceanRuin", "Ocean ruin");
            };
        }
    }

    /** One structure: where it starts, in blocks. */
    public record Site(Kind kind, int x, int z) {
    }

    /** Chunks across an area worked out at once. */
    private static final int AREA = 64;
    private static final int MOST_IN_VIEW = 120;

    private final SeedWorld.Dimension dimension;
    private final Executor pool;
    private final List<Holder<Structure>> wanted = new ArrayList<>();
    private final Map<Long, List<Site>> areas = new ConcurrentHashMap<>();
    private volatile boolean working;
    private boolean complete;
    private volatile boolean closed;

    SeedStructures(SeedWorld.Dimension dimension, Executor pool) {
        this.dimension = dimension;
        this.pool = pool;
        dimension.registries().lookupOrThrow(Registries.STRUCTURE).listElements().forEach(structure -> {
            if (Kind.of(structure.key().identifier().getPath()) != null) {
                this.wanted.add(structure);
            }
        });
    }

    /** The structures known between two corners (in blocks); starts working out the nearest area that is missing. */
    public List<Site> between(double x0, double z0, double x1, double z1) {
        List<Site> out = new ArrayList<>();
        this.complete = true;
        int blocks = AREA * 16;
        int ax0 = (int) Math.floor(x0 / blocks);
        int ax1 = (int) Math.floor(x1 / blocks);
        int az0 = (int) Math.floor(z0 / blocks);
        int az1 = (int) Math.floor(z1 / blocks);
        if ((long) (ax1 - ax0 + 1) * (az1 - az0 + 1) > MOST_IN_VIEW) {
            return out;
        }
        double best = Double.MAX_VALUE;
        int nextX = 0;
        int nextZ = 0;
        for (int ax = ax0; ax <= ax1; ax++) {
            for (int az = az0; az <= az1; az++) {
                List<Site> sites = this.areas.get(key(ax, az));
                if (sites != null) {
                    out.addAll(sites);
                    continue;
                }
                double dx = (ax + 0.5) * blocks - (x0 + x1) / 2;
                double dz = (az + 0.5) * blocks - (z0 + z1) / 2;
                if (dx * dx + dz * dz < best) {
                    best = dx * dx + dz * dz;
                    nextX = ax;
                    nextZ = az;
                }
            }
        }
        this.complete = best == Double.MAX_VALUE;
        if (!this.complete && !this.working) {
            this.working = true;
            int ax = nextX;
            int az = nextZ;
            this.pool.execute(() -> this.workOut(ax, az));
        }
        return out;
    }

    private static long key(int ax, int az) {
        return (long) ax << 32 | az & 0xFFFFFFFFL;
    }

    private void workOut(int ax, int az) {
        List<Site> sites = new ArrayList<>();
        try {
            if (this.closed) {
                return;
            }
            for (StructureLocator.Found found : StructureLocator.inArea(this.dimension, this.wanted, ax * AREA, az * AREA,
                    ax * AREA + AREA - 1, az * AREA + AREA - 1)) {
                Kind kind = Kind.of(found.name());
                if (kind != null) {
                    sites.add(new Site(kind, found.pos().getX() + 8, found.pos().getZ() + 8));
                }
            }
        } catch (RuntimeException e) {
            Client.logger.warn("Atlas: predicted structures failed around {} {}", ax * AREA * 16, az * AREA * 16, e);
        } finally {
            if (!this.closed) {
                this.areas.put(key(ax, az), sites);
            }
            this.working = false;
        }
    }

    /** Whether everything asked for last was known. */
    public boolean complete() {
        return this.complete;
    }

    void close() {
        this.closed = true;
        this.areas.clear();
    }

    /** How many of each kind are known (checks). */
    Map<Kind, Integer> count() {
        Map<Kind, Integer> out = new HashMap<>();
        this.areas.values().forEach(sites -> sites.forEach(site -> out.merge(site.kind(), 1, Integer::sum)));
        return out;
    }
}
