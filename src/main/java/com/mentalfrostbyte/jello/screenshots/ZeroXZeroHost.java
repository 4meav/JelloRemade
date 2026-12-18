package com.mentalfrostbyte.jello.screenshots;

import com.mentalfrostbyte.jello.i18n.JelloText;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;

/**
 * The Null Pointer (0x0.st): anonymous uploads, no account or key. The response body is the file's URL and the
 * {@code X-Token} header the management token; POSTing {@code token=…&delete=} to the URL deletes it. Uploads ask
 * for a secret (longer, unguessable) URL. The base URL can point at a compatible server (tests use a local mock).
 */
public final class ZeroXZeroHost implements ImageHost {
    public static final String ID = "0x0.st";
    public static final URI DEFAULT_BASE = URI.create("https://0x0.st/");
    /** 0x0.st's limit. */
    private static final long MAX_BYTES = 512L * 1024 * 1024;
    private static final String USER_AGENT = "Jello-Screenshots/1.0";

    private final URI base;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();

    public ZeroXZeroHost(URI base) {
        this.base = base;
    }

    public URI base() {
        return this.base;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "0x0.st";
    }

    @Override
    public long maxBytes() {
        return MAX_BYTES;
    }

    @Override
    public ShotLibrary.Upload upload(Path file) throws IOException, InterruptedException {
        String boundary = "----jello" + UUID.randomUUID().toString().replace("-", "");
        String name = file.getFileName().toString();
        String type = name.toLowerCase(Locale.ROOT).endsWith(".png") ? "image/png" : "image/jpeg";
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        part(body, boundary, "Content-Disposition: form-data; name=\"file\"; filename=\"" + name.replace("\"", "") + "\"\r\nContent-Type: " + type);
        body.write(Files.readAllBytes(file));
        body.write("\r\n".getBytes(StandardCharsets.US_ASCII));
        part(body, boundary, "Content-Disposition: form-data; name=\"secret\"");
        body.write("\r\n".getBytes(StandardCharsets.US_ASCII));
        body.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII));

        HttpRequest request = HttpRequest.newBuilder(this.base)
                .timeout(Duration.ofSeconds(60))
                .header("User-Agent", USER_AGENT)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        HttpResponse<String> response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
        String url = response.body() == null ? "" : response.body().trim();
        if (response.statusCode() / 100 != 2 || !(url.startsWith("http://") || url.startsWith("https://"))) {
            throw new IOException(url.isEmpty()
                    ? JelloText.t("screenshots.host.answered", "0x0.st answered {0}", response.statusCode())
                    : JelloText.t("screenshots.host.answeredWith", "0x0.st answered {0}: {1}", response.statusCode(), first(url)));
        }
        String token = response.headers().firstValue("X-Token").orElse("");
        return new ShotLibrary.Upload(ID, url, token, System.currentTimeMillis());
    }

    @Override
    public void delete(ShotLibrary.Upload upload) throws IOException, InterruptedException {
        if (upload.deleteToken().isEmpty()) {
            throw new IOException(JelloText.t("screenshots.host.noToken", "No delete token was saved for this upload"));
        }
        String form = "token=" + URLEncoder.encode(upload.deleteToken(), StandardCharsets.UTF_8) + "&delete=";
        HttpRequest request = HttpRequest.newBuilder(URI.create(upload.url()))
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", USER_AGENT)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        HttpResponse<String> response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
        // 404: already gone (expired or removed elsewhere); that is what Remove wants.
        if (response.statusCode() / 100 != 2 && response.statusCode() != 404) {
            throw new IOException(JelloText.t("screenshots.host.answered", "0x0.st answered {0}", response.statusCode()));
        }
    }

    private static void part(ByteArrayOutputStream body, String boundary, String headers) throws IOException {
        body.write(("--" + boundary + "\r\n" + headers + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
    }

    private static String first(String text) {
        String line = text.lines().findFirst().orElse("");
        return line.length() > 80 ? line.substring(0, 80) + "…" : line;
    }
}
