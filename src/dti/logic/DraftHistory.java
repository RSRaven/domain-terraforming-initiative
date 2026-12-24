package dti.logic;

import java.util.*;

/** The changes of one colony's draft, for Undo: what the draft was before each, one change per Undo. Never saved. */
public final class DraftHistory {
    /** All a change of the draft touches. */
    public static final class Snapshot {
        private final List<String> draft;
        private final Set<String> removed;
        private final Set<String> have, without;
        public final String goal;
        /** The draft changes the colony's plan; the condition rows hold the player's choices. */
        public final boolean change, chosen;

        /**
         * Copies what it is given.
         *
         * @param draft   the steps, or null for no draft
         * @param removed the structures the player removed from the draft, or null
         * @param have    the conditions chosen for the planet to have
         * @param without the ones chosen for it not to have
         */
        public Snapshot(List<String> draft, String goal, Set<String> removed, boolean change, boolean chosen, Set<String> have, Set<String> without) {
            this.draft = draft == null ? null : new ArrayList<>(draft);
            this.goal = goal;
            this.removed = removed == null ? null : new HashSet<>(removed);
            this.change = change;
            this.chosen = chosen;
            this.have = new LinkedHashSet<>(have);
            this.without = new LinkedHashSet<>(without);
        }

        /** A list of its own, or null: there was no draft. */
        public List<String> draft() {
            return draft == null ? null : new ArrayList<>(draft);
        }

        /** A set of its own, or null. */
        public Set<String> removed() {
            return removed == null ? null : new HashSet<>(removed);
        }

        /** A set of its own. */
        public Set<String> have() {
            return new LinkedHashSet<>(have);
        }

        /** A set of its own. */
        public Set<String> without() {
            return new LinkedHashSet<>(without);
        }

        private boolean same(Snapshot o) {
            return Objects.equals(draft, o.draft) && Objects.equals(goal, o.goal) && Objects.equals(removed, o.removed) && change == o.change
                    && chosen == o.chosen && have.equals(o.have) && without.equals(o.without);
        }
    }

    private final Deque<Snapshot> past = new ArrayDeque<>();

    /** A change took the draft from was to now; one that changed nothing is no change to take back. */
    public void record(Snapshot was, Snapshot now) {
        if (!was.same(now)) past.push(was);
    }

    /** There is a change to take back. */
    public boolean canUndo() {
        return !past.isEmpty();
    }

    /** The draft before the last change, which is taken back; null when there is none. */
    public Snapshot undo() {
        return past.poll();
    }

    /** The draft is gone, or another colony opened. */
    public void clear() {
        past.clear();
    }

    /** The structure was queued by hand: it no longer counts as removed in any earlier draft, so an Undo and Start do not take it out of the queue. */
    public void queuedByHand(String structure) {
        for (Snapshot s : past) if (s.removed != null) s.removed.remove(structure);
    }
}
