package com.mentalfrostbyte.jello.module.impl.world.seed;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.OptionalLong;

/**
 * SlimeChunks: a flat square, drawn through terrain, over every overworld chunk where slimes spawn below Y 40, from the
 * world seed ({@link SeedStore}). The squares lie at Y 40, the top of the slime layer, or at your feet when you are lower. New in the port. The rule is {@code Slime.checkSlimeSpawnRules}': the chunk's
 * {@link WorldgenRandom#seedSlimeChunk} random, salt {@code 987234911}, rolls 0 out of 10.
 */
public class SlimeChunks extends Module {
    /** Slimes spawn in slime chunks below this Y ({@code Slime.checkSlimeSpawnRules}). */
    private static final int SLIME_LAYER_TOP = 40;

    public static final long SALT = 987234911L;

    private final Long2BooleanOpenHashMap cache = new Long2BooleanOpenHashMap();
    private long cachedSeed;
    private boolean warnedNoSeed;

    public SlimeChunks() {
        super(ModuleCategory.WORLD, "SlimeChunks", "Shows slime chunks from the world seed");
        this.registerSetting(new NumberSetting<>("Range", "Chunks around you to show", 6.0F, 1.0F, 16.0F, 1.0F));
        this.registerSetting(new ColorSetting("Color", "The slime chunk color", 0xFF5FD35F));
    }

    /** Whether slimes spawn in chunk {@code (chunkX, chunkZ)} of a world with {@code seed}. */
    public static boolean isSlimeChunk(long seed, int chunkX, int chunkZ) {
        return WorldgenRandom.seedSlimeChunk(chunkX, chunkZ, seed, SALT).nextInt(10) == 0;
    }

    @Override
    public void onEnable() {
        this.warnedNoSeed = false;
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.warnedNoSeed = false;
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.level == null || mc.player == null || mc.level.dimension() != Level.OVERWORLD) {
            return;
        }
        OptionalLong seed = SeedStore.current();
        if (seed.isEmpty()) {
            if (!this.warnedNoSeed) {
                this.warnedNoSeed = true;
                MinecraftUtil.addChatMessage("§f[§6Jello§f]§7 " + JelloText.t("modtext.slimechunks.needsSeed", "SlimeChunks needs this server's seed: .seed <seed>"));
            }
            return;
        }
        if (seed.getAsLong() != this.cachedSeed || this.cache.size() > 4096) {
            this.cache.clear();
            this.cachedSeed = seed.getAsLong();
        }

        int range = Math.round(this.getNumberValueBySettingName("Range"));
        int color = this.parseSettingValueToIntBySettingName("Color");
        ChunkPos center = mc.player.chunkPosition();
        Vec3 cam = WorldRender.cameraPos();
        double y = Math.min(Math.floor(mc.player.getY()), SLIME_LAYER_TOP) + 0.01 - cam.y;

        try (Ui6World world = Ui6World.begin()) {
            world.lineWidth(2.0F);
            for (int dx = -range; dx <= range; dx++) {
                for (int dz = -range; dz <= range; dz++) {
                    int chunkX = center.x() + dx;
                    int chunkZ = center.z() + dz;
                    if (!this.cache.computeIfAbsent(ChunkPos.pack(chunkX, chunkZ), key -> isSlimeChunk(this.cachedSeed, chunkX, chunkZ))) {
                        continue;
                    }
                    double x = (chunkX << 4) - cam.x;
                    double z = (chunkZ << 4) - cam.z;
                    AABB box = new AABB(x, y, z, x + 16.0, y + 0.02, z + 16.0);
                    world.box(box, RenderUtil.applyAlpha(color, 0.22F));
                    world.wireBox(box, RenderUtil.applyAlpha(color, 0.8F));
                }
            }
        }
    }
}
