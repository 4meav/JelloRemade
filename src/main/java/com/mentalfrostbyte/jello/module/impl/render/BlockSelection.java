package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * BlockSelection (new parity module, no upstream code). Replaces the vanilla outline of the block you look at with a
 * Jello-style one: a 2 px wire in "Color" and, with "Fill", an α .14 box over the block's outline shape. "Hide Vanilla"
 * removes the vanilla outline through {@code mixin.worldrender.LevelExtractorBlockOutlineMixin}. Depth-tested, as
 * vanilla's outline is.
 */
public class BlockSelection extends Module {
    private static final double INFLATE = 0.002;
    public static BlockSelection instance;

    private final ColorSetting color;
    private final BooleanSetting fill;
    private final BooleanSetting hideVanilla;

    public BlockSelection() {
        super(ModuleCategory.RENDER, "BlockSelection", "Custom outline on the block you look at");
        this.registerSetting(this.color = new ColorSetting("Color", "The render color", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
        this.registerSetting(this.fill = new BooleanSetting("Fill", "Fills the block's shape", true));
        this.registerSetting(this.hideVanilla = new BooleanSetting("Hide Vanilla", "Hides the vanilla block outline", true));
        instance = this;
    }

    /** For the mixin: whether to drop vanilla's block outline this frame. */
    public static boolean hidesVanillaOutline() {
        BlockSelection module = instance;
        return module != null && module.isEnabled() && module.hideVanilla.getCurrentValue();
    }

    /** The outline box of the looked-at block in world coordinates, or null when no block is targeted. */
    public static AABB targetBounds() {
        if (mc.level == null || mc.player == null || !(mc.hitResult instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPos pos = hit.getBlockPos();
        BlockState state = mc.level.getBlockState(pos);
        if (state.isAir()) {
            return null;
        }
        VoxelShape shape = state.getShape(mc.level, pos, CollisionContext.of(mc.player));
        return shape.isEmpty() ? null : shape.bounds().move(pos).inflate(INFLATE);
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        AABB bounds = targetBounds();
        if (bounds == null) {
            return;
        }
        Vec3 cam = WorldRender.cameraPos();
        AABB box = bounds.move(-cam.x, -cam.y, -cam.z);
        int base = this.color.getCurrentValue();

        try (Ui6World world = Ui6World.begin()) {
            world.depth(true);
            if (this.fill.getCurrentValue()) {
                world.box(box, RenderUtil.applyAlpha(base, 0.14F));
            }
            world.lineWidth(2.0F).wireBox(box, RenderUtil.applyAlpha(base, 0.8F));
        }
    }
}
