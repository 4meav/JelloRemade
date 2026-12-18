package com.mentalfrostbyte.jello.managers.util.account.microsoft;

import com.mentalfrostbyte.jello.i18n.JelloText;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * Microsoft login through MinecraftAuth (net.raphimc:MinecraftAuth:5.0.2, LGPL-3.0, used as an unmodified library),
 * replacing upstream's OpenAuth password login, which Microsoft no longer accepts. MinecraftAuth itself is only in
 * {@link MinecraftAuthBackend}.
 * <ul>
 *   <li>{@link #deviceCodeLogin}: the user opens a Microsoft page and enters a code. "Web login" is the same flow
 *   with {@link DeviceCode#directUri()} opened in the browser (code filled in), so no local web server or port.</li>
 *   <li>{@link #refresh}: turns a saved session into fresh tokens; MinecraftAuth refreshes only what expired.</li>
 * </ul>
 * Jello does not ship MinecraftAuth: the Jello launcher downloads it from Maven Central and puts it on the classpath.
 * Without it ({@link #isAvailable()} false, e.g. Jello in another launcher) both calls fail with {@link #UNAVAILABLE};
 * offline alts and the launcher's own session still work, and saved Microsoft alts keep their sessions for later.
 * <p>Everything here blocks on the network: call it off the render thread. Only the session JSON is stored, in
 * {@code alts.json} (doc 05 section 6.6); it holds refresh tokens, so it never goes into a log or an exception
 * message. No password is ever asked for.
 */
public final class MicrosoftLogin {
    /** A logged-in profile. {@code sessionJson} is what {@link Account} saves; keep it out of logs. */
    public record Result(String name, UUID uuid, String accessToken, String sessionJson) {
        @Override
        public String toString() {
            return "Result[name=" + this.name + ", uuid=" + this.uuid + "]";
        }
    }

    /** What the user needs: open {@code verificationUri} and type {@code userCode}, or open {@code directUri}. */
    public record DeviceCode(String verificationUri, String userCode, String directUri) {
    }

    /** Why a Microsoft login can't run in this game: the libraries are not on the classpath. */
    public static final String UNAVAILABLE = "Microsoft login is not installed. Start Jello from the Jello launcher to use Microsoft alts.";

    /** One class from each jar the Jello launcher adds (MinecraftAuth, lenni0451 httpclient, lenni0451 gson). */
    private static final String[] REQUIRED_CLASSES = {
            "net.raphimc.minecraftauth.MinecraftAuth",
            "net.lenni0451.commons.httpclient.HttpClient",
            "net.lenni0451.commons.gson.GsonParser",
    };

    /** null until checked; false also after a jar turned out broken or the wrong version. */
    private static volatile Boolean available;

    private MicrosoftLogin() {
    }

    /** Whether MinecraftAuth and its libraries are on the classpath. Checked once, without loading them. */
    public static boolean isAvailable() {
        Boolean known = available;
        if (known == null) {
            known = Boolean.TRUE;
            for (String name : REQUIRED_CLASSES) {
                try {
                    Class.forName(name, false, MicrosoftLogin.class.getClassLoader());
                } catch (ClassNotFoundException | LinkageError missing) {
                    known = Boolean.FALSE;
                    break;
                }
            }
            available = known;
        }
        return known;
    }

    /**
     * Runs the device-code flow. {@code onCode} gets the code as soon as Microsoft issues it (on this thread); the call
     * then blocks until the user finishes or the code expires. Interrupting the thread stops the polling.
     */
    public static Result deviceCodeLogin(Consumer<DeviceCode> onCode) throws AccountLoginException {
        requireAvailable();
        try {
            return MinecraftAuthBackend.deviceCodeLogin(onCode);
        } catch (LinkageError broken) {
            throw unavailable(broken);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AccountLoginException(JelloText.t("managers.microsoft.cancelled", "Microsoft login cancelled."), exception);
        } catch (TimeoutException exception) {
            throw new AccountLoginException(JelloText.t("managers.microsoft.codeExpired", "The code expired. Try again."), exception);
        } catch (Exception exception) {
            throw new AccountLoginException(describe(exception), exception);
        }
    }

    /** Fresh tokens from a saved session; the returned session JSON replaces the saved one. */
    public static Result refresh(String sessionJson) throws AccountLoginException {
        requireAvailable();
        try {
            return MinecraftAuthBackend.refresh(sessionJson);
        } catch (LinkageError broken) {
            throw unavailable(broken);
        } catch (Exception exception) {
            throw new AccountLoginException(JelloText.t("managers.microsoft.sessionExpired", "Microsoft session expired, log in again ({0})", describe(exception)), exception);
        }
    }

    private static void requireAvailable() throws AccountLoginException {
        if (!isAvailable()) {
            throw new AccountLoginException(UNAVAILABLE);
        }
    }

    /** A jar is there but broken or another version (NoClassDefFoundError, NoSuchMethodError, ...): stop trying. */
    private static AccountLoginException unavailable(LinkageError broken) {
        available = Boolean.FALSE;
        return new AccountLoginException(UNAVAILABLE, broken);
    }

    /** A message for the screens. MinecraftAuth's messages describe the HTTP error, not the tokens. */
    private static String describe(Exception exception) {
        if (MinecraftAuthBackend.isNoMinecraftProfile(exception)) {
            return JelloText.t("managers.microsoft.noMinecraft", "This Microsoft account does not own Minecraft: Java Edition.");
        }
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
    }
}
