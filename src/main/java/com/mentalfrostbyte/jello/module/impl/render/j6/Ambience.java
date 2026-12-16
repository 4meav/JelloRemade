package com.mentalfrostbyte.jello.module.impl.render.j6;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.jspecify.annotations.Nullable;

/**
 * Ambience (render wave, no upstream code): the colours of the sky, the clouds and the world's grass, leaves and water,
 * and the End's sky anywhere. Client side and cosmetic only, so it is in Jello Legit too (the PvP clients' "custom sky").
 * <p>Left to the modules that already do it: fog distance and colour (Fog Customizer), time of day and moon (TimeChanger),
 * rain (Weather).
 * <p>Hooks ({@code mixin.j6render}): sky and cloud colours replace the environment attributes the camera reads, so the
 * horizon fog blends into the new sky; "Follow daylight" keeps vanilla's brightness, so nights stay dark. The End sky
 * swaps the sky renderer's skybox. Grass, leaf and water colours replace {@code BiomeColors}' tints; changing one
 * rebuilds the loaded chunks.
 */
public class Ambience extends Module {
    /** The module while it is on, for the mixins. */
    public static volatile @Nullable Ambience active;

    private final BooleanSetting sky;
    private final ColorSetting skyColor;
    private final BooleanSetting clouds;
    private final ColorSetting cloudColor;
    private final BooleanSetting daylight;
    private final BooleanSetting endSky;
    private final BooleanSetting grass;
    private final ColorSetting grassColor;
    private final BooleanSetting foliage;
    private final ColorSetting foliageColor;
    private final BooleanSetting water;
    private final ColorSetting waterColor;

    public Ambience() {
        super(ModuleCategory.RENDER, "Ambience", "Changes the colours of the sky and the world");
        this.registerSetting(this.sky = new BooleanSetting("Sky", "Changes the sky colour", true));
        this.registerSetting(this.skyColor = new ColorSetting("Sky color", "The sky colour", 0xFF9C7BFF));
        this.registerSetting(this.clouds = new BooleanSetting("Clouds", "Changes the cloud colour", false));
        this.registerSetting(this.cloudColor = new ColorSetting("Cloud color", "The cloud colour", 0xFFFFD6F5));
        this.registerSetting(this.daylight = new BooleanSetting("Follow daylight", "Sky and clouds darken at night as usual", true));
        this.registerSetting(this.endSky = new BooleanSetting("End sky", "Shows the End's sky in the Overworld", false));
        this.registerSetting(this.grass = new BooleanSetting("Grass", "Changes the grass colour", false));
        this.registerSetting(this.grassColor = new ColorSetting("Grass color", "The grass colour", 0xFF5EDC7A));
        this.registerSetting(this.foliage = new BooleanSetting("Leaves", "Changes the colour of leaves and vines", false));
        this.registerSetting(this.foliageColor = new ColorSetting("Leaves color", "The colour of leaves and vines", 0xFF3FB86A));
        this.registerSetting(this.water = new BooleanSetting("Water", "Changes the water colour", false));
        this.registerSetting(this.waterColor = new ColorSetting("Water color", "The water colour", 0xFF3FA9FF));
        this.skyColor.setHidden(() -> !this.sky.getCurrentValue());
        this.cloudColor.setHidden(() -> !this.clouds.getCurrentValue());
        this.grassColor.setHidden(() -> !this.grass.getCurrentValue());
        this.foliageColor.setHidden(() -> !this.foliage.getCurrentValue());
        this.waterColor.setHidden(() -> !this.water.getCurrentValue());

        // Block tints are baked into the chunk meshes: rebuild when one changes.
        for (Setting<?> setting : new Setting<?>[]{this.grass, this.grassColor, this.foliage, this.foliageColor, this.water, this.waterColor}) {
            setting.addObserver(changed -> {
                if (this.isEnabled()) {
                    this.rebuildChunks();
                }
            });
        }
    }

    @Override
    public void onEnable() {
        active = this;
        if (this.tintsBlocks()) {
            this.rebuildChunks();
        }
    }

    @Override
    public void onDisable() {
        active = null;
        if (this.tintsBlocks()) {
            this.rebuildChunks();
        }
    }

    /** After a config load, which sets the enabled flag without onEnable/onDisable. */
    @Override
    public void initialize() {
        super.initialize();
        active = this.isEnabled() ? this : null;
    }

    private boolean tintsBlocks() {
        return this.grass.getCurrentValue() || this.foliage.getCurrentValue() || this.water.getCurrentValue();
    }

    private void rebuildChunks() {
        if (mc.level != null && mc.levelExtractor != null) {
            mc.levelExtractor.allChanged();
        }
    }

    private static @Nullable Ambience on() {
        Ambience module = active;
        return module != null && module.isEnabled() ? module : null;
    }

    /** The sky colour to use instead of {@code vanilla}, or null to keep it. */
    public static @Nullable Vector3fc skyColor(Vector3fc vanilla) {
        Ambience module = on();
        if (module == null || !module.sky.getCurrentValue()) {
            return null;
        }

        int rgb = module.skyColor.getCurrentValue();
        float scale = module.daylight.getCurrentValue() ? brightness(vanilla.x(), vanilla.y(), vanilla.z()) : 1.0F;
        return new Vector3f(red(rgb) * scale, green(rgb) * scale, blue(rgb) * scale);
    }

    /** The cloud colour to use instead of {@code vanilla}, or null to keep it. Vanilla's alpha (cloud cover) is kept. */
    public static @Nullable Vector4fc cloudColor(Vector4fc vanilla) {
        Ambience module = on();
        if (module == null || !module.clouds.getCurrentValue()) {
            return null;
        }

        int rgb = module.cloudColor.getCurrentValue();
        float scale = module.daylight.getCurrentValue() ? brightness(vanilla.x(), vanilla.y(), vanilla.z()) : 1.0F;
        return new Vector4f(red(rgb) * scale, green(rgb) * scale, blue(rgb) * scale, vanilla.w());
    }

    public static boolean endSky() {
        Ambience module = on();
        return module != null && module.endSky.getCurrentValue();
    }

    /** The grass tint (RGB) to use, or -1 to keep the biome's. */
    public static int grass() {
        Ambience module = on();
        return module != null && module.grass.getCurrentValue() ? module.grassColor.getCurrentValue() & 0xFFFFFF : -1;
    }

    /** The leaf and vine tint (RGB) to use, or -1 to keep the biome's. */
    public static int foliage() {
        Ambience module = on();
        return module != null && module.foliage.getCurrentValue() ? module.foliageColor.getCurrentValue() & 0xFFFFFF : -1;
    }

    /** The water tint (RGB) to use, or -1 to keep the biome's. */
    public static int water() {
        Ambience module = on();
        return module != null && module.water.getCurrentValue() ? module.waterColor.getCurrentValue() & 0xFFFFFF : -1;
    }

    /** How bright vanilla's colour is now, 0 (night) to 1 (noon): its brightest channel. */
    private static float brightness(float r, float g, float b) {
        return Math.clamp(Math.max(r, Math.max(g, b)), 0.0F, 1.0F);
    }

    private static float red(int argb) {
        return (argb >> 16 & 0xFF) / 255.0F;
    }

    private static float green(int argb) {
        return (argb >> 8 & 0xFF) / 255.0F;
    }

    private static float blue(int argb) {
        return (argb & 0xFF) / 255.0F;
    }
}
