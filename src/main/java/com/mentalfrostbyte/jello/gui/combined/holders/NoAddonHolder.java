package com.mentalfrostbyte.jello.gui.combined.holders;

import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.TitleScreen;

/** The vanilla title screen used in NOADDONS mode, with Jello's corner label. */
public class NoAddonHolder extends TitleScreen {
   @Override
   public void extractRenderState(GuiGraphicsExtractor graphics) {
       int var2 = graphics.mouseX(); int var3 = graphics.mouseY(); float delta = graphics.partialTicks();
      super.extractRenderState(graphics);
      graphics.text(this.font, "No Addons - JELLO", 87, this.height - 10, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.4F));
      // PORT: the old GL11 push/translate/scale wrapped a vanilla drawString, so it moves to the
      // vanilla pose stack.
      graphics.pose().pushMatrix();
      graphics.pose().translate(88.0F, (float)(this.height - 10));
      graphics.pose().scale(0.5F, 0.5F);
      graphics.pose().translate(-88.0F, (float)(-(this.height - 10)));
      graphics.text(this.font, "PROD", 280, this.height - 10, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.4F));
      graphics.pose().popMatrix();
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }
}
