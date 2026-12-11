package team.sdhq.eventBus;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HigherPriority;
import team.sdhq.eventBus.annotations.priority.HighestPriority;
import team.sdhq.eventBus.annotations.priority.LowerPriority;
import team.sdhq.eventBus.annotations.priority.LowestPriority;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventBusTest {
    static class TestEvent extends Event {
        final List<String> log = Collections.synchronizedList(new ArrayList<>());
        boolean cancelled;
    }

    static class SubEvent extends TestEvent {
    }

    @BeforeEach
    @AfterEach
    void clear() {
        EventBus.clear();
    }

    // ---- priority order

    static class Prioritised {
        @EventTarget
        @LowestPriority
        void lowest(TestEvent e) {
            e.log.add("5");
        }

        @EventTarget
        void normal(TestEvent e) {
            e.log.add("3");
        }

        @EventTarget
        @HighestPriority
        void highest(TestEvent e) {
            e.log.add("1");
        }

        @EventTarget
        @LowerPriority
        void lower(TestEvent e) {
            e.log.add("4");
        }

        @EventTarget
        @HigherPriority
        void higher(TestEvent e) {
            e.log.add("2");
        }
    }

    @Test
    void listenersRunInPriorityOrder() {
        EventBus.register(new Prioritised());
        TestEvent event = new TestEvent();
        EventBus.call(event);
        assertEquals(List.of("1", "2", "3", "4", "5"), event.log);
    }

    static class Named {
        final String name;

        Named(String name) {
            this.name = name;
        }

        @EventTarget
        void on(TestEvent e) {
            e.log.add(this.name);
        }
    }

    static class HighNamed extends Named {
        HighNamed(String name) {
            super(name);
        }

        @EventTarget
        @HighestPriority
        void high(TestEvent e) {
            e.log.add(this.name);
        }
    }

    @Test
    void samePriorityRunsInRegistrationOrderAcrossOwners() {
        EventBus.register(new Named("a"));
        EventBus.register(new HighNamed("high"));
        EventBus.register(new Named("b"));
        EventBus.register(new Named("c"));
        TestEvent event = new TestEvent();
        EventBus.call(event);
        assertEquals(List.of("high", "a", "b", "c"), event.log);
    }

    // ---- cancel semantics

    static class Canceller {
        @EventTarget
        @HighestPriority
        void cancel(TestEvent e) {
            e.cancelled = true;
            e.log.add("cancel");
        }
    }

    static class LateListener {
        @EventTarget
        @LowestPriority
        void after(TestEvent e) {
            e.log.add("late:" + e.cancelled);
            e.cancelled = false;
        }
    }

    @Test
    void cancelDoesNotStopLaterListeners() {
        EventBus.register(new Canceller());
        EventBus.register(new LateListener());
        TestEvent event = new TestEvent();
        EventBus.call(event);
        assertEquals(List.of("cancel", "late:true"), event.log);
        assertFalse(event.cancelled, "a later listener may un-cancel");
    }

    // ---- keying

    @Test
    void twoInstancesOfOneClassAreBothCalledAndUnregisteredSeparately() {
        Named first = new Named("first");
        Named second = new Named("second");
        EventBus.register(first);
        EventBus.register(second);

        TestEvent event = new TestEvent();
        EventBus.call(event);
        assertEquals(List.of("first", "second"), event.log);

        EventBus.unregister(first);
        TestEvent after = new TestEvent();
        EventBus.call(after);
        assertEquals(List.of("second"), after.log);
    }

    @Test
    void registeringTwiceIsANoOp() {
        Named listener = new Named("x");
        EventBus.register(listener);
        EventBus.register(listener);
        TestEvent event = new TestEvent();
        EventBus.call(event);
        assertEquals(List.of("x"), event.log);

        EventBus.unregister(listener);
        assertFalse(EventBus.hasListeners(TestEvent.class));
    }

    // ---- old discovery and dispatch rules

    static class Parent {
        @EventTarget
        void inherited(TestEvent e) {
            e.log.add("parent");
        }
    }

    static class Child extends Parent {
        @EventTarget
        void own(TestEvent e) {
            e.log.add("child");
        }
    }

    @Test
    void onlyDeclaredMethodsAreRegistered() {
        EventBus.register(new Child());
        TestEvent event = new TestEvent();
        EventBus.call(event);
        assertEquals(List.of("child"), event.log);
    }

    @Test
    void dispatchMatchesTheExactEventClass() {
        EventBus.register(new Named("super"));
        SubEvent event = new SubEvent();
        EventBus.call(event);
        assertTrue(event.log.isEmpty(), "a TestEvent listener must not receive a SubEvent");
    }

    static class Odd {
        @EventTarget
        private void privateListener(TestEvent e) {
            e.log.add("private");
        }

        @EventTarget
        String returnsValue(TestEvent e) {
            e.log.add("returns");
            return "ignored";
        }

        @EventTarget
        static void staticIgnored(TestEvent e) {
            e.log.add("static");
        }

        @EventTarget
        void twoParams(TestEvent e, int x) {
            e.log.add("two");
        }

        @EventTarget
        void notAnEvent(String s) {
        }

        void notAnnotated(TestEvent e) {
            e.log.add("plain");
        }
    }

    @Test
    void privateAndNonVoidListenersWorkAndInvalidOnesAreSkipped() {
        EventBus.register(new Odd());
        TestEvent event = new TestEvent();
        EventBus.call(event);
        List<String> sorted = new ArrayList<>(event.log);
        Collections.sort(sorted);
        assertEquals(List.of("private", "returns"), sorted);
    }

    static class Thrower {
        @EventTarget
        @HighestPriority
        void boom(TestEvent e) {
            e.log.add("boom");
            throw new IllegalStateException("listener failure (expected in this test)");
        }
    }

    @Test
    void exceptionsAreContainedAndLaterListenersStillRun() {
        EventBus.register(new Thrower());
        EventBus.register(new Named("after"));
        TestEvent event = new TestEvent();
        EventBus.call(event);
        assertEquals(List.of("boom", "after"), event.log);
    }

    // ---- mutation during dispatch

    static class Toggler {
        final Named victim;
        final Named newcomer;

        Toggler(Named victim, Named newcomer) {
            this.victim = victim;
            this.newcomer = newcomer;
        }

        @EventTarget
        @HighestPriority
        void toggle(TestEvent e) {
            EventBus.unregister(this.victim);
            EventBus.register(this.newcomer);
            e.log.add("toggle");
        }
    }

    @Test
    void registerAndUnregisterDuringDispatchAreSafe() {
        Named victim = new Named("victim");
        Named newcomer = new Named("newcomer");
        EventBus.register(new Toggler(victim, newcomer));
        EventBus.register(victim);

        TestEvent first = new TestEvent();
        EventBus.call(first);
        assertEquals(List.of("toggle"), first.log, "unregistered mid-dispatch: not called; registered mid-dispatch: next time");

        TestEvent second = new TestEvent();
        EventBus.call(second);
        assertEquals(List.of("toggle", "newcomer"), second.log);
    }

    // ---- concurrency

    static class Counter {
        final AtomicInteger calls;

        Counter(AtomicInteger calls) {
            this.calls = calls;
        }

        @EventTarget
        void on(TestEvent e) {
            this.calls.incrementAndGet();
        }
    }

    @Test
    void concurrentRegisterUnregisterAndCall() throws Exception {
        AtomicInteger stableCalls = new AtomicInteger();
        Counter stable = new Counter(stableCalls);
        EventBus.register(stable);

        int threads = 8;
        int iterations = 2_000;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CyclicBarrier start = new CyclicBarrier(threads);
        AtomicBoolean failed = new AtomicBoolean();
        List<Future<?>> futures = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            boolean caller = t % 2 == 0;
            futures.add(pool.submit(() -> {
                start.await();
                AtomicInteger churnCalls = new AtomicInteger();
                for (int i = 0; i < iterations; i++) {
                    if (caller) {
                        EventBus.call(new TestEvent());
                    } else {
                        Counter churn = new Counter(churnCalls);
                        EventBus.register(churn);
                        EventBus.call(new TestEvent());
                        EventBus.unregister(churn);
                    }
                }
                return null;
            }));
        }

        for (Future<?> future : futures) {
            try {
                future.get(60, TimeUnit.SECONDS);
            } catch (Exception exception) {
                failed.set(true);
                throw exception;
            }
        }
        pool.shutdown();
        assertFalse(failed.get());

        // Every dispatch reached the always-registered listener exactly once.
        assertEquals(threads * iterations, stableCalls.get());

        // Only the stable listener is left.
        TestEvent event = new TestEvent();
        AtomicInteger before = new AtomicInteger(stableCalls.get());
        EventBus.call(event);
        assertEquals(before.get() + 1, stableCalls.get());
        EventBus.unregister(stable);
        assertFalse(EventBus.hasListeners(TestEvent.class));
    }

    @Test
    void callFromManyThreadsWhileRegistering() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        Thread caller = new Thread(() -> {
            while (done.getCount() > 0) {
                EventBus.call(new TestEvent());
            }
        });
        caller.start();
        List<Counter> counters = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            Counter counter = new Counter(calls);
            counters.add(counter);
            EventBus.register(counter);
        }
        done.countDown();
        caller.join(10_000);

        int before = calls.get();
        EventBus.call(new TestEvent());
        assertEquals(before + counters.size(), calls.get());
    }
}
