package com.mentalfrostbyte.jello.module.impl.world.b5;

import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.gui.jello.hud.JelloHudElement;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.opengl.Texture;
import org.newdawn.slick.opengl.renderer.SGL;
import org.newdawn.slick.util.BufferedImageUtil;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * The Portal Linker card from board 03, in the Jello 5 HUD look: a dark card with where you are, where the portal
 * leads, which of your portals catches you, and the search range; beside it a small Atlas map of the other side with
 * the searched square and your portals on it.
 */
final class PortalLinkerCard extends JelloHudElement {
    private static final float TEXT_W = 640.0F;
    private static final float H = 150.0F;
    private static final float GAP = 16.0F;
    private static final float MAP_W = 230.0F;
    private static final float PAD = 18.0F;
    private static final int SOFT = 0xFFB4BAC3;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREEN = 0xFF5BD98A;
    private static final int AMBER = 0xFFF2B347;
    private static final int PORTAL = 0xFFA25BE8;

    /** The map's resolution: one texel for every two design units. */
    private static final int TEX_W = (int) (MAP_W / 2);
    private static final int TEX_H = (int) (H / 2);
    private static final long REFRESH_MS = 1000L;

    private final PortalLinker module;
    private final int[] pixels = new int[TEX_W * TEX_H];
    private @Nullable Texture map;
    private @Nullable String mapKey;
    private long mapRevision = -1L;
    private long mapBuiltAt;
    private boolean mapComplete;
    private boolean mapEmpty;

    PortalLinkerCard(PortalLinker module) {
        super(module, "jello.portal-linker", "Portal Linker", 400L);
        this.module = module;
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.CENTER;
    }

    @Override
    public int defaultOffsetX() {
        return 0;
    }

    @Override
    public int defaultOffsetY() {
        return 145;
    }

    private boolean withMap() {
        return this.module.miniMap.getCurrentValue();
    }

    @Override
    protected float designWidth() {
        return this.withMap() ? TEXT_W + GAP + MAP_W : TEXT_W;
    }

    @Override
    protected float designHeight() {
        return H;
    }

    @Override
    protected boolean relevant(float partialTicks) {
        return this.module.shown() != null;
    }

    @Override
    protected void draw(float alpha, boolean preview, float partialTicks) {
        PortalLinker.Shown shown = preview ? sample() : this.module.shown();
        if (shown == null) {
            return;
        }
        PortalLink.Link link = shown.link();
        HudUx.darkCard(0.0F, 0.0F, TEXT_W, H, alpha);

        String where = shown.from().equals("nether")
                ? JelloText.t("portallinker.where.nether", "Nether portal · you are at {0}", PortalLinker.coords(shown.at()))
                : JelloText.t("portallinker.where.overworld", "Overworld portal · you are at {0}", PortalLinker.coords(shown.at()));
        HudUx.text(HudUx.LIGHT14, PAD, 16.0F, where, HudUx.alpha(SOFT, alpha));
        HudUx.tabularRight(HudUx.LIGHT14, TEXT_W - PAD, 16.0F, PortalLinker.sideName(shown.to()), HudUx.alpha(SOFT, alpha));

        HudUx.textFit(HudUx.MEDIUM25, PAD, 36.0F, JelloText.t("portallinker.links", "Links to {0}", PortalLinker.coords(link.exit())),
                (int) (TEXT_W - 2 * PAD), HudUx.alpha(WHITE, alpha));

        List<Line> lines = lines(link);
        float y = 74.0F;
        for (Line line : lines) {
            HudUx.circle(PAD + 4.0F, y + 10.0F, 4.0F, HudUx.alpha(line.color, alpha));
            HudUx.textFit(HudUx.LIGHT18, PAD + 16.0F, y, line.text, (int) (TEXT_W - 2 * PAD - 16.0F), HudUx.alpha(WHITE, alpha));
            y += 26.0F;
        }

        String footer = switch (link.inArea()) {
            case 0 -> JelloText.t("portallinker.footer.none", "Search range {0} blocks · Atlas knows no portals in this area", link.radius());
            case 1 -> JelloText.t("portallinker.footer.one", "Search range {0} blocks · Atlas knows 1 portal in this area", link.radius());
            default -> JelloText.t("portallinker.footer", "Search range {0} blocks · Atlas knows {1} portals in this area", link.radius(), link.inArea());
        };
        float footerY = H - 26.0F;
        HudUx.text(HudUx.LIGHT14, PAD, footerY, footer, HudUx.alpha(SOFT, alpha));
        String key = PortalLinker.atlasKey();
        if (key != null) {
            float kx = PAD + HudUx.advance(HudUx.LIGHT14, footer) + 10.0F;
            float kw = Math.max(18.0F, HudUx.advance(HudUx.LIGHT12, key) + 10.0F);
            HudUx.roundStroke(kx, footerY - 1.0F, kw, 18.0F, 3.0F, 1.0F, HudUx.alpha(SOFT, alpha));
            HudUx.textCentered(HudUx.LIGHT12, kx + kw / 2.0F, footerY + 1.0F, key, HudUx.alpha(WHITE, alpha));
        }

        if (this.withMap()) {
            this.drawMap(TEXT_W + GAP, 0.0F, shown, preview, alpha);
        }
    }

