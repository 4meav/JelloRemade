package com.mentalfrostbyte.jello.gui.impl.jello.ingame.options;

import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloDraw;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.WaypointIconItems;
import com.mentalfrostbyte.jello.util.system.math.smoothing.QuadraticEasing;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.core.Vec3i;

/**
 * One row of the Maps list (70 px). The old row is drawn unchanged: hover tint, Light 20 name at (68, 14),
 * Light 14 coordinates at (68, 38), the three-bar drag handle, the colour disc at x 35.
 * W2 additions: the row carries the C6 waypoint; the coordinates line gains Y, the dimension and the
 * distance; the waypoint's icon sits on the disc; a selected state; and a round Goto button (Stop while this
 * waypoint is the active goal) that appears on hover, left of the handle, for one-click Goto.
 */
public class Waypoint extends Element {
   public int field21288;
   public final Animation field21289;
   public final Animation field21290;
   public String field21291;
   public Vec3i field21292;
   public int field21293;
   public int field21294;
   /** W2: the waypoint this row shows. */
   public com.mentalfrostbyte.jello.waypoint.Waypoint waypoint;
   /** W2: true while this row's waypoint is open in the edit card. */
   public boolean selected;
   /** W2: the hover Goto/Stop button. */
   public final GoButton goButton;

   public Waypoint(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6, com.mentalfrostbyte.jello.waypoint.Waypoint waypoint) {
      super(var1, var2, var3, var4, var5, var6, true);
      this.field21288 = var4;
      this.field21289 = new Animation(114, 114);
      this.field21290 = new Animation(200, 200);
      this.field21290.changeDirection(Animation.Direction.BACKWARDS);
      this.field21294 = var6;
      this.field20883 = true;
      this.setWaypoint(waypoint);
      this.addToList(this.goButton = new GoButton(this, "go", var5 - 78, var6 / 2 - 15));
   }

   /** W2: refreshes the row after an edit without rebuilding the list. */
   public void setWaypoint(com.mentalfrostbyte.jello.waypoint.Waypoint waypoint) {
      this.waypoint = waypoint;
      this.field21291 = waypoint.name();
      this.field21292 = waypoint.pos();
      this.field21293 = waypoint.color();
   }

   @Override
   public void updatePanelDimensions(int newHeight, int newWidth) {
      super.updatePanelDimensions(newHeight, newWidth);
      this.field21289.changeDirection(!this.method13216() ? Animation.Direction.BACKWARDS : Animation.Direction.FORWARDS);
      boolean var5 = this.method13216() || newHeight > this.method13271() + this.getWidthA() - 62;
      this.method13215(var5);
      if (this.field21290.getDirection() == Animation.Direction.FORWARDS) {
         this.method13215(false);
         this.setXA(Math.round((float)this.getWidthA() * QuadraticEasing.easeInQuad(this.field21290.calcPercent(), 0.0F, 1.0F, 1.0F)));
         if (this.field21290.calcPercent() == 1.0F) {
            this.callUIHandlers();
         }
      }

      this.goButton.setSelfVisible(this.method13298() && !this.method13216() || this.goButton.isActiveGoal());
   }

   public void method13608() {
      this.field21290.changeDirection(Animation.Direction.FORWARDS);
   }

