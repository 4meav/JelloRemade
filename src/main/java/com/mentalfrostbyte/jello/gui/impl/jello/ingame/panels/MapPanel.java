package com.mentalfrostbyte.jello.gui.impl.jello.ingame.panels;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.base.elements.impl.maps.MapFrame;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.TextButton;
import com.mentalfrostbyte.jello.gui.base.interfaces.Class9514;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.FilterChips;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloDraw;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.options.WaypointList;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.util.system.math.smoothing.QuadraticEasing;
import net.minecraft.core.Vec3i;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import com.mentalfrostbyte.compat.gl.GL11;

import java.util.ArrayList;
import java.util.List;

/**
 * The Maps card. Kept: 260 px list column, map on the right (background -7687425), 14 px radius, stencil
 * clip, divider, "Waypoints" at (30, 25), "Jello Maps" title, server/world subtitle.
 * W2 adds to the list column: a round "+" (add at my position) right of the label (the old map-centre coordinates keep the right end), a search field (y 58), the
 * dimension chips (y 94), and while a goto runs a 64 px status strip at the bottom (state pill, goal, ETA,
 * progress bar, Stop, Hub). The list starts at y 122 instead of 65.
 */
public class MapPanel extends Element {
   private final List<Button> field20612 = new ArrayList<Button>();
   public int field20613;
   public MapFrame field20614;
   public WaypointList waypointList;
   public int field20616;
   private final List<Class9514> field20617 = new ArrayList<Class9514>();

   // ---- W2 ----
   public static final int LIST_TOP = 122;
   public static final int STRIP = 64;
   private static final List<ResourceKey<Level>> DIMENSIONS = java.util.Arrays.asList(null, Level.OVERWORLD, Level.NETHER, Level.END);
   public TextField search;
   public FilterChips dimensionChips;
   public AddButton addButton;
   public TextButton stopButton;
   public TextButton hubButton;
   private final Animation stripAnim = new Animation(250, 200);
   /** MapsScreen wires these. */
   private List<com.mentalfrostbyte.jello.waypoint.Waypoint> synced;
   public Runnable onAddHere = () -> {
   };
   public Runnable onOpenHub = () -> {
   };

   public MapPanel(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6) {
      super(var1, var2, var3, var4, var5, var6, false);
      this.field20616 = 260;
      this.stripAnim.changeDirection(Animation.Direction.BACKWARDS);
      this.addToList(this.waypointList = new WaypointList(this, "waypointList", 0, LIST_TOP, this.field20616, this.heightA - LIST_TOP));

      this.synced = List.copyOf(W2Services.waypoints().all());
      for (com.mentalfrostbyte.jello.waypoint.Waypoint var10 : this.synced) {
         this.waypointList.addWaypoint(var10);
      }

      // Lane UX: inertial pan, smooth zoom at the cursor, vector pins with a callout card, zoom/recenter buttons, route.
      this.addToList(this.field20614 = new com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.UxMapFrame(this, "mapFrame", this.field20616, 0, this.widthA - this.field20616, this.heightA));

      this.addToList(this.addButton = new AddButton(this, "addHere", 30 + ResourceRegistry.JelloLightFont25.getWidth(JelloText.t("screens.maps.waypoints", "Waypoints")) + 12, 22));
      this.addButton.onClick((screen, button) -> this.onAddHere.run());
      this.addToList(this.search = new TextField(this, "search", 20, 58, this.field20616 - 40, 28, TextField.field20741, "", JelloText.t("screens.maps.search", "Search"), ResourceRegistry.JelloLightFont18));
      this.search.addChangeListener(field -> this.applyFilter());
      int here = Math.max(0, DIMENSIONS.indexOf(W2Services.playerDimension()));
      this.addToList(this.dimensionChips = FilterChips.small(this, "dimensions", 30, 94,
              java.util.Arrays.asList(JelloText.t("screens.maps.dim.all", "All"), JelloText.t("screens.maps.dim.overworld", "Overworld"), JelloText.t("screens.maps.dim.nether", "Nether"), JelloText.t("screens.maps.dim.end", "End")), here, index -> this.applyFilter()));
      // Hub and Stop sit on the strip's pill row (top + 10), right-aligned; the bar and the ETA line are below them.
      this.addToList(this.stopButton = new TextButton(this, "stripStop", this.field20616 - 20 - ResourceRegistry.JelloLightFont14.getWidth(JelloText.t("screens.common.stop", "Stop")),
              this.heightA - STRIP + 10, ResourceRegistry.JelloLightFont14.getWidth(JelloText.t("screens.common.stop", "Stop")), 20, new ColorHelper(ClientColors.PALE_YELLOW.getColor()), JelloText.t("screens.common.stop", "Stop"), ResourceRegistry.JelloLightFont14));
      this.stopButton.onClick((screen, button) -> W2Services.stopPathing());
      this.addToList(this.hubButton = new TextButton(this, "stripHub", this.field20616 - 20 - ResourceRegistry.JelloLightFont14.getWidth(JelloText.t("screens.common.stop", "Stop")) - 14 - ResourceRegistry.JelloLightFont14.getWidth(JelloText.t("screens.maps.hub", "Hub »")),
              this.heightA - STRIP + 10, ResourceRegistry.JelloLightFont14.getWidth(JelloText.t("screens.maps.hub", "Hub »")), 20, ColorHelper.field27961, JelloText.t("screens.maps.hub", "Hub »"), ResourceRegistry.JelloLightFont14));
      this.hubButton.onClick((screen, button) -> this.onOpenHub.run());
      this.applyFilter();
      this.setListening(false);
   }

