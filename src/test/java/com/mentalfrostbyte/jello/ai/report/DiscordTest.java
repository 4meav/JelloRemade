package com.mentalfrostbyte.jello.ai.report;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static com.mentalfrostbyte.jello.ai.report.Reports.T0;
import static org.junit.jupiter.api.Assertions.*;

/** Against a server of its own on this computer; Discord is never called. */
class DiscordTest {
    private static final String ID = "123456789012345678";
    private static final String TOKEN = "aB3_-".repeat(13) + "7e21";
    private static final String GOOD = "https://discord.com/api/webhooks/" + ID + "/" + TOKEN;
    private static final BlockPos HERE = new BlockPos(1204, -58, -3310);

    private record Request(String type, String body, long at) {
    }

    private record Answer(int status, String body) {
    }

    private HttpServer server;
    private final BlockingQueue<Request> got = new LinkedBlockingQueue<>();
    private final BlockingQueue<Answer> answers = new LinkedBlockingQueue<>();
    private final BlockingQueue<DiscordSender.Result> results = new LinkedBlockingQueue<>();
    private volatile CountDownLatch hold = new CountDownLatch(0);

    @BeforeAll
    static void boot() {
        MinecraftBootstrap.init();
    }

    @BeforeEach
    void start() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        this.server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        this.server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1);
            this.got.add(new Request(exchange.getRequestHeaders().getFirst("Content-Type"), body, System.currentTimeMillis()));
            try {
                this.hold.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                return;
            }
            Answer answer = this.answers.isEmpty() ? new Answer(200, "{}") : this.answers.poll();
            byte[] out = answer.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(answer.status(), out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        this.server.start();
    }

    @AfterEach
    void stop() {
        this.hold.countDown();
        this.server.stop(0);
    }

    private DiscordSender sender(DiscordSender.Timing timing) {
        URI to = URI.create("http://127.0.0.1:" + this.server.getAddress().getPort() + "/hook");
        return new DiscordSender(() -> to, timing);
    }

    private static DiscordSender.Timing timing(long gap, int perHour) {
        return new DiscordSender.Timing(gap, perHour, List.of(30L, 60L), 2_000, 5_000);
    }

    private void send(DiscordSender s, String text) {
        s.send(0, () -> new DiscordMessage(text, null), this.results::add);
    }

    private DiscordSender.Result result() throws InterruptedException {
        return this.results.poll(10, TimeUnit.SECONDS);
    }

    // ---- the address -------------------------------------------------------------------------------------------

    @Test
    void onlyDiscordsOwnWebhooksAreTaken() {
        for (String ok : List.of(GOOD, " " + GOOD + "\n", GOOD.replace("discord.com", "discordapp.com"), GOOD.replace("/api/", "/api/v10/"),
                GOOD.replace("https://discord.com", "HTTPS://Discord.com"), GOOD + "/")) {
            WebhookAddress a = WebhookAddress.of(ok);
            assertNotNull(a, "taken");
            assertEquals(GOOD + "?wait=true", a.uri().toString());
        }
        for (String no : List.of("", "discord", GOOD.replace("https", "http"), GOOD.replace("discord.com", "discord.com.evil.org"),
                GOOD.replace("discord.com", "evil.org"), GOOD.replace("discord.com", "ptb-discord.com"), GOOD.replace("discord.com", "x.discord.com"),
                GOOD.replace("discord.com", "discord.com@evil.org"), GOOD.replace("discord.com", "me:pw@discord.com"),
                GOOD.replace("discord.com", "discord.com:8443"), GOOD + "?thread_id=1", GOOD + "#x", GOOD + "/../../x", GOOD + "/slack",
                GOOD.replace("/webhooks/", "/channels/"), GOOD.replace(ID, "abc"), "https://discord.com/api/webhooks/" + ID,
                "https:\\\\discord.com\\api\\webhooks\\" + ID, GOOD.replace("discord.com", "dıscord.com"), "x".repeat(5000))) {
            assertNull(WebhookAddress.of(no), no);
        }
        assertNull(WebhookAddress.of(null));
    }

    @Test
    void theAddressIsNeverShownInFull() {
        WebhookAddress a = WebhookAddress.of(GOOD);
        assertTrue(a.masked().endsWith("…7e21"));
        assertFalse(a.masked().contains(TOKEN.substring(0, 10)));
        assertFalse((a + "").contains(TOKEN.substring(0, 5)));
    }

    // ---- the message -------------------------------------------------------------------------------------------

    private static Scrub scrub(boolean coordinates, boolean server, boolean names) {
        return new Scrub(coordinates, server, names, Set.of("play.example.org", "My Friends"), Set.of("Steve", "Alex_99", "_Al"));
    }

    @Test
    void nothingPrivateUnlessSwitchedOn() {
        JobReport failed = Reports.report("r", new JobSpec.Follow("Steve", false, 3, "Follow Steve"), JobReport.End.FAILED,
                "Alex_99 is at 1204, -58, -3310 on play.example.org:25565", null, T0, T0 + 60_000);
        String off = DiscordMessage.write(DiscordMessage.Kind.STUCK, failed, scrub(false, false, false), HERE, "play.example.org");
        for (String secret : List.of("1204", "3310", "58", "example", "25565", "Steve", "Alex", "Overworld")) {
            assertFalse(off.contains(secret), secret + " in: " + off);
        }
        String place = DiscordMessage.write(DiscordMessage.Kind.STUCK, failed, scrub(true, false, false), HERE, "play.example.org");
        assertTrue(place.contains("1204") && !place.contains("example") && !place.contains("Steve"), place);
        String server = DiscordMessage.write(DiscordMessage.Kind.STUCK, failed, scrub(false, true, false), HERE, "play.example.org");
        assertTrue(server.contains("play.example.org") && !server.contains("1204") && !server.contains("Alex"), server);
        String names = DiscordMessage.write(DiscordMessage.Kind.STUCK, failed, scrub(false, false, true), HERE, "play.example.org");
        assertTrue(names.contains("Steve") && !names.contains("1204") && !names.contains("example"), names);
    }

    @Test
    void theGoalsLogAndOwnWordsStayHere() {
        String task = "bring diamonds to the hidden base behind the waterfall";
        AiStatus.Planner planner = new AiStatus.Planner("Model", 4, 0.12, true, false);
        JobReport r = Reports.report("r", Reports.goal(task), JobReport.End.FAILED, "The waterfall is guarded", planner, T0, T0 + 60_000);
        String off = DiscordMessage.write(DiscordMessage.Kind.STUCK, r, scrub(true, true, false), HERE, null);
        assertFalse(off.contains("waterfall") || off.contains("Steve"), off);
        assertTrue(off.contains("$0.12"), off);
        assertFalse(DiscordMessage.write(DiscordMessage.Kind.STUCK, r, scrub(true, true, true), HERE, null).contains("logging off"));
    }

    @Test
    void coordinatesGoInEveryShape() {
        Scrub s = scrub(false, false, false);
        for (String text : List.of("at 1204, -58, -3310", "1204 -58 -3310", "x: 1204 y: −58 z: −3310", "x1204 z-3310", "(1204/−58/-3310)",
                "~1204.5 ~58", "X=1204")) {
            String out = s.clean(text);
            assertFalse(out.matches(".*\\d.*"), text + " -> " + out);
        }
        assertEquals("Mine 32 diamonds", s.clean("Mine 32 diamonds"));
        assertEquals("Stevenson built it", s.clean("Stevenson built it"), "whole names only");
        for (String text : List.of("10.0.0.7:25565", "[2001:db8:0:1::5]:25565", "mc.hidden.net", "MY FRIENDS")) {
            assertEquals("on …", s.clean("on " + text), text);
        }
    }

    @Test
    void nobodyIsPinged() {
        JobReport r = Reports.report("r", new JobSpec.Explore(null, 0, "x"), JobReport.End.FAILED, "@everyone <@123> [a](b) **x**", null, T0, T0);
        String text = DiscordMessage.write(DiscordMessage.Kind.STUCK, r, scrub(true, true, true), null, null);
        assertTrue(text.contains("\\@everyone"), text);
        JsonObject json = JsonParser.parseString(DiscordMessage.json(text)).getAsJsonObject();
        assertEquals(0, json.getAsJsonObject("allowed_mentions").getAsJsonArray("parse").size());
        assertEquals(1, json.getAsJsonObject("allowed_mentions").size());
        assertEquals(text, json.get("content").getAsString());
        JobReport longOne = Reports.report("r", new JobSpec.Explore(null, 0, "x"), JobReport.End.FAILED, "word ".repeat(2000), null, T0, T0);
        assertTrue(DiscordMessage.write(DiscordMessage.Kind.STUCK, longOne, scrub(true, true, true), null, null).length() < 2000);
    }

    @Test
    void whatThePlayerEndedSendsNothing() {
        assertNull(DiscordMessage.kind(JobReport.End.STOPPED));
        assertNull(DiscordMessage.kind(JobReport.End.GAME_CLOSED));
        assertEquals(DiscordMessage.Kind.FINISHED, DiscordMessage.kind(JobReport.End.DONE));
        assertEquals(DiscordMessage.Kind.STUCK, DiscordMessage.kind(JobReport.End.LOST_CONNECTION));
        assertEquals(DiscordMessage.Kind.DIED, DiscordMessage.kind(JobReport.End.DIED));
    }

    @Test
    void everySwitchThatSendsMoreIsOffAtFirst(@TempDir Path folder) {
        ReportSettings s = new ReportSettings(folder.resolve("report.json"), Runnable::run);
        for (ReportSettings.Switch off : List.of(ReportSettings.Switch.DISCORD, ReportSettings.Switch.SEND_COORDINATES,
                ReportSettings.Switch.SEND_SERVER, ReportSettings.Switch.SEND_NAMES, ReportSettings.Switch.SEND_PICTURE)) {
            assertFalse(s.on(off), off.name());
        }
        s.set(ReportSettings.Switch.DISCORD, true);
        s.set(ReportSettings.Switch.WHEN_DIED, false);
        assertEquals(100, s.keep());
        s.setKeep(20);
        assertThrows(IllegalArgumentException.class, () -> s.setKeep(0));
        ReportSettings again = new ReportSettings(folder.resolve("report.json"), Runnable::run);
        assertEquals(20, again.keep());
        assertTrue(again.on(ReportSettings.Switch.DISCORD));
        assertFalse(again.on(ReportSettings.Switch.WHEN_DIED));
        assertFalse(again.on(ReportSettings.Switch.SEND_NAMES));
    }

    // ---- sending -----------------------------------------------------------------------------------------------

    @Test
    void sendsJsonAndAPictureAsAForm(@TempDir Path folder) throws Exception {
        DiscordSender s = this.sender(timing(0, 30));
        this.send(s, "hello");
        assertEquals(DiscordSender.Result.SENT, this.result());
        Request plain = this.got.poll();
        assertEquals("application/json", plain.type());
        assertEquals("hello", JsonParser.parseString(plain.body()).getAsJsonObject().get("content").getAsString());

        Path picture = Files.write(folder.resolve("a.jpg"), "JPEGBYTES".getBytes(StandardCharsets.US_ASCII));
        s.send(0, () -> new DiscordMessage("with", picture), this.results::add);
        assertEquals(DiscordSender.Result.SENT, this.result());
        Request form = this.got.poll();
        assertTrue(form.type().startsWith("multipart/form-data; boundary="));
        assertTrue(form.body().contains("name=\"payload_json\"") && form.body().contains("JPEGBYTES") && form.body().contains("allowed_mentions"));
        assertFalse(form.body().contains("a.jpg"), "not the file's own name");

        s.send(0, () -> new DiscordMessage("gone", folder.resolve("none.jpg")), this.results::add);
        assertEquals(DiscordSender.Result.SENT, this.result(), "goes without the picture");
    }

    @Test
    void triesAgainALittle() throws Exception {
        this.answers.addAll(List.of(new Answer(500, ""), new Answer(429, "{\"retry_after\": 0.3}"), new Answer(204, "")));
        DiscordSender s = this.sender(timing(0, 30));
        this.send(s, "a");
        assertEquals(DiscordSender.Result.SENT, this.result());
        this.got.poll();
        long second = this.got.poll().at();
        assertTrue(this.got.poll().at() - second >= 300, "waits as long as Discord asks");

        this.answers.addAll(List.of(new Answer(500, ""), new Answer(502, ""), new Answer(503, ""), new Answer(200, "")));
        this.send(s, "b");
        assertEquals(DiscordSender.Result.FAILED, this.result());
        assertEquals(3, this.got.size());
        this.answers.clear();
        this.got.clear();

        this.answers.add(new Answer(429, "{\"retry_after\": 3600}"));
        this.send(s, "c");
        assertEquals(DiscordSender.Result.FAILED, this.result(), "no waiting for an hour");
        this.answers.add(new Answer(400, ""));
        this.send(s, "d");
        assertEquals(DiscordSender.Result.FAILED, this.result());
        this.answers.add(new Answer(404, ""));
        this.send(s, "e");
        assertEquals(DiscordSender.Result.GONE, this.result());
        assertEquals(3, this.got.size(), "none of these is sent twice");
    }

    @Test
    void keepsAGapAndAnHourlyLimit() throws Exception {
        DiscordSender s = this.sender(timing(250, 3));
        for (int i = 0; i < 5; i++) {
            this.send(s, "m" + i);
        }
        for (int i = 0; i < 3; i++) {
            assertEquals(DiscordSender.Result.SENT, this.result());
        }
        assertEquals(DiscordSender.Result.TOO_MANY, this.result());
        assertEquals(DiscordSender.Result.TOO_MANY, this.result());
        long first = this.got.poll().at();
        assertTrue(this.got.poll().at() - first >= 200);
        assertEquals(1, this.got.size());
    }

    @Test
    void neverHoldsUpTheGame() throws Exception {
        this.hold = new CountDownLatch(1);
        DiscordSender s = this.sender(timing(0, 30));
        long from = System.nanoTime();
        for (int i = 0; i < 50; i++) {
            this.send(s, "m");
        }
        assertTrue(System.nanoTime() - from < 500_000_000L, "returns at once");
        assertEquals(DiscordSender.Result.TOO_MANY, this.result(), "the queue has an end");
        from = System.nanoTime();
        s.close(400);
        long took = (System.nanoTime() - from) / 1_000_000;
        assertTrue(took < 2_000, "closing waited " + took + " ms");
    }

    @Test
    void whatWaitsStillGoesOutWhenTheGameCloses() throws Exception {
        DiscordSender s = this.sender(timing(60_000, 30));
        this.send(s, "one");
        assertEquals(DiscordSender.Result.SENT, this.result());
        s.send(60_000, () -> new DiscordMessage("two", null), this.results::add);
        s.close(5_000);
        assertEquals(DiscordSender.Result.SENT, this.results.poll());
        this.send(s, "late");
        assertEquals(DiscordSender.Result.TOO_MANY, this.results.poll());
    }

    @Test
    void withoutAnAddressNothingIsSent() throws Exception {
        DiscordSender s = new DiscordSender(() -> null, timing(0, 30));
        this.send(s, "a");
        assertEquals(DiscordSender.Result.NO_ADDRESS, this.result());
        DiscordSender down = new DiscordSender(() -> URI.create("http://127.0.0.1:1/x"), timing(0, 30));
        this.send(down, "a");
        assertEquals(DiscordSender.Result.FAILED, this.result());
    }
}
