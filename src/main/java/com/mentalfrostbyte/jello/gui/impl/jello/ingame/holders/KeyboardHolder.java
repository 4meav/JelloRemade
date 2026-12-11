package com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class KeyboardHolder extends Screen {
   private static String[] field6211;

   public KeyboardHolder(Component var1) {
      super(var1);
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }
}
