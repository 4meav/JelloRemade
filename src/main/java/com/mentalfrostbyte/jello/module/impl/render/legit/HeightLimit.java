package com.mentalfrostbyte.jello.module.impl.render.legit;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.combat.CombatDraw;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Height Limit (Jello Legit visuals): the build limit drawn as a grid (or a faint plane) once you are within "Show
 * within" blocks of it, fading out away from you, with the top of any block that already reaches it marked and a label
 * saying how much room is left.
 * <p>"Limit": World top is the dimension's own top; Custom y is yours; Auto is the world top until a placement is
 * refused, then the y of that placement, remembered per server address and dimension ({@link HeightLimitStore}). A
 * placement counts as refused when the client predicted the block and the server's block update for that spot says it
 * is still empty; a later placement the server keeps at or above the learned y drops it again, so a refusal for another
 * reason (a protected spawn) corrects itself. It reads only the block updates the server sends after every placement.
 */
public class HeightLimit extends Module {
    private static final String AUTO = "Auto";
    private static final String TOP = "World top";
    private static final String CUSTOM = "Custom y";
    private static final String GRID = "Grid";
    private static final String PLANE = "Plane";
    /** Blocks around you the grid reaches before it has faded out. */
    private static final double RADIUS = 8.0;
    private static final int WAIT_TICKS = 40;

    private final ModeSetting limit;
    private final NumberSetting<Integer> customY;
    private final NumberSetting<Float> within;
    private final ModeSetting look;
    private final BooleanSetting label;
    private final BooleanSetting markTops;
    private final ColorSetting color;
    private final BooleanSetting bottom;

    private record Pending(BlockPos pos, int tick) {
    }

    private final List<Pending> pending = new ArrayList<>();
    private int tick;
    private @Nullable String key;
    private @Nullable Integer learned;
    /** Blocks whose top is at the limit, near you: refreshed each tick. */
    private final List<BlockPos> tops = new ArrayList<>();
    /** What the label shows this frame: the plane's y and how far it is, or null for none. */
    private @Nullable Integer labelY;
    private boolean labelUp;
    private float labelAlpha;

    public HeightLimit() {
        super(ModuleCategory.RENDER, "Height Limit", "Shows the build limit as you get close to it");
        this.registerSetting(this.limit = new ModeSetting("Limit", "Auto learns a server map's limit from a refused block", AUTO, AUTO, TOP, CUSTOM));
        this.registerSetting(this.customY = new NumberSetting<Integer>("Custom y", "The limit when Limit is Custom y", 256.0F, -64.0F, 320.0F, 1.0F));
        this.customY.setHidden(() -> !CUSTOM.equals(this.limit.getCurrentValue()));
        this.registerSetting(this.within = new NumberSetting<Float>("Show within", "Blocks from the limit at which it shows", 4.0F, 1.0F, 16.0F, 1.0F));
        this.registerSetting(this.look = new ModeSetting("Look", "A grid of block lines, or a faint plane", GRID, GRID, PLANE));
        this.registerSetting(this.label = new BooleanSetting("Label", "The limit and the room left, beside the crosshair", true));
        this.registerSetting(this.markTops = new BooleanSetting("Mark top blocks", "Outlines blocks that already reach the limit", true));
        this.registerSetting(this.color = new ColorSetting("Colour", "The grid colour", 0xFFE5534B));
        this.registerSetting(this.bottom = new BooleanSetting("World bottom too", "Also shows the bottom of the world", false));
    }

    @Override
    public void onEnable() {
        this.reload();
    }

    @Override
    public void onDisable() {
        this.pending.clear();
        this.tops.clear();
        this.labelY = null;
        super.onDisable();
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.pending.clear();
        this.key = null;
    }

    private void reload() {
        this.key = HeightLimitStore.key();
        this.learned = HeightLimitStore.get(this.key);
    }

