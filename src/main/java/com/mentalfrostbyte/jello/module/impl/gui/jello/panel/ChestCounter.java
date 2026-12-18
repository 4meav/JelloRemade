package com.mentalfrostbyte.jello.module.impl.gui.jello.panel;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Counts the chests on screen within range; a double chest counts once. */
public class ChestCounter extends PanelModule {
    private static final float WIDTH = 216.0F;
    private static final float HEADER = 34.0F;
    private static final float ROW = 26.0F;
    /** How often the chests are counted again. */
    private static final long EVERY_NANOS = 200_000_000L;

    private enum Kind {
        DOUBLE("Double chests", "Double chests"),
        SINGLE("Single chests", "Single chests"),
        BARREL("Barrels", "Barrels"),
        SHULKER("Shulker boxes", "Shulker boxes");

        private final String setting;
        private final String label;

        private String displayLabel() {
            return switch (this) {
                case DOUBLE -> JelloText.t("modtext.chestcounter.double", "Double chests");
                case SINGLE -> JelloText.t("modtext.chestcounter.single", "Single chests");
                case BARREL -> JelloText.t("modtext.chestcounter.barrels", "Barrels");
                case SHULKER -> JelloText.t("modtext.chestcounter.shulker", "Shulker boxes");
            };
        }

        Kind(String setting, String label) {
            this.setting = setting;
            this.label = label;
        }
    }

    private final int[] counts = new int[Kind.values().length];
    private long countedAt;

    public ChestCounter() {
        super(ModuleCategory.GUI, "Chest Counter", "Counts the chests you can see", "jello.chestcounter");
        this.registerSetting(new BooleanSetting("Double chests", "Counts double chests, once each", true));
        this.registerSetting(new BooleanSetting("Single chests", "Counts single chests", true));
        this.registerSetting(new BooleanSetting("Barrels", "Counts barrels", true));
        this.registerSetting(new BooleanSetting("Shulker boxes", "Counts shulker boxes", false));
        this.registerSetting(new BooleanSetting("Only in view", "Counts only what is on screen", true));
        this.registerSetting(new NumberSetting<Float>("Range", "Blocks from you", 64.0F, 8.0F, 160.0F, 8.0F));
    }

    @Override
    public void onEnable() {
        this.countedAt = 0L;
    }

    @Override
    protected SigmaHudElement.Anchor anchor() {
        return SigmaHudElement.Anchor.BOTTOM_CENTER;
    }

    @Override
    protected int offsetX() {
        return -779;
    }

    @Override
    protected int offsetY() {
        return 10;
    }