    private record Line(int color, String text) {
    }

    private static List<Line> lines(PortalLink.Link link) {
        List<Line> lines = new ArrayList<>(2);
        PortalLink.Known catches = link.catches();
        if (catches != null) {
            String name = PortalLinker.givenName(catches.name());
            String at = PortalLinker.coords(catches.pos());
            lines.add(new Line(GREEN, name != null
                    ? JelloText.t("portallinker.catches.named", "Your portal “{0}” at {1} catches it ({2} blocks off)", name, at, link.blocksOff(catches))
                    : JelloText.t("portallinker.catches", "Your portal at {0} catches it ({1} blocks off)", at, link.blocksOff(catches))));
        } else {
            lines.add(new Line(AMBER, JelloText.t("portallinker.none",
                    "None of your portals is in range: the game makes a new one")));
        }
        if (!link.outside().isEmpty()) {
            PortalLink.Known next = link.outside().get(0);
            lines.add(new Line(AMBER, JelloText.t("portallinker.outside", "Portal at {0} is {1} blocks off, out of range",
                    PortalLinker.coords(next.pos()), link.blocksOff(next))));
        }
        return lines;
    }

    // ------------------------------------------------------------------------------------------------ mini map

    /** Blocks per design unit: the map shows three times the searched square from top to bottom. */
    private static float blocksPerUnit(PortalLink.Link link) {
        return link.radius() * 2.0F * 1.5F / H;
    }

    private void drawMap(float x, float y, PortalLinker.Shown shown, boolean preview, float alpha) {
        PortalLink.Link link = shown.link();
        float per = blocksPerUnit(link);
        double minX = link.exit().getX() + 0.5 - MAP_W / 2.0F * per;
        double minZ = link.exit().getZ() + 0.5 - H / 2.0F * per;

        HudUx.darkCard(x, y, MAP_W, H, alpha);
        Texture texture = preview ? null : this.mapTexture(shown.to(), minX, minZ, per * 2.0F);
        if (texture != null) {
            HudUx.image(texture, x, y, MAP_W, H, HudUx.alpha(WHITE, alpha));
        } else {
            HudUx.rect(x, y, MAP_W, H, HudUx.alpha(AtlasPeek.UNSEEN, alpha));
        }

        HudUx.clip(x, y, MAP_W, H);
        try {
            // the searched square, dashed
            float half = link.radius() / per;
            float cx = x + MAP_W / 2.0F;
            float cy = y + H / 2.0F;
            dashedSquare(cx - half, cy - half, half * 2.0F, HudUx.alpha(0xE6FFFFFF, alpha));
            // your portals over there
            List<PortalLink.Known> pins = new ArrayList<>(link.outside());
            if (link.catches() != null) {
                pins.add(link.catches());
            }
            for (PortalLink.Known pin : pins) {
                float px = x + (float) ((pin.pos().getX() + 0.5 - minX) / per);
                float py = y + (float) ((pin.pos().getZ() + 0.5 - minZ) / per);
                if (px < x - 6 || px > x + MAP_W + 6 || py < y - 8 || py > y + H + 8) {
                    continue;
                }
                boolean catches = pin == link.catches();
                HudUx.round(px - 5.0F, py - 7.0F, 10.0F, 14.0F, 2.0F, HudUx.alpha(catches ? GREEN : WHITE, alpha));
                HudUx.round(px - 3.5F, py - 5.5F, 7.0F, 11.0F, 1.5F, HudUx.alpha(PORTAL, alpha));
            }
            // the exit point
            HudUx.circle(cx, cy, 3.0F, HudUx.alpha(WHITE, alpha));
        } finally {
            HudUx.unclip();
        }
        String label = JelloText.t("portallinker.map", "Atlas · {0}", PortalLinker.dimensionName(shown.to()));
        if (!preview && (texture == null || this.mapEmpty)) {
            // in the label line, clear of the search square
            label = JelloText.t("portallinker.map.unseen", "{0} · not mapped yet", label);
        }
        // a dark backing keeps the label readable over snow and sand
        HudUx.round(x + 4.0F, y + H - 20.0F, HudUx.advance(HudUx.LIGHT12, label) + 8.0F, 17.0F, 3.0F, HudUx.alpha(0x99000000, alpha));
        HudUx.text(HudUx.LIGHT12, x + 8.0F, y + H - 18.0F, label, HudUx.alpha(WHITE, alpha));
    }

