package com.mentalfrostbyte.jello.module.impl.player.qol;

import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.newdawn.slick.TrueTypeFont;

import java.util.List;

/** {@link BlockInfo}'s panel: icon, name and detail lines on a teal Jello tile. Hidden while nothing is targeted. */
public final class BlockInfoElement implements SigmaHudElement {
    public static final String ID = "sigma.blockinfo";
    private static final int PAD = 8;
    private static final int ICON = 24;
    private static final int GAP = 8;

    private final BlockInfo module;

    BlockInfoElement(BlockInfo module) {
        this.module = module;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "Block Info";
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.TOP_CENTER;
    }

    @Override
    public int defaultOffsetY() {
        return 10;
    }

    @Override
    public boolean isVisible() {
        return this.module.isEnabled() && this.module.describe() != null;
    }

    @Override
    public Size size() {
        BlockInfo.Info info = this.module.describe();
        return info == null ? new Size(160, 40) : measure(info);
    }

    @Override
    public void render(float partialTicks) {
        BlockInfo.Info info = this.module.describe();
        if (info != null) {
            draw(info);
        }
    }

    @Override
    public void renderPreview(float partialTicks) {
        draw(new BlockInfo.Info("Stone", new ItemStack(Items.STONE), List.of(
                new BlockInfo.Line("minecraft:stone", BlockInfo.GRAY),
                new BlockInfo.Line("Pickaxe  |  Hardness 1.5", BlockInfo.GRAY),
                new BlockInfo.Line("Your held item harvests this", BlockInfo.GREEN))));
    }

    private static boolean hasIcon(BlockInfo.Info info) {
        return !info.icon().isEmpty();
    }

    private static Size measure(BlockInfo.Info info) {
        TrueTypeFont title = ResourceRegistry.JelloLightFont18;
        TrueTypeFont small = ResourceRegistry.JelloLightFont14;
        int width = title.getWidth(info.title());
        for (BlockInfo.Line line : info.lines()) {
            width = Math.max(width, small.getWidth(line.text()));
        }
        int left = PAD + (hasIcon(info) ? ICON + GAP : 0);
        int height = PAD * 2 + title.getHeight() + info.lines().size() * (small.getHeight() + 1);
        return new Size(left + width + PAD, Math.max(height, hasIcon(info) ? ICON + PAD * 2 : 0));
    }

    private static void draw(BlockInfo.Info info) {
        Size size = measure(info);
        TrueTypeFont title = ResourceRegistry.JelloLightFont18;
        TrueTypeFont small = ResourceRegistry.JelloLightFont14;
        RenderUtil.drawRoundedRect(0.0F, 0.0F, (float) size.width(), (float) size.height(),
                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.6F));

        int x = PAD;
        if (hasIcon(info)) {
            RenderUtil.renderItem(info.icon(), x, (size.height() - ICON) / 2, ICON, ICON);
            x += ICON + GAP;
        }
        float y = PAD;
        RenderUtil.drawString(title, (float) x, y, info.title(), RenderUtil2.applyAlpha(-1, 0.95F));
        y += title.getHeight();
        for (BlockInfo.Line line : info.lines()) {
            RenderUtil.drawString(small, (float) x, y, line.text(), line.color());
            y += small.getHeight() + 1;
        }
    }
}
