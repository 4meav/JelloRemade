package com.mentalfrostbyte.jello.ai.report;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.MouseCompat;
import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiListener;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.exec.MoveKeys;
import com.mentalfrostbyte.jello.ai.jobs.JelloAiEngine;
import com.mentalfrostbyte.jello.debug.capture.CaptureRunner;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.action.EventMouse;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.util.vault.MemoryVault;
import com.mentalfrostbyte.jello.util.vault.TokenVault;
import com.mentalfrostbyte.jello.visuals.dev.VisualsSelfTest;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The overnight report (CR-B5-AI-REPORT): follows every job of Jello AI's engine, keeps a {@link JobReport} of it on disk
 * with a few pictures, and can say on Discord when a job is done, stuck, or the player died.
 *
 * <p>For screens: {@link #reports()}, {@link #away()}, {@link #settings()}, {@link #delete}, {@link #deleteAll},
 * {@link #setWebhook}, {@link #webhook()} and {@link #changes()}. Client thread; every call returns at once.
 */
public final class AiReports {
    private static final Logger LOGGER = LogManager.getLogger("Jello AI");
    /** A running job's report is written this often, for a crash. */
    private static final long SAVE_MS = 30_000;
    /** A stop or a stuck job that waits this long for the player is worth a message. */
    private static final long WAITING_MS = 60_000;
    /** Back after this long: a line in chat says there is a summary. */
    private static final long LONG_AWAY_MS = 5 * 60_000;
    /** The picture of the end is on disk by then. */
    private static final long PICTURE_MS = 1_500;
    /** The game waits this long at most, when it closes, for a message that is on its way. */
    private static final long CLOSE_MS = 2_500;
    /** The scenario runs: no real vault, no Discord. */
    private static final boolean TEST_RUN = CaptureRunner.ENABLED || VisualsSelfTest.ENABLED;
    private static final int MAX_NAMES = 4_000;
    /** The world's screens open and close: the cursor jumps, and nobody moved it. */
    private static final int SCREEN_TICKS = 10;

    private static @Nullable AiReports instance;
    private static boolean complained;

    private final JelloAiEngine engine;
    private final ReportStore store;
    private final ReportSettings settings;
    private final PictureTaker camera;
    private final DiscordSender discord;
    private final ExecutorService disk = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Jello AI reports");
        thread.setDaemon(true);
        return thread;
    });
    private final MoveKeys keys = new MoveKeys();

    private @Nullable TokenVault vault;
    private volatile @Nullable String webhookShown;
    private volatile long changes;

    private @Nullable String world;
    private @Nullable ClientPacketListener connection;
    /** Ended jobs of this world, newest first. */
    private List<JobReport> ended = List.of();
    private @Nullable AwayClock clock;
    private final Set<String> names = new HashSet<>();
    private @Nullable String server;
    private final Set<String> servers = new HashSet<>();

    private @Nullable JobWatch watch;
    private final Map<JobReport.Picture.Moment, Integer> taken = new EnumMap<>(JobReport.Picture.Moment.class);
    private boolean guided;
    private boolean dead;
    private boolean saidWaiting;
    private long savedAt;
    private @Nullable BlockPos lastAt;
    private int ticks;
    private boolean input;
    private long lastInput;
    private double mouseX;
    private double mouseY;
    private @Nullable Screen screen;
    private int screenAt;
    private long awaySaved;
    private boolean closing;

    private AiReports(Path folder, JelloAiEngine engine) {
        this.engine = engine;
        this.settings = new ReportSettings(folder.resolve("report.json"), this.disk);
        this.store = new ReportStore(folder.resolve("reports"), this.settings::keep);
        this.camera = new PictureTaker(this.disk);
        this.discord = new DiscordSender(this::address, DiscordSender.Timing.REAL);
        this.disk.execute(() -> {
            WebhookAddress saved = WebhookAddress.of(this.vault().read(WebhookAddress.TARGET));
            if (saved != null && this.webhookShown == null) {
                this.webhookShown = saved.masked();
                this.changes++;
            }
        });
    }

    /** Once, with the engine. {@code folder} is Jello AI's ({@code jello/ai}). */
    public static AiReports start(Path folder, JelloAiEngine engine) {
        AiReports made = new AiReports(folder, engine);
        instance = made;
        engine.addListener(new Guarded(made.new Watcher()));
        EventBus.register(new Input(made));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> safely(() -> made.tick(mc)));
        return made;
    }

    /** Null before Jello AI has started. */
    public static @Nullable AiReports get() {
        return instance;
    }

    // =================================================================================================================
    // What screens and commands call
    // =================================================================================================================

    /** This world's jobs, newest first, the one that runs now in front; after leaving a world still that one's. */
    public List<JobReport> reports() {
        JobWatch now = this.watch;
        if (now == null) {
            return this.ended;
        }
        List<JobReport> out = new ArrayList<>(this.ended.size() + 1);
        out.add(now.running(System.currentTimeMillis()));
        out.addAll(this.ended);
        return out;
    }

    /** The newest one, the running job's when there is one; or null. */
    public @Nullable JobReport last() {
        List<JobReport> all = this.reports();
        return all.isEmpty() ? null : all.get(0);
    }

    /** Every job since the player last moved, or of the last time they were away when none ran since; or null. */
    public @Nullable AwaySummary away() {
        List<JobReport> all = this.reports();
        AwayClock.Window window = this.clock == null ? null : this.clock.window(all);
        AwaySummary summary = window == null ? null : AwaySummary.of(window, all);
        return summary == null || summary.jobs().isEmpty() ? null : summary;
    }

    /**
     * The "While you were away" card: {@link #away()} when the player has moved since, was away for a while and hasn't seen
     * it yet ({@link #awaySeen}); null when there is nothing to tell, or the card is switched off.
     */
    public @Nullable AwaySummary awayCard() {
        AwaySummary away = this.settings.on(ReportSettings.Switch.AWAY_CARD) && this.clock != null ? this.away() : null;
        return away == null || away.toMs() == Long.MAX_VALUE || away.toMs() - away.fromMs() < LONG_AWAY_MS || this.clock.seen(away.fromMs()) ? null : away;
    }

    /** The card was read or put away: it doesn't come back for the same time away. */
    public void awaySeen(AwaySummary away) {
        if (this.clock != null) {
            this.clock.see(away.fromMs());
            this.saveAway(System.currentTimeMillis());
        }
    }

    /**
     * What a message on Discord looks like with the settings as they are now.
     *
     * @param title   its first line's bold part ("Jello AI is done")
     * @param rest    what comes after that on the first line
     * @param lines   the lines below
     * @param example no job has ended here yet that is worth a message: a made-up one
     * @param picture the picture that would go with it, or null
     */
    public record Preview(String title, String rest, List<String> lines, boolean example, @Nullable Path picture) {
    }

    /** The newest job's message, written by what writes the real ones. */
    public Preview preview() {
        this.gatherNames();
        JobReport report = this.ended.stream().filter(r -> DiscordMessage.kind(r.end()) != null).findFirst().orElse(null);
        boolean example = report == null;
        if (example) {
            report = example();
        }
        LocalPlayer player = Minecraft.getInstance().player;
        BlockPos at = this.lastAt != null || player == null ? this.lastAt : player.blockPosition();
        Scrub scrub = this.scrub();
        String[] text = DiscordMessage.write(java.util.Objects.requireNonNull(DiscordMessage.kind(report.end())), report, scrub, at, this.server).split("\n");
        int end = text[0].indexOf("**", 2);
        JobReport.Picture last = null;
        if (this.settings.on(ReportSettings.Switch.SEND_PICTURE)) {
            for (JobReport.Picture p : report.pictures()) {
                last = scrub.names() || !p.people() ? p : last;
            }
        }
        return new Preview(DiscordMessage.shown(text[0].substring(2, end)), DiscordMessage.shown(text[0].substring(end + 2).replaceFirst("^: ", "")),
                java.util.Arrays.stream(text).skip(1).map(DiscordMessage::shown).toList(), example, last == null ? null : last.file());
    }

    private static JobReport example() {
        long now = System.currentTimeMillis();
        long took = (5 * 60 + 12) * 60_000L;
        JobSpec.Goal goal = new JobSpec.Goal("minecraft:diamond", 128, null, JobSpec.Away.DEFAULTS, "128 diamonds");
        return new JobReport("example", new JobRecord(0, goal, JobRecord.Outcome.DONE, null, "Jello AI", now - took, now,
                net.minecraft.world.level.Level.OVERWORLD, 6_400, Map.of(), null, List.of()), JobReport.End.DONE, List.of(),
                Map.of("minecraft:diamond", 128), List.of(), List.of(), Map.of(), List.of(), null, List.of());
    }

    private Scrub scrub() {
        return new Scrub(this.settings.on(ReportSettings.Switch.SEND_COORDINATES), this.settings.on(ReportSettings.Switch.SEND_SERVER),
                this.settings.on(ReportSettings.Switch.SEND_NAMES), Set.copyOf(this.servers), Set.copyOf(this.names));
    }

    public ReportSettings settings() {
        return this.settings;
    }

    /** Goes up whenever a report, a picture or the webhook changed: a screen looks again then. */
    public long changes() {
        return this.changes;
    }

    /** The capture harness's own reports in place of the world's, and when the player was away. Nothing goes to disk. */
    public void stage(List<JobReport> made, long awayFromMs, long awayToMs) {
        if (TEST_RUN) {
            this.ended = List.copyOf(made);
            this.clock = new AwayClock(new AwayClock.Saved(awayToMs, awayFromMs, awayToMs));
            this.changes++;
        }
    }

    /** Deletes a report and its pictures. False for one that is gone, or whose job still runs. */
    public boolean delete(String id) {
        String here = this.world;
        if (here == null || this.ended.stream().noneMatch(r -> r.id().equals(id))) {
            return false;
        }
        this.ended = this.ended.stream().filter(r -> !r.id().equals(id)).toList();
        this.changes++;
        this.onDisk(() -> this.store.delete(here, id));
        return true;
    }

    /** Deletes this world's reports and pictures, all but the running job's. */
    public void deleteAll() {
        String here = this.world;
        if (here == null) {
            return;
        }
        this.ended = List.of();
        this.changes++;
        String keep = this.watch == null ? null : this.watch.id;
        this.onDisk(() -> this.store.deleteAll(here, keep));
    }

    /**
     * Keeps the webhook's address, for the settings screen's field. Only a Discord webhook's https address is taken; it
     * goes to the system's own store for secrets and is never shown again but for its last four characters.
     *
     * @return null when it is kept, else why not, for under the field
     */
    public @Nullable String setWebhook(String pasted) {
        WebhookAddress address = WebhookAddress.of(pasted);
        if (address == null) {
            return JelloText.t("ai.report.webhook.wrong", "That isn't a Discord webhook. It starts with https://discord.com/api/webhooks/");
        }
        if (!this.vault().write(WebhookAddress.TARGET, address.secret())) {
            return JelloText.t("ai.report.webhook.notKept", "{0} didn't take it", this.vault().displayName());
        }
        this.webhookShown = address.masked();
        this.changes++;
        return null;
    }

    /** Forgets the address and turns the messages off. */
    public void removeWebhook() {
        this.vault().delete(WebhookAddress.TARGET);
        this.webhookShown = null;
        this.settings.set(ReportSettings.Switch.DISCORD, false);
        this.changes++;
    }

    /** "discord.com/api/webhooks/…7e21", or null when none is set. */
    public @Nullable String webhook() {
        return this.webhookShown;
    }

    /** Whether the address is still there after a restart; else it is kept in memory only. */
    public boolean webhookStays() {
        return this.vault().persistent();
    }

    /** Sends a test message, also while messages are off; {@code say} hears how it went, on the client thread. */
    public void testDiscord(Consumer<String> say) {
        if (this.webhookShown == null) {
            say.accept(noWebhook());
            return;
        }
        this.discord.send(0, () -> new DiscordMessage(DiscordMessage.test(), null), result -> Minecraft.getInstance().execute(() ->
                say.accept(switch (result) {
                    case SENT -> JelloText.t("ai.report.discord.sent", "The test message is on Discord.");
                    case NO_ADDRESS -> noWebhook();
                    case GONE -> gone();
                    case TOO_MANY -> JelloText.t("ai.report.discord.tooMany", "Too many messages in the last hour. Try again later.");
                    case FAILED -> JelloText.t("ai.report.discord.failed", "Discord couldn't be reached.");
                })));
    }

    private static String noWebhook() {
        return JelloText.t("ai.report.discord.none", "No webhook is set. Paste its address in Jello AI's settings.");
    }

    private static String gone() {
        return JelloText.t("ai.report.discord.gone", "Discord doesn't know the webhook any more. Paste a new address in Jello AI's settings.");
    }

    // =================================================================================================================
    // The job
    // =================================================================================================================

    private final class Watcher implements AiListener {
        @Override
        public void jobStarted(long id, JobSpec spec) {
            AiReports.this.enter(Minecraft.getInstance());
            long now = System.currentTimeMillis();
            Minecraft mc = Minecraft.getInstance();
            AiReports.this.watch = new JobWatch(ReportStore.newId(now), id, spec, AiReports.this.engine.origin(), now,
                    mc.level == null ? null : mc.level.dimension());
            AiReports.this.taken.clear();
            AiReports.this.guided = false;
            AiReports.this.dead = false;
            AiReports.this.saidWaiting = false;
            AiReports.this.look(now, true);
            AiReports.this.saveRunning(now);
        }

        @Override
        public void statusChanged(AiStatus previous, AiStatus current) {
            JobWatch job = AiReports.this.watch;
            if (job == null || current.jobId() != job.jobId()) {
                return;
            }
            long now = System.currentTimeMillis();
            AiReports.this.guided |= current.phase() == AiStatus.Phase.GUIDING;
            JobReport.Picture.Moment moment = job.changed(now, current);
            if (current.phase() == AiStatus.Phase.DONE && current.finished() != null) {
                AiReports.this.finished(now, job, current.finished());
                return;
            }
            if (AiReports.this.taken.isEmpty() && current.active()) {
                AiReports.this.picture(now, JobReport.Picture.Moment.START);
            }
            if (moment != null) {
                AiReports.this.picture(now, moment);
                AiReports.this.saidWaiting = false;
                AiReports.this.saveRunning(now);
            }
        }

        @Override
        public void answered(long jobId, AiChoice choice) {
            JobWatch job = AiReports.this.watch;
            if (job != null && job.jobId() == jobId) {
                long now = System.currentTimeMillis();
                job.answered(now, choice, now - AiReports.this.lastInput < 3_000);
            }
        }

        @Override
        public void died(long jobId, @Nullable BlockPos at) {
            JobWatch job = AiReports.this.watch;
            if (job == null || job.jobId() != jobId) {
                return;
            }
            long now = System.currentTimeMillis();
            Minecraft mc = Minecraft.getInstance();
            job.died(now, mc.level == null ? null : mc.level.dimension().identifier().toString(), at);
            AiReports.this.dead = true;
            AiReports.this.lastAt = at != null ? at : AiReports.this.lastAt;
            AiReports.this.picture(now, JobReport.Picture.Moment.DEATH);
            JobReport report = job.running(now);
            AiReports.this.save(report);
            if (report.record().spec() instanceof JobSpec.Goal goal && goal.away().recover()) {
                AiReports.this.message(DiscordMessage.Kind.DIED, report); // Any other job ends now, and that says it.
            }
        }
    }

    /** The report goes wrong: a line in the log, and the job goes on as if there were no report. */
    private static void safely(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            if (!complained) {
                complained = true;
                LOGGER.error("Jello AI's report", e);
            }
        }
    }

    private record Guarded(AiListener to) implements AiListener {
        @Override
        public void jobStarted(long id, JobSpec spec) {
            safely(() -> this.to.jobStarted(id, spec));
        }

        @Override
        public void statusChanged(AiStatus previous, AiStatus current) {
            safely(() -> this.to.statusChanged(previous, current));
        }

        @Override
        public void answered(long jobId, AiChoice choice) {
            safely(() -> this.to.answered(jobId, choice));
        }

        @Override
        public void died(long jobId, @Nullable BlockPos at) {
            safely(() -> this.to.died(jobId, at));
        }
    }

    private void finished(long now, JobWatch job, JobRecord record) {
        boolean died = this.dead; // looking forgets it once they live again
        this.look(now, true);
        this.watch = null;
        Minecraft mc = Minecraft.getInstance();
        JobReport.End end = switch (record.outcome()) {
            case DONE -> JobReport.End.DONE;
            case FAILED -> JobReport.End.FAILED;
            case STOPPED -> died ? JobReport.End.DIED
                    : mc.level == null && mc.gui.screen() instanceof DisconnectedScreen ? JobReport.End.LOST_CONNECTION : JobReport.End.STOPPED;
        };
        JobReport report = job.ended(record, end);
        if (this.closing && end == JobReport.End.STOPPED) {
            report = ReportStore.cutOff(report);
        }
        if (mc.level != null && !this.closing && !died && this.taken.getOrDefault(JobReport.Picture.Moment.END, 0) == 0) {
            this.picture(job, now, JobReport.Picture.Moment.END);
        }
        List<JobReport> all = new ArrayList<>(this.ended.size() + 1);
        all.add(report);
        all.addAll(this.ended);
        this.ended = List.copyOf(all.subList(0, Math.min(all.size(), this.settings.keep())));
        this.changes++;
        this.save(report);
        DiscordMessage.Kind kind = DiscordMessage.kind(report.end());
        if (kind != null) {
            this.message(kind, report);
        }
    }

    private void saveRunning(long now) {
        if (this.watch != null) {
            this.savedAt = now;
            this.save(this.watch.running(now));
        }
    }

    private void save(JobReport report) {
        String here = this.world;
        if (here != null) {
            this.onDisk(() -> this.store.save(here, report));
        }
    }

    // ---- pictures ----------------------------------------------------------------------------------------------

    private void picture(long now, JobReport.Picture.Moment moment) {
        if (this.watch != null) {
            this.picture(this.watch, now, moment);
        }
    }

    private void picture(JobWatch job, long now, JobReport.Picture.Moment moment) {
        int most = switch (moment) {
            case START, FIRST_ITEM, END -> 1;
            case DEATH, STOP -> 2;
        };
        String here = this.world;
        // One place is left for the end.
        int all = this.taken.values().stream().mapToInt(Integer::intValue).sum();
        if (here == null || this.guided || this.taken.getOrDefault(moment, 0) >= most || !this.settings.on(ReportSettings.Switch.PICTURES)
                || moment != JobReport.Picture.Moment.END && all >= ReportStore.MAX_PICTURES - 1) {
            return;
        }
        this.taken.merge(moment, 1, Integer::sum);
        boolean people = this.others();
        this.camera.take(now, jpeg -> {
            try {
                JobReport.Picture made = this.store.addPicture(here, job.id, now, moment, people, jpeg);
                if (made != null) {
                    Minecraft.getInstance().execute(() -> this.pictureMade(job.id));
                }
            } catch (IOException e) {
                LOGGER.warn("Could not keep a picture ({})", e.getClass().getSimpleName());
            }
        });
    }

    /** Another player is around, so a picture may show them. */
    private boolean others() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.level.players().stream().anyMatch(p -> p != mc.player);
    }

    /** A picture came after the job was over: it goes with the report that is shown. */
    private void pictureMade(String id) {
        this.changes++;
        String here = this.world;
        if (here == null || this.ended.stream().noneMatch(r -> r.id().equals(id))) {
            return;
        }
        this.onDisk(() -> {
            List<JobReport.Picture> pictures = this.store.pictures(here, id);
            Minecraft.getInstance().execute(() -> {
                this.ended = this.ended.stream().map(r -> r.id().equals(id) ? r.withPictures(pictures) : r).toList();
                this.changes++;
            });
        });
    }

    // ---- Discord -----------------------------------------------------------------------------------------------

    private void message(DiscordMessage.Kind kind, JobReport report) {
        if (!this.settings.on(ReportSettings.Switch.DISCORD) || !this.settings.on(kind.when) || this.guided || this.closing) {
            return;
        }
        this.gatherNames();
        Scrub scrub = this.scrub();
        String text = DiscordMessage.write(kind, report, scrub, this.lastAt, this.server);
        String here = this.world;
        boolean picture = this.settings.on(ReportSettings.Switch.SEND_PICTURE) && here != null;
        this.discord.send(picture ? PICTURE_MS : 0,
                () -> new DiscordMessage(text, picture ? this.store.lastPicture(here, report.id(), scrub.names()) : null),
                result -> {
                    if (result == DiscordSender.Result.GONE) {
                        Minecraft.getInstance().execute(() -> JelloAiEngine.chatLine(gone()));
                    }
                });
    }

    /** On the sender's thread. */
    private @Nullable URI address() {
        WebhookAddress address = TEST_RUN ? null : WebhookAddress.of(this.vault().read(WebhookAddress.TARGET));
        return address == null ? null : address.uri();
    }

    private synchronized TokenVault vault() {
        if (this.vault == null) {
            this.vault = TEST_RUN ? new MemoryVault() : TokenVault.open("Jello AI report", "Jello: Discord webhook for Jello AI's report");
        }
        return this.vault;
    }

    // =================================================================================================================
    // Client tick
    // =================================================================================================================

    private void tick(Minecraft mc) {
        this.ticks++;
        long now = System.currentTimeMillis();
        this.enter(mc);
        this.input(mc);
        if (this.input) {
            this.input = false;
            this.lastInput = now;
            this.moved(now);
        }
        if (this.ticks % 20 == 0) {
            this.gatherNames();
        }
        JobWatch job = this.watch;
        if (job != null && mc.player != null) {
            this.look(now, this.ticks % 20 == 0);
            if (job.leaving()) { // It logs off right after the last tick: nothing is drawn any more then.
                this.picture(now, JobReport.Picture.Moment.END);
            }
            if (!this.saidWaiting && job.waiting(now) >= WAITING_MS && !(this.engine.status().job() instanceof JobSpec.Goal)) {
                this.saidWaiting = true;
                this.message(DiscordMessage.Kind.STUCK, job.running(now));
            }
            if (now - this.savedAt >= SAVE_MS) {
                this.saveRunning(now);
            }
        }
        if (this.clock != null && now - this.awaySaved >= SAVE_MS && this.clock.lastMove() > this.awaySaved) {
            this.saveAway(now);
        }
    }

    private void look(long now, boolean bag) {
        JobWatch job = this.watch;
        LocalPlayer player = Minecraft.getInstance().player;
        if (job == null) {
            return;
        }
        if (player == null || player.isDeadOrDying()) {
            job.look(now, this.engine.status(), null, null, null, 0);
            return;
        }
        ItemStack hand = player.getMainHandItem();
        JobWatch.Held held = hand.isEmpty() ? null : new JobWatch.Held(player.getInventory().getSelectedSlot(),
                BuiltInRegistries.ITEM.getKey(hand.getItem()).toString(), hand.isDamageableItem() ? ItemModuleUtil.remainingDurability(hand) : -1);
        job.look(now, this.engine.status(), player.blockPosition(), bag ? JelloAiEngine.bag() : null, held,
                this.engine.settings().neverBreakTool() ? this.engine.settings().toolFloor() : 0);
        if (bag) {
            this.lastAt = player.blockPosition();
        }
        if (this.ticks % 20 == 0) {
            this.dead = false;
        }
    }

    /** The world the player is in now: its reports come from disk. */
    private void enter(Minecraft mc) {
        ClientPacketListener now = mc.getConnection();
        if (now == null || mc.level == null || mc.player == null || now == this.connection || Client.getInstance().waypointsManager == null) {
            return;
        }
        this.connection = now;
        ServerData data = mc.getSingleplayerServer() == null ? mc.getCurrentServer() : null;
        this.server = data != null ? data.ip : mc.getSingleplayerServer() != null ? mc.getSingleplayerServer().getWorldData().getLevelName() : null;
        this.servers.clear();
        if (data != null) {
            this.servers.add(data.ip);
            this.servers.add(data.ip.replaceFirst(":\\d+$", ""));
            this.servers.add(data.name);
        }
        String next = ReportStore.world(Client.getInstance().waypointsManager.getWorldKey());
        if (next.equals(this.world)) {
            return;
        }
        this.saveAway(System.currentTimeMillis());
        this.world = next;
        this.names.clear();
        this.ended = List.of();
        this.clock = null;
        this.engine.clearHistory();
        this.changes++;
        this.onDisk(() -> {
            List<JobReport> kept = this.store.load(next);
            AwayClock.Saved away = this.store.loadAway(next);
            mc.execute(() -> {
                if (next.equals(this.world)) {
                    this.loaded(kept, away);
                }
            });
        });
    }

    private void loaded(List<JobReport> kept, AwayClock.@Nullable Saved away) {
        List<JobReport> old = kept.stream().filter(r -> !r.running()).toList();
        List<JobRecord> records = this.engine.historyFrom(old.stream().map(JobReport::record).toList());
        List<JobReport> all = new ArrayList<>(this.ended);
        for (int i = 0; i < old.size(); i++) {
            all.add(old.get(i).with(records.get(i), old.get(i).end()));
        }
        this.ended = List.copyOf(all);
        this.clock = away != null ? new AwayClock(away) : new AwayClock(System.currentTimeMillis());
        this.changes++;
    }

    // ---- the player --------------------------------------------------------------------------------------------

    /** Keys and the mouse as the player moves them; what Jello AI does with the player doesn't come through here. */
    private void input(Minecraft mc) {
        double x = MouseCompat.xpos(mc.mouseHandler);
        double y = MouseCompat.ypos(mc.mouseHandler);
        if (mc.gui.screen() != this.screen) {
            this.screen = mc.gui.screen();
            this.screenAt = this.ticks;
        }
        if (this.keys.moved() || (x != this.mouseX || y != this.mouseY) && mc.getWindow().isFocused() && this.ticks - this.screenAt > SCREEN_TICKS) {
            this.input = true;
        }
        this.mouseX = x;
        this.mouseY = y;
    }

    /** Key presses and the wheel, from the game's own handlers. */
    public static final class Input {
        private final AiReports reports;

        Input(AiReports reports) {
            this.reports = reports;
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            if (event.getBlockPos() == null) { // a position marks a press that a module made
                this.reports.input = true;
            }
        }

        @EventTarget
        public void onWheel(EventMouse event) {
            this.reports.input = true;
        }
    }

    private void moved(long now) {
        if (this.clock == null) {
            return;
        }
        AwayClock.Window away = this.clock.moved(now, this.ended);
        if (away == null) {
            return;
        }
        this.saveAway(now);
        if (away.toMs() - away.fromMs() >= LONG_AWAY_MS && this.settings.on(ReportSettings.Switch.AWAY_CARD)) {
            JelloAiEngine.chatLine(ReportWords.awayHead(AwaySummary.of(away, this.reports()), now) + ". "
                    + JelloText.t("ai.report.away.hint", "Say .ai report away for the rest."));
        }
    }

    private void saveAway(long now) {
        String here = this.world;
        AwayClock.Saved away = this.clock == null ? null : this.clock.saved();
        if (here != null && away != null) {
            this.awaySaved = now;
            this.onDisk(() -> this.store.saveAway(here, away));
        }
    }

    /** Everyone seen on this server: their names don't leave the computer unless the player says so. */
    private void gatherNames() {
        Minecraft mc = Minecraft.getInstance();
        this.names.add(mc.getUser().getName());
        ClientPacketListener c = mc.getConnection();
        if (c == null || mc.level == null || this.names.size() > MAX_NAMES) {
            return;
        }
        for (PlayerInfo info : c.getOnlinePlayers()) {
            this.names.add(info.getProfile().name());
        }
        for (Player player : mc.level.players()) {
            this.names.add(player.getGameProfile().name());
        }
    }

    // =================================================================================================================
    // The end of the game, and the disk
    // =================================================================================================================

    /** The game closes: the job that ends now was cut off by it. Before the engine lets go of its job. */
    public void closing() {
        this.closing = true;
    }

    /** Writes what is left to write, then lets a message on its way go out. */
    public void close() {
        this.saveAway(System.currentTimeMillis());
        this.disk.shutdown();
        try {
            if (!this.disk.awaitTermination(CLOSE_MS, TimeUnit.MILLISECONDS)) {
                LOGGER.warn("The last report may not be on disk");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        this.discord.close(CLOSE_MS);
    }

    @FunctionalInterface
    private interface DiskWork {
        void run() throws IOException;
    }

    private void onDisk(DiskWork work) {
        try {
            this.disk.execute(() -> {
                try {
                    work.run();
                } catch (IOException | RuntimeException e) {
                    LOGGER.warn("Jello AI's reports: {}", e.getClass().getSimpleName());
                }
            });
        } catch (RejectedExecutionException e) {
            // The game is closing.
        }
    }
}
