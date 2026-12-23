package dti.logic;

import java.util.Arrays;
import java.util.List;
import java.util.function.BiPredicate;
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

    /** One item to take: its id, and the data of the copy (the broker's mark, or null for an unmarked copy). */
    public static final class Pick {
        public final String id, data;

        Pick(String id, String data) {
            this.id = id;
            this.data = data;
        }
    }

    /**
     * The best item of the family, as {@link #item(String, Predicate)}, where a marked and an unmarked copy both count
     * (has: the storage holds at least one copy with this id and data); of that item, a marked copy before an unmarked
     * one, as a marked copy gives no points when sold. Null when the storage holds none.
     */
    public static Pick itemCopy(String family, BiPredicate<String, String> has) {
        String id = item(family, i -> has.test(i, BrokerRules.MARK) || has.test(i, null));
        if (id == null) return null;
        return new Pick(id, has.test(id, BrokerRules.MARK) ? BrokerRules.MARK : null);
    }
}
