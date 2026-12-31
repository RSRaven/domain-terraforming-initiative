package dti.logic;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Random;

/**
 * The planet a Demiurge makes: bare rock whose heat and light follow its place, by the base game's rule for a new system.
 * Where the base game rolls between two levels, this takes the milder one, so the page before and the planet after agree.
 */
public final class NewWorld {
    private NewWorld() {}

    private static final String[] WARM = {"barren", "barren2", "barren3", "barren_castiron", "rocky_metallic"};
    private static final String ICE = "rocky_ice";
    private static final String[] LEVELS = {"sparse", "moderate", "abundant", "rich", "ultrarich"};
    /** The base game's odds for a barren world with tectonic activity (condition_gen_data.csv), by level. */
    private static final int[] ORE = {4, 20, 15, 8, 5}, RARE_ORE = {10, 10, 15, 8, 5};
    private static final int NO_RARE_ORE = 50;

    /** Where the place is counted in orbits from its star, as the base game counts it (Misc.getEstimatedOrbitIndex). */
    public static int orbit(float distance, float starRadius, float planetRadius) {
        // STARTING_RADIUS_STAR_BASE, half of STARTING_RADIUS_STAR_RANGE; BASE_INCR * 1.25, and 400 for the size of the planets.
        float past = distance - starRadius - planetRadius - 1000f;
        int orbit = (int) (past / 1400f);
        return Math.max(0, orbit == 0 ? (int) (past / 1000f) : orbit);
    }

    /** The conditions of a place this many orbits out from a star whose habitable zone starts at that orbit. */
    public static List<String> conditions(int orbit, float habitable) {
        float out = orbit - habitable;
        List<String> c = new ArrayList<>();
        c.add("no_atmosphere");
        c.add("tectonic_activity");
        if (out <= -3) c.add("very_hot");
        else if (out <= -1) c.add("hot");
        else if (out >= 4) c.add("very_cold");
        else if (out >= 2) c.add("cold");
        if (out >= 8) c.add("dark");
        else if (out >= 4) c.add("poor_light");
        return c;
    }

    /** With no star there is no heat and no light. */
    public static List<String> starless() {
        return conditions(8, 0);
    }

    /** The planet type for these conditions; the same seed gives the same one. */
    public static String type(List<String> conditions, long seed) {
        if (conditions.contains("cold") || conditions.contains("very_cold")) return ICE;
        return WARM[new Random(seed).nextInt(WARM.length)];
    }

    /** Ore as the base game rolls it for a barren world; the same seed gives the same ore. The rare ore can be null: none. */
    public static BeltOre.Step randomOre(long seed) {
        Random random = new Random(seed);
        String ore = "ore_" + LEVELS[pick(random, 0, ORE)];
        int rare = pick(random, NO_RARE_ORE, RARE_ORE);
        return new BeltOre.Step(ore, rare < 0 ? null : "rare_ore_" + LEVELS[rare]);
    }

    private static int pick(Random random, int none, int[] weights) {
        int total = none;
        for (int w : weights) total += w;
        int at = random.nextInt(total);
        for (int i = 0; i < weights.length; i++) {
            at -= weights[i];
            if (at < 0) return i;
        }
        return -1;
    }

    /**
     * The ring drawn at this radius is a picture of this belt: it lies in the belt, and no other belt or ring on the same
     * center is as near to it.
     */
    public static boolean ofBelt(float ring, float belt, float width, Collection<Float> others) {
        float off = Math.abs(ring - belt);
        if (off > width / 2f) return false;
        for (float other : others) if (Math.abs(ring - other) <= off) return false;
        return true;
    }
}
