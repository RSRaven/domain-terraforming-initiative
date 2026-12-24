package dti.logic;

import java.util.*;

/**
 * One structure tried at the end of a plan: what it does there, or why it is not possible there. The plan's own replay
 * ({@link Survey#add}) decides; the reason only reads why the structure's rows do not fit ({@link ProjectRow#misfit}).
 */
public final class PlanFit {
    /** The names the player reads. */
    public interface Names {
        String condition(String id);

        String type(String id);
    }

    public final String structure;
    /** The step it would be; {@link Survey.Step#fits} is false when it is not possible there. */
    public final Survey.Step step;
    /** What it does ({@link #effect}), or why it is not possible there ({@link #reason}). */
    public final String text;
    /** The hazard at the end of the plan and with this step after it, 1 for 100%; the same when it does not fit. */
    public final float before, after;

    private PlanFit(String structure, Survey.Step step, String text, float before, float after) {
        this.structure = structure;
        this.step = step;
        this.text = text;
        this.before = before;
        this.after = after;
    }

    public boolean fits() {
        return step.fits;
    }

    /** The hazard goes up (1), down (-1) or stays (0), in whole percent, as the page shows it. */
    public int hazardChange() {
        return Integer.compare(Math.round(after * 100f), Math.round(before * 100f));
    }

    /**
     * Every structure tried at the end of the plan: the ones that fit first, of these the ones that raise the hazard
     * last, else in the order given. A structure with no rows is left out.
     *
     * @param end      the plan, played ({@link Survey#replay}); with no steps, the planet as it is
     * @param running  the running row of each structure, as the replay took it: for one the plan does not have
     * @param hazard   the hazard at the end of the plan, as the page shows it
     * @param noHazard the conditions that add no hazard on this colony (suppressed)
     */
    public static List<PlanFit> list(Survey.Plan end, Collection<String> structures, Map<String, ? extends ProjectRow> running, Survey.World world,
                                     Names names, float hazard, Set<String> noHazard) {
        List<? extends ProjectRow> offered = world.offered(end.type, end.conditions);
        List<String> list = end.structures();
        float base = PlanTime.hazard(end.conditions, noHazard, world::hazard);
        List<PlanFit> out = new ArrayList<>();
        for (String s : structures) {
            if (world.rows(s).isEmpty()) continue;
            Survey.Plan next = Survey.add(end, s, list.contains(s) ? null : running.get(s), offered, world);
            Survey.Step st = next.steps.get(next.steps.size() - 1);
            String text = st.fits ? effect(end.type, Collections.singletonList(st), world.ladder(), names) : reason(end.type, end.conditions, s, world, names);
            out.add(new PlanFit(s, st, text, hazard, hazard + PlanTime.hazard(next.conditions, noHazard, world::hazard) - base));
        }
        out.sort(Comparator.comparingInt(f -> !f.fits() ? 2 : f.hazardChange() > 0 ? 1 : 0));
        return out;
    }

    /** The structures that fit. */
    public static Set<String> fitting(List<PlanFit> fits) {
        Set<String> out = new LinkedHashSet<>();
        for (PlanFit f : fits) if (f.fits()) out.add(f.structure);
        return out;
    }

    /** The same entries, the ones of these structures first. */
    public static List<PlanFit> first(List<PlanFit> fits, Set<String> structures) {
        List<PlanFit> out = new ArrayList<>(fits);
        out.sort(Comparator.comparingInt(f -> structures.contains(f.structure) ? 0 : 1));
        return out;
    }

    /**
     * The structure fits at some place before the end of the list, and no step of the list stops fitting for it. The
     * planet is the one the list starts from; running as for {@link Survey#replay}. A replay for each place: ask it for
     * one structure, not for all.
     */
    public static boolean earlier(String type, Set<String> conditions, List<String> list, Map<String, ? extends ProjectRow> running, String structure, Survey.World world) {
        int misfits = misfits(Survey.replay(type, conditions, list, running, world));
        for (int i = list.size() - 1; i >= 0; i--) {
            List<String> with = new ArrayList<>(list);
            with.add(i, structure);
            if (misfits(Survey.replay(type, conditions, with, running, world)) <= misfits) return true;
        }
        return false;
    }

