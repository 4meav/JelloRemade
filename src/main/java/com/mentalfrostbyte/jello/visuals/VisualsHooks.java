package com.mentalfrostbyte.jello.visuals;

import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * Switches read by the mixins in {@code com.mentalfrostbyte.mixin.visuals} (lane M5). Every field defaults to vanilla
 * behaviour; the camera and visuals modules set them in {@code onEnable}/{@code onDisable} and when a setting changes.
 * <p>
 * Everything here is read and written on the client main thread: the game tick, {@code GameRenderer.update/extract}
 * and {@code GameRenderer.render} all run there, so plain static fields are enough.
 */
public final class VisualsHooks {
    private VisualsHooks() {
    }

    // ---- Camera: Freecam / FreeLook ------------------------------------------------------------------------------

    /** The active detached camera (Freecam or FreeLook), or null for the vanilla camera. */
    public static @Nullable CameraController camera;

    // ---- Camera: FOV ---------------------------------------------------------------------------------------------

    /**
     * World FOV in degrees that stands in for the FOV option, or a negative value for the option. Sprint/speed, fluid
     * and death effects still apply on top, and Zoom divides the result. For the custom-FOV module.
     */
    public static float baseFov = -1.0F;

    // ---- Camera: Zoom --------------------------------------------------------------------------------------------

    /** Zoom: the FOV divisor the zoom is easing towards (1 = no zoom). */
    public static float zoomTarget = 1.0F;
    /** Zoom: ease towards {@link #zoomTarget} on a spring instead of jumping. */
    public static boolean zoomSmooth = true;
    /** Zoom: divide mouse sensitivity by the current zoom. */
    public static boolean zoomScaleSensitivity = true;
    /**
     * Zoom spring stiffness (rad/s). Critically damped, so it never overshoots: a step is 95% done after 4.74 / omega
     * (about 200 ms) and 98% after 5.83 / omega (about 245 ms).
     */
    public static final float ZOOM_SPRING_OMEGA = 24.0F;
    private static float zoomCurrent = 1.0F;
    /** The spring runs on log(divisor), so 2x to 4x feels the same as 4x to 8x. */
    private static float zoomVelocity;
    private static long zoomLastNanos;

    /**
     * Advances the zoom spring by real time and returns the current FOV divisor. Called once per frame from
     * {@code Camera.calculateFov}; mouse sensitivity reads the same value through {@link #zoom()}.
     */
    public static float advanceZoom() {
        long now = System.nanoTime();
        float seconds = zoomLastNanos == 0L ? 0.0F : Math.min(0.1F, (now - zoomLastNanos) / 1.0E9F);
        zoomLastNanos = now;
        if (!zoomSmooth) {
            zoomCurrent = zoomTarget;
            zoomVelocity = 0.0F;
            return zoomCurrent;
        }

        // Exact step of a critically damped spring (x'' = -2 omega x' - omega^2 x) towards the target.
        float target = (float) Math.log(zoomTarget);
        float offset = (float) Math.log(zoomCurrent) - target;
        float decay = (float) Math.exp(-ZOOM_SPRING_OMEGA * seconds);
        float temp = (zoomVelocity + ZOOM_SPRING_OMEGA * offset) * seconds;
        zoomVelocity = (zoomVelocity - ZOOM_SPRING_OMEGA * temp) * decay;
        offset = (offset + temp) * decay;
        if (Math.abs(offset) < 1.0E-4F && Math.abs(zoomVelocity) < 1.0E-3F) {
            offset = 0.0F;
            zoomVelocity = 0.0F;
        }

        zoomCurrent = (float) Math.exp(target + offset);
        return zoomCurrent;
    }

    /** The current zoom divisor, without advancing it (mouse sensitivity). */
    public static float zoom() {
        return zoomCurrent;
    }

    // ---- Camera: CameraNoClip ----------------------------------------------------------------

