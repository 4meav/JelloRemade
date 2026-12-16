package com.mentalfrostbyte.jello.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * The REST half of the service: blocking calls, made only on the network thread. Every failure is an {@link ApiException};
 * callers treat an unreachable service as "Network is offline". Neither tokens nor bodies are ever logged.
 */
public final class NetworkApi {
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    /** A non-2xx answer, or no answer at all ({@code status} 0, code {@code offline}). */
    public static final class ApiException extends Exception {
        private final String code;
        private final int status;

        public ApiException(String code, String message, int status) {
            super(message);
            this.code = code;
            this.status = status;
        }

        public String code() {
            return this.code;
        }

        public int status() {
            return this.status;
        }

        public boolean offline() {
            return this.status == 0 || this.status >= 500;
        }
    }

    private final String origin;
    private final HttpClient http;
    private volatile @Nullable String accessToken;

    public NetworkApi(String origin, HttpClient http) {
        this.origin = origin;
        this.http = http;
    }

    public String origin() {
        return this.origin;
    }

    void setAccessToken(@Nullable String token) {
        this.accessToken = token;
    }

    @Nullable String accessToken() {
        return this.accessToken;
    }

    public JsonObject get(String path) throws ApiException {
        return send("GET", path, null, true);
    }

    public JsonObject post(String path, @Nullable JsonObject body) throws ApiException {
        return send("POST", path, body == null ? new JsonObject() : body, true);
    }

    /** A call without the bearer token: the sign-in steps. */
    JsonObject postAnonymous(String path, JsonObject body) throws ApiException {
        return send("POST", path, body, false);
    }

    public JsonObject put(String path, JsonObject body) throws ApiException {
        return send("PUT", path, body, true);
    }

    public JsonObject patch(String path, JsonObject body) throws ApiException {
        return send("PATCH", path, body, true);
    }

    public JsonObject delete(String path) throws ApiException {
        return send("DELETE", path, null, true);
    }

    private JsonObject send(String method, String path, @Nullable JsonObject body, boolean auth) throws ApiException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(this.origin + "/v1" + path))
                .timeout(TIMEOUT)
                .header("Accept", "application/json")
                .header("User-Agent", "Jello-Network-Client");
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
        }

        String token = this.accessToken;
        if (auth && token != null) {
            request.header("Authorization", "Bearer " + token);
        }

        HttpResponse<String> response;
        try {
            response = this.http.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new ApiException("offline", "Orbit is offline.", 0);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException("offline", "Orbit is offline.", 0);
        }

        JsonObject json = parse(response.body());
        int status = response.statusCode();
        if (status >= 200 && status < 300) {
            return json;
        }

        JsonObject error = NetJson.obj(json, "error");
        throw new ApiException(NetJson.str(error, "code", "internal"),
                NetJson.str(error, "message", "Orbit could not do that."), status);
    }

    /** A bearer GET whose answer is a file (the data export); its bytes are written to {@code into}. */
    public void download(String path, java.nio.file.Path into) throws ApiException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(this.origin + "/v1" + path))
                .timeout(java.time.Duration.ofSeconds(60))
                .header("User-Agent", "Jello-Network-Client");
        String token = this.accessToken;
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }

        HttpResponse<byte[]> response;
        try {
            response = this.http.send(request.GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            throw new ApiException("offline", "Orbit is offline.", 0);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException("offline", "Orbit is offline.", 0);
        }

        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            JsonObject error = NetJson.obj(parse(new String(response.body(), StandardCharsets.UTF_8)), "error");
            throw new ApiException(NetJson.str(error, "code", "internal"),
                    NetJson.str(error, "message", "Orbit could not do that."), status);
        }

        try {
            java.nio.file.Files.createDirectories(into.toAbsolutePath().getParent());
            java.nio.file.Files.write(into, response.body());
        } catch (IOException e) {
            throw new ApiException("internal", "Could not save the file.", 500);
        }
    }

    private static JsonObject parse(String text) {
        if (text == null || text.isBlank()) {
            return new JsonObject();
        }

        try {
            JsonElement element = JsonParser.parseString(text);
            return element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
        } catch (RuntimeException e) {
            return new JsonObject();
        }
    }
}