    /** The y of the plane above which nothing can be placed. */
    private int top() {
        int worldTop = mc.level.getMaxY() + 1;
        return switch (this.limit.getCurrentValue()) {
            case CUSTOM -> Math.round(this.customY.getCurrentValue());
            case TOP -> worldTop;
            default -> this.learned != null ? Math.min(this.learned, worldTop) : worldTop;
        };
    }

    @EventTarget
    public void onSend(EventSendPacket event) {
        if (mc.player == null || mc.level == null || !(event.getPacket() instanceof ServerboundUseItemOnPacket packet)
                || !(mc.player.getItemInHand(packet.hand()).getItem() instanceof BlockItem item)) {
            return;
        }
        // the client has already placed its prediction when the packet goes out
        BlockPos pos = packet.hitResult().getBlockPos().relative(packet.hitResult().getDirection());
        if (mc.level.getBlockState(pos).is(item.getBlock())) {
            this.pending.add(new Pending(pos.immutable(), this.tick));
        }
    }

    @EventTarget
    public void onReceive(EventReceivePacket event) {
        if (!event.cancelled && event.getPacket() instanceof ClientboundBlockUpdatePacket update) {
            BlockPos pos = update.getPos();
            BlockState state = update.getBlockState();
            mc.execute(() -> this.answered(pos, state));
        }
    }