    /** Third-person camera passes through blocks (old CameraNoClip). */
    public static boolean cameraNoClip;
    /** Third-person camera distance in blocks, or a negative value for vanilla (the CAMERA_DISTANCE attribute). */
    public static float cameraDistance = -1.0F;

    // ---- NoRender (merges AntiBlind, NoHurtCam, LowFire, NoServerInfo) -----------------------------------------

    public static boolean noHurtCam;
    public static boolean noBlindness;
    public static boolean noDarkness;
    public static boolean noNausea;
    public static boolean noPortalOverlay;
    /** Hides the first-person fire overlay entirely. */
    public static boolean noFireOverlay;
    /** First-person fire overlay alpha (old LowFire: 0.14), or a negative value for vanilla (0.9). */
    public static float fireOverlayAlpha = -1.0F;
    public static boolean noWaterOverlay;
    /** The "inside a block" overlay. */
    public static boolean noBlockOverlay;
    /** Pumpkin and other equippable camera overlays. */
    public static boolean noPumpkinOverlay;
    public static boolean noPowderSnowOverlay;
    /** Totem-of-undying (item activation) animation. */
    public static boolean noTotemAnimation;
    /** Old NoServerInfo: the boss bars at the top. */
    public static boolean noBossBar;
    /** Old NoServerInfo: the sidebar scoreboard. */
    public static boolean noScoreboard;

    // ---- Fullbright ----------------------------------------------------------------------------------------------

    /** Lightmap override (26.x clamps gamma to 0..1, so the old gamma = 999 trick is gone). */
    public static boolean fullbright;

    // ---- OldHitting -----------------------------------------------------------------------------------------------

    /** The first-person sword animation, or null for vanilla. */
    public static HandAnimations.@Nullable Settings handAnimation;

    // ---- ShulkerInfo -------------------------------------------------------------------------

    /** Which tooltip previews are on, or null when ShulkerInfo is off. */
    public static TooltipPreviews.@Nullable Settings tooltips;

    // ---- Weather / TimeChanger ------------------------------------------------------------------------------------

    /** Client-side rain level (0..1), or a negative value for the server's weather. */
    public static float rainOverride = -1.0F;
    /** Client-side thunder level (0..1), used only while {@link #rainOverride} is set. */
    public static float thunderOverride;
    /** Client-side time of day in ticks (0..24000), or a negative value for the server's time. Set by TimeChanger only. */
    public static long customTime = -1L;

    // ---- Cape -----------------------------------------------------------------------------------------------------

    /** The local player's cape texture (a full texture path), or null for the account's own cape. */
    public static @Nullable Identifier capeTexture;

    /**
     * Lane M7: the Wardrobe's cape (a generated texture), or null. Used when {@link #capeTexture} is null, so the Cape
     * module wins while it is on. Not cleared with the module state: it follows {@code sigma5/cosmetics.json}.
     */
    public static @Nullable Identifier wardrobeCapeTexture;

    /** Clamps and stores the zoom target; values below 1 mean no zoom. */
    public static void setZoom(float divisor) {
        zoomTarget = MthCompat.clamp(divisor, 1.0F, 100.0F);
    }

    /** Resets every switch to vanilla (used when the client mode changes or on shutdown). */
    public static void resetAll() {
        camera = null;
        baseFov = -1.0F;
        zoomTarget = 1.0F;
        zoomCurrent = 1.0F;
        zoomVelocity = 0.0F;
        zoomLastNanos = 0L;
        cameraNoClip = false;
        cameraDistance = -1.0F;
        noHurtCam = noBlindness = noDarkness = noNausea = noPortalOverlay = false;
        noFireOverlay = noWaterOverlay = noBlockOverlay = noPumpkinOverlay = noPowderSnowOverlay = false;
        noTotemAnimation = noBossBar = noScoreboard = false;
        fireOverlayAlpha = -1.0F;
        fullbright = false;
        handAnimation = null;
        tooltips = null;
        rainOverride = -1.0F;
        thunderOverride = 0.0F;
        customTime = -1L;
        capeTexture = null;
    }
}
