package dti.logic;

import java.util.*;

/**
 * What is new since the last change of the plan shown: the structures that fit now and did not before it, and the step it
 * added. Nothing is new when a colony opens. Asked on every build of the page: the same list again changes nothing.
 */
public final class PlanNews {
    private String colony;
    private List<String> list = Collections.emptyList();
    private Set<String> fits = Collections.emptySet();
    private Set<String> fresh = Collections.emptySet();
    /** The place of the step the change being made adds, or -1. */
    private int adding = -1;
    private int added = -1;

    /** The change being made puts a new step at this place of the list; {@link #update} shows it. */
    public void adding(int index) {
        adding = index;
    }

    /** The page shows this list of the colony, and these structures fit after it. */
    public void update(String colony, List<String> list, Set<String> fits) {
        if (!colony.equals(this.colony)) {
            fresh = Collections.emptySet();
            added = -1;
        } else if (!list.equals(this.list)) {
            fresh = new LinkedHashSet<>(fits);
            fresh.removeAll(this.fits);
            added = adding < list.size() ? adding : -1;
        } else {
            // The same plan, but the planet or the research may have changed.
            fresh.retainAll(fits);
        }
        adding = -1;
        this.colony = colony;
        this.list = new ArrayList<>(list);
        this.fits = new HashSet<>(fits);
    }

    /** The structures that fit since the last change. */
    public Set<String> fresh() {
        return Collections.unmodifiableSet(fresh);
    }

    /** The place in the list of the step the last change added, or -1. */
    public int added() {
        return added;
    }

    /** Nothing is new until the next change: as when the colony opens. */
    public void clear() {
        colony = null;
    }
}