   private void applyFilter() {
      this.waypointList.setFilter(this.search.getText(), DIMENSIONS.get(this.dimensionChips.selected()));
   }

   @Override
   public void updatePanelDimensions(int newHeight, int newWidth) {
      super.updatePanelDimensions(newHeight, newWidth);
      if (this.field20909) {
         W2Services.refreshMap();
      }

      // W2: follow outside store changes (W1's death/portal waypoints, edits from the popover). Records compare by value.
      List<com.mentalfrostbyte.jello.waypoint.Waypoint> all = W2Services.waypoints().all();
      if (!all.equals(this.synced)) {
         this.synced = List.copyOf(all);
         this.waypointList.sync(this.synced);
      }

      boolean active = W2Services.pathing().status().isActive();
      this.stripAnim.changeDirection(active ? Animation.Direction.FORWARDS : Animation.Direction.BACKWARDS);
      float strip = QuadraticEasing.easeOutQuad(this.stripAnim.calcPercent(), 0.0F, 1.0F, 1.0F);
      this.waypointList.setHeightA(this.heightA - LIST_TOP - Math.round(STRIP * strip));
      this.stopButton.setSelfVisible(active);
      this.hubButton.setSelfVisible(active);
      this.stopButton.setYA(this.heightA - Math.round(STRIP * strip) + 10);
      this.hubButton.setYA(this.heightA - Math.round(STRIP * strip) + 10);
   }

