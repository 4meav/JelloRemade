package com.mentalfrostbyte.jello.managers.util.account.microsoft;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Microsoft login through MinecraftAuth (net.raphimc:MinecraftAuth:5.0.2, LGPL-3.0, used as a library), replacing
 * upstream's OpenAuth password login, which Microsoft no longer accepts.
 * <ul>
 *   <li>{@link #deviceCodeLogin}: the user opens a Microsoft page and enters a code. "Web login" is the same flow
 *   with {@link DeviceCode#directUri()} opened in the browser (code filled in), so no local web server or port.</li>
 *   <li>{@link #refresh}: turns a saved session into fresh tokens.</li>
 * </ul>
 * Everything here blocks on the network: call it off the render thread. Only the session JSON is stored (doc 05
 * section 6.6), never a password.
 * <p>TODO(C2, P1): the MinecraftAuth dependency is requested in docs/CONTRACT_CHANGES.md. Until it is on the
 * classpath both calls fail with a message. The implementation is drafted in commit 512f3b6
 * ({@code prep/c2/.../MicrosoftLogin.java}): {@code JavaAuthManager.create(http).login(DeviceCodeMsaAuthService::new,
 * ...)}, {@code JavaAuthManager.fromJson/toJson}, {@code getMinecraftProfile/getMinecraftToken().getUpToDate()}.
 */
public final class MicrosoftLogin {
    private static final String UNAVAILABLE = "Microsoft login is not available yet (MinecraftAuth library pending).";

    /** A logged-in profile. {@code sessionJson} is what {@link Account} saves. */
    public record Result(String name, UUID uuid, String accessToken, String sessionJson) {
    }

    /** What the user needs: open {@code verificationUri} and type {@code userCode}, or open {@code directUri}. */
    public record DeviceCode(String verificationUri, String userCode, String directUri) {
    }

    private MicrosoftLogin() {
    }

    /** Runs the device-code flow: {@code onCode} gets the code, then this blocks until the user finishes or it expires. */
    public static Result deviceCodeLogin(Consumer<DeviceCode> onCode) throws AccountLoginException {
        throw new AccountLoginException(UNAVAILABLE);
    }

    /** Fresh tokens from a saved session; the returned session JSON replaces the saved one. */
    public static Result refresh(String sessionJson) throws AccountLoginException {
        throw new AccountLoginException(UNAVAILABLE);
    }
}
