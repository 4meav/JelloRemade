package com.mentalfrostbyte.jello.network.proxy;

import com.mentalfrostbyte.jello.i18n.JelloText;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.netty.util.ReferenceCountUtil;
import io.netty.util.concurrent.ScheduledFuture;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;

/**
 * The first handler in a proxied connection's pipeline (closest to the socket). Once TCP to the proxy is up it runs the
 * {@link ProxyHandshake}, and only when the tunnel is open does it let {@code channelActive} through and step aside.
 *
 * <p>Minecraft's {@code Connection} learns its channel in {@code channelActive} and queues every packet until then, so
 * holding that event back means no game byte can leave before the tunnel exists, and none can go anywhere but through
 * it. Writes that still arrive early wait here and go out after the handshake, or fail with it.
 *
 * <p>The outcome goes to the promise given to {@link #bind}: Minecraft waits on that promise instead of the bare TCP
 * connect, so a failed proxy fails the join with the proxy's reason. All state is touched on the channel's event loop.
 */
public final class ProxyTunnelHandler extends ChannelDuplexHandler {
    public static final String NAME = "jello_proxy";
    /** How long the proxy has to finish its handshake once TCP is up (Minecraft's 30 s read timeout isn't running yet). */
    public static final long HANDSHAKE_TIMEOUT_MS = 10_000L;
    private static final Logger LOGGER = LoggerFactory.getLogger("Jello Proxy");

    private final ProxyHandshake handshake;
    private final ProxyEntry entry;
    private final long timeoutMs;
    private final ArrayDeque<PendingWrite> pending = new ArrayDeque<>();
    private @Nullable ByteBuf received;
    private @Nullable ScheduledFuture<?> timeout;
    private @Nullable ChannelPromise result;
    /** Null while the handshake runs; then {@link #OPEN} or the failure. */
    private @Nullable Object outcome;
    private long startedNanos;
    private long handshakeNanos = -1L;

    private static final Object OPEN = new Object();

    private record PendingWrite(Object msg, ChannelPromise promise) {
    }

    public ProxyTunnelHandler(ProxyEntry entry, ProxyHandshake handshake) {
        this(entry, handshake, HANDSHAKE_TIMEOUT_MS);
    }

    ProxyTunnelHandler(ProxyEntry entry, ProxyHandshake handshake, long timeoutMs) {
        this.entry = entry;
        this.handshake = handshake;
        this.timeoutMs = timeoutMs;
    }

    /** Where the outcome goes. Call once, from any thread; an outcome that came first is passed on at once. */
    public void bind(ChannelPromise promise) {
        if (promise.channel().eventLoop().inEventLoop()) {
            this.bindNow(promise);
        } else {
            promise.channel().eventLoop().execute(() -> this.bindNow(promise));
        }
    }

    private void bindNow(ChannelPromise promise) {
        this.result = promise;
        if (this.outcome == OPEN) {
            promise.trySuccess();
        } else if (this.outcome instanceof ProxyException failure) {
            promise.tryFailure(failure);
        }
    }

    /** Milliseconds from TCP up to the open tunnel, or -1 before that. */
    public long handshakeMillis() {
        return this.handshakeNanos < 0 ? -1L : TimeUnit.NANOSECONDS.toMillis(this.handshakeNanos);
    }

