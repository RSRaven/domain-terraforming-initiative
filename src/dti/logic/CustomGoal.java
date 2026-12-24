package dti.logic;

import java.util.*;
import java.util.function.Predicate;

/**
 * The choices of the Custom goal: a level for each family (farmland, marine life, organics), the planet's conditions
 * a structure can remove, and the conditions a structure adds from nothing. A family with no choice is free. Each is a set of conditions the planet must
 * have and a set it must not have, as {@link Survey#reach} takes them.
 */
public final class CustomGoal {
    private CustomGoal() {}

    public static final String FARMLAND = "farmland", MARINE = "marine", ORGANICS = "organics";

    /** The families, in the order of their rows. */
    public static final List<String> FAMILIES = Collections.unmodifiableList(Arrays.asList(FARMLAND, MARINE, ORGANICS));

    /** The levels of a family, lowest first; empty for an unknown one. */
    public static List<String> levels(String family) {
        if (MARINE.equals(family)) return FoodBuildings.MARINE;
        if (ORGANICS.equals(family)) return ProjectRow.ORGANICS;
        if (!FARMLAND.equals(family)) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        for (Farmland f : Farmland.values()) if (f != Farmland.NONE) out.add(f.condition());
        return out;
    }

    /** A level of a family. */
    public static boolean level(String condition) {
        for (String f : FAMILIES) if (levels(f).contains(condition)) return true;
        return false;
    }

    /** The planet's conditions that a row removes (its condition or its removes), in the planet's order: no family level, no marker. */
    public static Set<String> removable(Collection<? extends ProjectRow> rows, Collection<String> planet, Predicate<String> marker) {
        Set<String> worked = new HashSet<>();
        for (ProjectRow r : rows) {
            worked.add(r.condition);
            worked.addAll(r.removes);
        }
        Set<String> out = new LinkedHashSet<>();
        for (String c : planet) if (worked.contains(c) && !level(c) && !marker.test(c)) out.add(c);
        return out;
    }

    /** What a row adds from nothing (no condition of its own) that the planet does not have, in the rows' order: no family level, no marker. */
    public static Set<String> addable(Collection<? extends ProjectRow> rows, Collection<String> planet, Predicate<String> marker) {
        Set<String> out = new LinkedHashSet<>();
        for (ProjectRow r : rows) {
            String c = r.adds;
            if (r.condition.isEmpty() && !c.isEmpty() && !planet.contains(c) && !level(c) && !marker.test(c)) out.add(c);
        }
        return out;
    }

    /** The planet has the condition after the plan: chosen, or with no choice about it, it is there at the end of the plan shown. */
    public static boolean has(String condition, Collection<String> end, Set<String> have, Set<String> without) {
        return have.contains(condition) || !without.contains(condition) && end.contains(condition);
    }

    /**
     * A click on a level, "family:level". One that is not selected: the planet must have it and none of the other levels,
     * and for a food family none of the other one (land has no marine life, a sea no farmland). A selected one: the planet
     * must have none of the family when it has this level now, else the family is free again. An added condition that needs
     * a level the choice takes away is no longer chosen. The planet's own level after another choice: the family is free again.
     *
     * @param now the planet's conditions
     * @param end the ones after the plan shown
     */
    public static void click(String value, Collection<String> now, Collection<String> end, Collection<? extends ProjectRow> rows, Set<String> have, Set<String> without) {
        int at = value.indexOf(':');
        String family = value.substring(0, at), level = value.substring(at + 1);
        if (!levels(family).contains(level)) return;
        boolean on = !has(level, end, have, without), chosen = have.contains(level);
        // Back to the planet's own level from another choice: no choice is needed.
        boolean back = on && now.contains(level) && without.contains(level);
        // A chosen food level made the other food family "none": both are free again.
        if (on || chosen) free(family, have, without);
        if (on && !back) choose(family, level, have, without);
        else if (!on && now.contains(level)) without.addAll(levels(family));
        // An added condition stays only when no level it needs is taken away.
        Set<String> gone = new HashSet<>(without);
        if (!on) gone.add(level);
        if (back && !ORGANICS.equals(family)) gone.addAll(levels(FARMLAND.equals(family) ? MARINE : FARMLAND));
        have.removeIf(c -> !Collections.disjoint(needs(rows, c), gone));
    }

    /**
     * A click on a condition a structure adds: chosen, or free again when the plan shown has it at its end. A level choice
     * that is not the one it needs is dropped: the search finds the way to that level.
     */
    public static void add(String condition, Collection<String> end, Collection<? extends ProjectRow> rows, Set<String> have, Set<String> without) {
        boolean on = !has(condition, end, have, without);
        have.remove(condition);
        without.remove(condition);
        if (!on) return;
        have.add(condition);
        Set<String> needs = needs(rows, condition);
        for (String family : FAMILIES) for (String l : levels(family)) if (needs.contains(l) && !have.contains(l)) free(family, have, without);
    }

    /** A click on a condition of the planet that a structure removes: the planet must not have it, or free again when the plan shown removes it. */
    public static void remove(String condition, Collection<String> end, Set<String> have, Set<String> without) {
        boolean stays = has(condition, end, have, without);
        have.remove(condition);
        without.remove(condition);
        if (stays) without.add(condition);
    }

    /** What the rows that add the condition from nothing need the planet to have. */
    private static Set<String> needs(Collection<? extends ProjectRow> rows, String condition) {
        Set<String> out = new HashSet<>();
        for (ProjectRow r : rows) if (r.condition.isEmpty() && r.adds.equals(condition)) out.addAll(r.needs);
        return out;
    }

    /** No choice in the family; for a food family, in both. */
    private static void free(String family, Set<String> have, Set<String> without) {
        for (String f : ORGANICS.equals(family) ? Collections.singletonList(ORGANICS) : Arrays.asList(FARMLAND, MARINE)) {
            have.removeAll(levels(f));
            without.removeAll(levels(f));
        }
    }

    private static void choose(String family, String level, Set<String> have, Set<String> without) {
        have.add(level);
        for (String l : levels(family)) if (!l.equals(level)) without.add(l);
        if (!ORGANICS.equals(family)) without.addAll(levels(FARMLAND.equals(family) ? MARINE : FARMLAND));
    }

    /**
     * The choices a plan makes, from the conditions now and at its end: the level of each family that it changes, the
     * removable conditions gone at the end, the addable ones there at the end. What the plan leaves as it is, is free.
     */
    public static void reached(Collection<String> now, Collection<String> end, Set<String> removable, Set<String> addable, Set<String> have, Set<String> without) {
        have.clear();
        without.clear();
        for (String family : FAMILIES) {
            String was = null, level = null;
            for (String l : levels(family)) {
                if (now.contains(l)) was = l;
                if (end.contains(l)) level = l;
            }
            if (Objects.equals(was, level)) continue;
            if (level == null) without.addAll(levels(family));
            else choose(family, level, have, without);
        }
        for (String r : removable) if (!end.contains(r)) without.add(r);
        for (String a : addable) if (end.contains(a)) have.add(a);
    }
}
