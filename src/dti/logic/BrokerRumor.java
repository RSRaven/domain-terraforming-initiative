package dti.logic;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;

/** The bar rumor that names a broker's world: four versions, one per world, in turn. */
public final class BrokerRumor {
    private BrokerRumor() {}

    public static final int VERSIONS = 4;
    /** The parts of a version's texts: rumor{v}_bar, rumor{v}_option, rumor{v}_talk, rumor{v}_ask, rumor{v}_reply. */
    public static final String BAR = "bar", OPTION = "option", TALK = "talk", ASK = "ask", REPLY = "reply";

    /** The world the next rumor names: one the player has not heard of, at random; null when every world is heard. */
    public static String next(Collection<String> worlds, Collection<String> heard, Random random) {
        List<String> left = new ArrayList<>();
        for (String w : new TreeSet<>(worlds)) if (!heard.contains(w)) left.add(w);
        return left.isEmpty() ? null : left.get(random.nextInt(left.size()));
    }

    /** The version of a rumor, 1 to 4, after {@code given} rumors: 1, 2, 3, 4, then 1 again. */
    public static int version(int given) {
        return Math.floorMod(given, VERSIONS) + 1;
    }

    /** The text id of one part of a version: {@code textId(2, TALK)} is rumor2_talk. */
    public static String textId(int version, String part) {
        return "rumor" + version + "_" + part;
    }
}
