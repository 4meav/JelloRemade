package com.mentalfrostbyte.jello.gui.impl.jello.mainmenu.changelog;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mentalfrostbyte.jello.gui.impl.jello.mainmenu.ChangelogScreen;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Change;

public class Class576 implements Runnable {
   public final JsonArray field2812;
   public final ChangelogScreen field2813;

   public Class576(ChangelogScreen var1, JsonArray var2) {
      this.field2813 = var1;
      this.field2812 = var2;
   }

   @Override
   public void run() {
      int var3 = 75;

      try {
         for (int var4 = 0; var4 < this.field2812.size(); var4++) {
            JsonObject var5 = this.field2812.get(var4).getAsJsonObject();
            Change var6;
            // PORT: upstream opened var5's "url" in the browser here, for every entry, while the screen loaded.
            // No built-in entry has a url and nothing should open a browser unasked, so that call is dropped.

            this.field2813.scrollPanel.getButton().showAlert(var6 = new Change(this.field2813.scrollPanel, "changelog" + var4, var5));
            var6.setYA(var3);
            var3 += var6.getHeightA();
         }
      } catch (JsonParseException e) {
         throw new RuntimeException(e);
      }
   }
}
