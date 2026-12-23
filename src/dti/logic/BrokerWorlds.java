package dti.logic;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Where the brokers trade: 2 pirate worlds and 2 free-port worlds that are not pirate worlds, never hidden and never
 * the player's. One kind short, the other kind fills in; both short, fewer brokers.
 */
public final class BrokerWorlds {
    private BrokerWorlds() {}

    public static final int PER_KIND = 2;

    public enum Kind { PIRATE, FREE_PORT }

    /** A market as the game shows it, in plain values. */
    public static final class Candidate {
        public final String marketId;
        public final boolean pirate, freePort, hidden, playerOwned;

        public Candidate(String marketId, boolean pirate, boolean freePort, boolean hidden, boolean playerOwned) {
            this.marketId = marketId;
            this.pirate = pirate;
            this.freePort = freePort;
            this.hidden = hidden;
            this.playerOwned = playerOwned;
        }
    }

    /** A broker world and its own kind. */
    public static final class Pick {
        public final String marketId;
        public final Kind kind;

        public Pick(String marketId, Kind kind) {
            this.marketId = marketId;
            this.kind = kind;
        }

        @Override
        public String toString() {
            return marketId + "/" + kind;
        }
    }

    /** The kind of a market, or null when no broker can trade there (hidden, the player's, neither pirate nor free port). */
    public static Kind kind(Candidate c) {
        if (c.hidden || c.playerOwned) return null;
        if (c.pirate) return Kind.PIRATE;
        return c.freePort ? Kind.FREE_PORT : null;
    }

    /** The broker worlds of a new game, or of a save from before 0.5.5: at most 4, at most 2 of a kind unless the other kind is short. */
    public static List<Pick> pick(Collection<Candidate> candidates, Random random) {
        List<Candidate> pirates = shuffled(candidates, Kind.PIRATE, Collections.<String>emptySet(), random);
        List<Candidate> free = shuffled(candidates, Kind.FREE_PORT, Collections.<String>emptySet(), random);
        int p = Math.min(PER_KIND, pirates.size()), f = Math.min(PER_KIND, free.size());
        // One kind short: the other fills its places.
        int fill = 2 * PER_KIND - p - f;
        int moreP = Math.min(fill, pirates.size() - p);
        p += moreP;
        f += Math.min(fill - moreP, free.size() - f);
        List<Pick> out = new ArrayList<>();
        for (Candidate c : pirates.subList(0, p)) out.add(new Pick(c.marketId, Kind.PIRATE));
        for (Candidate c : free.subList(0, f)) out.add(new Pick(c.marketId, Kind.FREE_PORT));
        return out;
    }

    /**
     * A new world for a broker whose world was destroyed: a world of the same kind, else of the other kind, never one in
     * {@code taken} (the broker worlds now, the destroyed one too). Null when no world is left.
     */
    public static Pick replace(Kind kind, Collection<Candidate> candidates, Collection<String> taken, Random random) {
        Kind other = kind == Kind.PIRATE ? Kind.FREE_PORT : Kind.PIRATE;
        for (Kind k : new Kind[]{kind, other}) {
            List<Candidate> list = shuffled(candidates, k, taken, random);
            if (!list.isEmpty()) return new Pick(list.get(0).marketId, k);
        }
        return null;
    }

    /** The markets of one kind, not taken, in an order drawn from {@code random} that does not depend on the input order. */
    private static List<Candidate> shuffled(Collection<Candidate> candidates, Kind kind, Collection<String> taken, Random random) {
        List<Candidate> out = new ArrayList<>();
        for (Candidate c : candidates) {
            if (kind(c) == kind && !taken.contains(c.marketId)) out.add(c);
        }
        out.sort(Comparator.comparing(c -> c.marketId));
        Collections.shuffle(out, random);
        return out;
    }
}