    // ---- inbound ------------------------------------------------------------------------------------------------

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        // Held back: the game sees channelActive only once the tunnel is open.
        this.startedNanos = System.nanoTime();
        this.timeout = ctx.executor().schedule(() -> this.fail(ctx, new ProxyException(ProxyFailure.TIMEOUT, this.entry,
                JelloText.t("proxy.detail.silent", "it took the connection but said nothing for {0} s", this.timeoutMs / 1000))),
                this.timeoutMs, TimeUnit.MILLISECONDS);
        try {
            this.send(ctx, this.handshake.start());
        } catch (ProxyException e) {
            this.fail(ctx, e);
        }
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) {
        if (this.outcome != null) {
            if (this.outcome == OPEN) {
                ctx.fireChannelRead(msg);
            } else {
                ReferenceCountUtil.release(msg);
            }
            return;
        }
        if (!(msg instanceof ByteBuf in)) {
            ReferenceCountUtil.release(msg);
            return;
        }
        if (this.received == null) {
            this.received = ctx.alloc().buffer(Math.max(64, in.readableBytes()));
        }
        this.received.writeBytes(in);
        in.release();
        this.advance(ctx);
    }

    private void advance(ChannelHandlerContext ctx) {
        ByteBuf buf = this.received;
        while (this.outcome == null && buf != null && buf.isReadable()) {
            byte[] bytes = new byte[buf.readableBytes()];
            buf.getBytes(buf.readerIndex(), bytes);
            ProxyHandshake.Step step;
            try {
                step = this.handshake.read(bytes, 0, bytes.length);
            } catch (ProxyException e) {
                this.fail(ctx, e);
                return;
            }
            if (step instanceof ProxyHandshake.NeedMore) {
                return;
            }
            if (step instanceof ProxyHandshake.Reply reply) {
                buf.skipBytes(reply.consumed());
                this.send(ctx, reply.bytes());
            } else if (step instanceof ProxyHandshake.Done done) {
                buf.skipBytes(done.consumed());
                this.open(ctx);
                return;
            }
        }
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) throws Exception {
        if (this.outcome == null) {
            this.fail(ctx, new ProxyException(ProxyFailure.CLOSED, this.entry,
                    JelloText.t("proxy.detail.closed", "it closed the connection during the handshake")));
            return;
        }
        if (this.outcome == OPEN) {
            super.channelInactive(ctx);
        }
        // After a failure the game's handlers never saw channelActive, so they don't see this either.
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        if (this.outcome == null) {
            this.fail(ctx, new ProxyException(ProxyFailure.CLOSED, this.entry.label(), this.entry.type(),
                    String.valueOf(cause.getMessage()), cause));
            return;
        }
        ctx.fireExceptionCaught(cause);
    }

    // ---- outbound -----------------------------------------------------------------------------------------------

    @Override
    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
        if (this.outcome == OPEN) {
            ctx.write(msg, promise);
        } else if (this.outcome == null) {
            this.pending.add(new PendingWrite(msg, promise));
        } else {
            ReferenceCountUtil.release(msg);
            promise.tryFailure((Throwable) this.outcome);
        }
    }

    @Override
    public void flush(ChannelHandlerContext ctx) {
        if (this.outcome == OPEN) {
            ctx.flush();
        }
        // While the handshake runs, only our own writes go out (send() flushes them itself).
    }

    // ---- outcome ------------------------------------------------------------------------------------------------

    private void send(ChannelHandlerContext ctx, byte[] bytes) {
        ctx.writeAndFlush(Unpooled.wrappedBuffer(bytes)).addListener((ChannelFutureListener) f -> {
            if (!f.isSuccess()) {
                this.fail(ctx, new ProxyException(ProxyFailure.CLOSED, this.entry.label(), this.entry.type(),
                        String.valueOf(f.cause().getMessage()), f.cause()));
            }
        });
    }

    private void open(ChannelHandlerContext ctx) {
        this.outcome = OPEN;
        this.handshakeNanos = System.nanoTime() - this.startedNanos;
        this.cancelTimeout();
        ByteBuf rest = this.received;
        this.received = null;
        // The game's handlers see the channel only now, then whatever it wrote early, then the server's first bytes.
        ctx.fireChannelActive();
        while (!this.pending.isEmpty()) {
            PendingWrite w = this.pending.poll();
            ctx.write(w.msg(), w.promise());
        }
        ctx.flush();
        if (rest != null && rest.isReadable()) {
            ctx.fireChannelRead(rest);
        } else if (rest != null) {
            rest.release();
        }
        ctx.pipeline().remove(this);
        LOGGER.info("Connected through proxy {} ({}) in {} ms", this.entry.label(), this.entry.type().label(), this.handshakeMillis());
        if (this.result != null) {
            this.result.trySuccess();
        }
    }

    private void fail(ChannelHandlerContext ctx, ProxyException failure) {
        if (this.outcome != null) {
            return;
        }
        this.outcome = failure;
        this.cancelTimeout();
        if (this.received != null) {
            this.received.release();
            this.received = null;
        }
        while (!this.pending.isEmpty()) {
            PendingWrite w = this.pending.poll();
            ReferenceCountUtil.release(w.msg());
            w.promise().tryFailure(failure);
        }
        LOGGER.warn("Proxy {} failed: {}", this.entry.label(), failure.summary());
        if (this.result != null) {
            this.result.tryFailure(failure);
        }
        ctx.close();
    }

    private void cancelTimeout() {
        if (this.timeout != null) {
            this.timeout.cancel(false);
            this.timeout = null;
        }
    }

    @Override
    public void handlerRemoved(ChannelHandlerContext ctx) {
        this.cancelTimeout();
        if (this.received != null) {
            this.received.release();
            this.received = null;
        }
    }
}