   @Override
   public void draw(float partialTicks) {
      int var4 = 14;
      RenderUtil.drawRoundedRect(
         (float)(this.xA + var4 / 2),
         (float)(this.yA + var4 / 2),
         (float)(this.widthA - var4),
         (float)(this.heightA - var4),
         20.0F,
         partialTicks * 0.9F
      );
      float var5 = 0.88F;
      if (!Client.getInstance().guiManager.getGuiBlur()) {
         var5 = 0.95F;
      }

      RenderUtil.drawRoundedRect(
         (float)this.xA,
         (float)this.yA,
         (float)this.widthA,
         (float)this.heightA,
         14.0F,
         RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), var5)
      );
      RenderUtil.drawRoundedButton(
         (float)(this.xA + this.field20616),
         (float)this.yA,
         (float)(this.widthA - this.field20616),
         (float)this.heightA,
         14.0F,
         -7687425
      );
      RenderUtil.initStencilBuffer();
      RenderUtil.drawRoundedButton(
         (float)this.xA, (float)this.yA, (float)this.widthA, (float)this.heightA, 14.0F, ClientColors.LIGHT_GREYISH_BLUE.getColor()
      );
      RenderUtil.configureStencilTest();
      GL11.glPushMatrix();
      GL11.glTranslatef((float)this.getXA(), (float)this.getYA(), 0.0F);
      this.waypointList.draw(partialTicks);
      GL11.glPopMatrix();
      GL11.glPushMatrix();
      GL11.glTranslatef((float)this.getXA(), (float)this.getYA(), 0.0F);
      this.field20614.draw(partialTicks);
      GL11.glPopMatrix();
      this.drawStatusStrip(partialTicks);
      RenderUtil.restorePreviousStencilBuffer();
      RenderUtil.drawRoundedRect2(
         (float)(this.xA + this.field20616),
         (float)(this.yA),
         1.0F,
         (float)this.heightA,
              RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.14F)
      );
      int var6 = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.6F);
      RenderUtil.drawString(ResourceRegistry.JelloLightFont25, (float)(this.xA + 30), (float)(this.yA + 25), JelloText.t("screens.maps.waypoints", "Waypoints"), var6);
      // W2: the header widgets are drawn by hand, after the stencil, like the label (the list draws itself above).
      GL11.glPushMatrix();
      GL11.glTranslatef((float)this.getXA(), (float)this.getYA(), 0.0F);
      for (CustomGuiScreen header : new CustomGuiScreen[]{this.addButton, this.search, this.dimensionChips, this.stopButton, this.hubButton}) {
         if (header.isSelfVisible()) {
            GL11.glPushMatrix();
            header.draw(partialTicks);
            GL11.glPopMatrix();
         }
      }
      GL11.glPopMatrix();
      RenderUtil.drawString(
         ResourceRegistry.JelloMediumFont40,
         (float)this.xA,
         (float)((this.parent.getHeightA() - this.heightA) / 2 - 70),
         JelloText.t("screens.maps.title", "Jello Maps"),
         ClientColors.LIGHT_GREYISH_BLUE.getColor()
      );
      String var7 = W2Services.waypoints().contextName();
      RenderUtil.drawString(
         ResourceRegistry.JelloLightFont24,
         (float)(this.xA + this.widthA - ResourceRegistry.JelloLightFont24.getWidth(var7) - 10),
         (float)((this.parent.getHeightA() - this.heightA) / 2 - 62),
         var7,
              RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.5F)
      );
   }

   /** W2: the live goto strip at the bottom of the list column (slides up with easeOutQuad). */
   private void drawStatusStrip(float partialTicks) {
      float strip = QuadraticEasing.easeOutQuad(this.stripAnim.calcPercent(), 0.0F, 1.0F, 1.0F);
      if (strip <= 0.0F) {
         return;
      }

      PathStatus status = W2Services.pathing().status();
      float top = (float) (this.yA + this.heightA) - STRIP * strip;
      RenderUtil.drawRoundedRect2((float) this.xA, top, (float) this.field20616, (float) STRIP,
              RenderUtil2.applyAlpha(RenderUtil2.shiftTowardsBlack(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.03F), partialTicks));
      JelloDraw.rule((float) this.xA, top, (float) this.field20616, partialTicks);
      int pill = JelloDraw.pill((float) (this.xA + 20), top + 10.0F, JelloDraw.stateLabel(status.state()), JelloDraw.stateColor(status.state()), partialTicks * strip);
      String goal = status.goal() == null ? "" : status.goal();
      RenderUtil.drawString(ResourceRegistry.JelloLightFont14, (float) (this.xA + 28 + pill), top + 14.0F,
              JelloDraw.fit(ResourceRegistry.JelloLightFont14, goal, this.hubButton.getXA() - 8 - 28 - pill),
              RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.7F * partialTicks));
      JelloDraw.bar((float) (this.xA + 20), top + 40.0F, (float) (this.field20616 - 40), status.progress(), JelloDraw.stateColor(status.state()), partialTicks * strip);
      JelloDraw.note((float) (this.xA + 20), top + 46.0F, JelloDraw.join(W2Services.formatEta(status.etaTicks()), W2Services.formatDistance(status.distance())), partialTicks * strip);
   }

   public final void method13043(Class9514 var1) {
      this.field20617.add(var1);
   }

   public final void method13044(int var1, int var2, Vec3i var3) {
      for (Class9514 var7 : this.field20617) {
         var7.method36764(this, var1, var2, var3);
      }
   }

   /** W2: the round "+" next to "Waypoints": a 26 px blue disc with a white cross that grows on hover. */
   public static class AddButton extends Button {
      private final Animation hover = new Animation(114, 114);

      AddButton(CustomGuiScreen parent, String name, int x, int y) {
         super(parent, name, x, y, 26, 26);
         this.hover.changeDirection(Animation.Direction.BACKWARDS);
      }

      @Override
      public void updatePanelDimensions(int newHeight, int newWidth) {
         super.updatePanelDimensions(newHeight, newWidth);
         this.hover.changeDirection(this.method13298() ? Animation.Direction.FORWARDS : Animation.Direction.BACKWARDS);
      }

      @Override
      public void draw(float partialTicks) {
         float cx = (float) (this.xA + this.widthA / 2);
         float cy = (float) (this.yA + this.heightA / 2);
         RenderUtil.drawCircle(cx, cy, 26.0F + this.hover.calcPercent() * 4.0F, RenderUtil2.applyAlpha(JelloDraw.BLUE, partialTicks));
         int white = RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), partialTicks);
         RenderUtil.drawRoundedRect2(cx - 6.0F, cy - 1.0F, 12.0F, 2.0F, white);
         RenderUtil.drawRoundedRect2(cx - 1.0F, cy - 6.0F, 2.0F, 12.0F, white);
      }
   }
}
