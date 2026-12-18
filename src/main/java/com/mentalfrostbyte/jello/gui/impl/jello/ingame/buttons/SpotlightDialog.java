package com.mentalfrostbyte.jello.gui.impl.jello.ingame.buttons;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.client.render.Resources;

/**
 * The Spotlight bar: the 1.16 bar's search icon and "Search..." field on a rounder, frosted white body (radius 22 instead
 * of 10). Its shadow, the results, Return and the rest live in {@code SpotlightScreen}, which draws the shadow under the
 * bar and the results card together; the bar only draws its body, the field and the ghost completion it is given.
 * {@code draw}'s alpha fades all of it (the Spotlight's open and close).
 */
public class SpotlightDialog extends Element {
   /** Corner radius of the bar and the results card (60 high at 1080p). */
   public static final float RADIUS = 22.0F;
   /** The frosted white of the bar and the card. */
   public static final int SURFACE = ClientColors.LIGHT_GREYISH_BLUE.getColor();
   public static final float SURFACE_ALPHA = 0.97F;

   public TextField query;
   /** The grey completion drawn under the typed text ("KillAura - Enabled"), or null. Set by the Spotlight. */
   public String ghost;

   public SpotlightDialog(CustomGuiScreen screen, String iconName, int var3, int var4, int width, int height, boolean var7) {
      super(screen, iconName, var3, var4, width, height, var7);
      this.addToList(this.query = new TextField(this, "search", 50, 0, width - 60, height - 2, TextField.field20741, "", JelloText.t("screens.common.search", "Search...")));
      this.query.setRoundedThingy(false);
   }

   @Override
   public void draw(float partialTicks) {
      this.query.setFocused(true);
      // one anti-aliased polygon: it follows the Spotlight's open scale, which RenderUtil's point-drawn corners do not
      UxRender.round((float)this.xA, (float)this.yA, (float)this.widthA, (float)this.heightA, RADIUS, RenderUtil2.applyAlpha(SURFACE, SURFACE_ALPHA * partialTicks));
      RenderUtil.drawImage(
         (float)(this.xA + 20),
         (float)(this.yA + 20),
         20.0F,
         20.0F,
         Resources.searchPNG,
         RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.3F * partialTicks)
      );
      if (this.ghost != null && !this.ghost.isEmpty()) {
         RenderUtil.drawString(
            this.query.getFont(),
            (float)(this.xA + 54),
            (float)(this.yA + 14),
            this.ghost,
            RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.25F * partialTicks)
         );
      }

      super.draw(partialTicks);
   }
}
