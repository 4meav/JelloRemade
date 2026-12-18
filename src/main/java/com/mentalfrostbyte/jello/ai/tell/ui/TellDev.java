package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.tell.GameTellWorld;
import com.mentalfrostbyte.jello.ai.tell.TellDevModel;
import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellKey;
import com.mentalfrostbyte.jello.ai.tell.TellSettings;
import com.mentalfrostbyte.jello.ai.tell.TellWorld;
import com.mentalfrostbyte.jello.util.vault.MemoryVault;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Tell Jello's capture harness, driven by the capture runner's {@code tell} command. Nothing here reaches a provider or
 * uses a real key:
 * <ul>
 *   <li>{@code tell fake [player…]}: Tell Jello on, with {@link TellDevModel}'s canned answers, a made-up key in
 *       memory, and the named players counted as online.</li>
 *   <li>{@code tell off}: Tell Jello off (the box says so).</li>
 *   <li>{@code tell text <words>}: the words in the box with the caret after them (board t01).</li>
 *   <li>{@code tell send <words>}: the words sent as if Enter was pressed (boards t02 and t03).</li>
 *   <li>{@code tell real}: back to the game's own Tell Jello.</li>
 * </ul>
 */
public final class TellDev {
    /** A made-up key in the right shape, so the box counts as set up. It reaches no provider. */
    private static final String DEV_KEY = "sk-ant-dev-" + "0".repeat(40);

    private TellDev() {
    }

    public static void run(Minecraft mc, String arg) {
        String[] a = arg.trim().split("\\s+", 2);
        String rest = a.length > 1 ? a[1] : "";
        switch (a[0]) {
            case "fake" -> fake(rest.isBlank() ? List.of() : List.of(rest.trim().split("\\s+")));
            case "off" -> TellJello.get().settings().setEnabled(false);
            case "on" -> TellJello.get().settings().setEnabled(true);
            case "text" -> TellBox.get().type(rest);
            case "send" -> TellBox.get().send(rest);
            case "real" -> TellJello.install(null);
            default -> {
            }
        }
    }

    private static void fake(List<String> players) {
        TellSettings settings = new TellSettings(null);
        settings.setEnabled(true);
        MemoryVault vault = new MemoryVault();
        vault.write(TellKey.TARGET, DEV_KEY);
        TellJello tell = new TellJello(settings, vault, new TellDevModel(), new DevWorld(new GameTellWorld(), players),
                JelloAi::get, Runnable::run, Minecraft.getInstance()::execute);
        TellJello.install(tell);
    }

    /** The game's world, with a few more players online (the capture world has nobody else in it). */
    private record DevWorld(TellWorld game, List<String> players) implements TellWorld {
        @Override
        public ResourceKey<Level> dimension() {
            return this.game.dimension();
        }

        @Override
        public List<Place> places() {
            return this.game.places();
        }

        @Override
        public List<String> recentPlaces() {
            return this.game.recentPlaces();
        }

        @Override
        public BlockKind blockKind(String blockId) {
            return this.game.blockKind(blockId);
        }

        @Override
        public String blockName(String blockId) {
            return this.game.blockName(blockId);
        }

        @Override
        public EntityKind entityKind(String entityId) {
            return this.game.entityKind(entityId);
        }

        @Override
        public String entityName(String entityId) {
            return this.game.entityName(entityId);
        }

        @Override
        public List<String> onlinePlayers() {
            List<String> online = new ArrayList<>(this.game.onlinePlayers());
            online.addAll(this.players);
            return online;
        }

        @Override
        public String selfName() {
            return this.game.selfName();
        }

        @Override
        public int minY() {
            return this.game.minY();
        }

        @Override
        public int maxY() {
            return this.game.maxY();
        }

        @Override
        public BlockPos feet() {
            return this.game.feet();
        }

        @Override
        public Direction facing() {
            return this.game.facing();
        }

        @Override
        public @Nullable String inventorySummary() {
            return this.game.inventorySummary();
        }
    }
}