    private static int misfits(Survey.Plan plan) {
        int n = 0;
        for (Survey.Step st : plan.steps) if (!st.fits) n++;
        return n;
    }

    // ---- what it does ----

    /**
     * What the steps of one build do together to a planet of this type, in short: "Planet becomes Desert", "Removes
     * Tectonic Activity", "Adds Poor Farmland", "Poor to Rich Farmland".
     */
    public static String effect(String type, List<Survey.Step> steps, TypeLadder ladder, Names names) {
        Survey.Step last = steps.get(steps.size() - 1);
        String from = steps.get(0).row.condition, to = last.row.adds;
        if (!last.type.equals(type) && !names.type(last.type).equals(names.type(type))) return "Planet becomes " + names.type(last.type);
        // A ladder marker has no name for the player.
        if (ladder.marker(to)) to = "";
        if (to.equals(Support.NO_AIR)) return "Removes the atmosphere";
        if (from.equals(Support.NO_AIR)) return "Adds an atmosphere";
        if (from.isEmpty()) return to.isEmpty() ? "Changes the planet" : "Adds " + names.condition(to);
        if (to.isEmpty()) return "Removes " + names.condition(from);
        String a = names.condition(from), b = names.condition(to), tail = tail(Arrays.asList(a, b));
        return tail.isEmpty() || tail.equals(a) || tail.equals(b) ? "Turns " + a + " into " + b : a.substring(0, a.length() - tail.length()) + "to " + b;
    }

    /** The words all names end with: "Farmland" for "Poor Farmland" and "Rich Farmland"; "" for none. */
    private static String tail(Collection<String> names) {
        List<String> out = null;
        for (String n : names) {
            List<String> words = Arrays.asList(n.split(" "));
            if (out == null) {
                out = words;
                continue;
            }
            int k = 0;
            while (k < out.size() && k < words.size() && out.get(out.size() - 1 - k).equals(words.get(words.size() - 1 - k))) k++;
            out = out.subList(out.size() - k, out.size());
        }
        return out == null ? "" : String.join(" ", out);
    }

    // ---- why it is not possible ----

    /** Conditions whose names are adjectives: "The planet is not Hot", where others are "No Pollution here". */
    private static final Set<String> ADJECTIVES = new HashSet<>(Arrays.asList("hot", "cold", "irradiated"));

    /**
     * Why the structure is not possible on a planet of this type with these conditions, in short: "Needs Rich Farmland
     * first". The reason of the row that comes closest to fitting. Only for a structure that is not possible there.
     */
    public static String reason(String type, Set<String> conditions, String structure, Survey.World world, Names names) {
        List<? extends ProjectRow> rows = world.rows(structure);
        TypeLadder.TypeRow t = world.ladder().row(type, world.env());
        String archetype = t == null ? null : t.archetype;
        Farmland best = t == null ? Farmland.NONE : t.farmlandBest;
        ProjectRow closest = null;
        ProjectRow.Misfit why = null;
        for (ProjectRow r : rows) {
            ProjectRow.Misfit m = r.misfit(conditions, world.suppressed(), archetype, best);
            if (m == null) {
                // The row fits, but it is not offered: the star rule, or a type change that would change no type.
                return r.star == Light.Star.REAL ? "Needs a true star" : r.star == Light.Star.NONE ? "Only where there is no true star" : noChange(type, conditions, r, world, names);
            }
            // The kinds are in the order misfit checks them: a later one is closer to fitting.
            if (why == null || m.kind.compareTo(why.kind) > 0) {
                closest = r;
                why = m;
            }
        }
        // With what it needs there, would something else stop it for good? Then that is the reason.
        Set<String> with = new HashSet<>(conditions);
        ProjectRow.Misfit then = why;
        while (then != null && wanted(closest, then) && with.add(then.what)) then = closest.misfit(with, world.suppressed(), archetype, best);
        if (then != null && forGood(then)) why = then;
        return text(why, closest, rows, type, conditions, world, names);
    }

    /** The row would change no type: the conditions that hold the type, so that without them it would change; else that it changes nothing. */
    private static String noChange(String type, Set<String> conditions, ProjectRow row, Survey.World world, Names names) {
        if (changes(type, Collections.<String>emptySet(), row, world)) {
            Set<String> free = new HashSet<>();
            List<String> hold = new ArrayList<>();
            for (String c : new TreeSet<>(conditions)) {
                free.add(c);
                if (changes(type, free, row, world)) continue;
                free.remove(c);
                hold.add(names.condition(c));
            }
            if (!hold.isEmpty()) return "Not with " + PlanSteps.names(hold);
        }
        return "Changes nothing here";
    }

