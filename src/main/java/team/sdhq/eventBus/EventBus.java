package team.sdhq.eventBus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HigherPriority;
import team.sdhq.eventBus.annotations.priority.HighestPriority;
import team.sdhq.eventBus.annotations.priority.LowerPriority;
import team.sdhq.eventBus.annotations.priority.LowestPriority;

import java.lang.invoke.CallSite;
import java.lang.invoke.LambdaMetafactory;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sigma's event bus. Originally by Jan (raca@sdhq); the internals were rewritten for the Fabric port, the API and its
 * semantics were kept:
 * <ul>
 *     <li>{@link #register(Object)} picks up the non-static methods <b>declared by the object's own class</b> (not
 *     inherited ones) that are annotated {@link EventTarget} and take exactly one {@link Event} parameter.</li>
 *     <li>Dispatch matches the <b>exact</b> runtime class of the event: a listener for a supertype is not called.</li>
 *     <li>Priority: {@link HighestPriority} 1, {@link HigherPriority} 2, none 3, {@link LowerPriority} 4,
 *     {@link LowestPriority} 5; lower runs first. Within one priority, listeners run in registration order.</li>
 *     <li>Cancelling does <b>not</b> stop later listeners: every listener runs and a later one may un-cancel. Only the
 *     call site reads {@code cancelled} after {@link #call(Event)} returns.</li>
 *     <li>A listener exception is logged (with the owner's class, the method and the stack trace) and never reaches the
 *     caller. An {@link ErrorHandler} may take it first ({@link #setErrorHandler}).</li>
 * </ul>
 * What changed under the hood:
 * <ul>
 *     <li>Listeners are keyed by (instance, method), so two instances of one class are both called, and
 *     {@link #unregister(Object)} removes only that instance. Registering the same instance twice is a no-op.</li>
 *     <li>Per-event copy-on-write listener arrays: {@link #call(Event)} is lock-free and safe from any thread, and a
 *     listener may register or unregister (for example toggle a module) during dispatch. A listener unregistered
 *     mid-dispatch is not called again; one registered mid-dispatch is first called on the next dispatch.</li>
 *     <li>Listeners are invoked through generated lambdas ({@link LambdaMetafactory}) instead of reflection.</li>
 * </ul>
 */
public final class EventBus {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/EventBus");
    private static final Listener[] NO_LISTENERS = new Listener[0];
    private static final MethodType INVOKER_TYPE = MethodType.methodType(void.class, Object.class, Event.class);
    /** TODO(release-remove) {@code jello.event.dev.BusProbe}: per-event-type timing, off unless SIGMA_BUSPROBE is set. */
    private static final boolean PROBE = System.getenv("SIGMA_BUSPROBE") != null;

    /** Event class (exact) to its listeners, sorted by priority then registration order. Replaced, never mutated. */
    private static final Map<Class<? extends Event>, Listener[]> LISTENERS = new ConcurrentHashMap<>();
    /** Write lock for {@link #LISTENERS}. */
    private static final Object LOCK = new Object();
    /** Per-class scan result, computed once. */
    private static final ClassValue<Target[]> TARGETS = new ClassValue<>() {
        @Override
        protected Target[] computeValue(Class<?> type) {
            return scan(type);
        }
    };

    private static volatile ErrorHandler errorHandler;

    private EventBus() {
    }

    /**
     * Registers every {@link EventTarget} method declared by {@code o}'s class, bound to {@code o}.
     *
     * @param o The instance of the class that contains the method(s)
     */
    public static void register(final Object o) {
        Objects.requireNonNull(o, "listener");
        Target[] targets = TARGETS.get(o.getClass());
        if (targets.length == 0) {
            return;
        }

        synchronized (LOCK) {
            for (Target target : targets) {
                Listener[] current = LISTENERS.getOrDefault(target.eventType(), NO_LISTENERS);
                if (indexOf(current, o, target) >= 0) {
                    continue;
                }

                int insertAt = current.length;
                for (int i = 0; i < current.length; i++) {
                    if (current[i].target().priority() > target.priority()) {
                        insertAt = i;
                        break;
                    }
                }

                Listener[] next = new Listener[current.length + 1];
                System.arraycopy(current, 0, next, 0, insertAt);
                next[insertAt] = new Listener(o, target);
                System.arraycopy(current, insertAt, next, insertAt + 1, current.length - insertAt);
                LISTENERS.put(target.eventType(), next);
            }
        }
    }

    /**
     * Removes the listeners that {@link #register(Object)} added for this instance. Other instances of the same class
     * stay registered.
     */
    public static void unregister(final Object o) {
        if (o == null) {
            return;
        }

        Target[] targets = TARGETS.get(o.getClass());
        if (targets.length == 0) {
            return;
        }

        synchronized (LOCK) {
            for (Target target : targets) {
                Listener[] current = LISTENERS.get(target.eventType());
                if (current == null) {
                    continue;
                }

                int index = indexOf(current, o, target);
                if (index < 0) {
                    continue;
                }

                current[index].removed = true;
                if (current.length == 1) {
                    LISTENERS.remove(target.eventType());
                } else {
                    Listener[] next = new Listener[current.length - 1];
                    System.arraycopy(current, 0, next, 0, index);
                    System.arraycopy(current, index + 1, next, index, current.length - index - 1);
                    LISTENERS.put(target.eventType(), next);
                }
            }
        }
    }

    /**
     * Calls every listener registered for the exact class of {@code e}, in priority order.
     *
     * @param e Event that's being passed as an argument
     */
    public static void call(final Event e) {
        if (e == null) {
            return;
        }

        Listener[] listeners = LISTENERS.get(e.getClass());
        if (listeners == null) {
            return;
        }

        if (PROBE) { // TODO(release-remove) dev-only probe, a constant false unless SIGMA_BUSPROBE is set
            long t0 = System.nanoTime();
            long a0 = com.mentalfrostbyte.jello.event.dev.BusProbe.allocated();
            dispatchProbed(listeners, e);
            com.mentalfrostbyte.jello.event.dev.BusProbe.record(e.getClass(), listeners.length, t0, a0);
            return;
        }
        dispatch(listeners, e);
    }

    private static void dispatch(Listener[] listeners, Event e) {
        for (Listener listener : listeners) {
            if (listener.removed) {
                continue;
            }

            try {
                listener.target().invoker().invoke(listener.owner(), e);
            } catch (Throwable throwable) {
                if (!handledElsewhere(listener, throwable)) {
                    LOGGER.error("Exception from listener: {}#{}", listener.owner().getClass().getName(),
                            listener.target().method().getName(), throwable);
                }
            }
        }
    }

    /** TODO(release-remove) {@link #dispatch} with each listener timed for the dev probe. */
    private static void dispatchProbed(Listener[] listeners, Event e) {
        for (Listener listener : listeners) {
            if (listener.removed) {
                continue;
            }

            long t0 = System.nanoTime();
            long a0 = com.mentalfrostbyte.jello.event.dev.BusProbe.allocated();
            try {
                listener.target().invoker().invoke(listener.owner(), e);
            } catch (Throwable throwable) {
                if (!handledElsewhere(listener, throwable)) {
                    LOGGER.error("Exception from listener: {}#{}", listener.owner().getClass().getName(),
                            listener.target().method().getName(), throwable);
                }
            }
            com.mentalfrostbyte.jello.event.dev.BusProbe.recordListener(listener.target().method(), t0, a0);
        }
    }

    /**
     * Sets who else gets a listener's exception first (Jello's plugin loader turns off the plugin that threw). The
     * handler returns true when it dealt with the error; false, or a handler that throws, leaves it to the bus's log.
     */
    public static void setErrorHandler(final ErrorHandler handler) {
        errorHandler = handler;
    }

    private static boolean handledElsewhere(Listener listener, Throwable throwable) {
        ErrorHandler handler = errorHandler;
        if (handler == null) {
            return false;
        }
        try {
            return handler.handle(listener.owner(), listener.target().method(), throwable);
        } catch (Throwable handlerFailure) {
            LOGGER.error("Listener error handler failed", handlerFailure);
            return false;
        }
    }

    /**
     * Whether any listener is registered for exactly this event class. Hot call sites may skip building the event
     * when this is false.
     */
    public static boolean hasListeners(final Class<? extends Event> eventClass) {
        return LISTENERS.containsKey(eventClass);
    }

    /** Test hook: drops every listener. */
    static void clear() {
        synchronized (LOCK) {
            for (Listener[] listeners : LISTENERS.values()) {
                for (Listener listener : listeners) {
                    listener.removed = true;
                }
            }
            LISTENERS.clear();
        }
    }

    /* Utilities */

    private static int indexOf(Listener[] listeners, Object owner, Target target) {
        for (int i = 0; i < listeners.length; i++) {
            if (listeners[i].owner() == owner && listeners[i].target() == target) {
                return i;
            }
        }
        return -1;
    }

    private static Target[] scan(Class<?> type) {
        List<Target> targets = new ArrayList<>();
        for (Method method : type.getDeclaredMethods()) {
            if (Modifier.isStatic(method.getModifiers()) || method.isBridge() || method.isSynthetic()) continue;
            if (!method.isAnnotationPresent(EventTarget.class)) continue;
            if (method.getParameterCount() != 1) continue;

            Class<?> param = method.getParameterTypes()[0];
            if (!Event.class.isAssignableFrom(param)) continue;

            targets.add(new Target(param.asSubclass(Event.class), method, getPriority(method), createInvoker(method)));
        }

        // getDeclaredMethods() order is unspecified; sort so same-priority order within one class is deterministic.
        targets.sort(Comparator.comparing((Target t) -> t.method().getName())
                .thenComparing(t -> t.eventType().getName()));
        return targets.toArray(new Target[0]);
    }

    private static int getPriority(final Method method) {
        if (method.isAnnotationPresent(HighestPriority.class)) {
            return 1;
        } else if (method.isAnnotationPresent(HigherPriority.class)) {
            return 2;
        } else if (method.isAnnotationPresent(LowerPriority.class)) {
            return 4;
        } else if (method.isAnnotationPresent(LowestPriority.class)) {
            return 5;
        } else {
            return 3; // No annotation = normal priority
        }
    }

    private static Invoker createInvoker(Method method) {
        MethodHandle handle;
        MethodHandles.Lookup lookup;
        try {
            lookup = MethodHandles.privateLookupIn(method.getDeclaringClass(), MethodHandles.lookup());
            handle = lookup.unreflect(method);
        } catch (IllegalAccessException | RuntimeException exception) {
            LOGGER.warn("Falling back to reflection for {}#{}", method.getDeclaringClass().getName(), method.getName(), exception);
            return reflectiveInvoker(method);
        }

        try {
            CallSite site = LambdaMetafactory.metafactory(
                    lookup,
                    "invoke",
                    MethodType.methodType(Invoker.class),
                    INVOKER_TYPE,
                    handle,
                    MethodType.methodType(void.class, method.getDeclaringClass(), method.getParameterTypes()[0]));
            return (Invoker) site.getTarget().invokeExact();
        } catch (Throwable lambdaFailure) {
            MethodHandle generic = handle.asType(INVOKER_TYPE);
            return (owner, event) -> generic.invokeExact(owner, event);
        }
    }

    private static Invoker reflectiveInvoker(Method method) {
        method.setAccessible(true);
        return (owner, event) -> {
            try {
                method.invoke(owner, event);
            } catch (InvocationTargetException exception) {
                throw exception.getCause();
            }
        };
    }

    /** Calls one listener method on its owner. Implemented by generated lambdas. */
    @FunctionalInterface
    public interface Invoker {
        void invoke(Object owner, Event event) throws Throwable;
    }

    /** Gets a listener's exception before the bus logs it; see {@link #setErrorHandler}. */
    @FunctionalInterface
    public interface ErrorHandler {
        boolean handle(Object owner, Method method, Throwable throwable);
    }

    /** One {@link EventTarget} method of a class. */
    private record Target(Class<? extends Event> eventType, Method method, int priority, Invoker invoker) {
    }

    /** A {@link Target} bound to an instance. */
    private static final class Listener {
        private final Object owner;
        private final Target target;
        private volatile boolean removed;

        private Listener(Object owner, Target target) {
            this.owner = owner;
            this.target = target;
        }

        Object owner() {
            return this.owner;
        }

        Target target() {
            return this.target;
        }
    }
}
