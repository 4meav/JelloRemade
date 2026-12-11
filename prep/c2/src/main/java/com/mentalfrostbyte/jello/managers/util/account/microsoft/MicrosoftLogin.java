package com.mentalfrostbyte.jello.managers.util.account.microsoft;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
// VERIFY against the MinecraftAuth 5.0.2 jar once the integrator adds it: these packages come from the README examples,
// not from the jar. This is the only file that imports MinecraftAuth.
import net.lenni0451.commons.httpclient.HttpClient;
import net.raphimc.minecraftauth.MinecraftAuth;
import net.raphimc.minecraftauth.java.JavaAuthManager;
import net.raphimc.minecraftauth.msa.model.MsaDeviceCode;
import net.raphimc.minecraftauth.msa.service.impl.DeviceCodeMsaAuthService;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Microsoft login through MinecraftAuth (net.raphimc:MinecraftAuth:5.0.2, LGPL-3.0, used as a library, not copied).
 * Replaces upstream's OpenAuth password login, which Microsoft no longer accepts.
 * <ul>
 *   <li>{@link #deviceCodeLogin}: the user opens a Microsoft page and enters a code. "Web login" is the same flow
 *   with {@link DeviceCode#directUri()} opened in the browser (code filled in), so no local web server or port.</li>
 *   <li>{@link #refresh}: turns a saved session into fresh tokens; MinecraftAuth refreshes only what expired.</li>
 * </ul>
 * Everything here blocks on the network: call it off the render thread. Only the session JSON is stored (doc 05
 * section 6.6), never a password.
 */
public final class MicrosoftLogin {
    /** A logged-in profile. {@code sessionJson} is what {@link Account} saves. */
    public record Result(String name, UUID uuid, String accessToken, String sessionJson) {
    }

    /** What the user needs: open {@code verificationUri} and type {@code userCode}, or open {@code directUri}. */
    public record DeviceCode(String verificationUri, String userCode, String directUri) {
    }

    // Generic user agent: nothing about the user or the client goes to Microsoft.
    private static final HttpClient HTTP = MinecraftAuth.createHttpClient("Java-MinecraftAuth");

    private MicrosoftLogin() {
    }

    /**
     * Runs the device-code flow. {@code onCode} gets the code as soon as Microsoft issues it (on this thread); the call
     * then blocks until the user finishes or the code expires (MinecraftAuth's default: 5 minutes).
     * <p>VERIFY: whether MinecraftAuth's polling stops on {@link Thread#interrupt()} (the screens' Cancel button
     * interrupts and then ignores the result either way).
     */
    public static Result deviceCodeLogin(Consumer<DeviceCode> onCode) throws AccountLoginException {
        try {
            JavaAuthManager manager = JavaAuthManager.create(HTTP).login(DeviceCodeMsaAuthService::new, (Consumer<MsaDeviceCode>) code ->
                    onCode.accept(new DeviceCode(code.getVerificationUri(), code.getUserCode(), code.getDirectVerificationUri())));
            return result(manager);
        } catch (Exception exception) {
            throw new AccountLoginException("Microsoft login failed: " + exception.getMessage(), exception);
        }
    }

    /** Fresh tokens from a saved session; the returned session JSON replaces the saved one. */
    public static Result refresh(String sessionJson) throws AccountLoginException {
        try {
            JsonObject json = JsonParser.parseString(sessionJson).getAsJsonObject();
            return result(JavaAuthManager.fromJson(HTTP, json));
        } catch (Exception exception) {
            throw new AccountLoginException("Microsoft session expired or invalid: " + exception.getMessage(), exception);
        }
    }

    private static Result result(JavaAuthManager manager) throws Exception {
        var profile = manager.getMinecraftProfile().getUpToDate();
        String token = manager.getMinecraftToken().getUpToDate().getToken();
        // VERIFY: the profile's UUID getter name (README shows only getName()).
        return new Result(profile.getName(), profile.getId(), token, JavaAuthManager.toJson(manager).toString());
    }
}
