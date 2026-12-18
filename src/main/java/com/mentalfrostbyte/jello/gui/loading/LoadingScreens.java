package com.mentalfrostbyte.jello.gui.loading;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.compat.via.TargetVersion;
import com.mentalfrostbyte.jello.compat.via.VersionRange;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.gui.combined.impl.ModeStart;
import com.mentalfrostbyte.jello.gui.loading.LoadingLook.Button;
import com.mentalfrostbyte.jello.gui.loading.LoadingLook.Chip;
import com.mentalfrostbyte.jello.gui.loading.LoadingLook.Dots;
import com.mentalfrostbyte.jello.gui.loading.LoadingLook.Palette;
import com.mentalfrostbyte.jello.gui.loading.LoadingLook.Place;
import com.mentalfrostbyte.jello.gui.loading.LoadingLook.Run;
import com.mentalfrostbyte.jello.gui.loading.LoadingLook.Status;
import com.mentalfrostbyte.jello.gui.loading.LoadingLook.View;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.misc.AutoReconnect;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.mixin.b5splash.ConfirmScreenAccessor;
import com.mentalfrostbyte.mixin.b5splash.ConnectScreenAccessor;
import com.mentalfrostbyte.mixin.b5splash.LevelLoadTrackerAccessor;
import com.mentalfrostbyte.mixin.b5splash.LevelLoadingScreenAccessor;
import com.mentalfrostbyte.mixin.b5splash.PackConfirmScreenAccessor;
import com.mentalfrostbyte.mixin.b5splash.ProgressScreenAccessor;
import com.mentalfrostbyte.mixin.gui.LoadingOverlayAccessor;
import com.mentalfrostbyte.mixin.misc.DisconnectedScreenAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.progress.ChunkLoadStatusView;
import net.minecraft.server.level.progress.LevelLoadListener;
import net.minecraft.util.Util;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.storage.LevelSummary;
import net.minecraft.world.level.storage.WorldData;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Jello's loading screens (lane b5-splash, boards L1–L6, approved as drawn): the vanilla screens keep their logic,
 * threads and buttons; only their drawing is replaced by {@link LoadingLook}'s layout, fed with what each screen and
 * {@link LoadingFacts} know. Drawn in Jello and Jello Legit; the other modes keep vanilla's screens.
 *
 * <ul>
 *   <li>L1 Connecting ({@code ConnectScreen}), and its Terrain step ({@code LevelLoadingScreen} after a server login)</li>
 *   <li>L2a the server's resource pack question, L2b its download (on the connecting screen)</li>
 *   <li>L3 a singleplayer world loading, L4 a dimension change ({@code LevelLoadingScreen})</li>
 *   <li>L5a saving a world ({@code GenericMessageScreen} "Saving world"), L5b leaving a server (the blank
 *   {@code ProgressScreen})</li>
 *   <li>L6 {@code DisconnectedScreen}</li>
 * </ul>
 */
public final class LoadingScreens {
    private static final int ESCAPE = 256;
    private static final int DOTS = 441;
    /** Every chunk offset out to 32, nearest first: a screen's dots take the first ones inside its radius. */
    private static final int[][] OFFSETS = offsets(32);

    private static @Nullable Screen screen;
    private static Dots dots = new Dots(DOTS);
    private static int[][] order = take(10);
    private static int step = -1;
    private static long stepSince;
    private static int ready;
    private static long countdownStart;
    private static @Nullable Path lastPlayedFor;
    private static long lastPlayed;
    private static @Nullable Overlay applying;

    private LoadingScreens() {
    }

    // ------------------------------------------------------------------------------------------------ hooks

    /** Draws {@code screen} in the loading layout; false leaves it to vanilla (another mode, or not one of ours). */
    public static boolean draw(Screen target, GuiGraphicsExtractor graphics) {
        if (!enabled()) {
            return false;
        }
        View view = view(target);
        return view != null && LoadingLook.draw(graphics, view);
    }

    /** Esc where the boards say it does something; true when it was used. */
    public static boolean keyPressed(Screen target, KeyEvent event) {
        if (!enabled() || event.key() != ESCAPE) {
            return false;
        }
        if (target instanceof ConnectScreen connect) {
            AbstractButton cancel = firstButton(connect);
            if (LoadingSwitches.ESC_CANCELS_CONNECTING && cancel != null) {
                cancel.onPress(event);
                return true;
            }
            return false;
        }
        if (packQuestion(target)) {
            return leave(target, event);
        }
        if (target instanceof DisconnectedScreen disconnected) {
            AbstractButton back = disconnectedButtons(disconnected).back;
            if (back != null && back.active) {
                back.onPress(event);
                return true;
            }
        }
        return false;
    }

    /** True while the joining screen is up in a Jello mode: it shows the pack download, so the toast stays away. */
    public static boolean joining() {
        return enabled() && Minecraft.getInstance().gui.screen() instanceof ConnectScreen;
    }

    /** The server's resource pack question while joining (L2a), drawn by us. */
    public static boolean packQuestion(Screen target) {
        return target instanceof PackConfirmScreenAccessor pack && pack.b5splash$parentScreen() instanceof ConnectScreen;
    }

    /** The optional pack question's Leave: the connecting screen's own Cancel, which aborts the join. */
    public static boolean leave(Screen target, InputWithModifiers input) {
        if (target instanceof PackConfirmScreenAccessor pack && pack.b5splash$parentScreen() instanceof ConnectScreen connect) {
            AbstractButton cancel = firstButton(connect);
            if (cancel != null) {
                cancel.onPress(input);
                return true;
            }
        }
        return false;
    }

    /** True when the pack question needs our Leave (an optional pack; a required one has vanilla's Disconnect). */
    public static boolean wantsLeave(Screen target) {
        return enabled() && packQuestion(target) && !required((ConfirmScreenAccessor) target);
    }

