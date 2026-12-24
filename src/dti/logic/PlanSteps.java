package dti.logic;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Which step of a plan goes in the colony's build queue now. A step whose structure is built or queued is under way. A
 * step that changes the planet type waits until it is the first step, so a type change never runs before the steps it
 * needs. Any other step goes in the queue when the menu would offer that same project now and the plan builds nothing:
 * one structure at a time, as vanilla builds them; the hazard fixes of built structures run side by side.
 */
public final class PlanSteps {
    private PlanSteps() {}

    /** Ready: it can go in the queue now; with apply, it just went in. */
    public enum Kind { UNDER_WAY, READY, WAITING }

    public static final class View {
        public final Survey.Step step;
        public final Kind kind;
        /** Why it waits, or null. */
        public final String why;
        /** It waits only for money ({@link Budget}). */
        public final boolean money;

        View(Survey.Step step, Kind kind, String why) {
            this(step, kind, why, false);
        }

        View(Survey.Step step, Kind kind, String why, boolean money) {
            this.step = step;
            this.kind = kind;
            this.why = why;
            this.money = money;
        }
    }

    /** What the walk asks the colony. */
    public interface Colony {
        /** The structure is built, building or queued. */
        boolean underWay(String structure);

        /** Why this row cannot go in the queue now, or null. */
        String block(ProjectRow row);

        /** The row, started on the planet as it is now, changes its type. */
        boolean changesTypeNow(ProjectRow row);

        /** The price of the row's structure in the build menu now. */
        float price(ProjectRow row);

        /** Puts the row's structure in the queue and pays its price. */
        void queue(ProjectRow row);

        /** The plan builds: the Terraforming Control or a structure of its steps is in the build queue or being built. */
        boolean busy();
    }

    public static final String SAME_STRUCTURE = "Waits for the step before it", TYPE_WAITS = "Changes the planet type: waits for the steps before it",
            MISPLACED = "Not possible at this place in the plan", ONE_AT_A_TIME = "Waits: the plan builds one structure at a time",
            NOT_NOW = "Not possible on this colony now", STEPS_BEFORE = "Waits for the steps before it";

    /**
     * The steps of the plan from the planet of this type; with apply, the step that can start goes in the queue. A step
     * that is not possible at its place ({@link Survey#replay}) does not hold back a type change after it. While the
     * plan builds, a step that could start waits and takes nothing, so the money goes to the plans below it; else the
     * first one takes its price from the budget, with apply or not, so the page shows what the day will do, and the
     * plan builds from then on.
     */
    public static List<View> walk(String type, Survey.Plan plan, Colony colony, boolean apply, Budget budget) {
        List<View> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String before = type;
        boolean earlier = false, busy = colony.busy();
        for (Survey.Step st : plan.steps) {
            String structure = st.row.structure;
            boolean typeStep = !st.type.equals(before) || colony.changesTypeNow(st.row);
            before = st.type;
            boolean after = earlier;
            earlier |= st.fits;
            if (!seen.add(structure)) {
                out.add(new View(st, Kind.WAITING, st.fits ? SAME_STRUCTURE : MISPLACED));
            } else if (colony.underWay(structure)) {
                out.add(new View(st, Kind.UNDER_WAY, null));
            } else if (!st.fits) {
                out.add(new View(st, Kind.WAITING, MISPLACED));
            } else if (typeStep && after) {
                out.add(new View(st, Kind.WAITING, TYPE_WAITS));
            } else {
                String why = colony.block(st.row);
                if (why != null) {
                    // The steps before it change the planet first: what the planet does not allow now, it allows at this place.
                    out.add(new View(st, Kind.WAITING, after && NOT_NOW.equals(why) ? STEPS_BEFORE : why));
                    continue;
                }
                if (busy) {
                    out.add(new View(st, Kind.WAITING, ONE_AT_A_TIME));
                    continue;
                }
                why = budget.take(colony.price(st.row));
                busy = why == null;
                if (busy && apply) colony.queue(st.row);
                out.add(why == null ? new View(st, Kind.READY, null) : new View(st, Kind.WAITING, why, true));
            }
        }
        return out;
    }

