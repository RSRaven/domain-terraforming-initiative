package dti.logic;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/** Searches spread over frames: the items still to search, a few whole searches each frame, and the share done. */
public final class Checking<T> {
    private final Deque<T> left = new ArrayDeque<>();
    private final int total;

    /** The items to search: those for which todo holds, in their order. */
    public Checking(Collection<T> items, Predicate<T> todo) {
        for (T t : items) if (todo.test(t)) left.add(t);
        total = left.size();
    }

    public boolean done() {
        return left.isEmpty();
    }

    /** The share searched in whole percent, rounded down: 100 only when none is left. */
    public int percent() {
        return total == 0 ? 100 : 100 * (total - left.size()) / total;
    }

    /** Searches the next items, one whole search each, while less than budgetNanos have passed; at least one. */
    public void run(Consumer<T> search, long budgetNanos, LongSupplier clock) {
        long start = clock.getAsLong();
        while (!left.isEmpty()) {
            search.accept(left.poll());
            if (clock.getAsLong() - start >= budgetNanos) return;
        }
    }
}