    private void answered(BlockPos pos, BlockState state) {
        Pending match = null;
        for (Pending p : this.pending) {
            if (p.pos().equals(pos)) {
                match = p;
                break;
            }
        }
        if (match == null || mc.level == null) {
            return;
        }
        this.pending.remove(match);
        if (this.key == null) {
            this.reload();
        }
        int y = pos.getY();
        if (state.isAir() || state.canBeReplaced()) {
            // refused: the limit is this y, if it is the first or lower than the one learned
            if (y <= mc.level.getMaxY() && (this.learned == null || y < this.learned)) {
                this.learned = y;
                HeightLimitStore.set(this.key, y);
            }
        } else if (this.learned != null && y >= this.learned) {
            // kept above the learned limit: it was wrong
            this.learned = null;
            HeightLimitStore.set(this.key, null);
        }
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        this.tick++;
        this.pending.removeIf(p -> this.tick - p.tick() > WAIT_TICKS);
        if (this.key == null || !this.key.equals(HeightLimitStore.key())) {
            this.reload();
        }
        this.tops.clear();
        if (!this.markTops.getCurrentValue()) {
            return;
        }
        int top = this.top();
        if (top - mc.player.getY() > this.within.getCurrentValue() + 1.0F) {
            return;
        }
        BlockPos feet = mc.player.blockPosition();
        int r = (int) RADIUS;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                at.set(feet.getX() + dx, top - 1, feet.getZ() + dz);
                if (!mc.level.getBlockState(at).isAir()) {
                    this.tops.add(at.immutable());
                }
            }
        }
    }

    /** 1 within "Show within" blocks of the plane, fading to 0 one block further. */
    private float near(double distance) {
        return (float) Math.max(0.0, Math.min(1.0, this.within.getCurrentValue() + 1.0 - distance));
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        this.labelY = null;
        if (mc.player == null || mc.level == null) {
            return;
        }
        Vec3 cam = WorldRender.cameraPos();
        int base = this.color.getCurrentValue() | 0xFF000000;
        int top = this.top();
        float upAlpha = this.near(top - mc.player.getY());
        float downAlpha = this.bottom.getCurrentValue() ? this.near(mc.player.getY() - mc.level.getMinY()) : 0.0F;
        if (upAlpha <= 0.0F && downAlpha <= 0.0F) {
            return;
        }
        boolean six = HudLook.six();
        try (Ui6World world = Ui6World.begin()) {
            world.depth(true).lineWidth(six ? 2.2F : 1.6F);
            if (upAlpha > 0.0F) {
                this.plane(world, cam, top, base, upAlpha);
                if (this.markTops.getCurrentValue()) {
                    for (BlockPos pos : this.tops) {
                        this.markTop(world, cam, pos, top, base, upAlpha, six);
                    }
                }
            }
            if (downAlpha > 0.0F) {
                this.plane(world, cam, mc.level.getMinY(), base, downAlpha);
            }
        }
        if (upAlpha >= downAlpha) {
            this.labelY = top;
            this.labelUp = true;
            this.labelAlpha = upAlpha;
        } else {
            this.labelY = mc.level.getMinY();
            this.labelUp = false;
            this.labelAlpha = downAlpha;
        }
    }

    /** How strong the grid is at (x, z): full near you, gone at {@link #RADIUS}. */
    private float falloff(double x, double z) {
        double d = Math.sqrt((x - mc.player.getX()) * (x - mc.player.getX()) + (z - mc.player.getZ()) * (z - mc.player.getZ()));
        return (float) Math.min(1.0, 1.25 * Math.pow(Math.max(0.0, 1.0 - d / RADIUS), 1.1));
    }

    private void plane(Ui6World world, Vec3 cam, int y, int base, float alpha) {
        double py = y - cam.y;
        int x0 = (int) Math.floor(mc.player.getX() - RADIUS) - 1;
        int x1 = (int) Math.ceil(mc.player.getX() + RADIUS) + 1;
        int z0 = (int) Math.floor(mc.player.getZ() - RADIUS) - 1;
        int z1 = (int) Math.ceil(mc.player.getZ() + RADIUS) + 1;
        if (PLANE.equals(this.look.getCurrentValue())) {
            world.start(Ui6World.Mode.QUADS);
            for (int x = x0; x < x1; x++) {
                for (int z = z0; z < z1; z++) {
                    flat(world, x - cam.x, py, z - cam.z, HudUx.alpha(base, 0.26F * alpha * this.falloff(x, z)),
                            HudUx.alpha(base, 0.26F * alpha * this.falloff(x, z + 1)),
                            HudUx.alpha(base, 0.26F * alpha * this.falloff(x + 1, z + 1)),
                            HudUx.alpha(base, 0.26F * alpha * this.falloff(x + 1, z)));
                }
            }
            world.end();
            return;
        }
        // grid lines in quarter-block pieces, each end as strong as the grid is there
        world.start(Ui6World.Mode.LINES);
        for (int x = x0; x <= x1; x++) {
            for (int t = z0 * 4; t < z1 * 4; t++) {
                double za = t / 4.0;
                double zb = (t + 1) / 4.0;
                float fa = this.falloff(x, za);
                float fb = this.falloff(x, zb);
                if (fa > 0.02F || fb > 0.02F) {
                    world.vertex(x - cam.x, py, za - cam.z, HudUx.alpha(base, alpha * fa));
                    world.vertex(x - cam.x, py, zb - cam.z, HudUx.alpha(base, alpha * fb));
                }
            }
        }
        for (int z = z0; z <= z1; z++) {
            for (int t = x0 * 4; t < x1 * 4; t++) {
                double xa = t / 4.0;
                double xb = (t + 1) / 4.0;
                float fa = this.falloff(xa, z);
                float fb = this.falloff(xb, z);
                if (fa > 0.02F || fb > 0.02F) {
                    world.vertex(xa - cam.x, py, z - cam.z, HudUx.alpha(base, alpha * fa));
                    world.vertex(xb - cam.x, py, z - cam.z, HudUx.alpha(base, alpha * fb));
                }
            }
        }
        world.end();
    }

    /** The top face of a block that reaches the limit: a faint fill and an outline, just above it. */
    private void markTop(Ui6World world, Vec3 cam, BlockPos pos, int y, int base, float alpha, boolean six) {
        double py = y + 0.01 - cam.y;
        double x0 = pos.getX() - cam.x;
        double z0 = pos.getZ() - cam.z;
        int fill = HudUx.alpha(base, 0.28F * alpha);
        int line = HudUx.alpha(base, alpha);
        world.start(Ui6World.Mode.QUADS);
        flat(world, x0, py, z0, fill, fill, fill, fill);
        world.end();
        world.lineWidth(six ? 3.0F : 2.0F);
        world.start(Ui6World.Mode.LINE_LOOP);
        world.vertex(x0, py, z0, line);
        world.vertex(x0, py, z0 + 1.0, line);
        world.vertex(x0 + 1.0, py, z0 + 1.0, line);
        world.vertex(x0 + 1.0, py, z0, line);
        world.end();
        world.lineWidth(six ? 2.2F : 1.6F);
    }

    /** A flat one-block square at (x, y, z) with a colour per corner (x z, x z+1, x+1 z+1, x+1 z). */
    private static void flat(Ui6World world, double x, double y, double z, int c00, int c01, int c11, int c10) {
        world.vertex(x, y, z, c00);
        world.vertex(x, y, z + 1.0, c01);
        world.vertex(x + 1.0, y, z + 1.0, c11);
        world.vertex(x + 1.0, y, z, c10);
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        Integer y = this.labelY;
        if (y == null || !this.label.getCurrentValue() || mc.player == null) {
            return;
        }
        int room = Math.max(0, (int) Math.floor(this.labelUp ? y - mc.player.getY() : mc.player.getY() - y));
        String main = (this.labelUp ? "Limit y " : "Bottom y ") + y;
        String rest = room + (room == 1 ? " block " : " blocks ") + (this.labelUp ? "up" : "down");
        boolean up = this.labelUp;
        float alpha = this.labelAlpha;
        int base = this.color.getCurrentValue() | 0xFF000000;
        HudUx.frame(() -> {
            Ui6Canvas c = HudUx.canvas();
            c.push();
            c.opacity(alpha);
            boolean six = HudLook.six();
            float size = six ? 16.0F : 17.0F;
            float x = c.rootWidth() / 2.0F + 44.0F;
            float top = c.rootHeight() / 2.0F + 34.0F;
            float h = six ? 34.0F : 30.0F;
            float mid = top + h / 2.0F;
            float mainW = c.textWidth(CombatDraw.plain(), main, size);
            float restW = c.textWidth(CombatDraw.plain(), rest, size);
            float icon = six ? 22.0F : 12.0F;
            float w = (six ? 8.0F : 12.0F) + icon + 8.0F + mainW + 8.0F + restW + (six ? 14.0F : 12.0F);
            HudUx.glass(x, top, w, h, six ? h / 2.0F : 0.0F, 1.0F);
            float ix = x + (six ? 8.0F : 12.0F);
            if (six) {
                c.circle(ix + icon / 2.0F, mid, icon / 2.0F, base);
                float ax = ix + icon / 2.0F;
                float dir = up ? 1.0F : -1.0F;
                HudUx.line(ax, mid + 4.0F * dir, ax, mid - 3.5F * dir, 1.8F, 0xFFFFFFFF, true);
                HudUx.line(ax - 3.4F, mid - 0.1F * dir, ax, mid - 3.5F * dir, 1.8F, 0xFFFFFFFF, true);
                HudUx.line(ax + 3.4F, mid - 0.1F * dir, ax, mid - 3.5F * dir, 1.8F, 0xFFFFFFFF, true);
            } else {
                float half = icon / 2.0F;
                if (up) {
                    c.triangle(ix + half, mid - half * 0.85F, ix + icon, mid + half * 0.75F, ix, mid + half * 0.75F, 0.0F, base);
                } else {
                    c.triangle(ix + half, mid + half * 0.85F, ix, mid - half * 0.75F, ix + icon, mid - half * 0.75F, 0.0F, base);
                }
            }
            float tx = ix + icon + 8.0F;
            CombatDraw.centredOn(c, CombatDraw.plain(), main, tx, mid, size, 0xFFFFFFFF, Ui6Canvas.Align.LEFT);
            CombatDraw.centredOn(c, CombatDraw.plain(), rest, tx + mainW + 8.0F, mid, size, 0x99FFFFFF, Ui6Canvas.Align.LEFT);
            c.pop();
        });
    }
}
