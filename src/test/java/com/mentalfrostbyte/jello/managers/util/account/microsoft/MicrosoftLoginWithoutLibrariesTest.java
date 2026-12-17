package com.mentalfrostbyte.jello.managers.util.account.microsoft;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Jello without MinecraftAuth (a game not started from the Jello launcher): the account classes are loaded in a class
 * loader that hides {@code net.raphimc} and {@code net.lenni0451}, whatever the test classpath holds.
 */
class MicrosoftLoginWithoutLibrariesTest {
    private static final String PKG = MicrosoftLogin.class.getPackageName() + ".";

    /** Defines this package's classes itself and refuses MinecraftAuth and lenni0451; everything else from the parent. */
    private static final class WithoutLibraries extends ClassLoader {
        WithoutLibraries() {
            super(MicrosoftLoginWithoutLibrariesTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (this.getClassLoadingLock(name)) {
                if (name.startsWith("net.raphimc.") || name.startsWith("net.lenni0451.")) {
                    throw new ClassNotFoundException(name);
                }
                if (!name.startsWith(PKG) || name.endsWith("Test") || name.contains("Test$")) {
                    return super.loadClass(name, resolve);
                }
                Class<?> loaded = this.findLoadedClass(name);
                if (loaded == null) {
                    try (InputStream in = this.getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                        if (in == null) {
                            throw new ClassNotFoundException(name);
                        }
                        byte[] bytes = in.readAllBytes();
                        loaded = this.defineClass(name, bytes, 0, bytes.length);
                    } catch (IOException exception) {
                        throw new ClassNotFoundException(name, exception);
                    }
                }
                if (resolve) {
                    this.resolveClass(loaded);
                }
                return loaded;
            }
        }
    }

    private static Throwable thrownBy(ThrowingCall call) {
        InvocationTargetException wrapped = assertThrows(InvocationTargetException.class, call::run);
        return wrapped.getCause();
    }

    @FunctionalInterface
    private interface ThrowingCall {
        void run() throws Exception;
    }

    private static void assertUnavailable(Throwable thrown) {
        assertNotNull(thrown);
        // The hidden loader's AccountLoginException, not an Error: the screens' catch blocks see it.
        assertEquals(PKG + "AccountLoginException", thrown.getClass().getName());
        assertEquals(MicrosoftLogin.UNAVAILABLE, thrown.getMessage());
    }

    @Test
    void reportsTheLibrariesMissing() throws Exception {
        Class<?> login = new WithoutLibraries().loadClass(PKG + "MicrosoftLogin");
        assertFalse((boolean) login.getMethod("isAvailable").invoke(null));
    }

    @Test
    void addingAMicrosoftAltFailsWithAMessage() throws Exception {
        Class<?> login = new WithoutLibraries().loadClass(PKG + "MicrosoftLogin");
        AtomicBoolean codeShown = new AtomicBoolean();
        Consumer<Object> onCode = code -> codeShown.set(true);
        assertUnavailable(thrownBy(() -> login.getMethod("deviceCodeLogin", Consumer.class).invoke(null, onCode)));
        assertFalse(codeShown.get());
    }

    @Test
    void savedMicrosoftAltKeepsItsSession() throws Exception {
        Class<?> account = new WithoutLibraries().loadClass(PKG + "Account");
        String session = Base64.getEncoder().encodeToString("{\"saved\":true}".getBytes(StandardCharsets.UTF_8));
        JsonObject json = new JsonObject();
        json.addProperty("email", "Alex");
        json.addProperty("knownName", "Alex");
        json.addProperty("msaSession", session);
        Object alt = account.getConstructor(JsonObject.class).newInstance(json);
        assertTrue((boolean) account.getMethod("isMicrosoft").invoke(alt));

        assertUnavailable(thrownBy(() -> account.getMethod("login").invoke(alt)));
        // Nothing was refreshed or wiped: the next save writes the same session back.
        JsonObject saved = (JsonObject) account.getMethod("toJSON").invoke(alt);
        assertEquals(session, saved.get("msaSession").getAsString());
        assertTrue((boolean) account.getMethod("isMicrosoft").invoke(alt));
    }

    @Test
    void offlineAltsStillLogIn() throws Exception {
        Class<?> account = new WithoutLibraries().loadClass(PKG + "Account");
        Object alt = account.getMethod("offline", String.class).invoke(null, "Steve");
        Object user = account.getMethod("login").invoke(alt);
        assertEquals("Steve", user.getClass().getMethod("getName").invoke(user));
    }
}
