package com.mentalfrostbyte.jello.module.impl.gui.jello.panel;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.TeamColor;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.mentalfrostbyte.compat.DyeCompat;

/**
 * A card over every bed in range showing what covers it, outermost layer first. A layer is the blocks a given number of
 * steps from the bed, at the bed's height and above; it reads only blocks the client has been sent.
 */
public class BedPlates extends Module {
    private static final float ICON = 32.0F;
    private static final float GAP = 6.0F;
    /** Ticks between looks at the world. */
    private static final int EVERY = 20;
    private static final int MOST_PLATES = 16;

    /** One block of a bed's cover and how many of it there are. */
    private record Cover(Block block, int count) {
    }

    private record Bed(BlockPos head, BlockPos foot, DyeColor colour, List<Cover> cover) {
        Vec3 anchor() {
            return Vec3.atCenterOf(this.head).add(Vec3.atCenterOf(this.foot)).scale(0.5).add(0.0, 1.6, 0.0);
        }
    }

    private record Placed(Bed bed, float x, float y, int distance) {
    }

    private List<Bed> beds = List.of();
    private final List<Placed> placed = new ArrayList<>();
    private int ticks;

    public BedPlates() {
        super(ModuleCategory.RENDER, "Bed Plates", "What covers every bed in range");
        this.setAvailableOnClassic(false);
        this.registerSetting(new BooleanSetting("Own bed too", "Shows your team's bed as well", false));
        this.registerSetting(new NumberSetting<Float>("Layers", "How many layers out from the bed to read", 3.0F, 1.0F, 5.0F, 1.0F));
        this.registerSetting(new NumberSetting<Float>("Range", "How far beds are looked for", 64.0F, 16.0F, 128.0F, 8.0F));
        this.registerSetting(new BooleanSetting("Block counts", "Writes how many of each block there are", false));
        this.registerSetting(new BooleanSetting("Through walls", "Shows beds you cannot see", true));
        this.registerSetting(new NumberSetting<Float>("Size", "How big the cards are", 1.0F, 0.6F, 2.0F, 0.1F));
    }

    @Override
    public void onEnable() {
        this.clear();
    }

    @Override
    public void onDisable() {
        this.clear();
        super.onDisable();
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.clear();
    }

    private void clear() {
        this.beds = List.of();
        this.placed.clear();
        this.ticks = 0;
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        if (this.ticks++ % EVERY == 0) {
            this.beds = this.scan();
        }
    }

    /** The bed colour of your scoreboard team, or null when you are in none. */
    private DyeColor teamColour() {
        PlayerTeam team = mc.player.getTeam();
        TeamColor colour = team == null ? null : team.getColor().orElse(null);
        if (colour == null) {
            return null;
        }
        return switch (colour) {
            case RED, DARK_RED -> DyeColor.RED;
            case BLUE, DARK_BLUE -> DyeColor.BLUE;
            case GREEN, DARK_GREEN -> DyeColor.LIME;
            case YELLOW, GOLD -> DyeColor.YELLOW;
            case AQUA -> DyeColor.LIGHT_BLUE;
            case DARK_AQUA -> DyeColor.CYAN;
            case WHITE -> DyeColor.WHITE;
            case LIGHT_PURPLE -> DyeColor.PINK;
            case DARK_PURPLE -> DyeColor.PURPLE;
            case GRAY, DARK_GRAY -> DyeColor.GRAY;
            case BLACK -> DyeColor.BLACK;
        };
    }

