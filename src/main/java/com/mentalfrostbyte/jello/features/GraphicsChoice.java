package com.mentalfrostbyte.jello.features;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.mixin.b5lang.OptionsGraphicsAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.PreferredGraphicsApi;
import org.jspecify.annotations.Nullable;

/**
 * Jello Settings' Graphics choice (lane b5-settings, boards S05a-c): Default, Vulkan or OpenGL, from the next start.
 *
 * <p>The choice is Minecraft's own {@code preferredGraphicsBackend} option, so it stays in step with Video Settings and
 * lives in {@code options.txt}. What the game starts with, first match wins:
 * <ol>
 *   <li>Minecraft's {@code --graphicsBackend} launch argument;</li>
 *   <li>the launcher profile's {@code -Djello.graphics=vulkan|opengl} (applied by {@code MinecraftGraphicsApiMixin});</li>
 *   <li>the choice here (Minecraft's option);</li>
 *   <li>Minecraft's default: Vulkan, then OpenGL when Vulkan can't start.</li>
 * </ol>
 * When 1 or 2 sets it, the row is locked and says so.
 */
public final class GraphicsChoice {
    /** The launcher profile's override. */
    public static final String PROPERTY = "jello.graphics";

    /** What a launch argument or the profile set for this start; null when the choice decides. */
    private static volatile @Nullable PreferredGraphicsApi forced;

    private GraphicsChoice() {
    }

    /**
     * Called once while Minecraft starts, with the {@code --graphicsBackend} value (null when not given): returns what
     * the game uses instead, the profile's {@code jello.graphics} when the argument is missing.
     */
    public static @Nullable PreferredGraphicsApi atLaunch(@Nullable PreferredGraphicsApi argument) {
        PreferredGraphicsApi result = argument;
        if (result == null) {
            String profile = launcherChoice(System.getProperty(PROPERTY));
            if (profile != null) {
                result = profile.equals("vulkan") ? PreferredGraphicsApi.VULKAN : PreferredGraphicsApi.OPENGL;
                Client.logger.info("Graphics backend set to {} by the launcher profile ({})", profile, PROPERTY);
            }
        }
        forced = result;
        return result;
    }

    /** {@code jello.graphics}'s value as "vulkan" or "opengl" (any case, spaces ignored); null for anything else. */
    static @Nullable String launcherChoice(@Nullable String value) {
        if (value == null) {
            return null;
        }
        String api = value.trim().toLowerCase(Locale.ROOT);
        return api.equals("vulkan") || api.equals("opengl") ? api : null;
    }

    /** What the launcher set for this start, or null when the row decides. */
    public static @Nullable PreferredGraphicsApi forced() {
        return forced;
    }

    /** The choice saved for the next start. */
    public static PreferredGraphicsApi chosen() {
        return Minecraft.getInstance().options.preferredGraphicsBackend().get();
    }

    /** What the row shows: the launcher's value while it sets one, else the choice. */
    public static PreferredGraphicsApi shown() {
        PreferredGraphicsApi set = forced;
        return set != null ? set : chosen();
    }

    /** Saves {@code api} in Minecraft's options for the next start; does nothing while the launcher sets it. */
    public static void choose(PreferredGraphicsApi api) {
        if (forced != null || chosen() == api) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        mc.options.preferredGraphicsBackend().set(api);
        mc.options.save();
    }

    /** Whether the choice differs from the one this start was made with (it waits for a restart). */
    public static boolean pending() {
        if (forced != null) {
            return false;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            return mc.options.preferredGraphicsBackend().get() != ((OptionsGraphicsAccessor) mc.options).jello$graphicsAtStartup();
        } catch (RuntimeException exception) {
            return false;
        }
    }

    /** The backend running now ("Vulkan", "OpenGL"), or "" when there is no device yet. */
    public static String running() {
        try {
            var device = RenderSystem.tryGetDevice();
            return device == null ? "" : runningName(device.getDeviceInfo().backendName());
        } catch (RuntimeException | LinkageError exception) {
            return "";
        }
    }

    /** A device's backend name as the row writes it. */
    static String runningName(@Nullable String backend) {
        if (backend == null || backend.isBlank()) {
            return "";
        }
        String lower = backend.toLowerCase(Locale.ROOT);
        if (lower.contains("vulkan")) {
            return "Vulkan";
        }
        if (lower.contains("opengl") || lower.equals("gl")) {
            return "OpenGL";
        }
        return backend.trim();
    }

    /** The option's label on the row's control. */
    public static String label(PreferredGraphicsApi api) {
        return switch (api) {
            case DEFAULT -> JelloText.t("settings.graphics.default", "Default");
            case VULKAN -> "Vulkan";
            case OPENGL -> "OpenGL";
        };
    }
}
