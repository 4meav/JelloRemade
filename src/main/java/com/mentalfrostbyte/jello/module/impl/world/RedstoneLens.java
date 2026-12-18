package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderWorldLabels;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.redstone.RedstoneParts;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.joml.Vector3fc;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * While you hold redstone, shows the signal strength on dust and the delay of repeaters, comparators and observers
 * near you, from their block states (what F3 shows for the block you look at), and the same as a line under the
 * crosshair. Only what you can see: a part behind a block gets no label.
 */
public class RedstoneLens extends Module {
    /** At most this many labels, nearest first. */
    private static final int MAX_LABELS = 300;
    /** Labels are their drawn size at this depth (blocks), shrink farther off and grow nearer, within the clamp. */
    private static final float SIZE_DEPTH = 6.5F;
    private static final float MIN_SCALE = 0.86F;
    private static final float MAX_SCALE = 1.1F;

    private static final int J6_FILL = 0xC214161C;
    private static final int J6_PILL = 0xCC14161C;
    private static final int J6_GREY = 0xFFAEB4BF;
    private static final int J5_FILL = 0x8C121212;
    private static final int J5_SUB = 0xB8FFFFFF;
    private static final int J5_LOOK = 0xBFFFFFFF;

    private record Shown(BlockPos pos, Vec3 anchor, RedstoneParts.Label label, double distanceSqr) {
    }

    private final NumberSetting<Float> range;
    private final BooleanSetting delays;
    private final BooleanSetting onlyHolding;

    private final List<Shown> shown = new ArrayList<>();
    private RedstoneParts.@Nullable Label looked;

    public RedstoneLens() {
        super(ModuleCategory.WORLD, "RedstoneLens", JelloText.t("module.redstonelens.description",
                "Shows signal strength on redstone dust and the delays of repeaters, comparators and observers"));
        this.registerSetting(this.range = new NumberSetting<>("Range",
                JelloText.t("module.redstonelens.range", "How far from you parts are labelled, in blocks"), 12.0F, 4.0F, 24.0F, 1.0F));
        this.registerSetting(this.delays = new BooleanSetting("Delays",
                JelloText.t("module.redstonelens.delays", "Label repeaters, comparators and observers too, not only dust"), true));
        this.registerSetting(this.onlyHolding = new BooleanSetting("Only while holding redstone",
                JelloText.t("module.redstonelens.holding", "Show the labels only while you hold redstone or a redstone part"), true));
    }

    @Override
    public void onDisable() {
        this.shown.clear();
        this.looked = null;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        this.shown.clear();
        this.looked = null;
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            return;
        }
        if (this.onlyHolding.getCurrentValue() && !RedstoneParts.redstoneItem(player.getMainHandItem())
                && !RedstoneParts.redstoneItem(player.getOffhandItem())) {
            return;
        }

        Vec3 eye = player.getEyePosition();
        int reach = Math.round(this.range.getCurrentValue());
        double reachSqr = (double) reach * reach;
        boolean withDelays = this.delays.getCurrentValue();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int ex = (int) Math.floor(eye.x);
        int ey = (int) Math.floor(eye.y);
        int ez = (int) Math.floor(eye.z);
        int minY = Math.max(level.getMinY(), ey - reach);
        int maxY = Math.min(level.getMaxY(), ey + reach);

        for (int cx = SectionPos.blockToSectionCoord(ex - reach); cx <= SectionPos.blockToSectionCoord(ex + reach); cx++) {
            for (int cz = SectionPos.blockToSectionCoord(ez - reach); cz <= SectionPos.blockToSectionCoord(ez + reach); cz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                if (chunk == null) {
                    continue;
                }
                for (int cy = SectionPos.blockToSectionCoord(minY); cy <= SectionPos.blockToSectionCoord(maxY); cy++) {
                    int index = chunk.getSectionIndexFromSectionY(cy);
                    if (index < 0 || index >= chunk.getSections().length) {
                        continue;
                    }
                    LevelChunkSection section = chunk.getSection(index);
                    if (section.hasOnlyAir() || !section.maybeHas(RedstoneParts::isPart)) {
                        continue;
                    }
                    int x0 = Math.max(cx << 4, ex - reach), x1 = Math.min((cx << 4) + 15, ex + reach);
                    int y0 = Math.max(cy << 4, minY), y1 = Math.min((cy << 4) + 15, maxY);
                    int z0 = Math.max(cz << 4, ez - reach), z1 = Math.min((cz << 4) + 15, ez + reach);
                    for (int y = y0; y <= y1; y++) {
                        for (int z = z0; z <= z1; z++) {
                            for (int x = x0; x <= x1; x++) {
                                BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
                                RedstoneParts.Kind kind = RedstoneParts.kind(state);
                                if (kind == null || kind != RedstoneParts.Kind.DUST && !withDelays) {
                                    continue;
                                }
                                double d = eye.distanceToSqr(x + 0.5, y + 0.5, z + 0.5);
                                if (d > reachSqr) {
                                    continue;
                                }
                                this.add(level, at.set(x, y, z).immutable(), state, kind, d);
                            }
                        }
                    }
                }
            }
        }

