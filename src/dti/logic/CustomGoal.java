package dti.logic;

import java.util.*;
import java.util.function.Predicate;

/**
 * The choices of the Custom goal: an exact level for each family (farmland, marine life, organics), the planet's conditions
 * a structure can remove, and the conditions a structure adds from nothing. Each is a set of conditions the planet must
 * have and a set it must not have, as {@link Survey#reach} takes them.
 */
public final class CustomGoal {
    private CustomGoal() {}

    public static final String FARMLAND = "farmland", MARINE = "marine", ORGANICS = "organics", ANY = "any", NONE = "none";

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

    /** The family's choice: the level the planet must have, {@link #NONE} when it must have none, else {@link #ANY}. */
    public static String chosen(String family, Set<String> have, Set<String> without) {
        List<String> levels = levels(family);
        for (String l : levels) if (have.contains(l)) return l;
        return without.containsAll(levels) ? NONE : ANY;
    }

    /**
     * A click on a family's button, "family:choice": a level, so the planet must have it and none of the other levels,
     * and for a food family none of the other one (land has no marine life, a sea no farmland); {@link #NONE}, none of
     * them; {@link #ANY}, the family is free.
     */
    public static void click(String value, Set<String> have, Set<String> without) {
        int at = value.indexOf(':');
        String family = value.substring(0, at), choice = value.substring(at + 1);
        List<String> levels = levels(family);
        have.removeAll(levels);
        without.removeAll(levels);
        if (NONE.equals(choice)) without.addAll(levels);
        else if (levels.contains(choice)) {
            have.add(choice);
            for (String l : levels) if (!l.equals(choice)) without.add(l);
            if (ORGANICS.equals(family)) return;
            String other = FARMLAND.equals(family) ? MARINE : FARMLAND;
            have.removeAll(levels(other));
            without.addAll(levels(other));
        }
    }

    /**
     * The choices a plan reaches, from the conditions now and at its end: each family's level at the end (none:
     * {@link #NONE}), the removable conditions gone at the end, the addable ones there at the end.
     */
    public static void reached(Collection<String> end, Set<String> removable, Set<String> addable, Set<String> have, Set<String> without) {
        have.clear();
        without.clear();
        for (String family : FAMILIES) {
            String level = NONE;
            for (String l : levels(family)) if (end.contains(l)) level = l;
            if (NONE.equals(level)) without.addAll(levels(family));
        }
        for (String family : FAMILIES) {
            for (String l : levels(family)) if (end.contains(l)) click(family + ":" + l, have, without);
        }
        for (String r : removable) if (!end.contains(r)) without.add(r);
        for (String a : addable) if (end.contains(a)) have.add(a);
    }
}
