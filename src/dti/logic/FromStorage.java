package dti.logic;

import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

/** What DTI takes from a colony's storage for an empty slot: the best AI core, the best item of a family. */
public final class FromStorage {
    private FromStorage() {}

    /** Vanilla's AI core commodity ids, the best first; other cores are never taken. */
    public static final List<String> CORES = Arrays.asList("alpha_core", "beta_core", "gamma_core");

    /** The best core the storage holds (has: it holds at least one), or null. */
    public static String core(Predicate<String> has) {
        for (String c : CORES) if (has.test(c)) return c;
        return null;
    }

    /** The best item of the family the storage holds, Pristine before Worn, or null; a blank family has none. */
    public static String item(String family, Predicate<String> has) {
        if (family == null || family.isEmpty()) return null;
        for (boolean pristine : new boolean[]{true, false}) {
            if (has.test(Items.id(family, pristine))) return Items.id(family, pristine);
        }
        return null;
    }
}
