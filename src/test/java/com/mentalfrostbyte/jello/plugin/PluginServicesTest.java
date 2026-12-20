package com.mentalfrostbyte.jello.plugin;

import com.mentalfrostbyte.jello.i18n.JelloLanguage;
import com.mentalfrostbyte.jello.plugin.api.SeedOffer;
import com.mentalfrostbyte.jello.util.vault.MemoryVault;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What plugin API 2 adds besides screens: tasks that end with the plugin, secrets, translations, seeds, screen names. */
class PluginServicesTest {
    @TempDir
    Path dir;

    private final List<String> errors = new CopyOnWriteArrayList<>();
    private final CountDownLatch failed = new CountDownLatch(1);
    private final PluginTasksImpl tasks = new PluginTasksImpl("test", Runnable::run, (what, exception) -> {
        this.errors.add(what + ": " + exception.getMessage());
        this.failed.countDown();
    });

    @AfterEach
    void stop() {
        this.tasks.close();
    }

    private static void await(CountDownLatch latch) throws InterruptedException {
        assertTrue(latch.await(10, TimeUnit.SECONDS));
    }

    @Test
    void tasksRunOnDaemonThreadsOfThePlugin() throws InterruptedException {
        this.tasks.open();
        CountDownLatch ran = new CountDownLatch(3);
        List<Thread> threads = new CopyOnWriteArrayList<>();
        Runnable task = () -> {
            threads.add(Thread.currentThread());
            ran.countDown();
        };
        this.tasks.background(task);
        this.tasks.after(Duration.ofMillis(5), task);
        Future<?> repeating = this.tasks.every(Duration.ofMillis(5), task);
        await(ran);
        repeating.cancel(false);
        for (Thread thread : threads) {
            assertTrue(thread.isDaemon());
            assertTrue(thread.getName().startsWith("Jello/Plugin/test/"), thread.getName());
        }
        assertTrue(this.errors.isEmpty(), this.errors.toString());
    }

    @Test
    void anErrorInATaskIsReportedOnce() throws InterruptedException {
        this.tasks.open();
        this.tasks.background(() -> {
            throw new IllegalStateException("boom");
        });
        await(this.failed);
        assertEquals(List.of("a background task: boom"), this.errors);
    }

    @Test
    void stoppingInterruptsWhatRunsAndBlamesNobody() throws InterruptedException {
        this.tasks.open();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch ended = new CountDownLatch(1);
        this.tasks.background(() -> {
            started.countDown();
            try {
                Thread.sleep(60_000L);
            } catch (InterruptedException exception) {
                ended.countDown();
                throw new IllegalStateException("interrupted");
            }
        });
        await(started);
        this.tasks.close();
        await(ended);
        assertTrue(this.errors.isEmpty(), this.errors.toString());

        AtomicBoolean ran = new AtomicBoolean();
        assertTrue(this.tasks.background(() -> ran.set(true)).isCancelled());
        this.tasks.client(() -> ran.set(true));
        assertFalse(ran.get(), "nothing starts after the plugin stopped");
    }

    @Test
    void tasksWorkAgainWhenThePluginIsTurnedBackOn() throws InterruptedException {
        this.tasks.open();
        this.tasks.close();
        this.tasks.open();
        CountDownLatch ran = new CountDownLatch(1);
        this.tasks.background(ran::countDown);
        await(ran);
    }

    @Test
    void onLoadIsTooEarlyForTasks() {
        assertThrows(IllegalStateException.class, () -> this.tasks.background(() -> {
        }));
    }

    @Test
    void secretsOfTwoPluginsStayApart() {
        MemoryVault vault = new MemoryVault();
        PluginSecretsImpl one = new PluginSecretsImpl("one", vault);
        PluginSecretsImpl two = new PluginSecretsImpl("two", vault);
        assertTrue(one.save("token", "a"));
        assertNull(two.read("token"));
        assertEquals("a", vault.read("Jello/plugin/one/token"));
        assertTrue(two.delete("token"));
        assertEquals("a", one.read("token"));
        for (String bad : List.of("", "../one/token", "Token", "a/b")) {
            assertThrows(IllegalArgumentException.class, () -> two.read(bad), bad);
        }
    }

    @Test
    void textComesFromThePluginsOwnFiles() throws IOException {
        Path file = this.dir.resolve("assets/my-plugin/i18n/de.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"hello\": \"Hallo {0}\"}");
        PluginTexts texts = new PluginTexts("my-plugin", name -> Optional.of(this.dir.resolve(name)).filter(Files::exists));
        assertEquals("Hallo Steve", texts.text(JelloLanguage.GERMAN, "hello", "Hello {0}", "Steve"));
        assertEquals("Hello Steve", texts.text(JelloLanguage.ENGLISH, "hello", "Hello {0}", "Steve"));
        assertEquals("Hello Steve", texts.text(JelloLanguage.FRENCH, "hello", "Hello {0}", "Steve"), "no French file");
        assertEquals("Bye", texts.text(JelloLanguage.GERMAN, "bye", "Bye"), "not in the German file");
    }

    @Test
    void aSeedThePlayerSetIsNeverReplaced() {
        assertEquals(SeedOffer.NO_SERVER, PluginContextImpl.offer(false, false, OptionalLong.empty(), 1L));
        assertEquals(SeedOffer.LEGIT, PluginContextImpl.offer(true, true, OptionalLong.empty(), 1L));
        assertEquals(SeedOffer.SAVED, PluginContextImpl.offer(true, false, OptionalLong.empty(), 1L));
        assertEquals(SeedOffer.SAME, PluginContextImpl.offer(true, false, OptionalLong.of(1L), 1L));
        assertEquals(SeedOffer.KEPT, PluginContextImpl.offer(true, false, OptionalLong.of(2L), 1L));
    }

    @Test
    void aScreenNameIsNeverTakenTwice() {
        assertEquals("Steps", PluginManager.screenName("Steps", "Walker", Set.of("Click GUI")));
        assertEquals("Stats (Walker)", PluginManager.screenName("Stats", "Walker", Set.of("Stats")));
        assertEquals("Stats (Walker 2)", PluginManager.screenName("Stats", "Walker", Set.of("Stats", "Stats (Walker)")));
        assertNotNull(PluginManager.screenNames());
    }
}
