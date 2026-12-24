package dti.logic;

import java.util.*;
import java.util.function.ToIntFunction;

/**
 * The best plans for a planet, one for each goal of the DTI Planner: the lowest hazard (with the same hazard, the type
 * with the best farmland), each planet type it can reach (the fewest steps, then the lowest hazard), the most farmland
 * ({@link #farm}) and the most marine life ({@link #ocean}), each with the most food, then the fewest steps, then the
 * lowest hazard. Each step is a projects.csv row that the menu would offer, then the type ladder, and it lowers the
 * hazard, changes the type or raises one of the two food scores. A search by breadth, so the first plan that reaches a
 * state has the fewest steps. The Custom goal's search ({@link #reach}) also takes a step that only adds a chosen
 * condition or removes one, or raises a level toward a chosen one.
 */
public final class Survey {
    public static final int MAX_STEPS = 12;
    /** A guard for modded data: the search stops here and keeps the best plan it found. */
    static final int MAX_STATES = 4000;

    private Survey() {}

    /** What the search asks the game. */
    public interface World {
        /** The rows the menu offers on a planet of this type with these conditions: at most one per structure. */
        List<? extends ProjectRow> offered(String type, Set<String> conditions);

        TypeLadder ladder();

        TypeLadder.Env env();

        /** Vanilla gives "habitable" to a planet of this type that has none of the {@link #habitableBlockers}. */
        boolean habitable(String type);

        /** The conditions vanilla never gives with "habitable". */
        Set<String> habitableBlockers();

        /** The condition's hazard, for example 0.5 for +50%. */
        float hazard(String condition);

        /** The best farmland of the type (planet_types.csv): with the same hazard, the type with the better farmland wins. */
        Farmland farmlandBest(String type);

        /** The conditions something else suppresses: no row works on them. */
        Set<String> suppressed();

        /** Every row of the structure, offered or not; empty for a structure the data does not have. */
        List<? extends ProjectRow> rows(String structure);
    }

    /** One step: the row, and the planet type after it. */
    public static final class Step {
        public final ProjectRow row;
        public final String type;
        /** False: in the player's list the menu would not offer this structure at its place ({@link #replay}). */
        public final boolean fits;
        /** The planet's conditions after the step; null in a step made without them. */
        public final Set<String> conditions;

        Step(ProjectRow row, String type) {
            this(row, type, true);
        }

        Step(ProjectRow row, String type, boolean fits) {
            this(row, type, fits, null);
        }

        Step(ProjectRow row, String type, boolean fits, Set<String> conditions) {
            this.row = row;
            this.type = type;
            this.fits = fits;
            this.conditions = conditions;
        }
    }

    public static final class Plan {
        public final String type;
        public final Set<String> conditions;
        public final List<Step> steps;
        /** 1 for 100%. */
        public final float hazard;

        Plan(String type, Set<String> conditions, List<Step> steps, float hazard) {
            this.type = type;
            this.conditions = conditions;
            this.steps = steps;
            this.hazard = hazard;
        }

        /** The structure of each step, in order: the player's list for this plan. */
        public List<String> structures() {
            List<String> out = new ArrayList<>();
            for (Step st : steps) out.add(st.row.structure);
            return out;
        }
    }

    /** The hazard of a planet with these conditions: 100% plus each condition's own. */
    public static float hazard(Set<String> conditions, World world) {
        float h = 1f;
        for (String c : conditions) h += world.hazard(c);
        return h;
    }

    /** The best plan for each goal. */
    public static final class Result {
        /** The lowest hazard; no steps when nothing lowers it. From {@link #reach}: the plan there, or null when none was found. */
        public final Plan lowest;
        /** The most farmland ({@link Survey#farm}), or null when no step adds any. */
        public final Plan farm;
        /** The most marine life on a water world ({@link Survey#ocean}), or null when no step adds any. */
        public final Plan ocean;
        /** For each planet type the search reaches, other than the start type: the plan there. */
        public final Map<String, Plan> byType;
        /** The search stopped at {@link #MAX_STATES}: a goal it did not reach may still be reachable in {@link #MAX_STEPS} steps. */
        public final boolean capped;

