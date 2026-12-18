package com.mentalfrostbyte.jello.network.ping;

import com.mentalfrostbyte.jello.network.NetModels.PartyPing;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The pings this client knows: the party's live ones and the player's own (sent, or kept on this PC only), plus the
 * feed's last few. It follows the server's rules (3 live pings per member, a fourth replaces the oldest; the same id is
 * an update; an On my way lasts as long as the ping it joins), so local pings behave the same. Client thread; every
 * method takes the time, so tests can drive it.
 */
public final class PingBook {
    public static final int PER_MEMBER = 3;
    public static final int FEED_SIZE = 4;
    public static final long FEED_MILLIS = 6_000L;
    /** On my way with no ping in view joins the newest party ping from this long ago. */
    public static final long RECENT_MILLIS = 15_000L;

    /** A ping as the feed shows it, and when it arrived. */
    public record Arrival(PartyPing ping, long at) {
    }

    /** Oldest first. */
    private final List<PartyPing> live = new ArrayList<>();
    /** Oldest first. */
    private final List<Arrival> feed = new ArrayList<>();

    /**
     * Adds a ping, or updates the live one with its id. A sender's fourth live ping pushes out their oldest (and the On
     * my way pings that joined it). Returns the pings that ended. A ping whose id another sender holds is ignored.
     */
    public List<PartyPing> put(PartyPing ping, long now) {
        return this.add(ping, now, true);
    }

    /** As {@link #put}, without a feed line: a ping that was already live when this client (re)connected. */
    public List<PartyPing> restore(PartyPing ping, long now) {
        return this.add(ping, now, false);
    }

    private List<PartyPing> add(PartyPing ping, long now, boolean feed) {
        prune(now);
        PartyPing old = get(ping.id());
        if (old != null && !old.from().equals(ping.from())) {
            return List.of();
        }
        List<PartyPing> gone = new ArrayList<>();
        if (old != null) {
            this.live.set(this.live.indexOf(old), ping);
        } else {
            List<PartyPing> theirs = this.live.stream().filter(p -> p.from().equals(ping.from())).toList();
            if (theirs.size() >= PER_MEMBER) {
                gone.addAll(remove(theirs.getFirst().id()));
            }
            this.live.add(ping);
        }
        this.feed.removeIf(arrival -> arrival.ping().id().equals(ping.id()));
        if (feed) {
            this.feed.add(new Arrival(ping, now));
        }
        while (this.feed.size() > FEED_SIZE * 2) {
            this.feed.removeFirst();
        }
        return gone;
    }

    /** Ends a ping and the On my way pings that joined it. Returns what ended. */
    public List<PartyPing> clear(UUID id) {
        return remove(id);
    }

    /** Ends every ping that matches, and the On my way pings that joined them. */
    public List<PartyPing> clearIf(Predicate<PartyPing> matches) {
        List<PartyPing> gone = new ArrayList<>();
        for (PartyPing ping : List.copyOf(this.live)) {
            if (matches.test(ping) && this.live.contains(ping)) {
                gone.addAll(remove(ping.id()));
            }
        }
        return gone;
    }

    public void clearAll() {
        this.live.clear();
        this.feed.clear();
    }

    private List<PartyPing> remove(UUID id) {
        Set<UUID> ids = new HashSet<>();
        ids.add(id);
        List<PartyPing> gone = new ArrayList<>();
        this.live.removeIf(p -> {
            boolean ends = ids.contains(p.id()) || p.joins() != null && ids.contains(p.joins());
            if (ends) {
                gone.add(p);
            }
            return ends;
        });
        Set<UUID> ended = new HashSet<>();
        gone.forEach(p -> ended.add(p.id()));
        this.feed.removeIf(arrival -> ended.contains(arrival.ping().id()));
        return gone;
    }

    /** Forgets expired pings, and On my way pings whose ping has ended. */
    private void prune(long now) {
        this.live.removeIf(p -> !p.alive(now));
        Set<UUID> ids = new HashSet<>();
        this.live.forEach(p -> ids.add(p.id()));
        this.live.removeIf(p -> p.joins() != null && !ids.contains(p.joins()));
        this.feed.removeIf(arrival -> now - arrival.at() >= FEED_MILLIS && !ids.contains(arrival.ping().id())
                || now - arrival.at() >= FEED_MILLIS * 4);
    }

    /** The live pings, oldest first. */
    public List<PartyPing> live(long now) {
        prune(now);
        return List.copyOf(this.live);
    }

    public @Nullable PartyPing get(UUID id) {
        for (PartyPing ping : this.live) {
            if (ping.id().equals(id)) {
                return ping;
            }
        }
        return null;
    }

    public boolean isEmpty() {
        return this.live.isEmpty() && this.feed.isEmpty();
    }

    /** The On my way pings that joined {@code id}. */
    public List<PartyPing> onTheWay(UUID id, long now) {
        prune(now);
        return this.live.stream().filter(p -> id.equals(p.joins())).toList();
    }

    /** {@code who}'s On my way to {@code id}, or null. */
    public @Nullable PartyPing onTheWay(UUID id, UUID who, long now) {
        for (PartyPing ping : onTheWay(id, now)) {
            if (ping.from().equals(who)) {
                return ping;
            }
        }
        return null;
    }

    /** The newest ping someone else sent in the last 15 s that On my way can join, or null. */
    public @Nullable PartyPing newestFromOthers(UUID me, long now) {
        prune(now);
        for (int i = this.live.size() - 1; i >= 0; i--) {
            PartyPing ping = this.live.get(i);
            if (!ping.from().equals(me) && ping.kind() != PingKind.OMW && !ping.local() && now - ping.at() <= RECENT_MILLIS) {
                return ping;
            }
        }
        return null;
    }

    /** The feed: the last four pings that arrived in the last 6 s, newest first. */
    public List<Arrival> feed(long now) {
        prune(now);
        List<Arrival> out = new ArrayList<>();
        for (int i = this.feed.size() - 1; i >= 0 && out.size() < FEED_SIZE; i--) {
            Arrival arrival = this.feed.get(i);
            if (now - arrival.at() < FEED_MILLIS) {
                out.add(arrival);
            }
        }
        return out;
    }
}
