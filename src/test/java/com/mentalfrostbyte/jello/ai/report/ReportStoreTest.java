package com.mentalfrostbyte.jello.ai.report;

import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static com.mentalfrostbyte.jello.ai.report.Reports.T0;
import static org.junit.jupiter.api.Assertions.*;

class ReportStoreTest {
    private static final String WORLD = ReportStore.world("server/play.example.org");

    @TempDir
    Path root;

    @BeforeAll
    static void boot() {
        MinecraftBootstrap.init();
    }

    private ReportStore store(int max, long bytes, String owner, String... alive) {
        return new ReportStore(this.root, max, bytes, owner, List.of(alive)::contains);
    }

    private static String id(int n) {
        return ReportStore.newId(T0 + n * 60_000L);
    }

    @Test
    void whatIsSavedComesBackTheSame() throws IOException {
        ReportStore store = this.store(100, 1 << 20, "me");
        JobReport goal = Reports.report(id(1), JobReport.End.DONE, T0, T0 + 5000);
        JobReport walk = Reports.report(id(2), new JobSpec.Explore(Direction.NORTH, 500, "North"), JobReport.End.FAILED, "No way", null, T0, T0 + 9000);
        JobReport go = Reports.report(id(3), JobSpec.GoTo.near(new BlockPos(1, 2, -3), Level.NETHER, "There"), JobReport.End.STOPPED, null, null, T0, T0);
        for (JobReport r : List.of(goal, walk, go)) {
            store.save(WORLD, r);
        }
        assertEquals(List.of(go, walk, goal), this.store(100, 1 << 20, "next").load(WORLD));
        assertEquals(List.of(), store.load(ReportStore.world("server/other.example.org")));
    }

    @Test
    void noFileNameHoldsTheAddress() throws IOException {
        ReportStore store = this.store(100, 1 << 20, "me");
        store.save(WORLD, Reports.report(id(1), JobReport.End.DONE, T0, T0));
        try (Stream<Path> files = Files.walk(this.root)) {
            assertTrue(files.noneMatch(p -> this.root.relativize(p).toString().contains("example")));
        }
    }

    @Test
    void aJobCutOffByTheGameEndedWithIt() throws IOException {
        String id = id(1);
        this.store(100, 1 << 20, "old").save(WORLD, Reports.report(id, JobReport.End.RUNNING, T0, T0 + 8000));

        assertTrue(this.store(100, 1 << 20, "me", "old").load(WORLD).get(0).running(), "another game still runs it");
        assertTrue(this.store(100, 1 << 20, "old").load(WORLD).get(0).running(), "this game runs it");

        JobReport cut = this.store(100, 1 << 20, "me").load(WORLD).get(0);
        assertEquals(JobReport.End.GAME_CLOSED, cut.end());
        assertEquals(JobRecord.Outcome.STOPPED, cut.record().outcome());
        assertNotNull(cut.record().reason());
        assertEquals(T0 + 8000, cut.endedAtMs(), "when it was last seen");
        assertEquals(JobReport.End.GAME_CLOSED, this.store(100, 1 << 20, "old").load(WORLD).get(0).end(), "written down as ended");
    }

    @Test
    void damagedFilesAreLeftOut() throws IOException {
        ReportStore store = this.store(100, 1 << 20, "me");
        JobReport good = Reports.report(id(9), JobReport.End.DONE, T0, T0);
        store.save(WORLD, good);
        String whole = Files.readString(this.root.resolve(WORLD).resolve(good.id()).resolve(ReportStore.FILE));
        List<String> broken = List.of("", "{", "[]", "null", "42", "{}", whole.substring(0, whole.length() / 2),
                whole.replace("\"version\":1", "\"version\":99"), whole.replace("\"kind\":\"Goal\"", "\"kind\":\"Nothing\""),
                whole.replace("\"-58 \"", "x").replace("1 -58 3", "1 b"), "\u0000\u0001\u0002");
        for (int i = 0; i < broken.size(); i++) {
            Path folder = Files.createDirectories(this.root.resolve(WORLD).resolve(id(20 + i)));
            Files.writeString(folder.resolve(ReportStore.FILE), broken.get(i));
        }
        Files.createDirectories(this.root.resolve(WORLD).resolve(id(50)));
        Files.writeString(this.root.resolve(WORLD).resolve("notes.txt"), "mine");
        assertEquals(List.of(good), store.load(WORLD));

        Files.writeString(this.root.resolve(WORLD).resolve("away.json"), "{\"lastMoveMs\":");
        assertNull(store.loadAway(WORLD));
    }

    @Test
    void theOldestGoOverTheCount() throws IOException {
        ReportStore store = this.store(3, 1 << 20, "me");
        for (int i = 0; i < 6; i++) {
            store.save(WORLD, Reports.report(id(i), JobReport.End.DONE, T0 + i, T0 + i));
        }
        assertEquals(List.of(T0 + 5, T0 + 4, T0 + 3), store.load(WORLD).stream().map(JobReport::startedAtMs).toList());
    }

