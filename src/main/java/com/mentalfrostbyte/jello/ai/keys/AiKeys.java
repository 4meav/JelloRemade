package com.mentalfrostbyte.jello.ai.keys;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.render.AiHudWords;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubUse;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLookPrefs;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiPlaces;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Jello AI's keys (board 14), Minecraft key binds in the "Jello AI" category, all rebindable: J opens the Hub, H shows
 * the path to what the player looks at (H again goes), Alt H sets up mining for that block, N pauses or resumes, Alt N
 * stops; "Show the path in the world" and "Next job" start unbound. The Alt keys share a key with their plain partner,
 * so neither shows the other as a clash in Controls.
 */
public final class AiKeys {
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("sigma", "jello_ai"));
    public static final Key HUB = new Key("hub", InputConstants.KEY_J, false);
    public static final Key GO = new Key("go", InputConstants.KEY_H, false);
    public static final Key MINE = new Key("mine", InputConstants.KEY_H, true);
    public static final Key PAUSE = new Key("pause", InputConstants.KEY_N, false);
    public static final Key STOP = new Key("stop", InputConstants.KEY_N, true);
    public static final Key PATH = new Key("path", InputConstants.UNKNOWN.getValue(), false);
    public static final Key NEXT = new Key("next", InputConstants.UNKNOWN.getValue(), false);
    private static final List<Key> ALL = List.of(HUB, GO, MINE, PAUSE, STOP, PATH, NEXT);
    /** How far "what I look at" reaches, in blocks. */
    private static final double REACH = 384.0;

    private static boolean registered;
    private static boolean moved;

    /** A Jello AI key; {@code alt}: it needs Alt held, and its plain partner on the same key does not. */
    public static final class Key extends KeyMapping {
        private final boolean alt;

        Key(String name, int key, boolean alt) {
            super("key.sigma.ai." + name, InputConstants.Type.KEYBOARD, key, CATEGORY);
            this.alt = alt;
        }

        public boolean alt() {
            return this.alt;
        }

        /** The key without Alt ("H"); empty when unbound. */
        public String keyName() {
            return this.isUnbound() ? "" : super.getTranslatedKeyMessage().getString();
        }

        /** As the keycaps read it: "Alt H", "J", or empty when unbound. */
        public String text() {
            String key = this.keyName();
            return key.isEmpty() || !this.alt ? key : "Alt " + key;
        }

        @Override
        public Component getTranslatedKeyMessage() {
            Component key = super.getTranslatedKeyMessage();
            return this.alt && !this.isUnbound() ? Component.literal("Alt + ").append(key) : key;
        }

        /** Mine (Alt H) and Go (H) on one key are not a clash: Alt tells them apart. */
        @Override
        public boolean same(KeyMapping other) {
            if (other instanceof Key key && key.alt != this.alt) {
                return false;
            }

            return super.same(other);
        }
    }

    private AiKeys() {
    }

    /** Before the game options load (they read the binds): from {@code MinecraftAiKeysMixin}. */
    public static void register() {
        if (registered) {
            return;
        }

        registered = true;
        for (Key key : ALL) {
            KeyMappingHelper.registerKeyMapping(key);
        }

        ClientTickEvents.END_CLIENT_TICK.register(AiKeys::tick);
    }

    /** Presses since the last tick; vanilla counts them only while no screen is open. */
    private static void tick(Minecraft mc) {
        if (!moved) {
            moved = true;
            moveOldKeys(mc);
        }

        boolean alt = mc.hasAltDown();
        while (HUB.consumeClick()) {
            JelloHub.go(HubPage.HOME);
        }

        boolean mine = false;
        while (MINE.consumeClick()) {
            mine |= alt;
        }

        boolean go = false;
        while (GO.consumeClick()) {
            go |= !(alt && shareKey(GO, MINE));
        }

        if (mine) {
            mineLookedAt(mc);
        } else if (go) {
            goLookedAt(mc);
        }

        boolean stop = false;
        while (STOP.consumeClick()) {
            stop |= alt;
        }

        boolean pause = false;
        while (PAUSE.consumeClick()) {
            pause |= !(alt && shareKey(PAUSE, STOP));
        }

        JelloAi ai = JelloAi.get();
        if (stop) {
            ai.stop();
        } else if (pause && AiHudWords.wantsBlocks(ai.status())) {
            ai.choose(AiChoice.RESUME);
        } else if (pause && ai.status().active()) {
            ai.togglePause();
        }

        while (PATH.consumeClick()) {
            ai.settings().setShowPath(!ai.settings().showPath());
            AiActions.toast(ai.settings().showPath() ? AiWords.t("ai.keys.path_on", "Path shown in the world")
                    : AiWords.t("ai.keys.path_off", "Path hidden in the world"), null);
        }

        while (NEXT.consumeClick()) {
            if (!ai.queue().isEmpty()) {
                ai.skipToNext();
            }
        }
    }

    /** Once: who still has the keys of before the Hub took J (Y for the Hub, J for Friends) gets them the new way round. */
    private static void moveOldKeys(Minecraft mc) {
        if (!HubUse.first("keys.j")) {
            return;
        }

        KeyMapping friends = NetworkEntry.friendsMapping();
        if (oldKeys(HUB.saveString(), friends.saveString())) {
            HUB.setKey(HUB.getDefaultKey());
            friends.setKey(friends.getDefaultKey());
            KeyMapping.resetMapping();
            mc.options.save();
        }
    }

    /** Both keys as they came; with either one changed the player chose their own, and they stay. */
    static boolean oldKeys(String hub, String friends) {
        return "key.keyboard.y".equals(hub) && "key.keyboard.j".equals(friends);
    }

    private static boolean shareKey(Key a, Key b) {
        return !a.isUnbound() && a.keyName().equals(b.keyName());
    }

    // ------------------------------------------------------------------------------------------------ what I look at

    /** H: the path to the block looked at, shown first; H again while it shows goes. */
    private static void goLookedAt(Minecraft mc) {
        JelloAi ai = JelloAi.get();
        JobSpec previewed = ai.previewSpec();
        if (previewed instanceof JobSpec.GoTo && ai.previewRoute().state() != RouteView.State.NONE) {
            AiActions.handle(ai::goPreview);
            return;
        }

        BlockPos block = lookedAt(mc);
        if (block == null || mc.level == null) {
            AiActions.toast(AiWords.t("ai.keys.look_first", "Look at a block first"),
                    AiWords.t("ai.keys.look_first_body", "Jello AI goes to the block in the middle of the screen."));
            return;
        }

        BlockPos stand = block.above();
        JobSpec.GoTo spec = new JobSpec.GoTo(stand, mc.level.dimension(), true, label(stand), JobSpec.Precision.NEAR, 1, false, false);
        if (AiLookPrefs.previewFirst()) {
            ai.preview(spec);
        } else {
            AiActions.run(spec, false);
        }
    }

    /** Alt H: the Mine screen set up for the kind of block looked at. */
    private static void mineLookedAt(Minecraft mc) {
        BlockPos block = lookedAt(mc);
        if (block == null || mc.level == null) {
            AiActions.toast(AiWords.t("ai.keys.look_first", "Look at a block first"),
                    AiWords.t("ai.keys.mine_look_body", "Jello AI sets up mining for the block in the middle of the screen."));
            return;
        }

        AiScreens.mineBlock(BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(block).getBlock()).toString());
    }

    private static @Nullable BlockPos lookedAt(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            return null;
        }

        HitResult hit = mc.player.pick(REACH, 1.0F, false);
        return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK ? block.getBlockPos() : null;
    }

    /** A place's name when the spot is at one, else its coordinates. */
    private static String label(BlockPos pos) {
        for (AiPlaces.Place place : AiPlaces.all()) {
            if (place.pos().distSqr(pos) < 36) {
                return place.name();
            }
        }

        return AiWords.coords(pos);
    }
}