    /** Every bed within range, nearest first, with its cover. */
    private List<Bed> scan() {
        float range = this.getNumberValueBySettingName("Range");
        int layers = (int) this.getNumberValueBySettingName("Layers");
        DyeColor own = this.getBooleanValueFromSettingName("Own bed too") ? null : this.teamColour();
        Vec3 eye = mc.player.getEyePosition();
        int chunks = (int) Math.ceil(range / 16.0F);
        int centreX = mc.player.blockPosition().getX() >> 4;
        int centreZ = mc.player.blockPosition().getZ() >> 4;
        List<Bed> found = new ArrayList<>();
        for (int cx = centreX - chunks; cx <= centreX + chunks; cx++) {
            for (int cz = centreZ - chunks; cz <= centreZ + chunks; cz++) {
                LevelChunk chunk = mc.level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                if (chunk == null) {
                    continue;
                }
                LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    if (sections[i].hasOnlyAir() || !sections[i].maybeHas(state -> state.getBlock() instanceof BedBlock)) {
                        continue;
                    }
                    this.collect(sections[i], cx << 4, chunk.getSectionYFromSectionIndex(i) << 4, cz << 4, eye, range, own, layers, found);
                }
            }
        }
        found.sort(Comparator.comparingDouble(bed -> bed.anchor().distanceToSqr(eye)));
        return found.size() > MOST_PLATES ? new ArrayList<>(found.subList(0, MOST_PLATES)) : found;
    }

    private void collect(LevelChunkSection section, int x0, int y0, int z0, Vec3 eye, float range, DyeColor own, int layers,
                         List<Bed> found) {
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState state = section.getBlockState(x, y, z);
                    if (!(state.getBlock() instanceof BedBlock bed) || state.getValue(AbstractBedBlock.PART) != BedPart.HEAD
                            || bed.getColor() == own) {
                        continue;
                    }
                    BlockPos head = new BlockPos(x0 + x, y0 + y, z0 + z);
                    if (Vec3.atCenterOf(head).distanceTo(eye) > range) {
                        continue;
                    }
                    BlockPos foot = head.relative(AbstractBedBlock.getConnectedDirection(state));
                    found.add(new Bed(head, foot, bed.getColor(), cover(head, foot, layers)));
                }
            }
        }
    }

    /**
     * The blocks around a bed, outermost layer first, each block once. A block counts when a layer has at least two of
     * it, which leaves out a stray torch or a block that only happens to stand there.
     */
    private static List<Cover> cover(BlockPos head, BlockPos foot, int layers) {
        Map<Block, Integer> totals = new LinkedHashMap<>();
        for (int layer = layers; layer >= 1; layer--) {
            Map<Block, Integer> inLayer = new LinkedHashMap<>();
            int minX = Math.min(head.getX(), foot.getX()) - layer;
            int maxX = Math.max(head.getX(), foot.getX()) + layer;
            int minZ = Math.min(head.getZ(), foot.getZ()) - layer;
            int maxZ = Math.max(head.getZ(), foot.getZ()) + layer;
            for (int x = minX; x <= maxX; x++) {
                for (int y = head.getY(); y <= head.getY() + layer; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        BlockPos pos = new BlockPos(x, y, z);
                        if (Math.min(pos.distManhattan(head), pos.distManhattan(foot)) != layer) {
                            continue;
                        }
                        BlockState state = mc.level.getBlockState(pos);
                        if (!state.isAir() && !(state.getBlock() instanceof BedBlock) && state.getBlock().asItem() != null
                                && !new ItemStack(state.getBlock().asItem()).isEmpty()) {
                            inLayer.merge(state.getBlock(), 1, Integer::sum);
                        }
                    }
                }
            }
            inLayer.entrySet().stream()
                    .filter(entry -> entry.getValue() >= 2)
                    .sorted(Map.Entry.<Block, Integer>comparingByValue().reversed())
                    .forEach(entry -> totals.merge(entry.getKey(), entry.getValue(), Integer::sum));
        }
        List<Cover> cover = new ArrayList<>();
        totals.forEach((block, count) -> cover.add(new Cover(block, count)));
        return cover.size() > 6 ? new ArrayList<>(cover.subList(0, 6)) : cover;
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        this.placed.clear();
        if (mc.player == null || mc.level == null) {
            return;
        }
        Vec3 camera = WorldRender.cameraPos();
        boolean through = this.getBooleanValueFromSettingName("Through walls");
        for (Bed bed : this.beds) {
            Vec3 anchor = bed.anchor();
            if (!through && mc.level.clip(new ClipContext(camera, anchor, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player))
                    .getType() != HitResult.Type.MISS) {
                continue;
            }
            double[] screen = RenderUtil.worldToScreen(anchor.x - camera.x, anchor.y - camera.y, anchor.z - camera.z);
            if (screen != null && screen[2] >= 0.0 && screen[2] < 1.0) {
                this.placed.add(new Placed(bed, (float) screen[0], (float) screen[1],
                        (int) Math.round(mc.player.position().distanceTo(Vec3.atCenterOf(bed.head())))));
            }
        }
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        if (this.placed.isEmpty() || HudState.isHudHidden()) {
            return;
        }
        float scale = this.getNumberValueBySettingName("Size");
        boolean counts = this.getBooleanValueFromSettingName("Block counts");
        HudUx.frame(() -> {
            // farthest first, so the nearest card is on top
            for (int i = this.placed.size() - 1; i >= 0; i--) {
                draw(this.placed.get(i), counts, scale);
            }
        });
    }

    private static void draw(Placed placed, boolean counts, float scale) {
        Bed bed = placed.bed();
        List<Cover> cover = bed.cover();
        String name = JelloText.t("modtext.bedplates.bed", "{0} bed", colourName(bed.colour()));
        String distance = placed.distance() + " m";
        float header = 26.0F + Panels.strongWidth(name, 16.0F) + 12.0F + Panels.width(distance, 14.0F) + 12.0F;
        float width = Math.max(Math.max(150.0F, header), 24.0F + (ICON + GAP) * cover.size());
        float height = counts ? 88.0F : 72.0F;
        HudUx.canvas().push();
        HudUx.canvas().translate(placed.x() - width * scale / 2.0F, placed.y() - (height + 8.0F) * scale);
        HudUx.canvas().scaleAbout(scale, 0.0F, 0.0F);
        Panels.card(0.0F, 0.0F, width, height);
        HudUx.circle(16.0F, 15.0F, 5.0F, 0xFF000000 | DyeCompat.textureDiffuse(bed.colour()));
        Panels.strong(26.0F, 6.0F, name, 16.0F, Panels.white(0.95F));
        Panels.right(width - 12.0F, 7.0F, distance, 14.0F, Panels.white(0.55F));
        if (cover.isEmpty()) {
            Panels.centre(width / 2.0F, 38.0F, JelloText.t("modtext.bedplates.uncovered", "Uncovered"), 14.0F, Panels.GREEN);
        }
        float x = (width - (ICON + GAP) * cover.size() + GAP) / 2.0F;
        for (Cover part : cover) {
            HudUx.item(new ItemStack(part.block().asItem()), x, 30.0F, ICON);
            if (counts) {
                Panels.centre(x + ICON / 2.0F, 66.0F, Integer.toString(part.count()), 13.0F, Panels.white(0.7F));
            }
            x += ICON + GAP;
        }
        // the point down to the bed
        HudUx.convex(new float[]{width / 2.0F - 7.0F, height, width / 2.0F + 7.0F, height, width / 2.0F, height + 7.0F}, 0x80001E28);
        HudUx.canvas().pop();
    }

    /** "light_blue" as "Light blue". */
    private static String colourName(DyeColor colour) {
        String name = colour.getName().replace('_', ' ');
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }
}
