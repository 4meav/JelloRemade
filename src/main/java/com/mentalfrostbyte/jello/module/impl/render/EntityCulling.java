package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.culling.CullingWorker;
import com.mentalfrostbyte.jello.module.impl.render.entityesp.EspeRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.Future;

/**
 * EntityCulling (beta 5, Jello and Jello Legit): skips drawing mobs, items and block entities (chests, signs, banners,
 * ...) that solid blocks hide completely from the camera. The game (or Sodium) already skips whatever is in chunk
 * sections it does not draw; this goes further, one entity at a time.
 * <p>Written from the idea alone (lines from the camera to each box, {@link CullingWorker}); no other culling mod's
 * code was read. Drawing only: nothing changes in the world or on the server.
 * <p>Never hidden: anything closer than "Always draw within", what the crosshair is on, players and named entities
 * (their name tags show through walls), glowing entities and those chams or the skeleton ESP show through walls,
 * whatever you ride, fast movers, leashed mobs, displays, dragons, fishing hooks and lightning. A box is hidden only
 * when two passes in a row found it hidden, and nothing is hidden while the camera is more than a block from where
 * the last pass looked from.
 */
public class EntityCulling extends Module {
    /** The module while it is on, for the render mixins. */
    public static volatile @Nullable EntityCulling active;

    /** How far (blocks) the camera may move from a pass's camera before that pass no longer hides anything. */
    private static final double STALE_DISTANCE = 1.0;
    /** Entity boxes grow by this much (as the game's own frustum test does); block boxes by {@link #BLOCK_MARGIN}. */
    private static final double ENTITY_MARGIN = 0.5;
    private static final double BLOCK_MARGIN = 1.0;
    /** Faster than this (blocks per tick, squared) and the entity is always drawn: a pass could be a few frames old. */
    private static final double FAST_SQR = 0.25;
    /** Boxes wider or taller than this are always drawn. */
    private static final double HUGE = 8.0;
    /** At most one pass per this long (50 a second): each result serves the frames in between. */
    private static final long PASS_INTERVAL_NANOS = 20_000_000L;

    // Render-thread state.
    private static CullingWorker.Request collecting = new CullingWorker.Request();
    private static CullingWorker.Request spare = new CullingWorker.Request();
    private static @Nullable Future<CullingWorker.Result> running;
    private static CullingWorker.@Nullable Result current;
    private static CullingWorker.@Nullable Result previous;
    /**
     * True during an extraction from another camera (RearView), or while the game draws what is behind walls (XRay,
     * Freecam underground, a spectator in a block): then nothing is hidden or asked about.
     */
    private static boolean idle;
    private static double camX;
    private static double camY;
    private static double camZ;
    private static @Nullable ClientLevel frameLevel;
    private static long lastSubmitNanos;

    // Counts for the dev bench: drawn and hidden this frame.
    private static int hiddenEntitiesFrame;
    private static int hiddenBlockEntitiesFrame;
    public static volatile int lastHiddenEntities;
    public static volatile int lastHiddenBlockEntities;
    public static volatile long lastPassNanos;
    public static volatile int lastPassTested;
    public static volatile long passCount;
    public static volatile long passNanosTotal;

    private final BooleanSetting blockEntities;
    private final NumberSetting<Float> alwaysWithin;

    public EntityCulling() {
        super(ModuleCategory.RENDER, "EntityCulling",
                JelloText.t("module.entityculling.description", "Skips drawing mobs and block entities hidden behind walls, for more FPS"));
        this.registerSetting(this.blockEntities = new BooleanSetting("Cull block entities",
                JelloText.t("module.entityculling.blockentities", "Also skips hidden chests, signs, banners and the like"), true));
        this.registerSetting(this.alwaysWithin = new NumberSetting<Float>("Always draw within",
                JelloText.t("module.entityculling.within", "Never hides anything closer than this, in blocks"), 8.0F, 0.0F, 32.0F, 1.0F));
    }

    @Override
    public void onEnable() {
        reset();
        active = this;
    }

    @Override
    public void onDisable() {
        active = null;
        reset();
    }

    /**
     * On by default (user, 2026-12-18). A reset leaves it on, so a profile with no EntityCulling entry (a new one, or one
     * saved before it existed) loads with it on; an entry that has it off still turns it off.
     */
    @Override
    public void resetModuleState(boolean notify) {
        super.resetModuleState(notify);
        if (!this.isInDevelopment()) {
            this.enabled = true;
            this.onEnable();
        }
    }

    /** After a config load, which sets the enabled flag without onEnable/onDisable. */
    @Override
    public void initialize() {
        super.initialize();
        active = this.isEnabled() ? this : null;
    }

    private static void reset() {
        current = null;
        previous = null;
        frameLevel = null;
        collecting.clear();
    }