   @Override
   public void draw(float partialTicks) {
      float tint = Math.max(this.field21289.calcPercent(), this.selected ? 1.0F : 0.0F);
      RenderUtil.drawRoundedRect2(
         (float)this.xA,
         (float)this.yA,
         (float)this.widthA,
         (float)this.heightA,
              RenderUtil2.applyAlpha(RenderUtil2.shiftTowardsBlack(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.03F), tint)
      );
      if (this.selected) {
         RenderUtil.drawRoundedRect2((float) this.xA, (float) (this.yA + 14), 3.0F, (float) (this.heightA - 28), JelloDraw.BLUE);
      }

      // W2: name and detail stop short of the Go button (when shown) or the drag handle.
      int textW = (this.goButton.isSelfVisible() ? this.goButton.getXA() : this.widthA - 43) - 4 - 68;
      RenderUtil.drawString(
         ResourceRegistry.JelloLightFont20,
         (float)(this.xA + 68),
         (float)(this.yA + 14),
         JelloDraw.fit(ResourceRegistry.JelloLightFont20, this.field21291, textW),
              RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.8F)
      );
      RenderUtil.drawString(
         ResourceRegistry.JelloLightFont14,
         (float)(this.xA + 68),
         (float)(this.yA + 38),
         JelloDraw.fit(ResourceRegistry.JelloLightFont14, this.detailLine(), textW),
              RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F)
      );
      int var5 = this.widthA - 43;
      float var6 = !this.method13216() ? 0.2F : 0.4F;
      RenderUtil.drawRoundedRect2(
         (float)(this.xA + var5), (float)(this.yA + 27), 20.0F, 2.0F, RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), var6)
      );
      RenderUtil.drawRoundedRect2(
         (float)(this.xA + var5), (float)(this.yA + 27 + 5), 20.0F, 2.0F, RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), var6)
      );
      RenderUtil.drawRoundedRect2(
         (float)(this.xA + var5), (float)(this.yA + 27 + 10), 20.0F, 2.0F, RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), var6)
      );
      RenderUtil.drawCircle(
         (float)(this.xA + 35),
         (float)(this.yA + this.heightA / 2),
         20.0F,
              RenderUtil2.shiftTowardsOther(this.field21293, ClientColors.DEEP_TEAL.getColor(), 0.9F)
      );
      RenderUtil.drawCircle((float)(this.xA + 35), (float)(this.yA + this.heightA / 2), 17.0F, this.field21293);
      // W2: the icon on a white disc just below-right of the colour disc, like a badge.
      RenderUtil.drawCircle((float)(this.xA + 44), (float)(this.yA + this.heightA / 2 + 9), 14.0F, ClientColors.LIGHT_GREYISH_BLUE.getColor());
      JelloDraw.item(WaypointIconItems.stack(this.waypoint.icon()), this.xA + 39, this.yA + this.heightA / 2 + 4, 10);
      RenderUtil.drawRoundedRect(
         (float)this.xA, (float)this.yA, (float)this.widthA, (float)this.heightA, 14.0F, partialTicks * 0.2F * this.field21289.calcPercent()
      );
      super.draw(partialTicks);
   }

   /** "x:120 y:64 z:-30 · 312 m", or "Nether · x:15 z:-4" for another dimension. */
   private String detailLine() {
      com.mentalfrostbyte.jello.waypoint.Waypoint wp = this.waypoint;
      String coords = W2Services.formatCoordsLabelled(wp.pos(), wp.yKnown());
      if (wp.dim() != W2Services.playerDimension()) {
         return W2Services.dimensionName(wp.dim()) + " · " + coords;
      }

      double distance = W2Services.distanceTo(wp.pos(), wp.dim(), wp.yKnown());
      return distance < 0 ? coords : coords + " · " + W2Services.formatDistance(distance);
   }

   /** Round 30 px Goto button: blue disc with the direction icon; red with the cancel icon while this waypoint is the goal. */
   public class GoButton extends Button {
      private final Animation hover = new Animation(114, 114);

      GoButton(CustomGuiScreen parent, String name, int x, int y) {
         super(parent, name, x, y, 30, 30);
         this.hover.changeDirection(Animation.Direction.BACKWARDS);
         this.setSelfVisible(false);
      }

      boolean isActiveGoal() {
         return W2Services.isActiveGoal(Waypoint.this.waypoint);
      }

      @Override
      public void updatePanelDimensions(int newHeight, int newWidth) {
         super.updatePanelDimensions(newHeight, newWidth);
         this.hover.changeDirection(this.method13298() ? Animation.Direction.FORWARDS : Animation.Direction.BACKWARDS);
      }

      @Override
      public void draw(float partialTicks) {
         boolean stop = this.isActiveGoal();
         int color = stop ? JelloDraw.RED : JelloDraw.BLUE;
         float grow = this.hover.calcPercent();
         float cx = (float) (this.xA + this.widthA / 2);
         float cy = (float) (this.yA + this.heightA / 2);
         RenderUtil.drawCircle(cx, cy, 30.0F + grow * 4.0F, RenderUtil2.applyAlpha(color, partialTicks));
         RenderUtil.drawImage(cx - 7.0F, cy - 7.0F, 14.0F, 14.0F, stop ? Resources.cancelIconPNG : Resources.directionIconPNG,
                 RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), partialTicks));
      }
   }
}