    private static boolean changes(String type, Set<String> conditions, ProjectRow row, Survey.World world) {
        return !Survey.after(type, conditions, row, world).type.equals(type);
    }

    /** It lacks something an earlier step could bring: the level it raises, or a condition it needs. */
    private static boolean wanted(ProjectRow r, ProjectRow.Misfit m) {
        return m.kind == ProjectRow.Misfit.Kind.CONDITION_GONE ? ProjectRow.raises(r.condition, r.adds)
                : m.kind == ProjectRow.Misfit.Kind.NEEDS_GONE && !TypeLadder.HABITABLE.equals(m.what);
    }

    /** What it wants does not help on this planet. */
    private static boolean forGood(ProjectRow.Misfit m) {
        return m.kind == ProjectRow.Misfit.Kind.ADDS_PRESENT || m.kind == ProjectRow.Misfit.Kind.TYPE || m.kind == ProjectRow.Misfit.Kind.NEEDS_GONE
                || m.kind == ProjectRow.Misfit.Kind.FARMLAND_BEST && m.what.isEmpty();
    }

    private static String text(ProjectRow.Misfit m, ProjectRow row, List<? extends ProjectRow> rows, String type, Set<String> conditions, Survey.World world, Names names) {
        switch (m.kind) {
            case ADDS_PRESENT:
                return m.what.equals(Support.NO_AIR) ? "It has no atmosphere" : "It has " + names.condition(m.what) + " already";
            case NEEDS_GONE:
                return TypeLadder.HABITABLE.equals(m.what) ? "Needs a habitable planet first" : "Needs " + names.condition(m.what) + " first";
            case TYPE:
                Set<String> types = new HashSet<>();
                for (ProjectRow r : rows) types.addAll(r.types);
                String only = types.size() == 1 ? world.ladder().typeOf(types.iterator().next(), world.env()) : null;
                return only != null ? "Needs " + planet(only, names) + " first" : m.what.isEmpty() ? "Not on this kind of planet" : "Not on " + planet(type, names);
            case FARMLAND_BEST:
                return m.what.isEmpty() ? "Not on " + planet(type, names) : mildClimateHelps(row, type, conditions, world) ? "Needs " + names.condition(TypeLadder.MILD_CLIMATE) + " for better farmland"
                        : names.type(type) + " has no better farmland";
            case BLOCKED:
                return m.what.equals(Support.NO_AIR) ? "Needs an atmosphere first" : "Not with " + names.condition(m.what);
            default:
                return wanted(row, m) && !conditions.contains(m.what) ? "Needs " + names.condition(m.what) + " first" : gone(rows, conditions, names);
        }
    }

    /** The type can have the farmland the row adds, but only with the mild climate it lacks. */
    private static boolean mildClimateHelps(ProjectRow row, String type, Set<String> conditions, Survey.World world) {
        return !conditions.contains(TypeLadder.MILD_CLIMATE) && Farmland.ofCondition(row.adds).compareTo(Farmland.top(world.farmlandBest(type), true)) <= 0;
    }

    /** Nothing here for any of the rows to work on. */
    private static String gone(List<? extends ProjectRow> rows, Set<String> conditions, Names names) {
        Set<String> all = new LinkedHashSet<>();
        for (ProjectRow r : rows) {
            if (conditions.contains(r.condition)) return names.condition(r.condition) + " is suppressed here";
            if (r.condition.equals(Support.NO_AIR)) return "It has an atmosphere";
            if (ADJECTIVES.contains(r.condition)) return "The planet is not " + names.condition(r.condition);
            all.add(names.condition(r.condition));
        }
        String tail = tail(all);
        return "No " + (tail.isEmpty() ? String.join(" or ", all) : tail) + " here";
    }

    /** "a Water planet", "an Arid planet". */
    private static String planet(String type, Names names) {
        String n = names.type(type);
        return ("AEIOU".indexOf(Character.toUpperCase(n.charAt(0))) >= 0 ? "an " : "a ") + n + " planet";
    }
}
