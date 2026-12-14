package com.mentalfrostbyte.jello.optivisuals;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Visuals, Dynamic lights (lane M3): light-giving things that move light the blocks and entities around them.
 * <p>Sources, gathered on the client thread every tick within {@link #RANGE} blocks of the camera: anything holding a
 * light-giving item in either hand (a torch, a lantern, glowstone, a lava bucket...), such an item lying on the ground,
 * anything on fire and blazes. A source gives its light at the block it is in and one level less per block of distance,
 * so a torch lights as a placed one would, without the light spreading around corners.
 * <p>The published sources are block positions, so a chunk mesh only changes when a source moves to another block:
 * only then are the sections around its old and new place rebuilt. Fast publishes every {@link #FAST_TICKS} ticks
 * (500 ms), Fancy every tick. The chunk builder threads read the published array without locks.
 * <p>Applied where Minecraft works out a block's light ({@code LightCoordsUtil.getLightCoords}, used by block and fluid
 * meshes, block entities and smooth lighting) and an entity's ({@code EntityRenderer.getBlockLightLevel}). Sodium has
 * its own light pipeline, so with Sodium only entities are lit.
 */
public final class DynamicLights {
    private static final int RANGE = 64;
    private static final int MAX_SOURCES = 64;
    private static final int FAST_TICKS = 10;
    private static final int[] NONE = new int[0];

    /** x, y, z, light per source; replaced (never changed) when the sources change. */
    private static volatile int[] published = NONE;

    private static final Reference2IntOpenHashMap<Item> ITEM_LIGHT = new Reference2IntOpenHashMap<>();
    private static int[] scratch = new int[MAX_SOURCES * 4];
    private static int ticks;
    private static ClientLevel lastLevel;

    static {
        ITEM_LIGHT.defaultReturnValue(-1);
    }

    private DynamicLights() {
    }

    // =====================================================================================================
    // Reading (any thread)
    // =====================================================================================================

    /** The dynamic block light at a block, 0 to 15; 0 when Dynamic lights is off or nothing is near. */
    public static int blockLight(int x, int y, int z) {
        int[] sources = published;
        int best = 0;
        for (int i = 0; i < sources.length; i += 4) {
            int light = sources[i + 3];
            if (light <= best) {
                continue;
            }
            int dx = x - sources[i];
            int dy = y - sources[i + 1];
            int dz = z - sources[i + 2];
            int d2 = dx * dx + dy * dy + dz * dz;
            if (d2 >= light * light) {
                continue;
            }
            int lit = light - (int) Math.round(Math.sqrt(d2));
            if (lit > best) {
                best = lit;
            }
        }
        return best;
    }

    public static int blockLight(BlockPos pos) {
        return published.length == 0 ? 0 : blockLight(pos.getX(), pos.getY(), pos.getZ());
    }

    /** {@code packed} light coordinates with the block light raised to the dynamic light there. */
    public static int raise(int packed, BlockPos pos) {
        if (published.length == 0) {
            return packed;
        }
        int dynamic = blockLight(pos.getX(), pos.getY(), pos.getZ());
        if (dynamic == 0) {
            return packed;
        }
        return dynamic > LightCoordsUtil.block(packed) ? LightCoordsUtil.withBlock(packed, dynamic) : packed;
    }

    /** How much light an item gives when held or dropped; 0 for none. */
    public static int itemLight(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }
        Item item = stack.getItem();
        int light = ITEM_LIGHT.getInt(item);
        if (light < 0) {
            if (item == Items.LAVA_BUCKET) {
                light = 15;
            } else if (item instanceof BlockItem blockItem) {
                light = blockItem.getBlock().defaultBlockState().getLightEmission();
            } else {
                light = 0;
            }
            ITEM_LIGHT.put(item, light);
        }
        return light;
    }

    // =====================================================================================================
    // Gathering (client thread)
    // =====================================================================================================

    /** Called every client tick. */
    public static void tick(Minecraft mc) {
        int mode = VisualsPrefs.dynamicLights;
        ClientLevel level = mc.level;
        if (level != lastLevel) {
            lastLevel = level;
            published = NONE;
        }
        if (mode == VisualsPrefs.OFF || level == null || mc.levelExtractor == null) {
            if (published.length > 0) {
                publish(mc.levelExtractor, 0);
            }
            return;
        }
        if (mode == VisualsPrefs.FAST && ++ticks % FAST_TICKS != 0) {
            return;
        }
        Entity camera = mc.getCameraEntity();
        if (camera == null) {
            return;
        }
        double cx = camera.getX();
        double cy = camera.getY();
        double cz = camera.getZ();
        int count = 0;
        for (Entity entity : level.entitiesForRendering()) {
            if (count == MAX_SOURCES) {
                break;
            }
            if (entity.isRemoved() || entity.isSpectator() || Math.abs(entity.getX() - cx) > RANGE || Math.abs(entity.getZ() - cz) > RANGE
                    || Math.abs(entity.getY() - cy) > RANGE) {
                continue;
            }
            int light = light(entity);
            if (light <= 0) {
                continue;
            }
            int o = count * 4;
            scratch[o] = Mth.floor(entity.getX());
            scratch[o + 1] = Mth.floor(entity.getY() + entity.getBbHeight() * 0.6);
            scratch[o + 2] = Mth.floor(entity.getZ());
            scratch[o + 3] = light;
            count++;
        }
        if (!same(scratch, count, published)) {
            publish(mc.levelExtractor, count);
        }
    }

    /** The light an entity gives: its hands' brightest item, a dropped item's, 15 on fire, 10 for a blaze. */
    private static int light(Entity entity) {
        int light = entity.isOnFire() ? 15 : 0;
        if (entity instanceof ItemEntity item) {
            light = Math.max(light, itemLight(item.getItem()));
        } else if (entity instanceof LivingEntity living) {
            light = Math.max(light, Math.max(itemLight(living.getMainHandItem()), itemLight(living.getOffhandItem())));
            if (entity instanceof Blaze) {
                light = Math.max(light, 10);
            }
        }
        return light;
    }

    /** The first {@code count} gathered sources as the published ones, rebuilding the sections either set lights. */
    private static void publish(LevelExtractor extractor, int count) {
        int[] old = published;
        int[] next = count == 0 ? NONE : Arrays.copyOf(scratch, count * 4);
        published = next;
        if (extractor == null) {
            return;
        }
        // A source in both sets at the same block with the same light lights the same blocks: leave its sections.
        for (int i = 0; i < old.length; i += 4) {
            if (!contains(next, next.length, old, i)) {
                dirty(extractor, old, i);
            }
        }
        for (int i = 0; i < next.length; i += 4) {
            if (!contains(old, old.length, next, i)) {
                dirty(extractor, next, i);
            }
        }
    }

    /** Rebuilds the sections the source at {@code i} lights. */
    private static void dirty(LevelExtractor extractor, int[] sources, int i) {
        int light = sources[i + 3];
        int x = sources[i];
        int y = sources[i + 1];
        int z = sources[i + 2];
        for (int sx = (x - light) >> 4; sx <= (x + light) >> 4; sx++) {
            for (int sy = (y - light) >> 4; sy <= (y + light) >> 4; sy++) {
                for (int sz = (z - light) >> 4; sz <= (z + light) >> 4; sz++) {
                    extractor.setSectionDirty(sx, sy, sz);
                }
            }
        }
    }

    private static boolean contains(int[] set, int length, int[] sources, int i) {
        for (int j = 0; j < length; j += 4) {
            if (set[j] == sources[i] && set[j + 1] == sources[i + 1] && set[j + 2] == sources[i + 2] && set[j + 3] == sources[i + 3]) {
                return true;
            }
        }
        return false;
    }

    private static boolean same(int[] gathered, int count, int[] current) {
        if (count * 4 != current.length) {
            return false;
        }
        for (int i = 0; i < current.length; i += 4) {
            if (!contains(gathered, count * 4, current, i)) {
                return false;
            }
        }
        return true;
    }

    /** Turning it off takes the light away at the next tick; any switch starts the Fast count again. */
    static void modeChanged() {
        ticks = FAST_TICKS - 1;
    }
}
