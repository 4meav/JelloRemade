package com.mentalfrostbyte.jello.network.proxy;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A tiny proxy on 127.0.0.1 for the tests: SOCKS5 (with or without a login), SOCKS4/4a or HTTP CONNECT, or a
 * misbehaving one. It relays only to 127.0.0.1 ("localhost" resolves there), so nothing leaves this machine.
 */
final class FakeProxy implements AutoCloseable {
    enum Mode { SOCKS5, SOCKS4, HTTP, SILENT, NOT_A_PROXY }

    private final ServerSocket server;
    private final Mode mode;
    private String user = "";
    private String pass = "";
    /** SOCKS5 REP / SOCKS4 CD / HTTP status to answer instead of connecting; 0 to connect. */
    private int refuseWith;

    final AtomicInteger accepted = new AtomicInteger();
    final AtomicInteger relayed = new AtomicInteger();
    final AtomicInteger requests = new AtomicInteger();
    volatile String requestedHost;
    volatile int requestedPort;
    /** SOCKS5 ATYP of the last request (1 IPv4, 3 name, 4 IPv6); SOCKS4: 1, or 3 for 4a. */
    volatile int requestedType;
    volatile String requestedUser;

    FakeProxy(Mode mode) throws IOException {
        this.mode = mode;
        this.server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread accept = new Thread(this::acceptLoop, "fake-proxy");
        accept.setDaemon(true);
        accept.start();
    }

    FakeProxy login(String user, String pass) {
        this.user = user;
        this.pass = pass;
        return this;
    }

    FakeProxy refuseWith(int code) {
        this.refuseWith = code;
        return this;
    }

    int port() {
        return this.server.getLocalPort();
    }

    ProxyEntry entry(ProxyType type, String username, boolean remoteDns) {
        return new ProxyEntry("t" + this.port(), "Test " + type.label(), type, "127.0.0.1", this.port(), username, remoteDns, null);
    }

    private void acceptLoop() {
        while (!this.server.isClosed()) {
            try {
                Socket socket = this.server.accept();
                this.accepted.incrementAndGet();
                Thread t = new Thread(() -> this.serve(socket), "fake-proxy-conn");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                return;
            }
        }
    }