        Result(Plan lowest, Plan farm, Plan ocean, Map<String, Plan> byType, boolean capped) {
            this.lowest = lowest;
            this.farm = farm;
            this.ocean = ocean;
            this.byType = byType;
            this.capped = capped;
        }
    }

    /** The farmland of a planet: none 0, poor 1 ... bountiful 4; 0 on a water world. */
    public static int farm(Set<String> conditions) {
        return conditions.contains(WATER) ? 0 : Farmland.present(conditions).ordinal();
    }

    /** The marine life of a water world: none 1, sparse 2, thriving 3, abundant 4; 0 off water. */
    public static int ocean(Set<String> conditions) {
        if (!conditions.contains(WATER)) return 0;
        int marine = 0;
        for (String c : conditions) marine = Math.max(marine, FoodBuildings.marineFood(c));
        return 1 + marine;
    }

    /** Vanilla's water world condition. */
    public static final String WATER = "water_surface";

    /** The plan to the lowest hazard, with the fewest steps; no steps when nothing lowers it. */
    public static Plan best(String type, Set<String> conditions, World world) {
        return explore(type, conditions, world).lowest;
    }

    /** One search for every goal. */
    public static Result explore(String type, Set<String> conditions, World world) {
        Plan start = new Plan(type, new LinkedHashSet<>(conditions), Collections.<Step>emptyList(), hazard(conditions, world));
        Plan best = start, farm = null, ocean = null;
        Map<String, Plan> byType = new LinkedHashMap<>();
        Deque<Plan> queue = new ArrayDeque<>();
        queue.add(start);
        Set<String> seen = new HashSet<>();
        seen.add(key(type, conditions));
        while (!queue.isEmpty() && seen.size() < MAX_STATES) {
            Plan p = queue.poll();
            if (p.steps.size() >= MAX_STEPS) continue;
            for (ProjectRow row : world.offered(p.type, p.conditions)) {
                Plan next = step(p, row, world);
                if (next == null) continue;
                Set<String> cs = next.conditions;
                float h = next.hazard;
                List<Step> steps = next.steps;
                // Only a step that lowers the hazard, changes the type or adds food: the extractors stay out.
                if (!improves(p, next)) continue;
                if (!seen.add(key(next.type, cs))) continue;
                if (better(next, best, world)) best = next;
                if (moreFood(next, farm == null ? start : farm, Survey::farm)) farm = next;
                if (moreFood(next, ocean == null ? start : ocean, Survey::ocean)) ocean = next;
                Plan t = byType.get(next.type);
                // The fewest steps come first; with as many steps, the lower hazard.
                if (!next.type.equals(type) && (t == null || t.steps.size() == steps.size() && h < t.hazard - 1e-4f)) byType.put(next.type, next);
                queue.add(next);
            }
        }
        // The queue is left only when the states ran out.
        return new Result(best, farm, ocean, byType, !queue.isEmpty());
    }

    /**
     * The plan beats a food goal's plan so far (or the start): more food by the score; with as much, as many steps and a
     * lower hazard. By breadth, a later plan never has fewer steps, and the start's food is no plan.
     */
    private static boolean moreFood(Plan next, Plan sofar, ToIntFunction<Set<String>> food) {
        int f = food.applyAsInt(next.conditions), was = food.applyAsInt(sofar.conditions);
        if (f != was) return f > was;
        return sofar.steps.size() == next.steps.size() && next.hazard < sofar.hazard - 1e-4f;
    }

    /** The step lowers the hazard, changes the type or raises the farmland or the marine life. */
    private static boolean improves(Plan p, Plan next) {
        return !next.type.equals(p.type) || next.hazard < p.hazard - 1e-4f || farm(next.conditions) > farm(p.conditions)
                || ocean(next.conditions) > ocean(p.conditions);
    }

    /** A level ({@link ProjectRow#LEVELS}) goes up and stays at or below the level of it that have holds. */
    private static boolean towards(Set<String> from, Set<String> to, Set<String> have) {
        for (List<String> levels : ProjectRow.LEVELS.values()) {
            int goal = ProjectRow.rank(levels, have), was = ProjectRow.rank(levels, from), now = ProjectRow.rank(levels, to);
            if (now > was && now <= goal) return true;
        }
        return false;
    }

