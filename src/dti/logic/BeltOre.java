package dti.logic;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/** The deposits a mining station gets from its asteroid belt, by the number of rocks: the rows of belt_ore.csv. */
public final class BeltOre {
    /** From this many rocks on: the two condition ids. */
    public static final class Step {
        public final String ore, rareOre;

        Step(String ore, String rareOre) {
            this.ore = ore;
            this.rareOre = rareOre;
        }
    }

    private final TreeMap<Integer, Step> steps = new TreeMap<>();

    /** A row with a bad number or an unknown condition is skipped and goes to bad. */
    public static BeltOre fromRows(List<Map<String, String>> rows, Predicate<String> isCondition, BiConsumer<Map<String, String>, RuntimeException> bad) {
        BeltOre out = new BeltOre();
        for (Map<String, String> r : rows) {
            try {
                int rocks = Integer.parseInt(r.get("rocks"));
                Step s = new Step(r.get("ore"), r.get("rareOre"));
                for (String c : new String[]{s.ore, s.rareOre}) if (!isCondition.test(c)) throw new IllegalArgumentException("unknown condition '" + c + "'");
                out.steps.put(rocks, s);
            } catch (RuntimeException e) {
                bad.accept(r, e);
            }
        }
        return out;
    }

    /** The step of a belt with this many rocks: the highest one it reaches, or the lowest there is; null with no rows. */
    public Step of(int rocks) {
        if (steps.isEmpty()) return null;
        Map.Entry<Integer, Step> e = steps.floorEntry(rocks);
        return (e == null ? steps.firstEntry() : e).getValue();
    }

    /** The level in a condition id, as the player reads it: "ore_abundant" and "rare_ore_abundant" are both "abundant". */
    public static String level(String condition) {
        return condition.substring(condition.lastIndexOf('_') + 1);
    }
}