    /**
     * Why the plan cannot go on by itself, or null: no step is ready or under way, and none waits for money, for a
     * research or for the structure being built, which come by themselves. The first step's reason.
     */
    public static String stuck(List<View> views) {
        for (View v : views) {
            if (v.kind != Kind.WAITING || v.money || ONE_AT_A_TIME.equals(v.why) || v.why != null && v.why.startsWith(NEEDS_RESEARCH)) return null;
        }
        return views.isEmpty() ? null : views.get(0).why;
    }

    /** A step the plan cannot do where it is: not possible at its place, or on the planet now with no step before it: the plan cannot start so. */
    public static boolean issue(View v) {
        return v.kind == Kind.WAITING && (MISPLACED.equals(v.why) || NOT_NOW.equals(v.why));
    }

    // ---- a plan at a glance ----

    /** The planner's reason for a structure that needs a tech the player has not researched; the tech's name follows. */
    public static final String NEEDS_RESEARCH = "Needs the research: ";

    /**
     * Why the plan as a whole waits, in short, or null while a step is under way or ready. control: why the Terraforming
     * Control cannot go in the queue, "" while it is in the queue or goes in now, null once it is in the colony (built or
     * building).
     */
    public static String waits(List<View> views, String control) {
        if (control != null) return control.isEmpty() ? null : brief(control);
        for (View v : views) {
            if (v.kind != Kind.WAITING) return null;
        }
        return views.isEmpty() ? null : brief(views.get(0).why);
    }

    /**
     * A reason for a line of its own: no "Cannot start:" or "Waits:" head, no part in brackets, a small first letter;
     * "Needs the research: X" becomes "needs X researched", so the line has one colon.
     */
    public static String brief(String why) {
        String s = why.startsWith(NEEDS_RESEARCH) ? "Needs " + why.substring(NEEDS_RESEARCH.length()) + " researched" : why;
        for (String head : new String[]{"Cannot start: ", "Waits: "}) if (s.startsWith(head)) s = s.substring(head.length());
        int open = s.indexOf(" (");
        if (open > 0 && s.endsWith(")")) s = s.substring(0, open);
        if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    /**
     * The line under a colony with a plan: "Plan: Terran, step 2 of 5, waits: the fund needs 1.2M more". The step is the first
     * one not done: done counts the steps of this plan that ended, left the steps still on the list.
     */
    public static String glance(String goal, int done, int left, boolean paused, String waits) {
        String out = "Plan: " + goal;
        if (left > 0) out += ", step " + (done + 1) + " of " + (done + left);
        if (paused) return out + " (paused)";
        return waits == null ? out : out + ", waits: " + waits;
    }

    /** Why a plan waits, in one or two words for a narrow row: "Waits: fund", "Waits: research" or "Waits". money: it waits only for money. */
    public static String waitsFor(String why, boolean money) {
        return money ? "Waits: fund" : why != null && why.startsWith(NEEDS_RESEARCH) ? "Waits: research" : "Waits";
    }

    /** Waits as a whole ({@link #waits}), and only for money. controlMoney: the Terraforming Control does. */
    public static boolean waitsForMoney(List<View> views, String control, boolean controlMoney) {
        return control != null ? controlMoney : !views.isEmpty() && views.get(0).money;
    }

    /**
     * The builds of a list of steps, each {first, last}: the steps of a repeat structure right after one another are one
     * build, which moves, goes and shows as one.
     */
    public static List<int[]> builds(List<String> structures, Predicate<String> repeat) {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < structures.size(); i++) {
            if (i > 0 && structures.get(i).equals(structures.get(i - 1)) && repeat.test(structures.get(i))) out.get(out.size() - 1)[1] = i;
            else out.add(new int[]{i, i});
        }
        return out;
    }

    /** What a changed list has against the list it changes: "2 steps added, 1 removed", "The order is new", or "No change". */
    public static String changed(List<String> was, List<String> now) {
        List<String> added = new ArrayList<>(now), removed = new ArrayList<>(was);
        for (String s : was) added.remove(s);
        for (String s : now) removed.remove(s);
        int a = added.size(), r = removed.size();
        if (a == 0 && r == 0) return was.equals(now) ? "No change" : "The order is new";
        if (a == 0) return r + (r == 1 ? " step removed" : " steps removed");
        return a + (a == 1 ? " step added" : " steps added") + (r == 0 ? "" : ", " + r + " removed");
    }