    /** Counted while the world's matrices are active, so "on screen" can be asked. */
    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (!this.isEnabled() || mc.player == null || mc.level == null || System.nanoTime() - this.countedAt < EVERY_NANOS) {
            return;
        }
        this.countedAt = System.nanoTime();
        this.count();
    }

    private void count() {
        int[] found = new int[Kind.values().length];
        float range = this.getNumberValueBySettingName("Range");
        boolean onlyInView = this.getBooleanValueFromSettingName("Only in view");
        Vec3 eye = mc.player.getEyePosition();
        Vec3 camera = WorldRender.cameraPos();
        Set<BlockPos> doubles = new HashSet<>();
        int chunks = (int) Math.ceil(range / 16.0F);
        int centreX = mc.player.blockPosition().getX() >> 4;
        int centreZ = mc.player.blockPosition().getZ() >> 4;
        for (int cx = centreX - chunks; cx <= centreX + chunks; cx++) {
            for (int cz = centreZ - chunks; cz <= centreZ + chunks; cz++) {
                LevelChunk chunk = mc.level.getChunkSource().getChunk(cx, cz, false);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    Kind kind = kindOf(entity);
                    if (kind == null) {
                        continue;
                    }
                    BlockPos pos = entity.getBlockPos();
                    Vec3 centre = Vec3.atCenterOf(pos);
                    if (centre.distanceToSqr(eye) > range * range || onlyInView && !onScreen(camera, centre)) {
                        continue;
                    }
                    if (kind == Kind.DOUBLE) {
                        // one entry for the pair, whichever half was seen
                        BlockState state = entity.getBlockState();
                        BlockPos other = ChestBlock.getConnectedBlockPos(pos, state);
                        if (!doubles.add(pos.asLong() < other.asLong() ? pos : other)) {
                            continue;
                        }
                    }
                    found[kind.ordinal()]++;
                }
            }
        }
        System.arraycopy(found, 0, this.counts, 0, found.length);
    }

    private static Kind kindOf(BlockEntity entity) {
        if (entity instanceof ChestBlockEntity) {
            BlockState state = entity.getBlockState();
            boolean paired = state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE;
            return paired ? Kind.DOUBLE : Kind.SINGLE;
        }
        if (entity instanceof BarrelBlockEntity) {
            return Kind.BARREL;
        }
        return entity instanceof ShulkerBoxBlockEntity ? Kind.SHULKER : null;
    }

    private static boolean onScreen(Vec3 camera, Vec3 point) {
        double[] screen = RenderUtil.worldToScreen(point.x - camera.x, point.y - camera.y, point.z - camera.z);
        return screen != null && screen[2] >= 0.0 && screen[2] < 1.0
                && screen[0] >= 0.0 && screen[0] <= HudState.width() && screen[1] >= 0.0 && screen[1] <= HudState.height();
    }

    private List<Kind> shown() {
        List<Kind> kinds = new ArrayList<>();
        for (Kind kind : Kind.values()) {
            if (this.getBooleanValueFromSettingName(kind.setting)) {
                kinds.add(kind);
            }
        }
        return kinds;
    }

    @Override
    protected boolean hasContent() {
        return !this.shown().isEmpty();
    }

    @Override
    protected SigmaHudElement.Size measure(boolean preview) {
        return new SigmaHudElement.Size(Math.round(WIDTH), Math.round(HEADER + ROW * this.shown().size() + 8.0F));
    }

    @Override
    protected void draw(boolean preview) {
        List<Kind> kinds = this.shown();
        Panels.card(0.0F, 0.0F, WIDTH, HEADER + ROW * kinds.size() + 8.0F);
        boolean onlyInView = this.getBooleanValueFromSettingName("Only in view");
        Panels.text(12.0F, 7.0F, onlyInView ? JelloText.t("modtext.chestcounter.inView", "In view") : JelloText.t("modtext.chestcounter.loaded", "Loaded"), 16.0F, Panels.white(0.7F));
        Panels.right(WIDTH - 12.0F, 7.0F, (int) this.getNumberValueBySettingName("Range") + " m", 16.0F, Panels.white(0.5F));
        float y = HEADER;
        for (Kind kind : kinds) {
            glyph(kind, 12.0F, y + 1.0F);
            Panels.text(50.0F, y, kind.displayLabel(), 18.0F, Panels.white(0.95F));
            Panels.strongRight(WIDTH - 12.0F, y, Integer.toString(preview ? kind.ordinal() == 0 ? 4 : 1 : this.counts[kind.ordinal()]),
                    18.0F, Panels.white(0.95F));
            y += ROW;
        }
    }

    /** A small drawing of the container: a chest (wide when double), a barrel or a shulker box. */
    private static void glyph(Kind kind, float x, float y) {
        if (kind == Kind.BARREL) {
            HudUx.round(x + 1, y + 2, 16, 19, 5.0F, 0xFF8A6232);
            HudUx.rect(x + 2, y + 7, 14, 2, 0xFF4A3218);
            HudUx.rect(x + 2, y + 15, 14, 2, 0xFF4A3218);
            return;
        }
        if (kind == Kind.SHULKER) {
            HudUx.round(x + 1, y + 3, 18, 17, 4.0F, 0xFF8E62A8);
            HudUx.rect(x + 1, y + 11, 18, 2, 0xFF5B3A70);
            return;
        }
        float width = kind == Kind.DOUBLE ? 30.0F : 18.0F;
        HudUx.round(x, y + 3, width, 17, 3.0F, 0xFF5B3A18);
        HudUx.round(x + 1.5F, y + 4.5F, width - 3, 14, 2.0F, 0xFFB9803F);
        HudUx.rect(x + 1.5F, y + 10, width - 3, 1.5F, 0xFF5B3A18);
        HudUx.rect(x + width / 2 - 2, y + 8, 4, 6, 0xFFE8E8E8);
    }
}
