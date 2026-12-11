package com.mentalfrostbyte.jello.pathing.baritone;

import baritone.api.Settings;
import baritone.api.utils.SettingsUtil;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.pathing.impl.PathingConfig;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Sigma's first-run Baritone defaults (MIGRATION_PLAN §8 item 6, research 07 §D.2 (6)).
 * <p>
 * Applied once per Baritone version (marker in {@code sigma5/pathing.json}), and only to settings the user has not
 * modified. {@code chatControl=false} is the one that matters: cabaletta defaults it to true, which makes ordinary
 * chat like "goto 1 2" run as a command. Everything else in the table keeps Baritone's default and is listed so
 * "Reset to Sigma defaults" restores it.
 */
final class BaritoneDefaults {
    /** Setting name → value in Baritone's text syntax. */
    static final Map<String, String> SIGMA_DEFAULTS = Map.ofEntries(
            Map.entry("chatControl", "false"),
            Map.entry("prefixControl", "true"),
            Map.entry("echoCommands", "false"),
            Map.entry("desktopNotifications", "false"),
            Map.entry("logAsToast", "false"),
            Map.entry("chatDebug", "false"),
            Map.entry("freeLook", "true"),
            Map.entry("antiCheatCompatibility", "true"),
            Map.entry("allowBreak", "true"),
            Map.entry("allowPlace", "true"),
            Map.entry("allowParkour", "false"),
            Map.entry("allowInventory", "false"),
            Map.entry("maxFallHeightNoWater", "3"),
            Map.entry("allowWaterBucketFall", "true"),
            Map.entry("assumeWalkOnWater", "false"),
            Map.entry("assumeWalkOnLava", "false"),
            Map.entry("enterPortal", "true"),
            Map.entry("simplifyUnloadedYCoord", "true"),
            Map.entry("disconnectOnArrival", "false"),
            Map.entry("elytraTermsAccepted", "false")
    );

    private BaritoneDefaults() {
    }

    static void applyFirstRun(Settings settings, PathingConfig config) {
        String marker = BaritoneProbeVersion.current();
        if (marker.equals(config.baritoneDefaultsApplied())) {
            return;
        }
        Set<String> modified = SettingsUtil.modifiedSettings(settings).stream()
                .map(setting -> setting.getName().toLowerCase())
                .collect(Collectors.toSet());
        int applied = apply(settings, modified);
        SettingsUtil.save(settings);
        config.setBaritoneDefaultsApplied(marker);
        Client.logger.info("Applied {} Sigma Baritone defaults ({} user-modified settings kept)", applied, modified.size());
    }

    /** Baritone's defaults for everything, then Sigma's table. Used by the Settings screen's reset button. */
    static void resetAll(Settings settings) {
        for (Settings.Setting<?> setting : settings.allSettings) {
            if (!setting.isJavaOnly()) {
                setting.reset();
            }
        }
        apply(settings, Set.of());
        SettingsUtil.save(settings);
    }

    private static int apply(Settings settings, Set<String> skipLowerNames) {
        int applied = 0;
        for (Map.Entry<String, String> entry : SIGMA_DEFAULTS.entrySet()) {
            String lower = entry.getKey().toLowerCase();
            if (skipLowerNames.contains(lower) || !settings.byLowerName.containsKey(lower)) {
                continue;
            }
            try {
                SettingsUtil.parseAndApply(settings, lower, entry.getValue());
                applied++;
            } catch (RuntimeException e) {
                Client.logger.warn("Could not apply Baritone default {}={}", entry.getKey(), entry.getValue(), e);
            }
        }
        return applied;
    }

    /** The loaded Baritone's version, as the first-run marker. */
    static final class BaritoneProbeVersion {
        private BaritoneProbeVersion() {
        }

        static String current() {
            return net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("baritone")
                    .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
        }
    }

    static List<String> names() {
        return List.copyOf(SIGMA_DEFAULTS.keySet());
    }
}
