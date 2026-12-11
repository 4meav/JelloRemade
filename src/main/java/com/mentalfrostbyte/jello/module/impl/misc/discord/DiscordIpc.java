package com.mentalfrostbyte.jello.module.impl.misc.discord;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.AsynchronousFileChannel;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Minimal Discord RPC client over Discord's local IPC socket (no native library, no dependency): a named pipe on
 * Windows ({@code \\.\pipe\discord-ipc-N}), a Unix domain socket elsewhere. Frames are a little-endian opcode and
 * length followed by UTF-8 JSON.
 * <p>Not thread-safe: the owner drives one instance from a single thread. Every call blocks for at most
 * {@link #TIMEOUT_MS} per read or write; any I/O failure closes the connection, and the owner reconnects.
 */
public final class DiscordIpc implements Closeable {
	private static final int OP_HANDSHAKE = 0;
	private static final int OP_FRAME = 1;
	private static final int OP_CLOSE = 2;
	private static final int OP_PING = 3;
	private static final int OP_PONG = 4;
	private static final long TIMEOUT_MS = 5000L;
	/** Discord never sends large frames to a presence-only client; anything bigger means a broken stream. */
	private static final int MAX_FRAME = 1 << 20;

	private final Transport transport;
	private boolean open = true;

	private DiscordIpc(Transport transport) {
		this.transport = transport;
	}

	/**
	 * Connects to the first Discord instance that answers the handshake with READY.
	 *
	 * @return null when Discord is not running (or refuses the application id)
	 */
	public static @Nullable DiscordIpc connect(String clientId) {
		for (int i = 0; i < 10; i++) {
			for (Path path : candidates(i)) {
				Transport transport = open(path);
				if (transport == null) {
					continue;
				}
				DiscordIpc ipc = new DiscordIpc(transport);
				try {
					JsonObject hello = new JsonObject();
					hello.addProperty("v", 1);
					hello.addProperty("client_id", clientId);
					ipc.write(OP_HANDSHAKE, hello);
					JsonObject ready = ipc.readResponse();
					if (ready != null && "READY".equals(string(ready, "evt"))) {
						return ipc;
					}
				} catch (IOException ignored) {
					// Try the next socket.
				}
				ipc.close();
			}
		}
		return null;
	}

	public boolean isOpen() {
		return this.open;
	}

	/**
	 * Sets this process's activity, or clears it with null.
	 *
	 * @return Discord's error message, or null on success
	 * @throws IOException when the connection broke (it is closed)
	 */
	public @Nullable String setActivity(@Nullable JsonObject activity) throws IOException {
		JsonObject args = new JsonObject();
		args.addProperty("pid", ProcessHandle.current().pid());
		args.add("activity", activity);
		JsonObject command = new JsonObject();
		command.addProperty("cmd", "SET_ACTIVITY");
		command.add("args", args);
		command.addProperty("nonce", UUID.randomUUID().toString());
		this.write(OP_FRAME, command);

		JsonObject response = this.readResponse();
		if (response == null) {
			throw this.fail(new EOFException("Discord closed the connection"));
		}
		if ("ERROR".equals(string(response, "evt"))) {
			JsonElement data = response.get("data");
			return data != null && data.isJsonObject() ? string(data.getAsJsonObject(), "message") : "error";
		}
		return null;
	}

	/** Says goodbye (Discord then clears the activity) and closes; never throws. */
	@Override
	public void close() {
		if (!this.open) {
			return;
		}
		try {
			this.write(OP_CLOSE, new JsonObject());
		} catch (IOException ignored) {
			// Closing anyway.
		}
		this.open = false;
		try {
			this.transport.close();
		} catch (IOException ignored) {
		}
	}

	/** The next FRAME (answering PINGs on the way), or null when Discord sent CLOSE. */
	private @Nullable JsonObject readResponse() throws IOException {
		while (true) {
			ByteBuffer header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
			this.readFully(header);
			int op = header.getInt(0);
			int length = header.getInt(4);
			if (length < 0 || length > MAX_FRAME) {
				throw this.fail(new IOException("Bad frame length " + length));
			}
			ByteBuffer body = ByteBuffer.allocate(length);
			this.readFully(body);
			String text = new String(body.array(), StandardCharsets.UTF_8);
			switch (op) {
				case OP_FRAME:
					return this.parse(text);
				case OP_PING:
					this.write(OP_PONG, this.parse(text));
					break;
				case OP_CLOSE:
					this.open = false;
					this.transport.close();
					return null;
				default:
					// OP_PONG or unknown: skip.
					break;
			}
		}
	}

	private JsonObject parse(String text) throws IOException {
		try {
			JsonElement json = JsonParser.parseString(text);
			return json.isJsonObject() ? json.getAsJsonObject() : new JsonObject();
		} catch (JsonParseException e) {
			throw this.fail(new IOException("Bad JSON from Discord", e));
		}
	}

	private void write(int op, JsonObject payload) throws IOException {
		if (!this.open) {
			throw new IOException("Connection closed");
		}
		byte[] json = payload.toString().getBytes(StandardCharsets.UTF_8);
		ByteBuffer frame = ByteBuffer.allocate(8 + json.length).order(ByteOrder.LITTLE_ENDIAN);
		frame.putInt(op).putInt(json.length).put(json).flip();
		try {
			while (frame.hasRemaining()) {
				this.transport.write(frame);
			}
		} catch (IOException e) {
			throw this.fail(e);
		}
	}

	private void readFully(ByteBuffer buffer) throws IOException {
		try {
			while (buffer.hasRemaining()) {
				if (this.transport.read(buffer) < 0) {
					throw new EOFException("Discord closed the connection");
				}
			}
		} catch (IOException e) {
			throw this.fail(e);
		}
	}

	private IOException fail(IOException e) {
		this.open = false;
		try {
			this.transport.close();
		} catch (IOException ignored) {
		}
		return e;
	}

	private static @Nullable String string(JsonObject object, String key) {
		JsonElement value = object.get(key);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
	}

	private static boolean isWindows() {
		return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
	}

	private static List<Path> candidates(int index) {
		List<Path> paths = new ArrayList<>();
		String name = "discord-ipc-" + index;
		if (isWindows()) {
			paths.add(Path.of("\\\\.\\pipe\\" + name));
			return paths;
		}
		List<String> roots = new ArrayList<>();
		for (String variable : new String[]{"XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP"}) {
			String value = System.getenv(variable);
			if (value != null && !value.isEmpty()) {
				roots.add(value);
			}
		}
		roots.add("/tmp");
		for (String root : roots) {
			// Plain, Flatpak and Snap installs.
			for (String sub : new String[]{"", "app/com.discordapp.Discord/", "snap.discord/"}) {
				Path path = Path.of(root, sub + name);
				if (Files.exists(path)) {
					paths.add(path);
				}
			}
		}
		return paths;
	}

	private static @Nullable Transport open(Path path) {
		try {
			return isWindows() ? new PipeTransport(path) : new UnixTransport(path);
		} catch (IOException | UnsupportedOperationException e) {
			return null;
		}
	}

	private interface Transport extends Closeable {
		int read(ByteBuffer buffer) throws IOException;

		void write(ByteBuffer buffer) throws IOException;
	}

	/** Windows named pipe, opened overlapped so every read and write can time out. */
	private static final class PipeTransport implements Transport {
		private final AsynchronousFileChannel channel;

		PipeTransport(Path path) throws IOException {
			this.channel = AsynchronousFileChannel.open(path, StandardOpenOption.READ, StandardOpenOption.WRITE);
		}

		@Override
		public int read(ByteBuffer buffer) throws IOException {
			// Pipes ignore the position.
			return await(this.channel.read(buffer, 0L));
		}

		@Override
		public void write(ByteBuffer buffer) throws IOException {
			await(this.channel.write(buffer, 0L));
		}

		@Override
		public void close() throws IOException {
			this.channel.close();
		}

		private static int await(Future<Integer> future) throws IOException {
			try {
				return future.get(TIMEOUT_MS, TimeUnit.MILLISECONDS);
			} catch (TimeoutException e) {
				future.cancel(true);
				throw new IOException("Discord did not answer", e);
			} catch (ExecutionException e) {
				throw e.getCause() instanceof IOException io ? io : new IOException(e.getCause());
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IOException("Interrupted", e);
			}
		}
	}

	/** Unix domain socket, non-blocking behind a selector so reads can time out. */
	private static final class UnixTransport implements Transport {
		private final SocketChannel channel;
		private final Selector selector;

		UnixTransport(Path path) throws IOException {
			this.channel = SocketChannel.open(StandardProtocolFamily.UNIX);
			try {
				this.channel.connect(UnixDomainSocketAddress.of(path));
				this.channel.configureBlocking(false);
				this.selector = Selector.open();
			} catch (IOException e) {
				this.channel.close();
				throw e;
			}
		}

		@Override
		public int read(ByteBuffer buffer) throws IOException {
			return this.await(SelectionKey.OP_READ, () -> this.channel.read(buffer));
		}

		@Override
		public void write(ByteBuffer buffer) throws IOException {
			this.await(SelectionKey.OP_WRITE, () -> this.channel.write(buffer));
		}

		@Override
		public void close() throws IOException {
			try {
				this.selector.close();
			} finally {
				this.channel.close();
			}
		}

		private int await(int interest, IoCall call) throws IOException {
			long deadline = System.currentTimeMillis() + TIMEOUT_MS;
			while (true) {
				int n = call.run();
				if (n != 0) {
					return n;
				}
				long left = deadline - System.currentTimeMillis();
				if (left <= 0) {
					throw new IOException("Discord did not answer");
				}
				SelectionKey key = this.channel.register(this.selector, interest);
				this.selector.select(left);
				this.selector.selectedKeys().clear();
				key.interestOps(0);
			}
		}

		private interface IoCall {
			int run() throws IOException;
		}
	}
}