    /** One of the conditions is in to and not in from. */
    private static boolean gains(Set<String> from, Set<String> to, Set<String> ids) {
        for (String c : ids) if (to.contains(c) && !from.contains(c)) return true;
        return false;
    }

    /**
     * The fewest steps to a planet with every condition of have and none of without ({@link Overview#fits}), with as many
     * steps the lowest hazard: the plan in {@link Result#lowest}, no steps when the planet fits now, null when none is
     * found in {@link #MAX_STEPS} steps.
     * It takes the steps {@link #explore} takes, a step that adds a condition of have or removes one of without (an
     * extractor), and a step that raises a level toward one of have (no organics to Trace, on the way to Abundant).
     */
    public static Result reach(String type, Set<String> conditions, Set<String> have, Set<String> without, World world) {
        Plan start = new Plan(type, new LinkedHashSet<>(conditions), Collections.<Step>emptyList(), hazard(conditions, world));
        if (Overview.fits(start.conditions, have, without)) return new Result(start, null, null, Collections.<String, Plan>emptyMap(), false);
        Deque<Plan> queue = new ArrayDeque<>();
        queue.add(start);
        Set<String> seen = new HashSet<>();
        seen.add(key(type, conditions));
        Plan found = null;
        while (!queue.isEmpty() && seen.size() < MAX_STATES) {
            Plan p = queue.poll();
            // By breadth: the first state that fits has the fewest steps, so only the rest of its level is searched.
            if (found != null && p.steps.size() >= found.steps.size()) break;
            if (p.steps.size() >= MAX_STEPS) continue;
            for (ProjectRow row : world.offered(p.type, p.conditions)) {
                Plan next = step(p, row, world);
                if (next == null) continue;
                // Another step only when it adds a condition of have or removes one of without: with the extractors' many
                // levels, the states would run out.
                if (!improves(p, next) && !gains(p.conditions, next.conditions, have) && !gains(next.conditions, p.conditions, without)
                        && !towards(p.conditions, next.conditions, have)) continue;
                if (!seen.add(key(next.type, next.conditions))) continue;
                if (Overview.fits(next.conditions, have, without)) {
                    // With as many steps, the lower hazard.
                    if (found == null || next.hazard < found.hazard - 1e-4f) found = next;
                } else if (found == null) queue.add(next);
            }
        }
        if (found != null) return new Result(found, null, null, Collections.<String, Plan>emptyMap(), false);
        return new Result(null, null, null, Collections.<String, Plan>emptyMap(), !queue.isEmpty());
    }

    /** The plan with the row as its next step, or null for a marker row that changes no type. */
    private static Plan step(Plan p, ProjectRow row, World world) {
        TypeLadder.Result r = after(p.type, p.conditions, row, world);
        // The menu offers a marker row only when it changes the type.
        if (!row.adds.isEmpty() && world.ladder().marker(row.adds) && r.type.equals(p.type)) return null;
        List<Step> steps = new ArrayList<>(p.steps);
        steps.add(new Step(row, r.type, true, r.conditions));
        return new Plan(r.type, r.conditions, steps, hazard(r.conditions, world));
    }

