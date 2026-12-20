package com.mentalfrostbyte.jello.module.impl.player.qol;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.UnderTop;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * {@link BlockInfo}'s panel: icon, name and detail lines on a teal Jello tile. Hidden while nothing is targeted and while
 * the player list (Tab) shows. It slides below the compass and the status pill while they show ({@link UnderTop}).
 */
public final class BlockInfoElement implements SigmaHudElement {
    public static final String ID = "sigma.blockinfo";
    private static final int PAD = 8;
    private static final int ICON = 24;
    private static final int GAP = 8;

    private final BlockInfo module;
    private final UnderTop top = new UnderTop(10);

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
        return this.top.offset(this, false);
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
        if (info != null && !HudState.isPlayerListShown()) {
            draw(info);
        }
    }

    @Override
    public void renderPreview(float partialTicks) {
        draw(new BlockInfo.Info(JelloText.t("modtext.blockinfo.stone", "Stone"), new ItemStack(Items.STONE), List.of(
                new BlockInfo.Line("minecraft:stone", BlockInfo.GRAY),
                new BlockInfo.Line(JelloText.t("modtext.blockinfo.hardness", "{0}  |  Hardness {1}", JelloText.t("modtext.blockinfo.pickaxe", "Pickaxe"), "1.5"), BlockInfo.GRAY),
                new BlockInfo.Line(JelloText.t("modtext.blockinfo.harvests", "Your held item harvests this"), BlockInfo.GREEN))));
    }

    private static boolean hasIcon(BlockInfo.Info info) {
        return !info.icon().isEmpty();
    }

    private static Size measure(BlockInfo.Info info) {
                int width = HudUx.width(HudUx.LIGHT18, info.title());
        for (BlockInfo.Line line : info.lines()) {
            width = Math.max(width, HudUx.width(HudUx.LIGHT14, line.text()));
        }
        int left = PAD + (hasIcon(info) ? ICON + GAP : 0);
        int height = PAD * 2 + HudUx.height(HudUx.LIGHT18) + info.lines().size() * (HudUx.height(HudUx.LIGHT14) + 1);
        return new Size(left + width + PAD, Math.max(height, hasIcon(info) ? ICON + PAD * 2 : 0));
    }

    private static void draw(BlockInfo.Info info) {
        Size size = measure(info);
        HudUx.frame(() -> {
            HudUx.rect(0.0F, 0.0F, size.width(), size.height(), HudLook.alpha(ClientColors.DEEP_TEAL.getColor(), 0.6F));

            int x = PAD;
            if (hasIcon(info)) {
                HudUx.item(info.icon(), x, (size.height() - ICON) / 2, ICON);
                x += ICON + GAP;
            }
            float y = PAD;
            HudUx.text(HudUx.LIGHT18, x, y, info.title(), HudLook.alpha(0xFFFFFF, 0.95F));
            y += HudUx.height(HudUx.LIGHT18);
            for (BlockInfo.Line line : info.lines()) {
                HudUx.text(HudUx.LIGHT14, x, y, line.text(), line.color());
                y += HudUx.height(HudUx.LIGHT14) + 1;
            }
        });
    }
}
