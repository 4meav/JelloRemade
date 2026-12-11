package com.mentalfrostbyte.jello.managers.util.account.microsoft;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.lenni0451.commons.httpclient.HttpClient;
import net.raphimc.minecraftauth.MinecraftAuth;
import net.raphimc.minecraftauth.java.JavaAuthManager;
import net.raphimc.minecraftauth.java.exception.MinecraftProfileNotFoundException;
import net.raphimc.minecraftauth.java.model.MinecraftProfile;
import net.raphimc.minecraftauth.msa.model.MsaDeviceCode;
import net.raphimc.minecraftauth.msa.service.impl.DeviceCodeMsaAuthService;

import java.util.UUID;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * Microsoft login through MinecraftAuth (net.raphimc:MinecraftAuth:5.0.2, LGPL-3.0, used as an unmodified library),
 * replacing upstream's OpenAuth password login, which Microsoft no longer accepts. This is the only class that
 * imports MinecraftAuth.
 * <ul>
 *   <li>{@link #deviceCodeLogin}: the user opens a Microsoft page and enters a code. "Web login" is the same flow
 *   with {@link DeviceCode#directUri()} opened in the browser (code filled in), so no local web server or port.</li>
 *   <li>{@link #refresh}: turns a saved session into fresh tokens; MinecraftAuth refreshes only what expired.</li>
 * </ul>
 * Everything here blocks on the network: call it off the render thread. Only the session JSON is stored, in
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

    // Generic user agent: nothing about the user or the client goes to Microsoft.
    private static final HttpClient HTTP = MinecraftAuth.createHttpClient("Java-MinecraftAuth");

    private MicrosoftLogin() {
    }

    /**
     * Runs the device-code flow. {@code onCode} gets the code as soon as Microsoft issues it (on this thread); the call
     * then blocks until the user finishes or the code expires. Interrupting the thread stops the polling.
     */
    public static Result deviceCodeLogin(Consumer<DeviceCode> onCode) throws AccountLoginException {
        try {
            Consumer<MsaDeviceCode> codeListener = code ->
                    onCode.accept(new DeviceCode(code.getVerificationUri(), code.getUserCode(), code.getDirectVerificationUri()));
            JavaAuthManager manager = JavaAuthManager.create(HTTP).login(DeviceCodeMsaAuthService::new, codeListener);
            return result(manager);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AccountLoginException("Microsoft login cancelled.", exception);
        } catch (TimeoutException exception) {
            throw new AccountLoginException("The code expired. Try again.", exception);
        } catch (Exception exception) {
            throw new AccountLoginException(describe(exception), exception);
        }
    }

    /** Fresh tokens from a saved session; the returned session JSON replaces the saved one. */
    public static Result refresh(String sessionJson) throws AccountLoginException {
        try {
            JsonObject json = JsonParser.parseString(sessionJson).getAsJsonObject();
            return result(JavaAuthManager.fromJson(HTTP, json));
        } catch (Exception exception) {
            throw new AccountLoginException("Microsoft session expired, log in again (" + describe(exception) + ")", exception);
        }
    }

    private static Result result(JavaAuthManager manager) throws Exception {
        MinecraftProfile profile = manager.getMinecraftProfile().getUpToDate();
        String token = manager.getMinecraftToken().getUpToDate().getToken();
        return new Result(profile.getName(), profile.getId(), token, JavaAuthManager.toJson(manager).toString());
    }

    /** A message for the screens. MinecraftAuth's messages describe the HTTP error, not the tokens. */
    private static String describe(Exception exception) {
        if (exception instanceof MinecraftProfileNotFoundException) {
            return "This Microsoft account does not own Minecraft: Java Edition.";
        }
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
    }
}