    /**
     * U5-2, switched off: a server pack's reload keeps its vanilla overlay (not the start-up splash) and the joining
     * screen draws "Applying the resource pack" in its bar instead. Called by {@code GuiManager} for every overlay.
     */
    public static boolean applyInBar(Overlay overlay) {
        if (!LoadingSwitches.PACK_APPLY_IN_BAR || !(overlay instanceof LoadingOverlay) || !LoadingFacts.takeServerPackReload()
                || !joining()) {
            return false;
        }
        applying = overlay;
        return true;
    }

    /** The reload overlay of {@link #applyInBar}: the game draws only the overlay, so it draws the joining screen. */
    public static boolean drawUnder(Overlay overlay, GuiGraphicsExtractor graphics) {
        Screen current = Minecraft.getInstance().gui.screen();
        if (overlay != applying || current == null) {
            return false;
        }
        current.extractRenderStateWithTooltipAndSubtitles(graphics);
        return true;
    }

    private static boolean enabled() {
        ClientMode mode = Client.getInstance().clientMode;
        return mode != null && mode.isJello();
    }

    // ------------------------------------------------------------------------------------------------ dispatch

    private static @Nullable View view(Screen target) {
        if (target != screen) {
            screen = target;
            dots = new Dots(DOTS);
            order = take(10);
            step = -1;
            ready = 0;
            countdownStart = 0L;
        }
        if (target instanceof ConnectScreen connect) {
            return connecting(connect);
        }
        if (packQuestion(target)) {
            return packQuestion((PackConfirmScreenAccessor) target);
        }
        if (target instanceof LevelLoadingScreen level) {
            return level(level);
        }
        LoadingFacts.Leaving leaving = LoadingFacts.leaving();
        if (target instanceof GenericMessageScreen && key(target.getTitle()).equals("menu.savingLevel") && leaving != null
                && leaving.singleplayer()) {
            return saving(leaving);
        }
        if (target instanceof ProgressScreen progress && ((ProgressScreenAccessor) progress).b5splash$header() == null
                && leaving != null && !leaving.singleplayer()) {
            return leavingServer(leaving);
        }
        if (target instanceof DisconnectedScreen disconnected) {
            return disconnected(disconnected);
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ L1, L2: joining

    private static String[] steps() {
        String fifth = LoadingFacts.packSeen() ? JelloText.t("loading.step.pack", "Resource pack")
                : JelloText.t("loading.step.joining", "Joining");
        return new String[]{
                JelloText.t("loading.step.resolving", "Resolving"),
                JelloText.t("loading.step.connecting", "Connecting"),
                JelloText.t("loading.step.login", "Logging in"),
                JelloText.t("loading.step.encryption", "Encryption"),
                fifth,
                JelloText.t("loading.step.terrain", "Terrain")};
    }

    private static String stepOf(int index) {
        return JelloText.t("loading.step.of", "Step {0} of {1}", index + 1, 6);
    }

    /** How far the current step looks done: steps without progress of their own ease towards 85 %. */
    private static float eased(int index) {
        long now = Util.getMillis();
        if (index != step) {
            step = index;
            stepSince = now;
        }
        return 0.85F * (1.0F - (float) Math.exp(-(now - stepSince) / 1500.0));
    }

    private static View joiningBase(@Nullable ServerData data) {
        View view = new View();
        view.eyebrow = JelloText.t("loading.eyebrow.joining", "JOINING");
        view.title = data != null && !data.name.isBlank() ? data.name : JelloText.t("loading.server", "Server");
        view.icon = LoadingArt.server(data != null ? data.getIconBytes() : null, false);
        view.sub = motd(data);
        view.chips = serverChips(data);
        view.quiet = rulesLine(data);
        view.dots = dots;
        return view;
    }

    private static View connecting(ConnectScreen connect) {
        ServerData data = LoadingFacts.server();
        View view = joiningBase(data);
        Component status = ((ConnectScreenAccessor) connect).b5splash$status();
        String key = key(status);
        int index;
        String left;
        switch (key) {
            case "connect.authorizing" -> {
                index = 2;
                left = JelloText.t("loading.connect.login", "Logging in");
            }
            case "connect.encrypting" -> {
                index = 3;
                left = JelloText.t("loading.connect.encryption", "Securing the connection");
            }
            case "connect.joining" -> {
                index = 4;
                left = JelloText.t("loading.connect.joining", "Joining the world");
            }
            case "connect.negotiating" -> {
                index = Math.max(step, 2);
                left = status.getString();
            }
            case "connect.transferring" -> {
                index = 1;
                left = status.getString();
            }
            default -> {
                boolean resolved = LoadingFacts.isResolved();
                index = resolved ? 1 : 0;
                String via = LoadingProxy.via();
                left = !resolved ? JelloText.t("loading.connect.resolving", "Looking up the server")
                        : via != null ? JelloText.t("loading.proxy.connecting", "Connecting through {0}", via)
                        : JelloText.t("loading.connect.connecting", "Connecting to the server");
            }
        }

        float fill = eased(index);
        String right = stepOf(index);
        LoadingFacts.Pack pack = LoadingFacts.pack();
        if (applying != null && Minecraft.getInstance().gui.overlay() == applying) {
            index = 4;
            left = JelloText.t("loading.pack.applying", "Applying the resource pack");
            fill = ((LoadingOverlayAccessor) applying).sigma$getReload().getActualProgress();
            right = stepOf(index);
        } else if (pack == LoadingFacts.Pack.REQUESTING || pack == LoadingFacts.Pack.DOWNLOADING) {
            index = 4;
            left = JelloText.t("loading.pack.downloading", "Downloading the resource pack");
            long bytes = LoadingFacts.packBytes();
            long total = LoadingFacts.packTotal();
            if (total > 0L) {
                fill = Math.min(1.0F, (float) bytes / total);
                right = JelloText.t("loading.pack.size", "{0} of {1} MB · {2}%", mb(bytes), mb(total), Math.round(fill * 100.0F));
            } else {
                fill = eased(index);
                right = JelloText.t("loading.pack.sofar", "{0} MB so far", mb(bytes));
            }
        }
        view.status = Status.steps(steps(), index, fill, left, right);

        AbstractButton cancel = firstButton(connect);
        if (cancel != null) {
            view.buttons.add(new Button(cancel, JelloText.t("loading.cancel", "Cancel"), false));
        }
        if (LoadingSwitches.ESC_CANCELS_CONNECTING) {
            view.esc = JelloText.t("loading.esc.cancel", "Esc to cancel");
        }
        dots.fraction(0.0F, false);
        return view;
    }

    private static View packQuestion(PackConfirmScreenAccessor pack) {
        ServerData data = LoadingFacts.server();
        LoadingFacts.packAsked();
        ConfirmScreenAccessor confirm = (ConfirmScreenAccessor) pack;
        View view = joiningBase(data);
        String name = data != null && !data.name.isBlank() ? data.name : JelloText.t("loading.server", "Server");
        view.title = JelloText.t("loading.pack.title", "{0} has a resource pack", name);
        Component prompt = serverPrompt(confirm.b5splash$message());
        view.sub = new ArrayList<>();
        if (prompt != null && !prompt.getString().isBlank()) {
            List<List<Run>> lines = runs(prompt, 0);
            if (!lines.isEmpty()) {
                List<Run> first = new ArrayList<>(lines.getFirst());
                first.addFirst(Run.plain("“"));
                first.add(Run.plain("”"));
                view.sub.add(first);
            }
        }
        boolean required = required(confirm);
        view.status = Status.steps(steps(), 4, 0.0F, JelloText.t("loading.pack.waiting", "Waiting for you"), stepOf(4));
        int count = pack.b5splash$requests().size();
        view.chips = new ArrayList<>(List.of(
                Chip.of(Run.plain(required ? JelloText.t("loading.pack.required", "Required")
                        : JelloText.t("loading.pack.optional", "Optional"))),
                Chip.of(Run.bold(Integer.toString(count)), Run.plain(count == 1 ? JelloText.t("loading.pack.one", " pack")
                        : JelloText.t("loading.pack.many", " packs"))),
                Chip.of(Run.plain(JelloText.t("loading.pack.unknownsize", "Size known once it starts"))),
                Chip.of(Run.plain(JelloText.t("loading.pack.kept", "Kept for your next visit")))));

        if (confirm.b5splash$yesButton() != null) {
            view.buttons.add(new Button(confirm.b5splash$yesButton(), JelloText.t("loading.pack.yes", "Download and join"), true));
        }
        if (!required && confirm.b5splash$noButton() != null) {
            view.buttons.add(new Button(confirm.b5splash$noButton(), JelloText.t("loading.pack.no", "Join without it"), false));
        }
        AbstractButton leave = required ? confirm.b5splash$noButton() : leaveButton((Screen) pack);
        if (leave != null) {
            view.buttons.add(new Button(leave, JelloText.t("loading.pack.leave", "Leave"), false));
        }
        view.esc = JelloText.t("loading.esc.leave", "Esc to leave");
        dots.fraction(0.0F, false);
        return view;
    }

    private static boolean required(ConfirmScreenAccessor confirm) {
        return confirm.b5splash$noButtonComponent() == CommonComponents.GUI_DISCONNECT;
    }

    /** The prompt the server sent, the second argument of vanilla's "line 2, then the server's text" message. */
    private static @Nullable Component serverPrompt(Component message) {
        if (message.getContents() instanceof TranslatableContents translatable
                && translatable.getKey().equals("multiplayer.texturePrompt.serverPrompt") && translatable.getArgs().length > 1
                && translatable.getArgs()[1] instanceof Component prompt) {
            return prompt;
        }
        return null;
    }

    /** The Leave button we add to an optional pack question ({@code b5splash.LoadingConfirmScreenMixin}). */
    private static @Nullable AbstractButton leaveButton(Screen pack) {
        for (GuiEventListener child : pack.children()) {
            if (child instanceof LeaveButton button) {
                return button;
            }
        }
        return null;
    }

    /** A new Leave button for an optional pack question. */
    public static net.minecraft.client.gui.components.Button newLeaveButton(Screen pack) {
        return new LeaveButton(pack);
    }

    /**
     * L6's Edit proxy (b5-proxy's board 06), added to the Disconnected screen in a Jello mode when the join failed at a
     * proxy that is still saved; null otherwise.
     */
    public static net.minecraft.client.gui.components.@Nullable Button newEditProxyButton(Screen disconnected) {
        return enabled() && LoadingProxy.editable() != null ? new EditProxyButton(disconnected) : null;
    }

    /** Edit proxy: b5-proxy's sheet over L6; Save, Delete, Esc and × come back to it. */
    private static final class EditProxyButton extends net.minecraft.client.gui.components.Button.Plain {
        EditProxyButton(Screen disconnected) {
            super(0, 0, 150, 20, Component.literal(JelloText.t("loading.proxy.edit", "Edit proxy")),
                    button -> LoadingProxy.edit(disconnected), DEFAULT_NARRATION);
        }
    }

    /** Leave: presses the connecting screen's Cancel with the same click or key. */
    private static final class LeaveButton extends net.minecraft.client.gui.components.Button.Plain {
        private final Screen pack;

        LeaveButton(Screen pack) {
            super(0, 0, 150, 20, Component.literal(JelloText.t("loading.pack.leave", "Leave")), button -> {
            }, DEFAULT_NARRATION);
            this.pack = pack;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            leave(this.pack, input);
        }
    }

    // ------------------------------------------------------------------------------------------------ L3, L4, terrain

    private static @Nullable View level(LevelLoadingScreen level) {
        LevelLoadingScreenAccessor access = (LevelLoadingScreenAccessor) level;
        Minecraft mc = Minecraft.getInstance();
        LoadingFacts.Respawn respawn = LoadingFacts.respawn();
        if (respawn != null && respawn.dead()) {
            return LoadingSwitches.DEATH_RESPAWN_LOOK ? deathRespawn(respawn) : null;
        }
        if (respawn != null && !respawn.from().equals(respawn.to())) {
            return trip(respawn);
        }
        IntegratedServer server = mc.getSingleplayerServer();
        if (server != null) {
            return world(access, server);
        }
        return terrain();
    }

    /** L3: a singleplayer world loading, with the server's own progress and chunk map. */
    private static View world(LevelLoadingScreenAccessor access, IntegratedServer server) {
        WorldData data = server.getWorldData();
        Path icon = server.getWorldScreenshotFile().orElse(null);
        View view = new View();
        view.eyebrow = JelloText.t("loading.eyebrow.singleplayer", "SINGLEPLAYER");
        view.title = data.getLevelName();
        view.icon = LoadingArt.world(icon);
        view.sub = List.of(List.of(Run.plain(JelloText.t("loading.world.sub", "Preparing the area around your spawn"))));

        LevelLoadTracker tracker = access.b5splash$loadTracker();
        ChunkLoadStatusView chunks = tracker.statusView();
        if (dots.due()) {
            sampleServer(chunks);
        }
        float progress = access.b5splash$smoothedProgress();
        LevelLoadListener.Stage stage = ((LevelLoadTrackerAccessor) tracker).b5splash$serverStage();
        String left = stage == null ? JelloText.t("loading.world.start", "Starting the world") : switch (stage) {
            case START_SERVER -> JelloText.t("loading.world.start", "Starting the world");
            case PREPARE_GLOBAL_SPAWN -> JelloText.t("loading.world.spawn", "Finding the spawn");
            case LOAD_INITIAL_CHUNKS -> JelloText.t("loading.world.area", "Loading the spawn area");
            case LOAD_PLAYER_CHUNKS -> JelloText.t("loading.world.around", "Loading around you");
        };
        view.status = Status.single(progress, left, JelloText.t("loading.world.ready", "{0} of {1} chunks ready · {2}%", ready,
                dots.count, Math.round(progress * 100.0F)), LoadingLook.ACCENT);

        view.chips.add(gameChip(data.getGameType(), data.getDifficulty(), data.isHardcore()));
        String played = lastPlayed(icon);
        if (played != null) {
            view.chips.add(Chip.of(Run.plain(played)));
        }
        view.chips.add(modeChip());
        view.dots = dots;
        return view;
    }

    /** The joining screen's sixth step: the level screen after a server login. */
    private static View terrain() {
        ServerData data = LoadingFacts.server();
        View view = joiningBase(data);
        if (dots.due()) {
            sampleClient();
        }
        view.status = Status.steps(steps(), 5, (float) ready / dots.count,
                JelloText.t("loading.terrain", "Receiving terrain"), stepOf(5));
        return view;
    }

    /** L4: through a portal (or a teleport) into another dimension; the look follows where the player goes. */
    private static View trip(LoadingFacts.Respawn respawn) {
        View view = new View();
        Place place = place(respawn.to());
        view.place = place;
        view.palette = switch (place) {
            case NETHER -> Palette.NETHER;
            case END -> Palette.END;
            case OVERWORLD -> Palette.OVERWORLD;
            default -> Palette.MENU;
        };
        view.menuArt = false;
        view.since = respawn.at();
        view.base = base(respawn.from());
        view.icon = LoadingArt.emblem(switch (place) {
            case NETHER -> LoadingArt.Emblem.NETHER;
            case END -> LoadingArt.Emblem.END;
            default -> LoadingArt.Emblem.OVERWORLD;
        });
        view.iconSize = 64.0F;
        view.eyebrow = respawn.portal() ? JelloText.t("loading.eyebrow.portal", "THROUGH THE PORTAL") : "";
        view.title = titleOf(respawn.to());
        Vec3 pos = respawn.fromPos();
        view.sub = List.of(List.of(Run.plain(JelloText.t("loading.trip.from", "From {0}, {1}, {2} in {3}",
                (int) Math.floor(pos.x), (int) Math.floor(pos.y), (int) Math.floor(pos.z), inSentence(respawn.from())))));

        if (dots.due()) {
            sampleClient();
        }
        int color = switch (place) {
            case NETHER -> 0xFFFF7A35;
            case END -> 0xFFB08AFF;
            case OVERWORLD -> 0xFF8FD16A;
            default -> LoadingLook.ACCENT;
        };
        view.status = Status.single((float) ready / dots.count, JelloText.t("loading.terrain", "Receiving terrain"),
                JelloText.t("loading.trip.in", "{0} chunks in", ready), color);

        boolean toNether = respawn.to() == Level.NETHER;
        boolean fromNether = respawn.from() == Level.NETHER;
        if (toNether && respawn.from() == Level.OVERWORLD || fromNether && respawn.to() == Level.OVERWORLD) {
            double k = toNether ? 1.0 / 8.0 : 8.0;
            view.chips.add(Chip.of(Run.plain(JelloText.t("loading.trip.near", "Arriving near ")),
                    Run.bold((int) Math.floor(pos.x * k) + ", " + (int) Math.floor(pos.z * k))));
        }
        if (toNether) {
            view.chips.add(Chip.of(Run.plain(JelloText.t("loading.trip.scale", "1 block here is ")), Run.bold("8"),
                    Run.plain(JelloText.t("loading.trip.scale.end", " in the Overworld"))));
        } else if (respawn.inFromMillis() >= 0L) {
            view.chips.add(Chip.of(Run.plain(JelloText.t("loading.trip.time", "In {0} for ", inSentence(respawn.from()))),
                    Run.bold(duration(respawn.inFromMillis()))));
        }
        if (view.chips.size() < 2) {
            view.chips.add(modeChip());
        }
        view.dots = dots;
        return view;
    }

    /** U5-5, switched off: a respawn after death, plain ("Respawning"). */
    private static View deathRespawn(LoadingFacts.Respawn respawn) {
        View view = new View();
        view.place = Place.WORLD;
        view.menuArt = false;
        view.since = respawn.at();
        view.base = base(respawn.from());
        view.title = JelloText.t("loading.respawn", "Respawning");
        view.sub = List.of(List.of(Run.plain(titleOf(respawn.to()))));
        if (dots.due()) {
            sampleClient();
        }
        view.status = Status.single((float) ready / dots.count, JelloText.t("loading.terrain", "Receiving terrain"),
                JelloText.t("loading.trip.in", "{0} chunks in", ready), LoadingLook.ACCENT);
        view.chips.add(modeChip());
        view.dots = dots;
        return view;
    }

    // ------------------------------------------------------------------------------------------------ L5: leaving

    private static View saving(LoadingFacts.Leaving leaving) {
        View view = new View();
        view.place = Place.WORLD;
        view.menuArt = false;
        view.since = leaving.at();
        view.base = base(leaving.dimension());
        view.eyebrow = JelloText.t("loading.eyebrow.singleplayer", "SINGLEPLAYER");
        view.title = JelloText.t("loading.saving.title", "Saving {0}", leaving.name());
        view.icon = LoadingArt.world(leaving.icon());
        view.sub = List.of(List.of(Run.plain(JelloText.t("loading.saving.sub", "Then back to the title screen"))));

        List<ResourceKey<Level>> levels = LoadingFacts.savingLevels();
        if (levels.isEmpty()) {
            levels = List.of(Level.OVERWORLD, Level.NETHER, Level.END);
        }
        String[] names = new String[levels.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = shortName(levels.get(i));
        }
        int index = Math.max(0, Math.min(names.length - 1, LoadingFacts.savingIndex()));
        float fill = eased(index);
        view.status = Status.steps(names, index, fill, JelloText.t("loading.saving.step", "Saving {0}",
                inSentence(levels.get(index))), JelloText.t("loading.saving.keep", "Don’t close the game"));
        dots.fraction((index + fill) / names.length, true);

        view.chips.add(Chip.of(Run.plain(JelloText.t("loading.chip.session", "This session ")),
                Run.bold(duration(leaving.sessionMillis()))));
        view.chips.add(Chip.of(Run.plain(JelloText.t("loading.chip.day", "Day ")), Run.bold(Long.toString(leaving.day()))));
        if (leaving.gameType() != null && leaving.difficulty() != null) {
            view.chips.add(gameChip(leaving.gameType(), leaving.difficulty(), leaving.hardcore()));
        }
        view.dots = dots;
        return view;
    }

    private static View leavingServer(LoadingFacts.Leaving leaving) {
        ServerData data = leaving.server();
        View view = new View();
        view.place = Place.WORLD;
        view.menuArt = false;
        view.since = leaving.at();
        view.base = base(leaving.dimension());
        view.palette = Palette.OFF;
        view.eyebrow = JelloText.t("loading.eyebrow.multiplayer", "MULTIPLAYER");
        view.title = JelloText.t("loading.leaving.title", "Leaving {0}", leaving.name().isBlank()
                ? JelloText.t("loading.server", "Server") : leaving.name());
        view.icon = LoadingArt.server(data != null ? data.getIconBytes() : null, false);
        view.sub = List.of(List.of(Run.plain(JelloText.t("loading.leaving.sub", "Then back to the server list"))));
        view.status = Status.waiting(JelloText.t("loading.leaving.step", "Disconnecting"), "", LoadingLook.ACCENT);
        view.chips.add(Chip.of(Run.plain(JelloText.t("loading.chip.online", "Online for ")),
                Run.bold(duration(leaving.sessionMillis()))));
        if (leaving.ping() > 0) {
            view.chips.add(pingChip(leaving.ping()));
        }
        view.chips.add(modeChip());
        dots.fraction(1.0F, false);
        view.dots = dots;
        return view;
    }

    // ------------------------------------------------------------------------------------------------ L6

    private record DisconnectedButtons(@Nullable AbstractButton edit, @Nullable AbstractButton reconnect,
                                       @Nullable AbstractButton back, List<AbstractButton> others) {
    }

    /**
     * Our Edit proxy, the Reconnect button (its label is AutoReconnect's), the back button (vanilla's last), and report
     * buttons.
     */
    private static DisconnectedButtons disconnectedButtons(DisconnectedScreen disconnected) {
        String reconnectLabel = AutoReconnect.getReconnectButtonLabel();
        AbstractButton edit = null;
        AbstractButton reconnect = null;
        List<AbstractButton> others = new ArrayList<>();
        for (GuiEventListener child : disconnected.children()) {
            if (child instanceof EditProxyButton button) {
                edit = button;
            } else if (child instanceof AbstractButton button) {
                if (reconnect == null && button.getMessage().getString().equals(reconnectLabel)) {
                    reconnect = button;
                } else {
                    others.add(button);
                }
            }
        }
        AbstractButton back = others.isEmpty() ? null : others.removeLast();
        return new DisconnectedButtons(edit, reconnect, back, others);
    }

    private static View disconnected(DisconnectedScreen disconnected) {
        LoadingFacts.Leaving leaving = LoadingFacts.leaving();
        ServerData data = leaving != null && leaving.server() != null ? leaving.server() : LoadingFacts.server();
        View view = new View();
        view.palette = Palette.OFF;
        view.eyebrow = data != null && !data.name.isBlank() ? data.name.toUpperCase(Locale.ROOT)
                : JelloText.t("loading.eyebrow.multiplayer", "MULTIPLAYER");
        view.title = disconnected.getTitle().getString();
        view.sub = runs(((DisconnectedScreenAccessor) disconnected).sigmaMisc$getDetails().reason(), 2);
        view.icon = LoadingArt.server(data != null ? data.getIconBytes() : null, true);
        view.grey = true;
        view.badge = true;
        view.compact = true;
        LoadingProxy.Failure proxy = LoadingProxy.failure();
        if (proxy != null) {
            proxyFailure(view, proxy);
        }

        String label = AutoReconnect.getReconnectButtonLabel();
        int open = label.indexOf('(');
        int close = label.indexOf(')');
        if (open > 0 && close > open) {
            int seconds = parse(label.substring(open + 1, close));
            AutoReconnect module = Client.getInstance().getModule(AutoReconnect.class);
            float total = module != null ? module.getNumberValueBySettingName("Delay") * 1000.0F : 5000.0F;
            long now = Util.getMillis();
            if (countdownStart == 0L) {
                countdownStart = now;
            }
            // smooth between the countdown's own whole seconds
            float left = Math.max((seconds - 1) * 1000.0F, Math.min(seconds * 1000.0F, total - (now - countdownStart)));
            view.status = Status.single(total > 0.0F ? left / total : 0.0F,
                    JelloText.t("loading.reconnect.in", "Reconnecting in {0} s", seconds),
                    JelloText.t("loading.reconnect.module", "Auto Reconnect"), LoadingLook.ACCENT);
        } else {
            countdownStart = 0L;
        }

        if (proxy == null) {
            if (leaving != null && !leaving.singleplayer() && data == leaving.server()) {
                view.chips.add(Chip.of(Run.plain(JelloText.t("loading.chip.online", "Online for ")),
                        Run.bold(duration(leaving.sessionMillis()))));
            }
            int ping = leaving != null && leaving.ping() > 0 ? leaving.ping() : data != null ? (int) data.ping : 0;
            if (ping > 0) {
                view.chips.add(Chip.of(Run.plain(JelloText.t("loading.chip.lastping", "Last ping ")),
                        Run.bold(Integer.toString(ping)), Run.plain(JelloText.t("loading.chip.ms", " ms"))));
            }
            view.chips.add(modeChip());
        } else if (open < 0 && proxy.wrongLogin() && autoReconnectOn()) {
            // Auto Reconnect is on but not counting: it waits on a failure that can't fix itself
            view.quiet = JelloText.t("loading.proxy.waits", "Auto Reconnect waits on this one: a wrong password won't fix itself.");
        }

        DisconnectedButtons buttons = disconnectedButtons(disconnected);
        // Edit proxy leads while its proxy is still saved (the sheet's Delete takes it away)
        boolean edit = buttons.edit != null && proxy != null && LoadingProxy.editable() != null;
        if (buttons.edit != null) {
            buttons.edit.setVisible(edit);
        }
        if (edit) {
            view.buttons.add(new Button(buttons.edit, buttons.edit.getMessage().getString(), true));
        }
        if (buttons.reconnect != null) {
            String again = proxy != null ? JelloText.t("loading.proxy.again", "Try again")
                    : JelloText.t("loading.reconnect", "Reconnect");
            view.buttons.add(new Button(buttons.reconnect, open > 0 ? JelloText.t("loading.reconnect.now", "Reconnect now")
                    : again, !edit));
        }
        if (buttons.back != null) {
            view.buttons.add(new Button(buttons.back, buttons.back.getMessage().getString(), false));
            view.esc = JelloText.t("loading.esc.back", "Esc to go back");
        }
        for (AbstractButton other : buttons.others) {
            view.buttons.add(new Button(other, other.getMessage().getString(), false));
        }
        dots.fraction(0.0F, false);
        view.dots = dots;
        return view;
    }

    /**
     * b5-proxy's board 06: "Couldn't connect through the proxy", the reason as title · detail (its list of every
     * reason), that no direct connection was tried, a red badge, and the proxy's chips.
     */
    private static void proxyFailure(View view, LoadingProxy.Failure proxy) {
        view.badgeColor = LoadingLook.RED;
        view.title = JelloText.t("loading.proxy.title", "Couldn't connect through the proxy");
        List<Run> reason = new ArrayList<>();
        reason.add(new Run(proxy.title(), true, 0));
        if (!proxy.detail().isEmpty()) {
            reason.add(new Run(" · " + proxy.detail(), false, 0xE6FFFFFF));
        }
        view.sub = new ArrayList<>(List.of(reason,
                List.of(new Run(JelloText.t("proxy.fail.screen.noDirect", "Jello did not try a direct connection."), false,
                        0xB3FFFFFF))));
        List<Run> named = new ArrayList<>();
        named.add(Run.bold(proxy.proxy()));
        String where = proxy.kind().isEmpty() ? proxy.address()
                : proxy.address().isEmpty() ? proxy.kind() : proxy.kind() + " · " + proxy.address();
        if (!where.isEmpty()) {
            named.add(Run.plain(" " + where));
        }
        view.chips.add(Chip.proxy(false, named.toArray(Run[]::new)));
        if (!proxy.chosenBy().isEmpty()) {
            view.chips.add(Chip.of(Run.bold(JelloText.t("loading.proxy.chip", "Proxy")), Run.plain(" " + proxy.chosenBy())));
        }
    }

    private static boolean autoReconnectOn() {
        AutoReconnect module = Client.getInstance().getModule(AutoReconnect.class);
        return module != null && module.isEnabled();
    }

    // ------------------------------------------------------------------------------------------------ dots

    /** L3: the server's chunk map, nearest first; FULL is ready, any other status is being built. */
    private static void sampleServer(@Nullable ChunkLoadStatusView chunks) {
        if (chunks == null) {
            ready = 0;
            return;
        }
        int radius = chunks.radius();
        int[][] wanted = take(radius);
        if (wanted.length != order.length) {
            order = wanted;
            dots = new Dots(wanted.length);
        }
        int count = 0;
        for (int i = 0; i < order.length; i++) {
            ChunkStatus status = chunks.get(radius + order[i][0], radius + order[i][1]);
            int value = status == null ? 0 : status == ChunkStatus.FULL ? 2 : 1;
            dots.set(i, value);
            if (value == 2) {
                count++;
            }
        }
        ready = count;
    }

    /** L4 and the Terrain step: the chunks the client holds around the player; the next ones in line are on the way. */
    private static void sampleClient() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            return;
        }
        int cx = SectionPos.blockToSectionCoord(player.getBlockX());
        int cz = SectionPos.blockToSectionCoord(player.getBlockZ());
        int count = 0;
        int frontier = 0;
        for (int i = 0; i < order.length; i++) {
            boolean in = level.getChunkSource().hasChunk(cx + order[i][0], cz + order[i][1]);
            if (in) {
                count++;
                dots.set(i, 2);
            } else {
                dots.set(i, count > 0 && frontier++ < 12 ? 1 : 0);
            }
        }
        ready = count;
    }

