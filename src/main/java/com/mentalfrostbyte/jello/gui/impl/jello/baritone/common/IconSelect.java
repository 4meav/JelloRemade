package com.mentalfrostbyte.jello.gui.impl.jello.baritone.common;

import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.system.math.smoothing.EasingFunctions;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;

/**
 * Icon row for the waypoint card, laid out exactly like BadgeSelect (25 px pitch, 18 px cells, starting at
 * x 25) so the two rows line up. The selected cell gets BadgeSelect's halo: two faint DEEP_TEAL rings and a
 * white disc that pops with easeInOutCustomBack, then the item icon at 16 px on top.
 */
public class IconSelect extends Element {
    public String selected;

    public IconSelect(CustomGuiScreen parent, String name, int x, int y, String initial) {
        super(parent, name, x, y, 200, 18, ColorHelper.field27961, false);
        this.selected = initial == null ? WaypointIcons.PIN : initial;
        int offset = 0;
        for (String icon : WaypointIcons.ALL) {
            offset += 25;
            Cell cell = new Cell(this, "icon" + icon, offset, 0, icon);
            this.addToList(cell);
            if (icon.equals(this.selected)) {
                cell.selected = true;
            }

            cell.onClick((screen, button) -> {
                for (CustomGuiScreen other : this.getChildren()) {
                    if (other instanceof Cell c) {
                        c.selected = false;
                        c.anim.changeDirection(Animation.Direction.BACKWARDS);
                    }
                }

                cell.selected = true;
                cell.anim.changeDirection(Animation.Direction.FORWARDS);
                this.selected = cell.icon;
                this.callUIHandlers();
            });
        }
    }

    private static class Cell extends Button {
        final String icon;
        final Animation anim = new Animation(250, 250);
        boolean selected;

        Cell(CustomGuiScreen parent, String name, int x, int y, String icon) {
            super(parent, name, x, y, 18, 18);
            this.icon = icon;
            this.anim.changeDirection(Animation.Direction.BACKWARDS);
        }

        @Override
        public void draw(float partialTicks) {
            if (this.selected && partialTicks == 1.0F) {
                this.anim.changeDirection(Animation.Direction.FORWARDS);
            }

            float cx = (float) (this.xA + this.widthA / 2);
            float cy = (float) (this.yA + this.heightA / 2);
            int pop = (int) (EasingFunctions.easeInOutCustomBack(this.anim.calcPercent(), 0.0F, 1.0F, 1.0F, 7.0F) * 3.0F);
            RenderUtil.drawCircle(cx, cy, 25.0F, RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.025F * partialTicks * this.anim.calcPercent()));
            RenderUtil.drawCircle(cx, cy, 23.0F, RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.05F * partialTicks * this.anim.calcPercent()));
            RenderUtil.drawCircle(cx, cy, (float) (18 + pop), RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), partialTicks * this.anim.calcPercent()));
            JelloDraw.item(WaypointIconItems.stack(this.icon), (int) cx - 9, (int) cy - 9, 18);
        }
    }
}
