package com.mentalfrostbyte.jello.network.proxy;

import org.jetbrains.annotations.Nullable;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * One HTTP request through a proxy, blocking: the proxy gets the host's name (this PC looks nothing up) and the request
 * goes over the tunnel, as HTTPS checked like any HTTPS when {@code tls}. Used by Test (the exit IP) and by the Mojang
 * session join while a proxy is in use. Never call it on the render thread.
 */
final class ProxyHttp {
    /** The longest answer read; anything past it is cut. */
    static final int MAX_REPLY = 64 * 1024;

    record Response(int status, byte[] body) {
        String text() {
            return new String(this.body, StandardCharsets.UTF_8);
        }
    }

    private ProxyHttp() {
    }

    /**
     * Sends {@code method path} to {@code host:port} through the proxy at {@code proxy}.
     *
     * @param headers extra header lines, without line ends
     * @throws ProxyException the proxy couldn't be reached or wouldn't connect there
     * @throws IOException    the host didn't answer, or not with HTTP
     */
    static Response exchange(ProxyEntry entry, @Nullable String password, InetSocketAddress proxy, String host, int port, boolean tls,
                             String method, String path, List<String> headers, byte @Nullable [] body) throws IOException {
        ProxyHandshake handshake = ProxyHandshake.of(entry, password,
                ProxyHandshake.Target.of(InetSocketAddress.createUnresolved(host, port)), false);
        try (Socket tunnel = new Socket(Proxy.NO_PROXY)) {
            try {
                tunnel.connect(proxy, ProxyTester.CONNECT_TIMEOUT_MS);
            } catch (IOException e) {
                throw ProxyTester.connectFailed(entry, e);
            }
            tunnel.setSoTimeout(ProxyTester.READ_TIMEOUT_MS);
            tunnel.setTcpNoDelay(true);
            ProxyTester.run(entry, handshake, tunnel);
            Socket socket = tls ? tls(tunnel, host, port) : tunnel;
            StringBuilder head = new StringBuilder(method).append(' ').append(path).append(" HTTP/1.1\r\n");
            head.append("Host: ").append(host);
            if (port != (tls ? 443 : 80)) {
                head.append(':').append(port);
            }
            head.append("\r\n");
            for (String line : headers) {
                head.append(line).append("\r\n");
            }
            if (body != null) {
                head.append("Content-Length: ").append(body.length).append("\r\n");
            }
            head.append("Connection: close\r\n\r\n");
            OutputStream out = socket.getOutputStream();
            out.write(head.toString().getBytes(StandardCharsets.ISO_8859_1));
            if (body != null) {
                out.write(body);
            }
            out.flush();
            return parse(readAll(socket.getInputStream()));
        }
    }

    private static Socket tls(Socket tunnel, String host, int port) throws IOException {
        SSLSocket socket = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(tunnel, host, port, true);
        SSLParameters params = socket.getSSLParameters();
        params.setEndpointIdentificationAlgorithm("HTTPS");
        socket.setSSLParameters(params);
        socket.startHandshake();
        return socket;
    }

    /** An HTTP/1.x answer: its status and body (by Content-Length, chunked, or to the end). */
    static Response parse(byte[] reply) throws IOException {
        String text = new String(reply, StandardCharsets.ISO_8859_1);
        int headEnd = text.indexOf("\r\n\r\n");
        if (headEnd < 0 || !text.startsWith("HTTP/1.") || text.length() < 12 || text.charAt(8) != ' ') {
            throw new IOException("not an HTTP answer");
        }
        int status;
        try {
            status = Integer.parseInt(text.substring(9, 12));
        } catch (NumberFormatException e) {
            throw new IOException("not an HTTP answer");
        }
        int length = -1;
        boolean chunked = false;
        for (String line : text.substring(0, headEnd).split("\r\n")) {
            String lower = line.toLowerCase(Locale.ROOT);
            if (lower.startsWith("content-length:")) {
                try {
                    length = Integer.parseInt(line.substring(15).trim());
                } catch (NumberFormatException ignored) {
                    // read to the end instead
                }
            } else if (lower.startsWith("transfer-encoding:") && lower.contains("chunked")) {
                chunked = true;
            }
        }
        int start = headEnd + 4;
        byte[] body = Arrays.copyOfRange(reply, start, reply.length);
        if (chunked) {
            body = unchunk(body);
        } else if (length >= 0 && length < body.length) {
            body = Arrays.copyOf(body, length);
        }
        return new Response(status, body);
    }

    private static byte[] unchunk(byte[] data) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int i = 0;
        while (i < data.length) {
            int lineEnd = indexOf(data, i);
            if (lineEnd < 0) {
                throw new IOException("cut-off chunk");
            }
            String size = new String(data, i, lineEnd - i, StandardCharsets.ISO_8859_1);
            int semi = size.indexOf(';');
            int n;
            try {
                n = Integer.parseInt((semi >= 0 ? size.substring(0, semi) : size).trim(), 16);
            } catch (NumberFormatException e) {
                throw new IOException("bad chunk size");
            }
            i = lineEnd + 2;
            if (n == 0) {
                break;
            }
            if (i + n > data.length) {
                throw new IOException("cut-off chunk");
            }
            out.write(data, i, n);
            i += n + 2;
        }
        return out.toByteArray();
    }

    private static int indexOf(byte[] data, int from) {
        for (int i = from; i + 1 < data.length; i++) {
            if (data[i] == '\r' && data[i + 1] == '\n') {
                return i;
            }
        }
        return -1;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        byte[] buf = new byte[MAX_REPLY];
        int len = 0;
        int n;
        while (len < buf.length && (n = in.read(buf, len, buf.length - len)) >= 0) {
            len += n;
        }
        return Arrays.copyOf(buf, len);
    }
}
