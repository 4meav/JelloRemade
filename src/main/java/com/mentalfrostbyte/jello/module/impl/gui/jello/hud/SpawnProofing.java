package com.mentalfrostbyte.jello.module.impl.gui.jello.hud;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.legacy.LegacyEntry;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Spawn-proofing view (new, {@code docs/HUD_ELEMENTS.md}, mockup sheet2 tile 19). While you hold a torch or any block
 * that gives light, the floor blocks where hostile mobs can spawn get a soft orange tint and outline on their top face,
 * in the world, and a glass chip counts them. The tint clears as blocks get lit, and the blocks the held light would
 * light from where you aim dim to 40 % (a preview). Optional ghost torches suggest where lights would cover the most.
 * <p>
 * Spawnable is the hostile-mob rule: block light 0 (and, with "Sky Light", not lit by daylight right now), a floor a
 * zombie may spawn on ({@code isValidSpawn}: a sturdy top, not glass, leaves, bottom slabs, ...) and two empty spawn
 * spaces above it ({@code isValidEmptySpawnBlock}: no rails, fluids, redstone, ...) with nothing to collide with (so no
 * carpet: vanilla's final collision check refuses a mob there).
 * <p>
 * Scanning runs on one worker thread, a few 16-block sections per tick, and only re-checks the sections the client
 * level marks dirty (block and light changes, chunk loads: {@code LevelExtractorSectionDirtyMixin}). It reads what the
 * client already has and sends nothing (Legit-safe).
 * <p>
 * "Look" picks how the blocks are marked: Tint (the above), or LightOverlay's two looks (beta 5 took that module in),
 * an X on the floor (Cross) or a filled box (Box), red where mobs can spawn at any time (no sky light) and yellow where
 * only at night. "LightOverlay" is a legacy name: its entries load as its look, Always On, with its range and colours.
 */
public class SpawnProofing extends Module {
    static final String LEGACY = "LightOverlay";
    private static final String LOOK = "Look";
    private static final String TINT_LOOK = "Tint";
    private static final int SECTIONS_PER_TICK = 6;
    private static final long FADE_MS = 350L;
    private static final double LIFT = 0.012;
    /** A ghost torch must cover at least this many more blocks to be suggested. */
    private static final int SUGGEST_MIN = 8;
    private static final int ORANGE = JelloHud.ORANGE;
    /** Tint and outline strength of a spawnable face (the mockup's soft orange grid). */
    private static final float TINT = 0.24F;
    private static final float LINE = 0.8F;
    /** How much of that a face keeps while the held light, placed where you aim, would light it. */
    private static final float WOULD_CLEAR = 0.4F;
    private static final int FLAME = 0xFFFFD27A;

    /** Sections the client level marked dirty, while the view is on ({@code SectionPos.asLong}). */
    private static final Set<Long> DIRTY = ConcurrentHashMap.newKeySet();
    private static volatile boolean listening;

    final NumberSetting<Float> radius;
    private final BooleanSetting alwaysOn;
    private final BooleanSetting skyLight;
    private final BooleanSetting preview;
    private final BooleanSetting suggest;
    private final ModeSetting look;
    private final ColorSetting alwaysColor;
    private final ColorSetting nightColor;

    /** One scanned section: the spawn spaces (packed block positions) and the height of the floor face under each. */
    /** {@code always}: no sky light reaches the spot, so mobs can spawn there at any time (the Cross and Box colours). */
    private record Section(long[] spots, float[] floor, boolean[] always, int skyDarken) {
    }

    private record Scanned(long key, @Nullable Section section) {
    }

    /** A spot that just got lit, fading out. */
    private record Fading(float floor, long since) {
    }

    // main thread only
    private final Map<Long, Section> sections = new HashMap<>();
    private final Set<Long> queued = new HashSet<>();
    private final Map<Long, Fading> fading = new HashMap<>();
    private final Spring presence = new Spring(0.0F, Spring.SOFT_OMEGA);
    private @Nullable ExecutorService worker;
    private @Nullable ClientLevel scannedLevel;
    private int version;
    private int suggestedVersion = -1;
    private int ticks;
    private long previewAt = Long.MIN_VALUE;
    private int previewEmission;
    private int previewVersion = -1;
    int nearby;
    int clears;
    String holding = "";

    // written by the worker
    private final ConcurrentLinkedQueue<Scanned> results = new ConcurrentLinkedQueue<>();
    private volatile Set<Long> previewLit = Set.of();
    private volatile long previewLitAt = Long.MIN_VALUE;
    private volatile List<Long> suggestions = List.of();

    public SpawnProofing() {
        super(ModuleCategory.RENDER, "SpawnProofing", "Shows where mobs can spawn while you hold a light");
        this.setAvailableOnClassic(false);
        this.registerSetting(this.radius = new NumberSetting<>("Radius", "How far around you to look, in blocks", 16.0F, 4.0F, 32.0F, 1.0F));
        this.registerSetting(this.alwaysOn = new BooleanSetting("Always On", "Show it without holding a light", false));
        this.registerSetting(this.skyLight = new BooleanSetting("Sky Light", "Leave out blocks daylight lights right now (they are only unsafe at night)", false));
        this.registerSetting(this.preview = new BooleanSetting("Preview", "Show what the held light would light where you aim", true));
        this.registerSetting(this.suggest = new BooleanSetting("Suggest Lights", "Ghost torches where lights would cover the most", true));
        this.registerSetting(this.look = new ModeSetting(LOOK, JelloText.t("module.spawnproofing.look", "How spawnable blocks are marked"), 0, TINT_LOOK, "Cross", "Box"));
        this.registerSetting(this.alwaysColor = (ColorSetting) new ColorSetting("Always Color", JelloText.t("module.spawnproofing.alwayscolor", "Mobs can spawn here at any time"), 0xFFFF3B3B)
                .setHidden(this::tinted));
        this.registerSetting(this.nightColor = (ColorSetting) new ColorSetting("Night Color", JelloText.t("module.spawnproofing.nightcolor", "Mobs can spawn here at night"), 0xFFFFD23B)
                .setHidden(this::tinted));
        this.addLegacyName(LEGACY);
        HudRegistry.register(new Chip(this));
    }

    private boolean tinted() {
        return TINT_LOOK.equals(this.look.getCurrentValue());
    }

    /** An old LightOverlay entry: its look (Cross or Box), Always On, its range and colours. */
    @Override
    public JsonObject initialize(JsonObject config) {
        return super.initialize(LegacyEntry.merge(config, this.getName(), LEGACY, legacy -> {
            JsonElement mode = LegacyEntry.value(legacy, "Mode");
            JsonArray options = LegacyEntry.put(new JsonArray(), LOOK, mode != null && mode.isJsonPrimitive() && "Box".equals(mode.getAsString()) ? "Box" : "Cross");
            LegacyEntry.put(options, "Always On", new JsonPrimitive(true));
            LegacyEntry.copy(legacy, "Range", options, "Radius");
            LegacyEntry.copy(legacy, "Always Color", options, "Always Color");
            LegacyEntry.copy(legacy, "Night Color", options, "Night Color");
            return options;
        }));
    }

    /** {@code LevelExtractorSectionDirtyMixin}: the section at (x, y, z) changed (blocks or light). */
    public static void markDirty(int x, int y, int z) {
        if (listening) {
            for (int dy = -1; dy <= 1; dy++) {
                DIRTY.add(SectionPos.asLong(x, y + dy, z));
            }
        }
    }

    @Override
    public void onEnable() {
        listening = true;
    }

    @Override
    public void onDisable() {
        listening = false;
        this.reset();
        if (this.worker != null) {
            this.worker.shutdownNow();
            this.worker = null;
        }
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.reset();
    }

    private void reset() {
        this.sections.clear();
        this.queued.clear();
        this.fading.clear();
        this.results.clear();
        DIRTY.clear();
        this.previewLit = Set.of();
        this.previewLitAt = Long.MIN_VALUE;
        this.previewAt = Long.MIN_VALUE;
        this.suggestions = List.of();
        this.nearby = 0;
        this.clears = 0;
        this.version++;
    }

    /** The torch, lantern or other light-giving block in either hand, or empty. */
    private static ItemStack heldLight() {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = mc.player.getItemInHand(hand);
            if (stack.getItem() instanceof BlockItem item && item.getBlock().defaultBlockState().getLightEmission() > 0) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    /** True while the view shows: on, in a world, and holding a light (or Always On). */
    boolean active() {
        return this.isEnabled() && mc.player != null && mc.level != null && (this.alwaysOn.getCurrentValue() || !heldLight().isEmpty());
    }

    private ExecutorService worker() {
        if (this.worker == null) {
            this.worker = Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "Sigma spawn-proofing");
                thread.setDaemon(true);
                thread.setPriority(Thread.MIN_PRIORITY);
                return thread;
            });
        }
        return this.worker;
    }

    private void submit(Runnable task) {
        try {
            this.worker().execute(task);
        } catch (RejectedExecutionException ignored) {
            // shutting down
        }
    }

    // =====================================================================================================
    // Main thread: what to scan, results in, preview and suggestions out
    // =====================================================================================================

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        ClientLevel level = mc.level;
        if (level != this.scannedLevel) {
            this.reset();
            this.scannedLevel = level;
        }
        this.drainResults();
        if (!this.active()) {
            // Not shown: once faded out, forget the sections that changed (they are scanned again when it shows), so the
            // dirty set stays small however long you walk without a light.
            if (this.presence.get() < 0.01F && !DIRTY.isEmpty()) {
                for (Iterator<Long> it = DIRTY.iterator(); it.hasNext(); ) {
                    this.sections.remove(it.next());
                    it.remove();
                }
                this.version++;
            }
            return;
        }

        int r = Math.round(this.radius.getCurrentValue());
        int vertical = Math.max(8, r / 2);
        BlockPos at = mc.player.blockPosition();
        int sx0 = SectionPos.blockToSectionCoord(at.getX() - r);
        int sx1 = SectionPos.blockToSectionCoord(at.getX() + r);
        int sz0 = SectionPos.blockToSectionCoord(at.getZ() - r);
        int sz1 = SectionPos.blockToSectionCoord(at.getZ() + r);
        int sy0 = SectionPos.blockToSectionCoord(Math.max(level.getMinY(), at.getY() - vertical));
        int sy1 = SectionPos.blockToSectionCoord(Math.min(level.getMaxY(), at.getY() + vertical));

        boolean sky = this.skyLight.getCurrentValue();
        int darken = level.getSkyDarken();
        List<Long> wanted = new ArrayList<>();
        Set<Long> inRange = new HashSet<>();
        for (int sx = sx0; sx <= sx1; sx++) {
            for (int sy = sy0; sy <= sy1; sy++) {
                for (int sz = sz0; sz <= sz1; sz++) {
                    long key = SectionPos.asLong(sx, sy, sz);
                    inRange.add(key);
                    Section section = this.sections.get(key);
                    boolean dirty = DIRTY.remove(key);
                    if (!this.queued.contains(key) && (section == null || dirty || (sky && section.skyDarken() != darken))) {
                        wanted.add(key);
                    }
                }
            }
        }
        if (this.sections.keySet().removeIf(key -> !inRange.contains(key))) {
            this.version++;
        }
        if (DIRTY.size() > 4096) {
            DIRTY.clear(); // far-away churn; in-range sections were already taken above
        }

        // the nearest sections first
        int cx = at.getX() >> 4;
        int cy = at.getY() >> 4;
        int cz = at.getZ() >> 4;
        wanted.sort(Comparator.comparingInt(key -> Math.abs(SectionPos.x(key) - cx) + Math.abs(SectionPos.y(key) - cy) + Math.abs(SectionPos.z(key) - cz)));
        for (int i = 0; i < Math.min(SECTIONS_PER_TICK, wanted.size()); i++) {
            long key = wanted.get(i);
            this.queued.add(key);
            this.submit(() -> this.results.add(new Scanned(key, scan(level, key, sky))));
        }

        ItemStack light = heldLight();
        this.holding = light.isEmpty() ? "" : light.getHoverName().getString().toLowerCase(Locale.ROOT);
        this.updatePreview(level, light);
        if (this.suggest.getCurrentValue() && this.ticks++ % 20 == 0 && this.suggestedVersion != this.version) {
            this.updateSuggestions(level, light);
        }
        this.count();
    }

    private void drainResults() {
        long now = SigmaClock.millis();
        for (Scanned result; (result = this.results.poll()) != null; ) {
            this.queued.remove(result.key());
            if (result.section() == null) {
                DIRTY.add(result.key()); // the chunk was not there yet, or changed under the worker: try again
                continue;
            }
            Section old = this.sections.put(result.key(), result.section());
            if (old != null) {
                // the spots that got lit fade out where they were
                Set<Long> still = new HashSet<>(result.section().spots().length * 2);
                for (long spot : result.section().spots()) {
                    still.add(spot);
                }
                for (int i = 0; i < old.spots().length; i++) {
                    if (!still.contains(old.spots()[i])) {
                        this.fading.put(old.spots()[i], new Fading(old.floor()[i], now));
                    }
                }
            }
            this.version++;
        }
        this.fading.values().removeIf(fade -> now - fade.since() > FADE_MS);
    }

    /** Asks the worker what the held light would light from where you aim, when that changes. */
    private void updatePreview(ClientLevel level, ItemStack light) {
        long place = Long.MIN_VALUE;
        int emission = 0;
        if (this.preview.getCurrentValue() && !light.isEmpty() && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos target = hit.getBlockPos();
            BlockPos at = level.getBlockState(target).canBeReplaced() ? target : target.relative(hit.getDirection());
            place = at.asLong();
            emission = ((BlockItem) light.getItem()).getBlock().defaultBlockState().getLightEmission();
        }
        if (place != this.previewAt || emission != this.previewEmission || (place != Long.MIN_VALUE && this.version != this.previewVersion)) {
            this.previewAt = place;
            this.previewEmission = emission;
            this.previewVersion = this.version;
            if (place == Long.MIN_VALUE) {
                this.previewLit = Set.of();
                this.previewLitAt = Long.MIN_VALUE;
            } else {
                long from = place;
                int strength = emission;
                this.submit(() -> {
                    this.previewLit = lightFrom(level, BlockPos.of(from), strength);
                    this.previewLitAt = from;
                });
            }
        }
    }

    /** Asks the worker for up to three ghost torches over the current spots. */
    private void updateSuggestions(ClientLevel level, ItemStack light) {
        this.suggestedVersion = this.version;
        int emission = light.isEmpty() ? 14 : ((BlockItem) light.getItem()).getBlock().defaultBlockState().getLightEmission();
        long[] spots = this.spotsInRange();
        this.submit(() -> this.suggestions = suggest(level, spots, emission));
    }

    private long[] spotsInRange() {
        int r = Math.round(this.radius.getCurrentValue());
        double px = mc.player.getX();
        double pz = mc.player.getZ();
        long[] out = new long[64];
        int n = 0;
        for (Section section : this.sections.values()) {
            for (long spot : section.spots()) {
                double dx = BlockPos.getX(spot) + 0.5 - px;
                double dz = BlockPos.getZ(spot) + 0.5 - pz;
                if (dx * dx + dz * dz <= (double) r * r) {
                    if (n == out.length) {
                        out = Arrays.copyOf(out, n * 2);
                    }
                    out[n++] = spot;
                }
            }
        }
        return Arrays.copyOf(out, n);
    }

    /** The chip's numbers: spawnable spots in range, and how many of them the preview would light. */
    private void count() {
        long[] spots = this.spotsInRange();
        this.nearby = spots.length;
        int lit = 0;
        Set<Long> preview = this.previewLitAt == this.previewAt ? this.previewLit : Set.of();
        if (!preview.isEmpty()) {
            for (long spot : spots) {
                if (preview.contains(spot)) {
                    lit++;
                }
            }
        }
        this.clears = lit;
    }

    // =====================================================================================================
    // Worker
    // =====================================================================================================

    /** The spawn spaces of one section, or null when its chunk is not loaded or changed under the scan. */
    private static @Nullable Section scan(ClientLevel level, long key, boolean sky) {
        int sx = SectionPos.x(key);
        int sy = SectionPos.y(key);
        int sz = SectionPos.z(key);
        try {
            if (!level.hasChunk(sx, sz)) {
                return null;
            }
            int x0 = sx << 4;
            int y0 = sy << 4;
            int z0 = sz << 4;
            int darken = level.getSkyDarken();
            long[] spots = new long[32];
            float[] floor = new float[32];
            boolean[] always = new boolean[32];
            int n = 0;
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
            BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    for (int y = 0; y < 16; y++) {
                        pos.set(x0 + x, y0 + y, z0 + z);
                        if (level.isOutsideBuildHeight(pos.getY() - 1)) {
                            continue;
                        }
                        BlockState space = level.getBlockState(pos);
                        if (!NaturalSpawner.isValidEmptySpawnBlock(level, pos, space, space.getFluidState(), EntityTypes.ZOMBIE)
                                || !space.getCollisionShape(level, pos).isEmpty()) {
                            continue;
                        }
                        below.setWithOffset(pos, Direction.DOWN);
                        BlockState ground = level.getBlockState(below);
                        if (!ground.isValidSpawn(level, below, EntityTypes.ZOMBIE)) {
                            continue;
                        }
                        above.setWithOffset(pos, Direction.UP);
                        BlockState head = level.getBlockState(above);
                        if (!NaturalSpawner.isValidEmptySpawnBlock(level, above, head, head.getFluidState(), EntityTypes.ZOMBIE)
                                || !head.getCollisionShape(level, above).isEmpty()) {
                            continue;
                        }
                        if (level.getBrightness(LightLayer.BLOCK, pos) > 0) {
                            continue;
                        }
                        if (sky && level.getBrightness(LightLayer.SKY, pos) - darken > 7) {
                            continue;
                        }
                        if (n == spots.length) {
                            spots = Arrays.copyOf(spots, n * 2);
                            floor = Arrays.copyOf(floor, n * 2);
                            always = Arrays.copyOf(always, n * 2);
                        }
                        spots[n] = pos.asLong();
                        floor[n] = faceHeight(level, below, ground, pos, space);
                        always[n] = level.getBrightness(LightLayer.SKY, pos) == 0;
                        n++;
                    }
                }
            }
            return new Section(Arrays.copyOf(spots, n), Arrays.copyOf(floor, n), Arrays.copyOf(always, n), darken);
        } catch (RuntimeException exception) {
            return null; // the chunk changed under the worker; scanned again
        }
    }

    /** Where the tint sits: the floor's top (15/16 for a path), or on a thin layer (snow) lying in the space. */
    private static float faceHeight(ClientLevel level, BlockPos below, BlockState ground, BlockPos pos, BlockState space) {
        VoxelShape groundShape = ground.getShape(level, below);
        double top = groundShape.isEmpty() ? 1.0 : Math.min(1.0, groundShape.max(Direction.Axis.Y));
        float height = (float) (below.getY() + top);
        VoxelShape layer = space.getShape(level, pos);
        if (!layer.isEmpty()) {
            height = Math.max(height, (float) (pos.getY() + Math.min(0.5, layer.max(Direction.Axis.Y))));
        }
        return height;
    }

    /**
     * Where a light of {@code emission} placed at {@code from} would give light 1 or more: a flood fill that loses one
     * level per block, more through blocks that dampen light, and none through opaque ones.
     */
    private static Set<Long> lightFrom(ClientLevel level, BlockPos from, int emission) {
        Map<Long, Integer> lit = new HashMap<>();
        ArrayDeque<long[]> queue = new ArrayDeque<>();
        lit.put(from.asLong(), emission);
        queue.add(new long[]{from.asLong(), emission});
        BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
        try {
            while (!queue.isEmpty()) {
                long[] item = queue.poll();
                long pos = item[0];
                int light = (int) item[1];
                for (Direction direction : Direction.values()) {
                    next.set(BlockPos.getX(pos) + direction.getStepX(), BlockPos.getY(pos) + direction.getStepY(), BlockPos.getZ(pos) + direction.getStepZ());
                    BlockState state = level.getBlockState(next);
                    int value = light - Math.max(1, state.getLightDampening());
                    if (value <= 0 || lit.getOrDefault(next.asLong(), 0) >= value) {
                        continue;
                    }
                    lit.put(next.asLong(), value);
                    queue.add(new long[]{next.asLong(), value});
                }
            }
        } catch (RuntimeException exception) {
            return Set.of();
        }
        return lit.keySet();
    }

    /**
     * Up to three places for a light, each covering the most spots the earlier ones left: candidates are ranked by how
     * many spots lie within the light's reach, and the best few are flood-filled for the real count.
     */
    private static List<Long> suggest(ClientLevel level, long[] spots, int emission) {
        List<Long> picks = new ArrayList<>();
        Set<Long> left = new HashSet<>(spots.length * 2);
        for (long spot : spots) {
            left.add(spot);
        }
        int reach = emission - 1;
        for (int round = 0; round < 3 && left.size() >= SUGGEST_MIN; round++) {
            long[] pool = left.stream().mapToLong(Long::longValue).toArray();
            int stride = Math.max(1, pool.length / 400);
            List<long[]> ranked = new ArrayList<>();
            for (int i = 0; i < pool.length; i += stride) {
                long candidate = pool[i];
                int near = 0;
                for (long spot : pool) {
                    int d = Math.abs(BlockPos.getX(spot) - BlockPos.getX(candidate)) + Math.abs(BlockPos.getY(spot) - BlockPos.getY(candidate))
                            + Math.abs(BlockPos.getZ(spot) - BlockPos.getZ(candidate));
                    if (d <= reach) {
                        near++;
                    }
                }
                ranked.add(new long[]{candidate, near});
            }
            ranked.sort(Comparator.comparingLong(entry -> -entry[1]));
            long best = Long.MIN_VALUE;
            Set<Long> bestLit = Set.of();
            int bestCount = 0;
            for (int i = 0; i < Math.min(10, ranked.size()); i++) {
                Set<Long> lit = lightFrom(level, BlockPos.of(ranked.get(i)[0]), emission);
                int count = 0;
                for (long spot : lit) {
                    if (left.contains(spot)) {
                        count++;
                    }
                }
                if (count > bestCount) {
                    bestCount = count;
                    best = ranked.get(i)[0];
                    bestLit = lit;
                }
            }
            if (bestCount < SUGGEST_MIN) {
                break;
            }
            picks.add(best);
            left.removeAll(bestLit);
        }
        return picks;
    }

    // =====================================================================================================
    // The world view
    // =====================================================================================================

    @EventTarget
    public void onRender3D(EventRender3D event) {
        float a = Math.max(0.0F, Math.min(1.0F, this.presence.target(this.active() ? 1.0F : 0.0F).get()));
        if (a < 0.01F || mc.player == null || (this.sections.isEmpty() && this.fading.isEmpty())) {
            return;
        }
        Vec3 cam = WorldRender.cameraPos();
        double px = mc.player.getX();
        double pz = mc.player.getZ();
        float r = this.radius.getCurrentValue();
        long now = SigmaClock.millis();
        Set<Long> lit = this.previewLitAt == this.previewAt ? this.previewLit : Set.of();

        try (Ui6World world = Ui6World.begin()) {
            world.depth(true);
            if (!this.tinted()) {
                this.drawMarks(world, cam, px, pz, r, lit, a);
                if (this.suggest.getCurrentValue()) {
                    this.drawSuggestions(world, cam, a);
                }
                return;
            }
            // the tint
            world.start(Ui6World.Mode.QUADS);
            for (Section section : this.sections.values()) {
                for (int i = 0; i < section.spots().length; i++) {
                    long spot = section.spots()[i];
                    float edge = edge(spot, px, pz, r);
                    if (edge > 0.0F) {
                        face(world, spot, section.floor()[i], cam, ORANGE, TINT * (lit.contains(spot) ? WOULD_CLEAR : 1.0F) * edge * a);
                    }
                }
            }
            for (Map.Entry<Long, Fading> entry : this.fading.entrySet()) {
                float fade = 1.0F - (now - entry.getValue().since()) / (float) FADE_MS;
                float edge = edge(entry.getKey(), px, pz, r);
                if (fade > 0.0F && edge > 0.0F) {
                    face(world, entry.getKey(), entry.getValue().floor(), cam, ORANGE, TINT * fade * edge * a);
                }
            }
            world.end();

            // the outlines
            world.lineWidth(2.0F * SigmaFrame.scaleFactor).start(Ui6World.Mode.LINES);
            for (Section section : this.sections.values()) {
                for (int i = 0; i < section.spots().length; i++) {
                    long spot = section.spots()[i];
                    float edge = edge(spot, px, pz, r);
                    if (edge > 0.0F) {
                        outline(world, spot, section.floor()[i], cam, ORANGE, LINE * (lit.contains(spot) ? WOULD_CLEAR : 1.0F) * edge * a);
                    }
                }
            }
            for (Map.Entry<Long, Fading> entry : this.fading.entrySet()) {
                float fade = 1.0F - (now - entry.getValue().since()) / (float) FADE_MS;
                float edge = edge(entry.getKey(), px, pz, r);
                if (fade > 0.0F && edge > 0.0F) {
                    outline(world, entry.getKey(), entry.getValue().floor(), cam, ORANGE, LINE * fade * edge * a);
                }
            }
            world.end();

            if (this.suggest.getCurrentValue()) {
                this.drawSuggestions(world, cam, a);
            }
        }
    }

    /**
     * LightOverlay's looks: an X on the floor (Cross, 2 px lines at α .8) or the ChestESP box (Box: α .14 fill and a .6
     * wire), red where mobs can spawn at any time and yellow where only at night.
     */
    private void drawMarks(Ui6World world, Vec3 cam, double px, double pz, float r, Set<Long> lit, float a) {
        int always = this.alwaysColor.getCurrentValue();
        int night = this.nightColor.getCurrentValue();
        if ("Cross".equals(this.look.getCurrentValue())) {
            world.lineWidth(2.0F * SigmaFrame.scaleFactor).start(Ui6World.Mode.LINES);
            for (Section section : this.sections.values()) {
                for (int i = 0; i < section.spots().length; i++) {
                    long spot = section.spots()[i];
                    float alpha = 0.8F * edge(spot, px, pz, r) * a * (lit.contains(spot) ? WOULD_CLEAR : 1.0F);
                    if (alpha <= 0.0F) {
                        continue;
                    }
                    int color = argb(section.always()[i] ? always : night, alpha);
                    double x = BlockPos.getX(spot) - cam.x;
                    double y = section.floor()[i] - cam.y + LIFT * 2.0;
                    double z = BlockPos.getZ(spot) - cam.z;
                    world.vertex(x, y, z, color);
                    world.vertex(x + 1.0, y, z + 1.0, color);
                    world.vertex(x + 1.0, y, z, color);
                    world.vertex(x, y, z + 1.0, color);
                }
            }
            world.end();
            return;
        }
        world.lineWidth(2.0F);
        for (Section section : this.sections.values()) {
            for (int i = 0; i < section.spots().length; i++) {
                long spot = section.spots()[i];
                float alpha = edge(spot, px, pz, r) * a * (lit.contains(spot) ? WOULD_CLEAR : 1.0F);
                if (alpha <= 0.0F) {
                    continue;
                }
                int color = section.always()[i] ? always : night;
                double x = BlockPos.getX(spot) - cam.x;
                double y = section.floor()[i] - cam.y;
                double z = BlockPos.getZ(spot) - cam.z;
                // the fill reaches under the floor, so that its bottom face stays hidden and only the top tints
                world.box(new AABB(x, y - LIFT, z, x + 1.0, y + LIFT, z + 1.0), argb(color, 0.14F * alpha));
                world.wireBox(new AABB(x, y, z, x + 1.0, y + LIFT, z + 1.0), argb(color, 0.6F * alpha));
            }
        }
    }

    /** 1 inside the radius, easing to 0 over its last 3 blocks: the view's soft edge. */
    private static float edge(long spot, double px, double pz, float r) {
        double dx = BlockPos.getX(spot) + 0.5 - px;
        double dz = BlockPos.getZ(spot) + 0.5 - pz;
        double d = Math.sqrt(dx * dx + dz * dz);
        return (float) Math.max(0.0, Math.min(1.0, (r - d) / 3.0));
    }

    private static int argb(int color, float alpha) {
        return Math.round(Math.clamp(alpha, 0.0F, 1.0F) * 255.0F) << 24 | color & 0xFFFFFF;
    }

    /** The top face, a hair above the floor; like any floor it does not show from below. */
    private static void face(Ui6World world, long spot, float floor, Vec3 cam, int color, float alpha) {
        double x = BlockPos.getX(spot) - cam.x;
        double y = floor - cam.y + LIFT;
        double z = BlockPos.getZ(spot) - cam.z;
        if (y >= 0.0) {
            return;
        }
        int argb = argb(color, alpha);
        world.vertex(x, y, z, argb);
        world.vertex(x, y, z + 1.0, argb);
        world.vertex(x + 1.0, y, z + 1.0, argb);
        world.vertex(x + 1.0, y, z, argb);
    }

    /** The face's outline, inset a little so neighbours read as a grid of cells. */
    private static void outline(Ui6World world, long spot, float floor, Vec3 cam, int color, float alpha) {
        double in = 0.04;
        double x0 = BlockPos.getX(spot) - cam.x + in;
        double x1 = BlockPos.getX(spot) - cam.x + 1.0 - in;
        double z0 = BlockPos.getZ(spot) - cam.z + in;
        double z1 = BlockPos.getZ(spot) - cam.z + 1.0 - in;
        double y = floor - cam.y + LIFT * 2.0;
        int argb = argb(color, alpha);
        world.vertex(x0, y, z0, argb);
        world.vertex(x1, y, z0, argb);
        world.vertex(x1, y, z0, argb);
        world.vertex(x1, y, z1, argb);
        world.vertex(x1, y, z1, argb);
        world.vertex(x0, y, z1, argb);
        world.vertex(x0, y, z1, argb);
        world.vertex(x0, y, z0, argb);
    }

    /** Soft ghost torches where a light would cover the most. */
    private void drawSuggestions(Ui6World world, Vec3 cam, float a) {
        for (long spot : this.suggestions) {
            float floor = this.floorOf(spot);
            if (Float.isNaN(floor)) {
                continue;
            }
            double x = BlockPos.getX(spot) - cam.x;
            double y = floor - cam.y;
            double z = BlockPos.getZ(spot) - cam.z;
            AABB stick = new AABB(x + 7.0 / 16.0, y, z + 7.0 / 16.0, x + 9.0 / 16.0, y + 10.0 / 16.0, z + 9.0 / 16.0);
            AABB flame = new AABB(x + 6.5 / 16.0, y + 10.0 / 16.0, z + 6.5 / 16.0, x + 9.5 / 16.0, y + 13.0 / 16.0, z + 9.5 / 16.0);
            world.lineWidth(1.5F);
            world.box(stick, RenderUtil.applyAlpha(JelloHud.WHITE, 0.32F * a));
            world.wireBox(stick, RenderUtil.applyAlpha(JelloHud.WHITE, 0.5F * a));
            world.box(flame, RenderUtil.applyAlpha(FLAME, 0.5F * a));
            world.wireBox(flame, RenderUtil.applyAlpha(FLAME, 0.7F * a));
        }
    }

    /** The floor height under a spot, or NaN when it is no longer a spot. */
    private float floorOf(long spot) {
        Section section = this.sections.get(SectionPos.asLong(BlockPos.getX(spot) >> 4, BlockPos.getY(spot) >> 4, BlockPos.getZ(spot) >> 4));
        if (section != null) {
            for (int i = 0; i < section.spots().length; i++) {
                if (section.spots()[i] == spot) {
                    return section.floor()[i];
                }
            }
        }
        return Float.NaN;
    }

    // =====================================================================================================
    // The chip
    // =====================================================================================================

    /** "Holding torch · 23 spawnable blocks nearby", a glass chip above the hotbar. */
    private static final class Chip extends JelloHudElement {
        private static final float H = 32.0F;
        private static final int GLASS = 0xFF262E3D;
        private static final int SOFT = 0xB3FFFFFF;
        private final SpawnProofing view;
        private final Spring count = new Spring(0.0F, Spring.SOFT_OMEGA);

        Chip(SpawnProofing view) {
            super(view, "jello.spawn-proofing", "Spawn-proofing", 600L);
            this.view = view;
        }

        @Override
        public Anchor defaultAnchor() {
            return Anchor.BOTTOM_CENTER;
        }

        /** Above the hotbar, the hearts and the held item's name. */
        @Override
        public int defaultOffsetY() {
            float guiPixel = (float) HudState.guiScale() / Math.max(0.5F, SigmaFrame.scaleFactor);
            return Math.round(66.0F * guiPixel);
        }

        @Override
        protected boolean relevant(float partialTicks) {
            return this.view.active();
        }

        /** The chip's text; {@code tween} shows the count on its way to the new number (the width uses the new one). */
        private String[] parts(boolean preview, boolean tween) {
            if (preview) {
                return new String[]{JelloText.t("modtext.spawnproofing.holdingTorch", "Holding torch"), JelloText.t("modtext.spawnproofing.nearbyMany", "{0} spawnable blocks nearby", 23), null};
            }
            int shown = tween ? Math.round(this.count.target(this.view.nearby).get()) : this.view.nearby;
            String nearby = this.view.nearby == 0 ? JelloText.t("modtext.spawnproofing.nearbyNone", "no spawnable blocks nearby")
                    : (shown == 1 ? JelloText.t("modtext.spawnproofing.nearbyOne", "{0} spawnable block nearby", shown) : JelloText.t("modtext.spawnproofing.nearbyMany", "{0} spawnable blocks nearby", shown));
            String clears = this.view.clears > 0 ? JelloText.t("modtext.spawnproofing.lights", "lights {0} here", this.view.clears) : null;
            return new String[]{this.view.holding.isEmpty() ? null : JelloText.t("modtext.spawnproofing.holding", "Holding {0}", this.view.holding), nearby, clears};
        }

        private static final String DOT = "  \u00b7  ";

        @Override
        protected float designWidth() {
            String[] parts = this.parts(mc.player == null || !this.view.active(), false);
            float w = 16.0F + 12.0F + 10.0F;
            boolean first = true;
            for (String part : parts) {
                if (part != null) {
                    w += (first ? 0 : HudUx.width(HudUx.LIGHT18, DOT)) + HudUx.width(HudUx.LIGHT18, part);
                    first = false;
                }
            }
            return w + 16.0F;
        }

        @Override
        protected float designHeight() {
            return H;
        }

        @Override
        protected void draw(float alpha, boolean preview, float partialTicks) {
            String[] parts = this.parts(preview, true);
            float w = this.designWidth();
            HudUx.shadow(0.0F, 0.0F, w, H, H / 2.0F, 14.0F, 3.0F, 0.12F * alpha);
            HudUx.round(0.0F, 0.0F, w, H, H / 2.0F, HudUx.alpha(GLASS, 0.84F * alpha));

            // a small torch: the stick and its flame
            float tx = 21.0F;
            float ty = H / 2.0F;
            HudUx.line(tx, ty + 7.0F, tx, ty - 1.0F, 2.2F, HudUx.alpha(JelloHud.WHITE, 0.8F * alpha), true);
            HudUx.circle(tx, ty - 4.0F, 3.0F, HudUx.alpha(FLAME, alpha));

            float x = 16.0F + 12.0F + 10.0F;
            float textY = (H - HudUx.height(HudUx.LIGHT18)) / 2.0F;
            boolean first = true;
            for (int i = 0; i < parts.length; i++) {
                if (parts[i] == null) {
                    continue;
                }
                if (!first) {
                    HudUx.text(HudUx.LIGHT18, x, textY, DOT, HudUx.alpha(SOFT, alpha));
                    x += HudUx.width(HudUx.LIGHT18, DOT);
                }
                first = false;
                boolean count = i == 1 && (preview || this.view.nearby > 0);
                int color = count ? ORANGE : i == 2 ? SOFT : JelloHud.WHITE;
                HudUx.text(HudUx.LIGHT18, x, textY, parts[i], HudUx.alpha(color, 0.95F * alpha));
                x += HudUx.width(HudUx.LIGHT18, parts[i]);
            }
        }
    }

}
