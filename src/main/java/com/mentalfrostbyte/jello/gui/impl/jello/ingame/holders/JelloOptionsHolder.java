package com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class JelloOptionsHolder extends Screen {
   public JelloOptionsHolder() {
      super(Component.literal("Jello Options"));
   }

   @Override
   public boolean isPauseScreen() {
      return true;
   }
}