    @Test
    void keepingFewerTakesTheOldOnesWithTheNextReport() throws IOException {
        int[] keep = {100};
        ReportStore store = new ReportStore(this.root, () -> keep[0], 1 << 20, "me", o -> false);
        for (int i = 0; i < 4; i++) {
            store.save(WORLD, Reports.report(id(i), JobReport.End.DONE, T0 + i, T0 + i));
        }
        keep[0] = 2;
        assertEquals(4, store.load(WORLD).size(), "changing your mind costs nothing");
        store.save(WORLD, Reports.report(id(9), JobReport.End.DONE, T0 + 9, T0 + 9));
        assertEquals(List.of(T0 + 9, T0 + 3), store.load(WORLD).stream().map(JobReport::startedAtMs).toList());
    }

    @Test
    void theOldestGoOverTheSizeInAllWorldsWithTheirPictures() throws IOException {
        ReportStore store = this.store(100, 50_000, "me");
        String other = ReportStore.world("local/Old");
        String oldest = id(0);
        store.save(other, Reports.report(oldest, JobReport.End.DONE, T0, T0));
        store.addPicture(other, oldest, T0, JobReport.Picture.Moment.END, false, new byte[30_000]);
        String next = id(1);
        store.save(WORLD, Reports.report(next, JobReport.End.DONE, T0, T0));
        store.addPicture(WORLD, next, T0, JobReport.Picture.Moment.END, false, new byte[30_000]);
        String last = id(2);
        store.save(WORLD, Reports.report(last, JobReport.End.DONE, T0, T0));
        assertEquals(List.of(), store.load(other));
        assertFalse(Files.exists(this.root.resolve(other).resolve(oldest)));
        assertEquals(List.of(last, next), store.load(WORLD).stream().map(JobReport::id).toList());
    }

    @Test
    void picturesBelongToTheirReport() throws IOException {
        ReportStore store = this.store(100, 1 << 20, "me");
        String id = id(1);
        assertNull(store.addPicture(WORLD, id, T0, JobReport.Picture.Moment.START, false, new byte[1]), "no report");
        store.save(WORLD, Reports.report(id, JobReport.End.DONE, T0, T0));
        for (int i = 0; i < ReportStore.MAX_PICTURES + 3; i++) {
            JobReport.Picture made = store.addPicture(WORLD, id, T0 + i, JobReport.Picture.Moment.FIRST_ITEM, i == 5, new byte[]{1});
            assertEquals(i < ReportStore.MAX_PICTURES, made != null);
        }
        List<JobReport.Picture> pictures = store.load(WORLD).get(0).pictures();
        assertEquals(ReportStore.MAX_PICTURES, pictures.size());
        assertEquals(JobReport.Picture.Moment.FIRST_ITEM, pictures.get(0).moment());
        assertEquals(pictures.get(5).file(), store.lastPicture(WORLD, id, true));
        assertEquals(pictures.get(4).file(), store.lastPicture(WORLD, id, false), "not the one with people in it");
        store.delete(WORLD, id);
        assertFalse(Files.exists(pictures.get(0).file().getParent()));
    }

    @Test
    void deleteAllKeepsTheRunningOneAndOnlyTakesReports() throws IOException {
        ReportStore store = this.store(100, 1 << 20, "me");
        String keep = id(1);
        store.save(WORLD, Reports.report(keep, JobReport.End.RUNNING, T0, T0));
        store.save(WORLD, Reports.report(id(2), JobReport.End.DONE, T0, T0));
        Files.createDirectories(this.root.resolve(WORLD).resolve(id(3)));
        Files.writeString(this.root.resolve(WORLD).resolve("notes.txt"), "mine");
        store.deleteAll(WORLD, keep);
        assertEquals(List.of(keep), store.load(WORLD).stream().map(JobReport::id).toList());
        assertTrue(Files.exists(this.root.resolve(WORLD).resolve("notes.txt")));
        assertThrows(IllegalArgumentException.class, () -> store.delete(WORLD, "../../x"));
        assertThrows(IllegalArgumentException.class, () -> store.delete("..", keep));
    }

    @Test
    void theTimeAwayIsKept() throws IOException {
        AwayClock clock = new AwayClock(T0);
        List<JobReport> jobs = List.of(Reports.report(id(1), JobReport.End.DONE, T0 + 10, T0 + 20));
        assertNotNull(clock.moved(T0 + 100, jobs));
        ReportStore store = this.store(100, 1 << 20, "me");
        store.saveAway(WORLD, clock.saved());
        AwayClock again = new AwayClock(store.loadAway(WORLD));
        assertEquals(new AwayClock.Window(T0, T0 + 100), again.window(jobs));
    }
}
