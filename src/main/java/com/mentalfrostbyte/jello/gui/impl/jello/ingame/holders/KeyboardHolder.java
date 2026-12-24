package com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders;

import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

public class KeyboardHolder extends Screen {
   private static String[] field6211;

   private final @Nullable Runnable back;

   public KeyboardHolder(Component var1) {
      this(var1, null);
   }

   /** {@code back}: where Esc goes (the Jello Hub's settings); null for where it always went. */
   public KeyboardHolder(Component var1, @Nullable Runnable back) {
      super(var1);
      this.back = back;
   }

   /** Runs the way back of the screen now shown in this holder's place; false when it has none. */
   public static boolean goBack() {
      SigmaScreenHost host = SigmaScreenHost.current();
      if (host == null || !(host.getHolder() instanceof KeyboardHolder holder) || holder.back == null) {
         return false;
      }

      holder.back.run();
      return true;
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }
}
