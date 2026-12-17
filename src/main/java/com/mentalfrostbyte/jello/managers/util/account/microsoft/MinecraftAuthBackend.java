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

import java.util.function.Consumer;

/**
 * The only class that touches MinecraftAuth (net.raphimc:MinecraftAuth:5.0.2, LGPL-3.0, used as an unmodified library)
 * and its lenni0451 commons. Jello does not ship these jars: the Jello launcher puts them on the game's classpath. The
 * JVM loads this class only when {@link MicrosoftLogin} calls it, after checking that they are there, so Jello starts
 * and runs without them. Takes and returns Jello and JDK types only.
 */
final class MinecraftAuthBackend {
    // Generic user agent: nothing about the user or the client goes to Microsoft.
    private static final HttpClient HTTP = MinecraftAuth.createHttpClient("Java-MinecraftAuth");

    private MinecraftAuthBackend() {
    }

    static MicrosoftLogin.Result deviceCodeLogin(Consumer<MicrosoftLogin.DeviceCode> onCode) throws Exception {
        Consumer<MsaDeviceCode> codeListener = code ->
                onCode.accept(new MicrosoftLogin.DeviceCode(code.getVerificationUri(), code.getUserCode(), code.getDirectVerificationUri()));
        return result(JavaAuthManager.create(HTTP).login(DeviceCodeMsaAuthService::new, codeListener));
    }

    static MicrosoftLogin.Result refresh(String sessionJson) throws Exception {
        JsonObject json = JsonParser.parseString(sessionJson).getAsJsonObject();
        return result(JavaAuthManager.fromJson(HTTP, json));
    }

    static boolean isNoMinecraftProfile(Exception exception) {
        return exception instanceof MinecraftProfileNotFoundException;
    }

    private static MicrosoftLogin.Result result(JavaAuthManager manager) throws Exception {
        MinecraftProfile profile = manager.getMinecraftProfile().getUpToDate();
        String token = manager.getMinecraftToken().getUpToDate().getToken();
        return new MicrosoftLogin.Result(profile.getName(), profile.getId(), token, JavaAuthManager.toJson(manager).toString());
    }
}
