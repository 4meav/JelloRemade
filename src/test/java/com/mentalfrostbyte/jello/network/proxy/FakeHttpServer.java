package com.mentalfrostbyte.jello.network.proxy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A one-request plain-HTTP stand-in on 127.0.0.1 for the services a proxy test reaches through the proxy (the exit-IP
 * service, Mojang's session server). It records the request and gives back a fixed answer.
 */
final class FakeHttpServer implements AutoCloseable {
    private final ServerSocket server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
    final AtomicInteger served = new AtomicInteger();
    volatile String head = "";
    volatile String body = "";

    FakeHttpServer(String reply) throws IOException {
        Thread t = new Thread(() -> {
            try (Socket client = this.server.accept()) {
                InputStream in = client.getInputStream();
                StringBuilder head = new StringBuilder();
                int c;
                while ((c = in.read()) >= 0) {
                    head.append((char) c);
                    if (head.toString().endsWith("\r\n\r\n")) {
                        break;
                    }
                }
                int length = 0;
                for (String line : head.toString().split("\r\n")) {
                    if (line.toLowerCase(Locale.ROOT).startsWith("content-length:")) {
                        length = Integer.parseInt(line.substring(15).trim());
                    }
                }
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                body.write(in.readNBytes(length));
                this.head = head.toString();
                this.body = body.toString(StandardCharsets.UTF_8);
                client.getOutputStream().write(reply.getBytes(StandardCharsets.ISO_8859_1));
                this.served.incrementAndGet();
            } catch (IOException ignored) {
                // closed by the test
            }
        }, "fake-http-server");
        t.setDaemon(true);
        t.start();
    }

    int port() {
        return this.server.getLocalPort();
    }

    @Override
    public void close() throws IOException {
        this.server.close();
    }
}