    private void serve(Socket client) {
        try {
            DataInputStream in = new DataInputStream(client.getInputStream());
            OutputStream out = client.getOutputStream();
            switch (this.mode) {
                case SOCKS5 -> this.socks5(client, in, out);
                case SOCKS4 -> this.socks4(client, in, out);
                case HTTP -> this.http(client, in, out);
                case SILENT -> {
                    while (in.read() >= 0) {
                        // say nothing
                    }
                }
                case NOT_A_PROXY -> {
                    out.write("SSH-2.0-OpenSSH_9.6\r\n".getBytes(StandardCharsets.US_ASCII));
                    out.flush();
                    while (in.read() >= 0) {
                        // ignore
                    }
                }
            }
        } catch (IOException ignored) {
        } finally {
            try {
                client.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void socks5(Socket client, DataInputStream in, OutputStream out) throws IOException {
        if (in.readUnsignedByte() != 5) {
            return;
        }
        int n = in.readUnsignedByte();
        byte[] methods = in.readNBytes(n);
        boolean wantsLogin = !this.user.isEmpty();
        boolean offered = false;
        for (byte m : methods) {
            offered |= m == (wantsLogin ? 2 : 0);
        }
        if (!offered) {
            out.write(new byte[]{5, (byte) 0xFF});
            out.flush();
            return;
        }
        out.write(new byte[]{5, (byte) (wantsLogin ? 2 : 0)});
        out.flush();
        if (wantsLogin) {
            in.readUnsignedByte();
            String u = new String(in.readNBytes(in.readUnsignedByte()), StandardCharsets.UTF_8);
            String p = new String(in.readNBytes(in.readUnsignedByte()), StandardCharsets.UTF_8);
            this.requestedUser = u;
            boolean ok = u.equals(this.user) && p.equals(this.pass);
            out.write(new byte[]{1, (byte) (ok ? 0 : 1)});
            out.flush();
            if (!ok) {
                return;
            }
        }
        int ver = in.read();
        if (ver < 0) {
            return; // a Test probe stops after the login
        }
        this.requests.incrementAndGet();
        in.readUnsignedByte(); // CMD
        in.readUnsignedByte(); // RSV
        int atyp = in.readUnsignedByte();
        String host = switch (atyp) {
            case 1 -> InetAddress.getByAddress(in.readNBytes(4)).getHostAddress();
            case 4 -> InetAddress.getByAddress(in.readNBytes(16)).getHostAddress();
            case 3 -> new String(in.readNBytes(in.readUnsignedByte()), StandardCharsets.US_ASCII);
            default -> throw new IOException("ATYP " + atyp);
        };
        int port = in.readUnsignedShort();
        this.requestedType = atyp;
        this.requestedHost = host;
        this.requestedPort = port;
        if (this.refuseWith != 0) {
            out.write(new byte[]{5, (byte) this.refuseWith, 0, 1, 0, 0, 0, 0, 0, 0});
            out.flush();
            return;
        }
        Socket target = this.openOr(host, port, out, new byte[]{5, 5, 0, 1, 0, 0, 0, 0, 0, 0});
        if (target == null) {
            return;
        }
        out.write(new byte[]{5, 0, 0, 1, 127, 0, 0, 1, 0, 0});
        out.flush();
        this.relay(client, target);
    }

    private void socks4(Socket client, DataInputStream in, OutputStream out) throws IOException {
        if (in.readUnsignedByte() != 4) {
            return;
        }
        in.readUnsignedByte(); // CD
        int port = in.readUnsignedShort();
        byte[] ip = in.readNBytes(4);
        String user = readZ(in);
        this.requests.incrementAndGet();
        this.requestedUser = user;
        String host;
        if (ip[0] == 0 && ip[1] == 0 && ip[2] == 0 && ip[3] != 0) {
            host = readZ(in);
            this.requestedType = 3;
        } else {
            host = InetAddress.getByAddress(ip).getHostAddress();
            this.requestedType = 1;
        }
        this.requestedHost = host;
        this.requestedPort = port;
        if (this.refuseWith != 0) {
            out.write(new byte[]{0, (byte) this.refuseWith, 0, 0, 0, 0, 0, 0});
            out.flush();
            return;
        }
        Socket target = this.openOr(host, port, out, new byte[]{0, 91, 0, 0, 0, 0, 0, 0});
        if (target == null) {
            return;
        }
        out.write(new byte[]{0, 90, 0, 0, 0, 0, 0, 0});
        out.flush();
        this.relay(client, target);
    }

    private void http(Socket client, DataInputStream in, OutputStream out) throws IOException {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int a = 0, b = 0, c = 0, d;
        while ((d = in.read()) >= 0) {
            head.write(d);
            if (a == '\r' && b == '\n' && c == '\r' && d == '\n') {
                break;
            }
            a = b;
            b = c;
            c = d;
        }
        String text = head.toString(StandardCharsets.ISO_8859_1);
        String[] lines = text.split("\r\n");
        String[] request = lines[0].split(" ");
        if (request.length < 2 || !request[0].equals("CONNECT")) {
            out.write("HTTP/1.1 400 Bad Request\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            return;
        }
        this.requests.incrementAndGet();
        String authority = request[1];
        int colon = authority.lastIndexOf(':');
        String host = authority.substring(0, colon);
        if (host.startsWith("[")) {
            host = host.substring(1, host.length() - 1);
        }
        this.requestedHost = host;
        this.requestedPort = Integer.parseInt(authority.substring(colon + 1));
        this.requestedType = 3;
        if (!this.user.isEmpty()) {
            String expected = "Basic " + Base64.getEncoder().encodeToString((this.user + ":" + this.pass).getBytes(StandardCharsets.UTF_8));
            boolean ok = false;
            for (String line : lines) {
                if (line.toLowerCase(Locale.ROOT).startsWith("proxy-authorization:")) {
                    ok = line.substring(line.indexOf(':') + 1).trim().equals(expected);
                }
            }
            if (!ok) {
                out.write("HTTP/1.1 407 Proxy Authentication Required\r\nProxy-Authenticate: Basic realm=\"t\"\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                out.flush();
                return;
            }
        }
        if (this.refuseWith != 0) {
            out.write(("HTTP/1.1 " + this.refuseWith + " No\r\nContent-Length: 0\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            return;
        }
        Socket target = this.openOr(host, this.requestedPort, out,
                "HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        if (target == null) {
            return;
        }
        out.write("HTTP/1.1 200 Connection established\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        out.flush();
        this.relay(client, target);
    }

    /** Like a real proxy: a target that can't be reached gets {@code failure} back instead of a closed connection. */
    private Socket openOr(String host, int port, OutputStream out, byte[] failure) throws IOException {
        try {
            return this.open(host, port);
        } catch (java.net.ConnectException e) {
            out.write(failure);
            out.flush();
            return null;
        }
    }

    /** Connects to the target; only loopback names and addresses are allowed here. */
    private Socket open(String host, int port) throws IOException {
        InetAddress address = InetAddress.getByName(host);
        if (!address.isLoopbackAddress()) {
            throw new IOException("the test proxy only relays to loopback, not " + host);
        }
        Socket target = new Socket(address, port);
        this.relayed.incrementAndGet();
        return target;
    }

    private void relay(Socket client, Socket target) throws IOException {
        Thread up = new Thread(() -> pump(client, target), "fake-proxy-up");
        up.setDaemon(true);
        up.start();
        pump(target, client);
    }

    private static void pump(Socket from, Socket to) {
        try {
            InputStream in = from.getInputStream();
            OutputStream out = to.getOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
                out.flush();
            }
        } catch (IOException ignored) {
        } finally {
            try {
                from.close();
                to.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static String readZ(InputStream in) throws IOException {
        ByteArrayOutputStream s = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) > 0) {
            s.write(c);
        }
        return s.toString(StandardCharsets.US_ASCII);
    }

    @Override
    public void close() throws IOException {
        this.server.close();
    }
}