    private static int[][] offsets(int radius) {
        List<int[]> all = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                all.add(new int[]{x, z});
            }
        }
        all.sort(Comparator.<int[]>comparingInt(o -> o[0] * o[0] + o[1] * o[1])
                .thenComparingDouble(o -> Math.atan2(o[1], o[0])));
        return all.toArray(new int[0][]);
    }

    /** The nearest chunks inside a square of {@code radius}, at most {@link #DOTS}. */
    static int[][] take(int radius) {
        int r = Math.max(0, Math.min(32, radius));
        return Arrays.stream(OFFSETS).filter(o -> Math.abs(o[0]) <= r && Math.abs(o[1]) <= r).limit(DOTS)
                .toArray(int[][]::new);
    }

    // ------------------------------------------------------------------------------------------------ facts as text

    private static Chip modeChip() {
        ClientMode mode = Client.getInstance().clientMode;
        return Chip.of(Run.bold(ModeStart.displayName(mode)));
    }

    private static Chip pingChip(long ping) {
        return Chip.dot(LoadingLook.GREEN, Run.bold(Long.toString(ping)), Run.plain(JelloText.t("loading.chip.ms", " ms")));
    }

    private static Chip gameChip(GameType type, Difficulty difficulty, boolean hardcore) {
        String mode = hardcore ? JelloText.t("loading.chip.hardcore", "Hardcore") : type.getShortDisplayName().getString();
        return Chip.of(Run.bold(mode), Run.plain(" · " + difficulty.getDisplayName().getString()));
    }

    /** L1's chips: the version used, the mode, the ping and the players from the server list. */
    private static List<Chip> serverChips(@Nullable ServerData data) {
        List<Chip> chips = new ArrayList<>();
        chips.add(versionChip(data));
        chips.add(modeChip());
        if (data != null && data.ping > 0L) {
            chips.add(pingChip(data.ping));
        }
        ServerStatus.Players players = data != null ? data.players : null;
        if (players != null) {
            chips.add(Chip.of(Run.bold(Integer.toString(players.online())),
                    Run.plain(JelloText.t("loading.chip.players", " of {0} online", players.max()))));
        }
        String via = LoadingProxy.via();
        if (via != null) {
            // b5-proxy's board 05: "via Home SOCKS"
            chips.add(Chip.proxy(true, new Run(JelloText.t("loading.proxy.via", "via "), false, 0xBFFFFFFF), Run.plain(via)));
        }
        return chips;
    }

    private static Chip versionChip(@Nullable ServerData data) {
        if (ViaCompat.isLoaded()) {
            TargetVersion pinned = data != null ? ViaCompat.serverVersion(data) : null;
            TargetVersion version = pinned != null ? pinned : ViaCompat.targetVersion();
            if (version != null && version != ViaCompat.nativeVersion()) {
                return Chip.of(Run.bold(VersionRange.shortName(version)),
                        Run.plain(JelloText.t("loading.chip.through", " through {0}", ViaCompat.modName())));
            }
        }
        return Chip.of(Run.bold(VersionRange.ownVersion()));
    }

    /** Jello Legit, a server on file: "Server rules on file · 3 modules stay off here". */
    private static String rulesLine(@Nullable ServerData data) {
        if (data == null || Client.getInstance().clientMode != ClientMode.LEGIT || ServerRules.server(data.ip) == null) {
            return "";
        }
        String line = JelloText.t("loading.rules", "Server rules on file");
        ServerLocks.Summary summary = ServerLocks.summary(data.ip);
        int off = summary != null ? summary.off().size() : 0;
        if (off == 1) {
            line += JelloText.t("loading.rules.one", " · 1 module stays off here");
        } else if (off > 1) {
            line += JelloText.t("loading.rules.many", " · {0} modules stay off here", off);
        }
        return line;
    }

    private static List<List<Run>> motd(@Nullable ServerData data) {
        if (data == null || data.motd == null || data.motd.getString().isBlank()) {
            return data != null && !data.ip.isBlank() ? List.of(List.of(Run.plain(data.ip))) : List.of();
        }
        return runs(data.motd, 2);
    }

    /**
     * A text's lines (at most {@code max}, 0 for all) as runs in their own colours: the styles' colours and legacy
     * section-sign codes both, as a MOTD or a kick message has them.
     */
    private static List<List<Run>> runs(Component text, int max) {
        List<List<Run>> lines = new ArrayList<>();
        List<Run> line = new ArrayList<>();
        lines.add(line);
        int[] legacy = {0};
        text.visitWithoutResult((style, part) -> {
            int color = colorOf(style);
            StringBuilder piece = new StringBuilder();
            for (int i = 0; i < part.length(); i++) {
                char ch = part.charAt(i);
                if (ch == '§' && i + 1 < part.length()) {
                    if (!piece.isEmpty()) {
                        lines.getLast().add(new Run(piece.toString(), false, legacy[0] != 0 ? legacy[0] : color));
                        piece.setLength(0);
                    }
                    legacy[0] = legacyColor(part.charAt(++i), legacy[0]);
                } else if (ch == '\n') {
                    if (!piece.isEmpty()) {
                        lines.getLast().add(new Run(piece.toString(), false, legacy[0] != 0 ? legacy[0] : color));
                        piece.setLength(0);
                    }
                    lines.add(new ArrayList<>());
                } else {
                    piece.append(ch);
                }
            }
            if (!piece.isEmpty()) {
                lines.getLast().add(new Run(piece.toString(), false, legacy[0] != 0 ? legacy[0] : color));
            }
            return Optional.empty();
        }, Style.EMPTY);
        lines.removeIf(List::isEmpty);
        return max > 0 && lines.size() > max ? new ArrayList<>(lines.subList(0, max)) : lines;
    }

    private static int colorOf(Style style) {
        TextColor color = style.getColor();
        return color == null ? 0 : 0xFF000000 | color.getValue();
    }

    private static final int[] LEGACY = {0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};

    private static int legacyColor(char code, int current) {
        int digit = Character.digit(code, 16);
        if (digit >= 0) {
            return 0xFF000000 | LEGACY[digit];
        }
        return Character.toLowerCase(code) == 'r' ? 0 : current;
    }

    private static String key(Component text) {
        return text.getContents() instanceof TranslatableContents translatable ? translatable.getKey() : "";
    }

    private static @Nullable AbstractButton firstButton(Screen target) {
        for (GuiEventListener child : target.children()) {
            if (child instanceof AbstractButton button) {
                return button;
            }
        }
        return null;
    }

    private static String mb(long bytes) {
        return String.format(Locale.ROOT, "%.1f", bytes / 1048576.0);
    }

    private static int parse(String number) {
        try {
            return Integer.parseInt(number.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** "1 h 12 min", "48 min"; never less than a minute. */
    static String duration(long millis) {
        long minutes = Math.max(1L, millis / 60000L);
        return minutes >= 60L ? JelloText.t("loading.time.hours", "{0} h {1} min", minutes / 60L, minutes % 60L)
                : JelloText.t("loading.time.minutes", "{0} min", minutes);
    }

    /** "Last played yesterday", from the world picked in the list or its {@code level.dat}; null for a new world. */
    private static @Nullable String lastPlayed(@Nullable Path icon) {
        if (icon == null || icon.getParent() == null) {
            return null;
        }
        if (!icon.equals(lastPlayedFor)) {
            lastPlayedFor = icon;
            lastPlayed = 0L;
            LevelSummary picked = LoadingFacts.picked();
            String id = icon.getParent().getFileName() != null ? icon.getParent().getFileName().toString() : "";
            if (picked != null && picked.getLevelId().equals(id)) {
                lastPlayed = picked.getLastPlayed();
            }
        }
        if (lastPlayed <= 0L) {
            return null;
        }
        ZoneId zone = ZoneId.systemDefault();
        long days = ChronoUnit.DAYS.between(java.time.Instant.ofEpochMilli(lastPlayed).atZone(zone).toLocalDate(),
                LocalDate.now(zone));
        if (days <= 0L) {
            return JelloText.t("loading.played.today", "Last played today");
        }
        return days == 1L ? JelloText.t("loading.played.yesterday", "Last played yesterday")
                : JelloText.t("loading.played.days", "Last played {0} days ago", days);
    }

    private static Place place(ResourceKey<Level> dimension) {
        if (dimension == Level.NETHER) {
            return Place.NETHER;
        }
        if (dimension == Level.END) {
            return Place.END;
        }
        return dimension == Level.OVERWORLD ? Place.OVERWORLD : Place.WORLD;
    }

    /** The colour behind when there is no world frame: roughly the place left, blurred. */
    private static int base(ResourceKey<Level> dimension) {
        if (dimension == Level.NETHER) {
            return 0xFF4A1A10;
        }
        return dimension == Level.END ? 0xFF1C1830 : 0xFF2E4656;
    }

    private static String titleOf(ResourceKey<Level> dimension) {
        if (dimension == Level.NETHER) {
            return JelloText.t("loading.dim.nether.title", "The Nether");
        }
        if (dimension == Level.END) {
            return JelloText.t("loading.dim.end.title", "The End");
        }
        return dimension == Level.OVERWORLD ? JelloText.t("loading.dim.overworld.title", "The Overworld") : plainName(dimension);
    }

    private static String inSentence(ResourceKey<Level> dimension) {
        if (dimension == Level.NETHER) {
            return JelloText.t("loading.dim.nether.in", "the Nether");
        }
        if (dimension == Level.END) {
            return JelloText.t("loading.dim.end.in", "the End");
        }
        return dimension == Level.OVERWORLD ? JelloText.t("loading.dim.overworld.in", "the Overworld") : plainName(dimension);
    }

    private static String shortName(ResourceKey<Level> dimension) {
        if (dimension == Level.NETHER) {
            return JelloText.t("loading.dim.nether", "Nether");
        }
        if (dimension == Level.END) {
            return JelloText.t("loading.dim.end", "End");
        }
        return dimension == Level.OVERWORLD ? JelloText.t("loading.dim.overworld", "Overworld") : plainName(dimension);
    }

    /** A modded dimension's id as words: {@code the_aether} reads "The Aether". */
    private static String plainName(ResourceKey<Level> dimension) {
        String[] words = dimension.identifier().getPath().replace('/', ' ').split("_");
        StringBuilder out = new StringBuilder();
        for (String word : words) {
            if (!word.isEmpty()) {
                out.append(out.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return out.toString();
    }
}
