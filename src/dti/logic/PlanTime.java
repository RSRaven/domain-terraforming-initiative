package dti.logic;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * A plan's time and the colony's upkeep while it runs. The builds go one at a time, as the build queue builds them; the
 * projects run side by side. A step that waits (a type change, or a step the menu does not offer yet) starts after
 * every step before it ends; a step of a structure that is already on the list starts after that structure's step
 * before it. A building pays its upkeep from the start of its build (vanilla's BaseIndustry pays upkeep while it
 * builds) to the end of its project; one that stays (the Terraforming Control) pays on.
 */
public final class PlanTime {
    private PlanTime() {}

    public static final float MONTH = 365f / 12f, YEAR = 365f;
    /** An item not in the build queue yet. */
    public static final int NEW = Integer.MAX_VALUE;

    /** One step, in the list's order. */
    public static final class Item {
        final String structure;
        /** Days of build left (0 for a step in the same build), then days of project left. */
        final float build, work;
        final boolean waits, stays;
        /** Upkeep a month at a hazard upkeep multiplier of 1, and the hazard the step's end takes away (negative) or adds. */
        final float upkeep, hazard;
        /** Its place in the build queue now: 0 for the build under way, then the queue's order; {@link #NEW} when not in it. */
        final int queued;
        /** Set by {@link #schedule}: the start of its build, and the end of its project. */
        public float start, end;

        public Item(String structure, float build, float work, boolean waits, boolean stays, float upkeep, float hazard) {
            this(structure, build, work, waits, stays, upkeep, hazard, NEW);
        }

        public Item(String structure, float build, float work, boolean waits, boolean stays, float upkeep, float hazard, int queued) {
            this.structure = structure;
            this.queued = queued;
            this.build = build;
            this.work = work;
            this.waits = waits;
            this.stays = stays;
            this.upkeep = upkeep;
            this.hazard = hazard;
        }
    }

    /**
     * Sets each item's start and end; returns the end of the last, in days from now. The queue builds in the order the
     * steps can go in it: the step that can go in first goes next; at the same time, what is in the queue now keeps its
     * place before the new steps, and then the list's order holds.
     */
    public static float schedule(List<Item> items) {
        int n = items.size();
        boolean[] placed = new boolean[n];
        float queue = 0f, last = 0f;
        for (int k = 0; k < n; k++) {
            int pick = -1;
            float at = 0f;
            for (int i = 0; i < n; i++) {
                float ready = placed[i] ? Float.MAX_VALUE : ready(items, placed, i);
                if (pick < 0 || ready < at || ready == at && items.get(i).queued < items.get(pick).queued) {
                    pick = i;
                    at = ready;
                }
            }
            Item it = items.get(pick);
            it.start = it.build > 0f ? Math.max(at, queue) : at;
            if (it.build > 0f) queue = it.start + it.build;
            it.end = it.start + it.build + it.work;
            placed[pick] = true;
            last = Math.max(last, it.end);
        }
        return last;
    }

    /**
     * When item i can go in the queue: when the steps it waits for end (every step before it, or its structure's steps
     * before it); never while one of them is not placed.
     */
    private static float ready(List<Item> items, boolean[] placed, int i) {
        float ready = 0f;
        for (int j = 0; j < i; j++) {
            if (!items.get(i).waits && !items.get(j).structure.equals(items.get(i).structure)) continue;
            if (!placed[j]) return Float.MAX_VALUE;
            ready = Math.max(ready, items.get(j).end);
        }
        return ready;
    }

    /** The colony's upkeep a month while a plan runs and after it. */
    public static final class Upkeep {
        /** The average over the plan's time, the highest, and the upkeep after. */
        public final float middle, high, after;
        /** The colony's hazard after the plan: the hazard now and each step's change. */
        public final float hazard;

        Upkeep(float middle, float high, float after, float hazard) {
            this.middle = middle;
            this.high = high;
            this.after = after;
            this.hazard = hazard;
        }
    }

    /**
     * The upkeep from the scheduled items ({@link #schedule}). others: the upkeep a month of the colony's other
     * buildings at a hazard multiplier of 1; hazard: the colony's hazard now without the running projects' cuts; min:
     * the lowest hazard multiplier (vanilla's minUpkeepMult). The hazard of a step changes at its end.
     */
    public static Upkeep upkeep(List<Item> items, float others, float hazard, float min) {
        TreeSet<Float> times = new TreeSet<>();
        times.add(0f);
        float last = 0f, end = hazard, stays = others;
        for (Item it : items) {
            times.add(it.start);
            times.add(it.end);
            last = Math.max(last, it.end);
            end += it.hazard;
            if (it.stays) stays += it.upkeep;
        }
        float after = mult(end, min) * stays;
        float sum = 0f, high = 0f;
        Float a = null;
        for (float b : times) {
            if (a != null) {
                float u = slice(items, a, others, hazard, min);
                sum += u * (b - a);
                high = Math.max(high, u);
            }
            a = b;
        }
        return last <= 0f ? new Upkeep(after, after, after, end) : new Upkeep(sum / last, high, after, end);
    }

    /** The upkeep a month from time t on: the hazard after the steps that ended, the buildings that stand. */
    private static float slice(List<Item> items, float t, float others, float hazard, float min) {
        float h = hazard, u = others;
        for (Item it : items) {
            if (it.end <= t) h += it.hazard;
            if (it.start <= t && (t < it.end || it.stays)) u += it.upkeep;
        }
        return mult(h, min) * u;
    }

    /** Vanilla's hazard upkeep multiplier (PopulationAndInfrastructure.getUpkeepHazardMult): the hazard, at least min. */
    public static float mult(float hazard, float min) {
        return Math.max(hazard, min);
    }

    /** A building's base upkeep as vanilla's BaseIndustry counts it: the spec's upkeep times the size less 2, at least 1, in whole credits. */
    public static int baseUpkeep(float specUpkeep, int size) {
        return (int) (specUpkeep * Math.max(1, size - 2));
    }

    /** The hazard of these conditions, without the suppressed ones: they add none. */
    public static float hazard(Set<String> conditions, Set<String> suppressed, Function<String, Float> hazard) {
        float h = 0f;
        for (String c : conditions) if (!suppressed.contains(c)) h += hazard.apply(c);
        return h;
    }

    /** A time for the player: "under a month", "about 8 months", "about 1 year", "about 2.5 years". */
    public static String duration(float days) {
        if (days < MONTH) return "under a month";
        int months = Math.round(days / MONTH);
        if (months < 12) return "about " + months + (months == 1 ? " month" : " months");
        float years = Math.round(days / YEAR * 2f) / 2f;
        if (years == 1f) return "about 1 year";
        return "about " + (years == (int) years ? String.valueOf((int) years) : String.valueOf(years)) + " years";
    }
}
