package com.mentalfrostbyte.jello.network.proxy;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicInteger;

/** A stand-in game server on 127.0.0.1 that echoes every byte and counts who connected. */
final class EchoTarget implements AutoCloseable {
    private final ServerSocket server;
    private final byte[] greeting;
    final AtomicInteger connections = new AtomicInteger();

    EchoTarget() throws IOException {
        this("");
    }

    /** @param greeting sent first on every connection, like a server that speaks first */
    EchoTarget(String greeting) throws IOException {
        this.greeting = greeting.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        this.server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread accept = new Thread(this::acceptLoop, "echo-target");
        accept.setDaemon(true);
        accept.start();
    }

    int port() {
        return this.server.getLocalPort();
    }

    InetSocketAddress address() {
        return new InetSocketAddress(InetAddress.getLoopbackAddress(), this.port());
    }

    private void acceptLoop() {
        while (!this.server.isClosed()) {
            try {
                Socket socket = this.server.accept();
                this.connections.incrementAndGet();
                Thread echo = new Thread(() -> this.echo(socket), "echo-target-conn");
                echo.setDaemon(true);
                echo.start();
            } catch (IOException e) {
                return;
            }
        }
    }

    private void echo(Socket socket) {
        try (socket; InputStream in = socket.getInputStream(); OutputStream out = socket.getOutputStream()) {
            if (this.greeting.length > 0) {
                out.write(this.greeting);
                out.flush();
            }
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
                out.flush();
            }
        } catch (IOException ignored) {
        }
    }

    @Override
    public void close() throws IOException {
        this.server.close();
    }
}
