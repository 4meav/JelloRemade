package com.mentalfrostbyte.jello.module.impl.gui.jello.panel;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The blocks around you while you stand in a crystal-PvP hole, seen from above and turned the way you face: the four
 * sides and the block under you. Green bedrock, violet obsidian, orange other blast-proof blocks, red an open side.
 */
public class HoleHud extends PanelModule {
    private static final float WIDTH = 168.0F;
    private static final float HEIGHT = 190.0F;
    private static final float CELL = 40.0F;
    private static final float STEP = 46.0F;
    /** Blast resistance from which an end crystal does not break a block (obsidian is 1200, ender chests 600). */
    private static final float BLAST_PROOF = 600.0F;

    /** The five blocks: ahead, left, under, right, behind. */
    private record Around(BlockState ahead, BlockState left, BlockState under, BlockState right, BlockState behind) {
        int proofSides() {
            return (proof(this.ahead) ? 1 : 0) + (proof(this.left) ? 1 : 0) + (proof(this.right) ? 1 : 0) + (proof(this.behind) ? 1 : 0);
        }
    }

    public HoleHud() {
        super(ModuleCategory.GUI, "Hole HUD", "The blocks around you while you stand in a hole", "jello.hole");
        this.registerSetting(new BooleanSetting("Only in a hole", "Hides the card outside a hole", true));
        this.registerSetting(new BooleanSetting("Floor block", "Shows the block under you", true));
        this.registerSetting(new BooleanSetting("Warn when open", "Says when a side is open", true));
        this.registerSetting(new NumberSetting<Float>("Size", "How big the card is", 1.0F, 0.6F, 2.0F, 0.1F));
        this.registerSetting(new BooleanSetting("Background", "Draws the card behind the blocks", true));
    }

    @Override
    protected SigmaHudElement.Anchor anchor() {
        return SigmaHudElement.Anchor.BOTTOM_CENTER;
    }

    @Override
    protected int offsetX() {
        return -573;
    }

    @Override
    protected int offsetY() {
        return 12;
    }

    private static boolean proof(BlockState state) {
        return !state.isAir() && state.getBlock().getExplosionResistance() >= BLAST_PROOF;
    }

    private Around around() {
        if (mc.player == null || mc.level == null) {
            return null;
        }
        BlockPos feet = BlockPos.containing(mc.player.getX(), mc.player.getY() + 0.2, mc.player.getZ());
        Direction ahead = mc.player.getDirection();
        return new Around(mc.level.getBlockState(feet.relative(ahead)),
                mc.level.getBlockState(feet.relative(ahead.getCounterClockWise())),
                mc.level.getBlockState(feet.below()),
                mc.level.getBlockState(feet.relative(ahead.getClockWise())),
                mc.level.getBlockState(feet.relative(ahead.getOpposite())));
    }

    /** In a hole: standing on a blast-proof block with blast-proof blocks on at least three sides. */
    private static boolean inHole(Around around) {
        return proof(around.under()) && around.proofSides() >= 3;
    }

    @Override
    protected boolean hasContent() {
        if (!this.getBooleanValueFromSettingName("Only in a hole")) {
            return true;
        }
        Around around = this.around();
        return around != null && inHole(around);
    }

    private float scale() {
        return this.getNumberValueBySettingName("Size");
    }

    @Override
    protected SigmaHudElement.Size measure(boolean preview) {
        return new SigmaHudElement.Size(Math.round(WIDTH * this.scale()), Math.round(HEIGHT * this.scale()));
    }

    @Override
    protected void draw(boolean preview) {
        Around around = preview ? null : this.around();
        if (around == null) {
            BlockState obsidian = Blocks.OBSIDIAN.defaultBlockState();
            BlockState bedrock = Blocks.BEDROCK.defaultBlockState();
            around = new Around(obsidian, obsidian, bedrock, obsidian, bedrock);
        }
        HudUx.canvas().push();
        HudUx.canvas().scaleAbout(this.scale(), 0.0F, 0.0F);
        if (this.getBooleanValueFromSettingName("Background")) {
            Panels.card(0.0F, 0.0F, WIDTH, HEIGHT);
        }
        Panels.text(12.0F, 7.0F, JelloText.t("modtext.holehud.hole", "Hole"), 16.0F, Panels.white(0.7F));
        boolean safe = around.proofSides() == 4 && proof(around.under());
        if (safe) {
            Panels.strongRight(WIDTH - 12.0F, 7.0F, JelloText.t("modtext.holehud.safe", "Safe"), 16.0F, Panels.GREEN);
        } else if (this.getBooleanValueFromSettingName("Warn when open")) {
            Panels.strongRight(WIDTH - 12.0F, 7.0F, JelloText.t("modtext.holehud.open", "Open"), 16.0F, Panels.RED);
        }
        cell(around.ahead(), 1, 0);
        cell(around.left(), 0, 1);
        if (this.getBooleanValueFromSettingName("Floor block")) {
            cell(around.under(), 1, 1);
        }
        cell(around.right(), 2, 1);
        cell(around.behind(), 1, 2);
        // you, in the middle
        HudUx.circle(18.0F + STEP + CELL / 2.0F, 36.0F + STEP + CELL / 2.0F, 6.0F, 0xFFFFFFFF);
        HudUx.canvas().pop();
    }

    private static void cell(BlockState state, int column, int row) {
        float x = 18.0F + column * STEP;
        float y = 36.0F + row * STEP;
        float radius = 0.0F;
        int ring;
        if (state.is(Blocks.BEDROCK)) {
            ring = Panels.GREEN;
        } else if (state.is(Blocks.OBSIDIAN)) {
            ring = Panels.VIOLET;
        } else {
            ring = proof(state) ? Panels.ORANGE : Panels.RED;
        }
        if (!proof(state)) {
            HudUx.round(x, y, CELL, CELL, radius, 0x47FF5555);
        }
        if (!state.isAir()) {
            ItemStack icon = new ItemStack(state.getBlock().asItem());
            HudUx.item(icon, x + 4.0F, y + 4.0F, 32.0F);
        }
        HudUx.roundStroke(x, y, CELL, CELL, radius, 2.0F, ring);
    }
}