    /** Names for a sentence: "A", "A and B", "A, B and C". */
    public static String names(List<String> names) {
        if (names.size() < 2) return names.isEmpty() ? "" : names.get(0);
        return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
    }

    // ---- the structures that run on a colony ----

    /**
     * The colony's running structures: the built ones being built or whose project runs, in the colony's order, then
     * the ones in the build queue, in the queue's order; each once.
     */
    public static List<String> running(List<String> built, List<String> queue) {
        List<String> out = new ArrayList<>(built);
        for (String s : queue) if (!out.contains(s)) out.add(s);
        return out;
    }

    /**
     * Puts the running structures that the list lacks at its front, in their order: every plan keeps them. A structure's
     * first entry is its running step, so a list that has the structure has it. Returns the list.
     */
    public static List<String> withRunning(List<String> running, List<String> list) {
        List<String> missing = new ArrayList<>(running);
        missing.removeAll(list);
        list.addAll(0, missing);
        return list;
    }

    /**
     * A list made earlier, such as a draft: the running structures it lacks go at its front ({@link #withRunning}), but
     * not the ones taken out of it on purpose (removed). Returns the list.
     */
    public static List<String> withRunningExcept(List<String> running, Set<String> removed, List<String> list) {
        List<String> kept = new ArrayList<>(running);
        kept.removeAll(removed);
        return withRunning(kept, list);
    }

    /** The list holds no step beyond the running structures: each running one takes one entry. */
    public static boolean onlyRunning(List<String> running, List<String> list) {
        List<String> rest = new ArrayList<>(list);
        for (String st : running) rest.remove(st);
        return rest.isEmpty();
    }

    /**
     * The plan needs no Terraforming Control: a plan DTI made of the running structures that the player has not touched
     * (untouched), whose list holds no step beyond them. A plan the player made or touched buys the Control, also when
     * only running structures are left in it, so a resume after the Control was shut down builds it again.
     */
    public static boolean needsNoControl(boolean untouched, List<String> running, List<String> list) {
        return untouched && onlyRunning(running, list);
    }

    // ---- moving a step by dragging it ----
    // The rows are given by their edges, measured down from the top of the first row: edges[i] is the top of row i,
    // the last edge is the bottom of the last row.

    /** The row under y, or -1 above the first row or below the last. */
    public static int rowAt(float y, float[] edges) {
        for (int i = 0; i + 1 < edges.length; i++) if (y >= edges[i] && y < edges[i + 1]) return i;
        return -1;
    }

    /**
     * Where the row from, dropped at y, goes: it takes the place of the row under y (above the rows the first, below them
     * the last), so the gap before that row, or after it when it lies below from. from itself when it stays.
     */
    public static int dropGap(float y, float[] edges, int from) {
        int n = edges.length - 1, row = y < edges[0] ? 0 : y >= edges[n] ? n - 1 : rowAt(y, edges);
        return row > from ? row + 1 : row;
    }

    /** Where a new row dropped at y goes: the gap before the first row whose middle is below y; 0 before the first row, n after the last. */
    public static int insertGap(float y, float[] edges) {
        int gap = 0;
        while (gap + 1 < edges.length && y > (edges[gap] + edges[gap + 1]) / 2f) gap++;
        return gap;
    }

    /** How far, in pixels, the mouse moves with the button held before a press on a row becomes a drag. */
    public static final float DRAG_START = 5f;

    /** A press that moved by dx, dy is a drag: more than {@link #DRAG_START}; less is a click. */
    public static boolean dragStarts(float dx, float dy) {
        return dx * dx + dy * dy > DRAG_START * DRAG_START;
    }

    /** Moves the entry at from into the gap (0 to size); false when it would stay in its place. */
    public static <T> boolean move(List<T> list, int from, int gap) {
        return move(list, from, 1, gap);
    }

    /** Moves count entries from from on into the gap (0 to size), in their order; false when they would stay in their place. */
    public static <T> boolean move(List<T> list, int from, int count, int gap) {
        if (gap >= from && gap <= from + count) return false;
        List<T> run = new ArrayList<>(list.subList(from, from + count));
        list.subList(from, from + count).clear();
        list.addAll(gap > from ? gap - count : gap, run);
        return true;
    }
}