        this.shown.sort(Comparator.comparingDouble(Shown::distanceSqr));
        // only what you can see from where you stand: nothing through walls
        List<Shown> seen = new ArrayList<>();
        for (Shown s : this.shown) {
            if (seen.size() >= MAX_LABELS) {
                break;
            }
            if (inSight(level, player, eye, s)) {
                seen.add(s);
            }
        }
        this.shown.clear();
        this.shown.addAll(seen);

        // its own ray out to the range: the game's crosshair target stops at reach (4.5 blocks)
        BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(player.getViewVector(1.0F).scale(reach)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            // dust is a thin strip the crosshair often passes beside: the top of the block under it counts too
            BlockPos above = hit.getDirection() == Direction.UP ? hit.getBlockPos().above() : null;
            for (Shown s : this.shown) {
                if (s.pos().equals(hit.getBlockPos()) || s.pos().equals(above)) {
                    this.looked = s.label();
                    break;
                }
            }
        }
    }

    private void add(ClientLevel level, BlockPos pos, BlockState state, RedstoneParts.Kind kind, double distanceSqr) {
        BlockState front = kind == RedstoneParts.Kind.COMPARATOR
                ? level.getBlockState(pos.relative(RedstoneParts.comparatorOutput(state))) : null;
        RedstoneParts.Label label = RedstoneParts.label(state, front);
        if (label == null) {
            return;
        }
        double up = switch (kind) {
            case DUST -> 0.12;
            case OBSERVER -> 1.05;
            default -> 0.45;
        };
        this.shown.add(new Shown(pos, new Vec3(pos.getX() + 0.5, pos.getY() + up, pos.getZ() + 0.5), label, distanceSqr));
    }

    /** Whether the line from the eye to the label meets no block before the part. */
    private static boolean inSight(ClientLevel level, LocalPlayer player, Vec3 eye, Shown s) {
        BlockHitResult hit = level.clip(new ClipContext(eye, s.anchor(), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(s.pos());
    }

    @EventTarget
    public void onLabels(EventRenderWorldLabels event) {
        if (this.shown.isEmpty()) {
            return;
        }
        Camera camera = mc.gameRenderer.mainCamera();
        Vec3 eye = camera.position();
        Vector3fc forward = camera.forwardVector();
        Matrix4f view = camera.getViewRotationMatrix(new Matrix4f());
        Matrix4f projection = camera.getViewRotationProjectionMatrix(new Matrix4f()).mul(view.invert());
        float focal = Math.abs(projection.m11()) * mc.getWindow().getHeight() / 2.0F;
        float unit = SigmaFrame.scaleFactor;
        boolean six = GuiUx.six();

        // farthest first, so the nearest is drawn on top
        for (int i = this.shown.size() - 1; i >= 0; i--) {
            Shown s = this.shown.get(i);
            Vec3 a = s.anchor();
            double depth = (a.x - eye.x) * forward.x() + (a.y - eye.y) * forward.y() + (a.z - eye.z) * forward.z();
            if (depth < 0.1) {
                continue;
            }
            float k = Math.max(MIN_SCALE, Math.min(MAX_SCALE, SIZE_DEPTH / (float) depth));
            // one painter unit = k frame units (window px), whatever the depth
            float blocksPerUnit = (float) (k * depth * unit / focal);
            RedstoneParts.Label label = s.label();
            event.labels.billboard(a.x, a.y, a.z, blocksPerUnit, () -> GuiUx.draw(c -> {
                if (label.kind() == RedstoneParts.Kind.DUST) {
                    dust(c, label, six);
                } else {
                    part(c, label, six);
                }
            }));
        }

        RedstoneParts.Label line = this.looked;
        if (line != null && !HudState.isHudHidden() && mc.gui.screen() == null) {
            float w = mc.getWindow().getWidth() / unit;
            float h = mc.getWindow().getHeight() / unit;
            GuiUx.draw(c -> look(c, RedstoneParts.line(line), w / 2.0F, h / 2.0F + 26.0F, six));
        }
    }

    // ---- the labels, as the board drew them (sizes in window px) ---------------------------------------------------

    /** The strength in a chip centred on the dust: a ring of its colour in Jello 6, a bar under it in Jello 5. */
    private static void dust(Ui6Canvas c, RedstoneParts.Label label, boolean six) {
        int colour = RedstoneParts.colour(label.strength());
        if (six) {
            Ui6Font font = Ui6Font.get("bodyMedium");
            c.shadow(-16.0F, -16.0F, 32.0F, 32.0F, 16.0F, new ShadowStyle(0.0F, 1.0F, 6.0F, 0.0F, 0x40000000));
            c.roundRect(-16.0F, -16.0F, 32.0F, 32.0F, 16.0F, J6_FILL, 2.5F, colour);
            centred(c, font, label.main(), 0.0F, 0.0F, 16.0F, 0xFFFFFFFF);
        } else {
            Ui6Font font = Ui6Font.get("body");
            c.rect(-15.0F, -16.5F, 30.0F, 30.0F, J5_FILL);
            c.rect(-15.0F, 13.5F, 30.0F, 3.0F, colour);
            centred(c, font, label.main(), 0.0F, -1.5F, 17.0F, 0xFFFFFFFF);
        }
    }

    /** The main text and its grey second part in a box standing on the part. */
    private static void part(Ui6Canvas c, RedstoneParts.Label label, boolean six) {
        Ui6Font font = Ui6Font.get(six ? "bodyMedium" : "body");
        float mainSize = 18.0F;
        float subSize = six ? 15.0F : 16.0F;
        float gap = six ? 7.0F : 6.0F;
        float padX = six ? 13.0F : 11.0F;
        float padTop = six ? 5.0F : 4.0F;
        float padBottom = six ? 6.0F : 5.0F;
        String sub = label.sub();
        float mainW = c.textWidth(font, label.main(), mainSize);
        float subW = sub == null ? 0.0F : c.textWidth(font, sub, subSize);
        float lineH = c.lineHeight(font, mainSize);
        float w = padX * 2.0F + mainW + (sub == null ? 0.0F : gap + subW);
        float h = padTop + lineH + padBottom;
        float x = -w / 2.0F;
        float y = -h;
        if (six) {
            c.shadow(x, y, w, h, 14.0F, new ShadowStyle(0.0F, 1.0F, 8.0F, 0.0F, 0x40000000));
            c.roundRect(x, y, w, h, 14.0F, J6_PILL);
        } else {
            c.rect(x, y, w, h, J5_FILL);
        }
        float top = y + padTop;
        c.text(font, label.main(), x + padX, top, mainSize, 0xFFFFFFFF);
        if (sub != null) {
            // on the main text's baseline
            float subTop = top + baseline(c, font, mainSize) - baseline(c, font, subSize);
            c.text(font, sub, x + padX + mainW + gap, subTop, subSize, six ? J6_GREY : J5_SUB);
        }
    }

    /** The line under the crosshair: the part's name, then the rest in grey. */
    private static void look(Ui6Canvas c, String[] line, float cx, float top, boolean six) {
        Ui6Font font = Ui6Font.get(six ? "bodyMedium" : "body");
        float size = six ? 17.0F : 18.0F;
        float padX = six ? 14.0F : 12.0F;
        float padY = six ? 6.0F : 5.0F;
        float nameW = c.textWidth(font, line[0], size);
        float restW = c.textWidth(font, line[1], size);
        float w = padX * 2.0F + nameW + restW;
        float h = padY * 2.0F + c.lineHeight(font, size);
        float x = cx - w / 2.0F;
        if (six) {
            c.roundRect(x, top, w, h, 12.0F, J6_PILL);
        } else {
            c.rect(x, top, w, h, J5_FILL);
        }
        c.text(font, line[0], x + padX, top + padY, size, 0xFFFFFFFF);
        c.text(font, line[1], x + padX + nameW, top + padY, size, six ? J6_GREY : J5_LOOK);
    }

    private static void centred(Ui6Canvas c, Ui6Font font, String text, float cx, float cy, float size, int colour) {
        c.text(font, text, cx, cy - c.lineHeight(font, size) / 2.0F, size, colour, Ui6Canvas.Align.CENTER);
    }

    /** Roughly where the baseline sits under the line's top: the ascent share of the line. */
    private static float baseline(Ui6Canvas c, Ui6Font font, float size) {
        return c.lineHeight(font, size) * 0.8F;
    }
}
