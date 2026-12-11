package com.mentalfrostbyte.jello.gui.impl.jello.ingame;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.base.elements.impl.maps.MapFrame;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.hub.BaritoneHubScreen;
import com.mentalfrostbyte.jello.util.system.math.smoothing.EasingFunctions;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.panels.MapPanel;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.panels.others.Class774;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.panels.others.Waypoint;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.panels.WaypointPanel;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import org.newdawn.slick.opengl.Texture;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.Date;

public class MapsScreen extends Screen {
   private static final Minecraft field21033 = Minecraft.getInstance();
   private Texture field21034;
   public Date field21035;
   public MapPanel field21036;
   public boolean field21037 = false;
   public boolean field21038;
   public int field21039;
   public boolean field21040;
   public WaypointPanel field21041;
   private boolean field21042;
   private boolean field21043;

   public MapsScreen() {
      super("KeybindManager");
      this.field21035 = new Date();
      int var3 = Math.max(300, Math.min(850, Minecraft.getInstance().getWindow().getScreenWidth() - 40));
      int var4 = Math.max(200, Math.min(550, Minecraft.getInstance().getWindow().getScreenHeight() - 80));
      this.addToList(this.field21036 = new MapPanel(this, "mapView", (this.widthA - var3) / 2, (this.heightA - var4) / 2, var3, var4));
      this.field21036.field20614.method13080((var2, var3x, var4x, var5) -> this.runThisOnDimensionUpdate(new Class774(this, this, var3x, var4x, var5)));
      this.field21036.field20614.method13082(var1 -> this.method13390());
      // W2: list select opens the editor at the pin, Go runs Goto (or Stop), "+" adds at the player's position.
      this.field21036.waypointList.onSelect = this::openEditor;
      this.field21036.waypointList.onGoto = this::gotoOrStop;
      this.field21036.onAddHere = this::addHere;
      this.field21036.onOpenHub = this::openHub;
      // Lane UX: "More" on a pin's callout card opens this editor popover.
      if (this.field21036.field20614 instanceof com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.UxMapFrame ux) {
         ux.onMore = this::openEditor;
      }
      RenderUtil2.blur();
   }

   /** W2: selects a waypoint, centres the map on it (same dimension only) and opens its edit popover at the pin. */
   private void openEditor(com.mentalfrostbyte.jello.waypoint.Waypoint waypoint) {
      this.field21036.waypointList.setSelected(waypoint.id());
      this.field21036.field20614.selected = waypoint.id();
      MapFrame frame = this.field21036.field20614;
      // The pin goes near the top of the map so the 340 px editor fits under it inside the card. Lane UX's pins carry
      // their name under the tip, so the editor hangs below that label: the pin rises 14 px and the editor drops 6,
      // which still fits a 854x480 window.
      int label = frame instanceof com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.UxMapFrame ? 20 : 0;
      int tipFromTop = 70 - label * 7 / 10;
      int[] tip = waypoint.dim().equals(W2Services.playerDimension())
              ? frame.focus(waypoint.pos().getX(), waypoint.pos().getZ(), tipFromTop)
              : new int[]{frame.getWidthA() / 2, tipFromTop};
      int anchorX = this.field21036.getXA() + frame.getXA() + tip[0];
      int anchorY = this.field21036.getYA() + frame.getYA() + tip[1] + label;
      this.runThisOnDimensionUpdate(() -> {
         this.closePopover();
         WaypointPanel editor = new WaypointPanel(this, "popover", anchorX, anchorY, waypoint);
         editor.onOpenHub = this::openHub;
         editor.onDeleted = () -> {
            this.clearSelection();
            this.method13390();
         };
         this.addToList(this.field21041 = editor);
      });
   }

   private void gotoOrStop(com.mentalfrostbyte.jello.waypoint.Waypoint waypoint) {
      String failure = W2Services.gotoOrStop(waypoint);
      if (failure != null) {
         // The reason shows in the waypoint's editor, where the user can fix it (coordinates, dimension).
         this.openEditor(waypoint);
         this.runThisOnDimensionUpdate(() -> {
            if (this.field21041 != null) {
               this.field21041.showError(failure);
            }
         });
      }
   }

   private void addHere() {
      if (!W2Services.inWorld()) {
         return;
      }

      BlockPos pos = W2Services.playerPos();
      int anchorX = this.field21036.getXA() + this.field21036.addButton.getXA() + this.field21036.addButton.getWidthA() / 2;
      int anchorY = this.field21036.getYA() + this.field21036.addButton.getYA() + this.field21036.addButton.getHeightA();
      this.runThisOnDimensionUpdate(() -> {
         this.closePopover();
         this.addToList(this.field21041 = new WaypointPanel(this, "popover", anchorX, anchorY, pos, true, W2Services.playerDimension()));
         this.method13389(this.field21041);
      });
   }

   private void openHub() {
      RenderUtil2.resetShaders();
      Client.getInstance().guiManager.handleScreen(new BaritoneHubScreen());
   }

   private void closePopover() {
      if (this.field21041 != null) {
         this.removeChildren(this.field21041);
         this.field21041 = null;
      }
   }

   private void clearSelection() {
      this.field21036.waypointList.setSelected(null);
      this.field21036.field20614.selected = null;
   }

   private void method13389(WaypointPanel var1) {
      var1.method13131((var1x, created) -> {
         W2Services.waypoints().add(created);
         this.field21036.waypointList.sync(W2Services.waypoints().all());
         this.field21036.waypointList.setSelected(created.id());
         this.field21036.field20614.selected = created.id();
         this.method13390();
      });
   }

   private void method13390() {
      MapsScreen var3 = this;

      for (CustomGuiScreen var5 : this.getChildren()) {
         if (var5 instanceof WaypointPanel var6) {
			 this.runThisOnDimensionUpdate(new Waypoint(this, var3, var5));
         }
      }
   }

   @Override
   public void updatePanelDimensions(int newHeight, int newWidth) {
      super.updatePanelDimensions(newHeight, newWidth);
      this.setListening(false);
   }

   @Override
   public int getFPS() {
      return 60;
   }

   @Override
   public void keyPressed(int keyCode) {
      super.keyPressed(keyCode);
      if (keyCode == 256) {
         RenderUtil2.resetShaders();
         field21033.gui.setScreen(null);
      }
   }

   @Override
   public void draw(float partialTicks) {
      partialTicks = (float)Math.min(200L, new Date().getTime() - this.field21035.getTime()) / 200.0F;
      float var4 = EasingFunctions.easeOutBack(partialTicks, 0.0F, 1.0F, 1.0F);
      this.method13279(0.8F + var4 * 0.2F, 0.8F + var4 * 0.2F);
      float var5 = 0.25F * partialTicks;
      RenderUtil.drawRoundedRect(
         (float)this.xA,
         (float)this.yA,
         (float)(this.xA + this.widthA),
         (float)(this.yA + this.heightA),
              RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), var5)
      );
      super.method13224();
      super.draw(partialTicks);
   }

   // $VF: synthetic method
   public static void method13394(MapsScreen var0, WaypointPanel var1) {
      var0.method13389(var1);
   }
}
