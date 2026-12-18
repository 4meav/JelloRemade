package com.mentalfrostbyte.jello.visuals;

import com.mentalfrostbyte.mixin.visuals.LevelRendererAccessor;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * RearView's second camera. 1.16 turned the player 180 degrees, set the FOV option to 114 and called
 * {@code GameRenderer.renderWorld} again into a window-sized {@code Framebuffer}, hand and entity outlines off.
 * 26.3 renders from an extracted state, so the rear pass is: a second {@link Camera} at the player's eyes looking
 * back (CameraMixin), a level extraction from it, and {@code LevelRenderer.render} into {@link #target} while
 * {@code GameRenderer.mainRenderTarget()} answers with it.
 * <p>
 * Everything the pass writes that the main frame also wrote this frame is its own: projection matrix buffer, fog
 * renderer (its uniform ring rotates per frame) and sky renderer (26.3's drew into the target it was built with; 26.4.1's
 * draws into the pass it is given, but its buffers are kept apart from the main frame's all the same). The
 * level render state is shared, but the main frame has finished with it when the pass runs.
 */
public final class RearViewRenderer {
    /**
     * The rear camera's FOV: RearView's "FOV" setting, 114 by default as 1.16 set {@code gameSettings.fov} for its
     * render (sprint and fluid FOV effects still apply).
     */
    public static volatile float fov = 114.0F;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Camera CAMERA = new Camera();

    private static @Nullable TextureTarget target;
    private static @Nullable FogRenderer fog;
    private static @Nullable ProjectionMatrixBuffer projection;
    private static @Nullable SkyRenderer sky;
    private static @Nullable ClientLevel cameraLevel;
    private static boolean cameraTicked;
    private static boolean requested;
    private static @Nullable RenderTarget redirect;
    private static boolean failed;
    /** Rear passes drawn, and frames seen (every frame calls {@link #renderIfRequested}); self-test and stats. */
    public static int passes;
    public static int frames;

    private RearViewRenderer() {
    }

    /** The rear camera, for CameraMixin to recognise. */
    public static Camera camera() {
        return CAMERA;
    }

    /**
     * From the HUD, during extraction: makes sure the target exists at the window's size and returns its colour view
     * for the HUD to draw. The target is never resized after this in the frame, so the view stays valid.
     */
    public static @Nullable GpuTextureView prepare() {
        if (failed) {
            return null;
        }

        Minecraft mc = Minecraft.getInstance();
        int width = Math.max(1, mc.getWindow().getWidth());
        int height = Math.max(1, mc.getWindow().getHeight());
        if (target == null) {
            target = new TextureTarget("Sigma rear view", width, height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
        } else if (target.width != width || target.height != height) {
            target.resize(width, height);
        }

        return target.getColorTextureView();
    }

    /** Asks for a rear pass this frame (the HUD calls this while the view is showing). */
    public static void request() {
        requested = true;
    }

    /** While a rear pass runs: the target {@code GameRenderer.mainRenderTarget()} should answer with. */
    public static @Nullable RenderTarget redirectedTarget() {
        return redirect;
    }

    /** One client tick of the rear camera (eye height, sprint FOV, environment attributes). */
    public static void tickCamera() {
        if (CAMERA.isInitialized() && CAMERA.entity() != null) {
            CAMERA.tick();
        }
    }

    /**
     * Called from GameRenderer.render after the level and post effects, before the GUI. Draws the level from the rear
     * camera into the target when the HUD asked for it this frame.
     */
    public static void renderIfRequested(GameRenderer gameRenderer, GraphicsResourceAllocator resources) {
        frames++;
        if (!requested) {
            return;
        }

        requested = false;
        Minecraft mc = Minecraft.getInstance();
        TextureTarget out = target;
        RenderTarget main = gameRenderer.mainRenderTarget();
        if (failed || out == null || mc.level == null || mc.player == null || !gameRenderer.gameRenderState().shouldRenderLevel
                || out.width != main.width || out.height != main.height) {
            return;
        }

        try {
            render(mc, gameRenderer, resources, out);
            passes++;
        } catch (RuntimeException exception) {
            // A broken rear view must not take the game down: stop drawing it and say why once.
            failed = true;
            LOGGER.error("RearView: the rear pass failed; the rear view is off until restart", exception);
        }
    }

    private static void render(Minecraft mc, GameRenderer gameRenderer, GraphicsResourceAllocator resources, TextureTarget out) {
        if (fog == null) {
            fog = new FogRenderer();
        }

        if (projection == null) {
            projection = new ProjectionMatrixBuffer("Sigma rear view");
        }

        if (sky == null) {
            sky = new SkyRenderer(mc.getTextureManager(), mc.getAtlasManager());
        }

        DeltaTracker deltaTracker = mc.getDeltaTracker();
        float worldPartialTicks = deltaTracker.getGameTimeDeltaPartialTick(false);
        Entity viewer = mc.getCameraEntity() != null ? mc.getCameraEntity() : mc.player;
        if (cameraLevel != mc.level) {
            CAMERA.setLevel(mc.level);
            cameraLevel = mc.level;
            cameraTicked = false;
        }

        if (CAMERA.entity() != viewer) {
            CAMERA.setEntity(viewer);
        }

        CAMERA.update(deltaTracker);
        if (!cameraTicked) {
            // A first tick at the right place fills the environment probe (sky and fog colours) and the eye height.
            CAMERA.tick();
            CAMERA.update(deltaTracker);
            cameraTicked = true;
        }

        LevelRenderState levelState = gameRenderer.gameRenderState().levelRenderState;
        CameraRenderState cameraState = levelState.cameraRenderState;
        CAMERA.extractRenderState(cameraState, deltaTracker);
        cameraState.fogType = CAMERA.getFogType();
        boolean bossFog = mc.gui.hud.getBossOverlay().shouldCreateWorldFog();
        cameraState.fogData = fog.setupFog(CAMERA, mc.options.getEffectiveRenderDistance(), deltaTracker,
                gameRenderer.bossOverlayWorldDarkening(worldPartialTicks), mc.level, bossFog);

        LevelRenderer levelRenderer = mc.levelRenderer;
        LevelRendererAccessor skyAccess = (LevelRendererAccessor) levelRenderer;
        SkyRenderer mainSky = skyAccess.sigma$getSkyRenderer();
        boolean mainSkyStale = false;
        skyAccess.sigma$setSkyRenderer(RearViewRenderer.sky);
        redirect = out;
        try {
            mc.levelExtractor.extract(deltaTracker, CAMERA, worldPartialTicks);
            if (levelState.shouldResetSkyRenderer) {
                // A reload asked for new sky renderers between the main extraction and this one: renew both.
                RearViewRenderer.sky.close();
                RearViewRenderer.sky = new SkyRenderer(mc.getTextureManager(), mc.getAtlasManager());
                skyAccess.sigma$setSkyRenderer(RearViewRenderer.sky);
                levelState.shouldResetSkyRenderer = false;
                mainSkyStale = true;
            }

            RenderSystem.setProjectionMatrix(projection.getBuffer(cameraState.projectionMatrix), ProjectionType.PERSPECTIVE);
            fog.updateBuffer(cameraState.fogData);
            GpuBufferSlice terrainFog = fog.getBuffer(FogRenderer.FogMode.WORLD);
            // No block outline, no consistent depth (no post effects on the rear view). 26.4.1 takes the fog colour and
            // whether to draw the sky (boss fog) from cameraState.fogData.
            levelRenderer.render(resources, false, cameraState, terrainFog, false);
        } finally {
            redirect = null;
            if (mainSkyStale && mainSky != null) {
                // The level renderer builds a new one for the main target when it finds none.
                mainSky.close();
                skyAccess.sigma$setSkyRenderer(null);
            } else {
                skyAccess.sigma$setSkyRenderer(mainSky);
            }

            fog.endFrame();
        }
    }

    /** Frees the GPU objects (RearView turned off). */
    public static void release() {
        requested = false;
        if (target != null) {
            target.destroyBuffers();
            target = null;
        }

        if (sky != null) {
            sky.close();
            sky = null;
        }

        if (fog != null) {
            fog.close();
            fog = null;
        }

        if (projection != null) {
            projection.close();
            projection = null;
        }
    }
}
