package com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class SpotlightHolder extends Screen {
   private static String[] field4620;

   public SpotlightHolder(Component var1) {
      super(var1);
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }
}