    private static void dashedSquare(float x, float y, float side, int color) {
        dashed(x, y, x + side, y, color);
        dashed(x + side, y, x + side, y + side, color);
        dashed(x + side, y + side, x, y + side, color);
        dashed(x, y + side, x, y, color);
    }

    private static void dashed(float x1, float y1, float x2, float y2, int color) {
        float length = (float) Math.hypot(x2 - x1, y2 - y1);
        if (length <= 0.0F) {
            return;
        }
        float dash = 4.0F;
        float step = 7.0F;
        for (float at = 0.0F; at < length; at += step) {
            float end = Math.min(length, at + dash);
            HudUx.line(x1 + (x2 - x1) * at / length, y1 + (y2 - y1) * at / length,
                    x1 + (x2 - x1) * end / length, y1 + (y2 - y1) * end / length, 1.5F, color, false);
        }
    }

    /** The map texture for the area, rebuilt when the area or the Atlas map changes (at most once a second). */
    private @Nullable Texture mapTexture(ResourceKey<Level> dimension, double minX, double minZ, double step) {
        if (!AtlasPeek.available()) {
            return null;
        }
        String key = dimension.identifier() + "@" + Math.round(minX) + "," + Math.round(minZ) + "," + step;
        long revision = AtlasPeek.revision();
        long now = System.currentTimeMillis();
        boolean stale = !key.equals(this.mapKey)
                || (revision != this.mapRevision || !this.mapComplete) && now - this.mapBuiltAt > REFRESH_MS;
        if (stale) {
            AtlasPeek.Fill fill = AtlasPeek.fill(dimension, minX, minZ, step, TEX_W, TEX_H, this.pixels);
            this.mapComplete = fill.complete();
            this.mapEmpty = fill.seen() == 0;
            BufferedImage image = new BufferedImage(TEX_W, TEX_H, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, TEX_W, TEX_H, this.pixels, 0, TEX_W);
            try {
                Texture built = BufferedImageUtil.getTexture("portal-linker-map", image, SGL.GL_NEAREST);
                if (this.map != null) {
                    this.map.release();
                }
                this.map = built;
            } catch (Exception e) {
                return this.map;
            }
            this.mapKey = key;
            this.mapRevision = revision;
            this.mapBuiltAt = now;
        }
        return this.map;
    }

    /** The board's example, for the HUD editor. */
    private static PortalLinker.Shown sample() {
        BlockPos exit = new BlockPos(808, 70, -1200);
        List<PortalLink.Known> known = List.of(new PortalLink.Known(JelloText.t("portallinker.sample.home", "Home gate"), new BlockPos(812, 71, -1197)),
                new PortalLink.Known(JelloText.t("portallinker.sample.nether", "Portal to The Nether"), new BlockPos(650, 64, -1060)),
                new PortalLink.Known(JelloText.t("portallinker.sample.nether", "Portal to The Nether"), new BlockPos(760, 66, -1330)));
        return new PortalLinker.Shown("nether", new BlockPos(101, 70, -150), Level.OVERWORLD, PortalLink.link(exit, false, known));
    }
}