    /**
     * {@code LevelExtractor.extract} HEAD: a level extraction starts. For the main camera, takes in a finished pass and
     * hands the last frame's list to the worker if it is idle.
     */
    public static void beginFrame(Camera camera) {
        EntityCulling module = active;
        Minecraft mc = Minecraft.getInstance();
        boolean otherCamera = camera != mc.gameRenderer.mainCamera();
        boolean seesThroughWalls = !mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.smartCull;
        idle = otherCamera || seesThroughWalls;
        if (module == null || otherCamera) {
            return;
        }
        if (seesThroughWalls) {
            // What an old pass found hidden may be in view by the time walls hide things again.
            current = null;
            previous = null;
            collecting.clear();
            lastHiddenEntities = 0;
            lastHiddenBlockEntities = 0;
            return;
        }
        lastHiddenEntities = hiddenEntitiesFrame;
        lastHiddenBlockEntities = hiddenBlockEntitiesFrame;
        hiddenEntitiesFrame = 0;
        hiddenBlockEntitiesFrame = 0;

        Vec3 position = camera.position();
        camX = position.x;
        camY = position.y;
        camZ = position.z;
        ClientLevel level = mc.level;
        if (level != frameLevel) {
            reset();
            frameLevel = level;
        }

        Future<CullingWorker.Result> pass = running;
        if (pass != null && pass.isDone()) {
            running = null;
            try {
                CullingWorker.Result result = pass.get();
                if (result.level() == level) {
                    previous = current;
                    current = result;
                    lastPassNanos = result.nanos();
                    lastPassTested = result.tested();
                    passCount++;
                    passNanosTotal += result.nanos();
                }
            } catch (Exception ignored) {
                // A failed pass hides nothing.
            }
        }
        long now = System.nanoTime();
        if (running == null && level != null && collecting.size() > 0 && now - lastSubmitNanos >= PASS_INTERVAL_NANOS) {
            lastSubmitNanos = now;
            CullingWorker.Request handed = collecting;
            collecting = spare;
            spare = handed;
            collecting.clear();
            running = CullingWorker.submit(level, camX, camY, camZ, handed);
        } else {
            // Not handed over (the worker is busy, or a pass started less than 20 ms ago): this frame's list starts
            // empty, so a pass always gets exactly one frame.
            collecting.clear();
        }
    }

    /** {@code EntityRenderDispatcher.shouldRender}, for an entity the game would draw: true to skip it this frame. */
    public static boolean hides(Entity entity) {
        EntityCulling module = active;
        if (module == null || idle || frameLevel == null) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (alwaysDrawn(mc, entity)) {
            return false;
        }
        AABB box = entity.getBoundingBox();
        double within = module.alwaysWithin.getCurrentValue();
        if (distanceSqr(box) < within * within
                || box.getXsize() > HUGE || box.getYsize() > HUGE || box.getZsize() > HUGE) {
            return false;
        }
        collecting.add(entity.getId(), false, box.minX - ENTITY_MARGIN, box.minY - ENTITY_MARGIN, box.minZ - ENTITY_MARGIN,
                box.maxX + ENTITY_MARGIN, box.maxY + ENTITY_MARGIN, box.maxZ + ENTITY_MARGIN);
        if (hidden(false, entity.getId())) {
            hiddenEntitiesFrame++;
            return true;
        }
        return false;
    }

    /** {@code BlockEntityRenderDispatcher.tryExtractRenderState}, for a block entity in a drawn section: true to skip it. */
    public static boolean hidesBlockEntity(BlockEntity blockEntity) {
        EntityCulling module = active;
        if (module == null || idle || frameLevel == null || !module.blockEntities.getCurrentValue()) {
            return false;
        }
        BlockPos pos = blockEntity.getBlockPos();
        double within = module.alwaysWithin.getCurrentValue();
        double dx = pos.getX() + 0.5 - camX;
        double dy = pos.getY() + 0.5 - camY;
        double dz = pos.getZ() + 0.5 - camZ;
        if (dx * dx + dy * dy + dz * dz < (within + 1.0) * (within + 1.0)) {
            return false;
        }
        HitResult hit = Minecraft.getInstance().hitResult;
        if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK && blockHit.getBlockPos().equals(pos)) {
            return false;
        }
        collecting.add(pos.asLong(), true, pos.getX() - BLOCK_MARGIN, pos.getY() - BLOCK_MARGIN, pos.getZ() - BLOCK_MARGIN,
                pos.getX() + 1 + BLOCK_MARGIN, pos.getY() + 1 + BLOCK_MARGIN, pos.getZ() + 1 + BLOCK_MARGIN);
        if (hidden(true, pos.asLong())) {
            hiddenBlockEntitiesFrame++;
            return true;
        }
        return false;
    }

    /** Squared distance from the camera to the nearest point of {@code box} (0 inside it). */
    private static double distanceSqr(AABB box) {
        double dx = Math.max(0.0, Math.max(box.minX - camX, camX - box.maxX));
        double dy = Math.max(0.0, Math.max(box.minY - camY, camY - box.maxY));
        double dz = Math.max(0.0, Math.max(box.minZ - camZ, camZ - box.maxZ));
        return dx * dx + dy * dy + dz * dz;
    }

    /** Hidden in the last two passes, and the camera is still near where the last one looked from. */
    private static boolean hidden(boolean isBlockEntity, long key) {
        CullingWorker.Result now = current;
        CullingWorker.Result before = previous;
        if (now == null || before == null || now.level() != frameLevel) {
            return false;
        }
        double dx = camX - now.camX();
        double dy = camY - now.camY();
        double dz = camZ - now.camZ();
        if (dx * dx + dy * dy + dz * dz > STALE_DISTANCE * STALE_DISTANCE) {
            return false;
        }
        return now.hides(isBlockEntity, key) && before.hides(isBlockEntity, key);
    }

    /** Entities this module never hides (see the class comment). */
    private static boolean alwaysDrawn(Minecraft mc, Entity entity) {
        if (entity instanceof Player || entity.hasCustomName() || entity == mc.getCameraEntity() || entity == mc.crosshairPickEntity) {
            return true;
        }
        if (mc.player != null && (entity.hasIndirectPassenger(mc.player) || mc.player.getVehicle() == entity)) {
            return true;
        }
        if (entity instanceof Display || entity instanceof EnderDragon || entity instanceof FishingHook || entity instanceof LightningBolt) {
            return true;
        }
        if (entity instanceof Leashable leashable && leashable.isLeashed()) {
            return true;
        }
        if (entity.getDeltaMovement().lengthSqr() > FAST_SQR) {
            return true;
        }
        return mc.shouldEntityAppearGlowing(entity) || EspeRender.forceVisible(entity);
    }
}