    /**
     * The planet type and conditions after the row ends, in the order of ProjectStructure.finishProject, which keeps
     * its own code: its condition and removes go (not a protected one), its adds come, the ladder changes the type, a
     * new type gets its farmland ({@link TypeLadder#farmlandAfter}), habitable comes back, a marker never stays, and a
     * real atmosphere burns the meteors up.
     */
    public static TypeLadder.Result after(String type, Set<String> before, ProjectRow row, World world) {
        TypeLadder ladder = world.ladder();
        TypeLadder.Env env = world.env();
        Set<String> now = row.after(before);
        TypeLadder.Result r = ladder.change(type, before, now, env);
        // change() gives a set of its own.
        Set<String> cs = r.conditions;
        // Terraform.removeCondition refuses a protected condition: the planet keeps it, the ladder read it as gone.
        for (String c : before) if (!cs.contains(c) && env.protectedCondition.test(c)) cs.add(c);
        if (!r.type.equals(type)) {
            Farmland f = ladder.farmlandAfter(type, now, r, env);
            for (Farmland o : Farmland.values()) if (o != Farmland.NONE && o != f) remove(cs, o.condition(), env);
            if (f != Farmland.NONE) cs.add(f.condition());
        }
        if (TypeLadder.missingHabitable(world.habitable(r.type), cs, world.habitableBlockers())) cs.add(TypeLadder.HABITABLE);
        if (!row.adds.isEmpty() && ladder.marker(row.adds)) remove(cs, row.adds, env);
        if (Support.meteorsBurnUp(cs)) remove(cs, Support.METEORS, env);
        return new TypeLadder.Result(r.type, cs, r.rules, r.capped);
    }

    private static void remove(Set<String> cs, String c, TypeLadder.Env env) {
        if (cs.contains(c) && !env.protectedCondition.test(c)) cs.remove(c);
    }

    /**
     * The player's list of structures played from the planet: each takes the row the menu offers its structure at that
     * place; the first entry of a structure in {@code running} takes its running row. A structure the menu would not
     * offer there stays in its place with {@link Step#fits} false and changes nothing. A structure with no rows is left out.
     */
    public static Plan replay(String type, Set<String> conditions, List<String> structures, Map<String, ? extends ProjectRow> running, World world) {
        Plan p = new Plan(type, new LinkedHashSet<>(conditions), Collections.<Step>emptyList(), hazard(conditions, world));
        Set<String> seen = new HashSet<>();
        for (String s : structures) {
            if (world.rows(s).isEmpty()) continue;
            ProjectRow row = seen.add(s) ? running.get(s) : null;
            p = add(p, s, row, row == null ? world.offered(p.type, p.conditions) : Collections.<ProjectRow>emptyList(), world);
        }
        return p;
    }

    /**
     * The plan with the structure as its next step: the running row when not null, else the structure's row of offered,
     * the menu at the plan's end. A structure not possible there is a step with {@link Step#fits} false. The structure
     * has rows.
     */
    static Plan add(Plan p, String structure, ProjectRow running, List<? extends ProjectRow> offered, World world) {
        ProjectRow row = running;
        if (row == null) for (ProjectRow r : offered) if (r.structure.equals(structure)) row = r;
        Plan next = row == null ? null : step(p, row, world);
        if (next != null) return next;
        List<Step> steps = new ArrayList<>(p.steps);
        steps.add(new Step(world.rows(structure).get(0), p.type, false, p.conditions));
        return new Plan(p.type, p.conditions, steps, p.hazard);
    }

    /** Lower hazard; with the same hazard, a type with better farmland (Terran over Desert). */
    private static boolean better(Plan a, Plan b, World world) {
        if (Math.abs(a.hazard - b.hazard) > 1e-4f) return a.hazard < b.hazard;
        return world.farmlandBest(a.type).compareTo(world.farmlandBest(b.type)) > 0;
    }

    private static String key(String type, Set<String> conditions) {
        return type + new TreeSet<>(conditions);
    }

    /** What a search reads from a planet, as one text: the same text gives the same {@link Result}. */
    public static String input(String type, Set<String> conditions, Set<String> suppressed, boolean realStar) {
        return type + new TreeSet<>(conditions) + new TreeSet<>(suppressed) + realStar;
    }

    /** The most results a {@link Cache} keeps. */
    // ponytail: colonies and known planets share one cap; a sector with more fully surveyed planets than this searches
    // the rest again each time the Intel screen opens. Raise it, or keep the known planets apart, if that happens.
    public static final int CACHED = 1000;

    /** Results by {@link #input}, a reach by its input and its conditions; past {@link #CACHED}, the one used longest ago goes. */
    public static final class Cache extends LinkedHashMap<String, Result> {
        public Cache() {
            super(16, 0.75f, true);
        }

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Result> eldest) {
            return size() > CACHED;
        }
    }
}
