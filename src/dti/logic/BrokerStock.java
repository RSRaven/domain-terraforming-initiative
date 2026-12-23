package dti.logic;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;

/** The stock a broker's world gets at a restock. */
public final class BrokerStock {
    private BrokerStock() {}

    /**
     * The item ids of a new stock at this standing level: the Worn items first, each of a different family, then the
     * Pristine items, each of any family. With fewer families than Worn items, one of each family. The order of
     * {@code families} does not change the result.
     */
    public static List<String> roll(int level, Collection<String> families, Random random) {
        List<String> pool = new ArrayList<>(new TreeSet<>(families));
        List<String> out = new ArrayList<>();
        if (pool.isEmpty()) return out;
        Collections.shuffle(pool, random);
        for (String family : pool.subList(0, Math.min(pool.size(), BrokerRules.worn(level)))) out.add(Items.id(family, false));
        List<String> all = new ArrayList<>(new TreeSet<>(families));
        for (int i = 0; i < BrokerRules.pristine(level); i++) out.add(Items.id(all.get(random.nextInt(all.size())), true));
        return out;
    }
}
