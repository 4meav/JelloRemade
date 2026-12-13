package com.mentalfrostbyte.jello.module.impl.render.tweaks;

import org.jspecify.annotations.Nullable;

/**
 * The PvP tweak modules while they are on, for the mixins in {@code mixin.pvptweaks}. A mixin must not hold a
 * module itself; it asks here. Every accessor returns null while the module is off (or the client mode hides it), so
 * a caller needs one null check and vanilla behaviour is the fallback. Render thread only.
 */
public final class TweakHooks {
    static volatile @Nullable ScoreboardTweaks scoreboard;
    static volatile @Nullable BossBarTweaks bossBar;
    static volatile @Nullable TitlesTweaks titles;
    static volatile @Nullable OverlaysTweaks overlays;
    static volatile @Nullable NameTagTweaks nameTag;
    static volatile @Nullable ItemCustomizer itemCustomizer;
    static volatile @Nullable BetterSounds sounds;

    private TweakHooks() {
    }

    public static @Nullable ScoreboardTweaks scoreboard() {
        ScoreboardTweaks module = scoreboard;
        return module != null && module.isEnabled() ? module : null;
    }

    public static @Nullable BossBarTweaks bossBar() {
        BossBarTweaks module = bossBar;
        return module != null && module.isEnabled() ? module : null;
    }

    public static @Nullable TitlesTweaks titles() {
        TitlesTweaks module = titles;
        return module != null && module.isEnabled() ? module : null;
    }

    public static @Nullable OverlaysTweaks overlays() {
        OverlaysTweaks module = overlays;
        return module != null && module.isEnabled() ? module : null;
    }

    public static @Nullable NameTagTweaks nameTag() {
        NameTagTweaks module = nameTag;
        return module != null && module.isEnabled() ? module : null;
    }

    public static @Nullable ItemCustomizer itemCustomizer() {
        ItemCustomizer module = itemCustomizer;
        return module != null && module.isEnabled() ? module : null;
    }

    public static @Nullable BetterSounds sounds() {
        BetterSounds module = sounds;
        return module != null && module.isEnabled() ? module : null;
    }
}
