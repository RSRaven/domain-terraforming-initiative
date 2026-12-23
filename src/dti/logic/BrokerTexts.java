package dti.logic;

import java.util.HashMap;
import java.util.Map;

/**
 * The player texts of the terraforming brokers (broker_texts.csv: id, text). A {@code {word}} in a text is filled by
 * {@link #text}: {world}, {system}, {broker}, {person}, {HeOrShe}, {heOrShe}, {item}, {price}, {n}, {points} and so on.
 */
public final class BrokerTexts {
    private final Map<String, String> texts;

    public BrokerTexts(Map<String, String> texts) {
        this.texts = new HashMap<>(texts);
    }

    public boolean has(String id) {
        return texts.containsKey(id);
    }

    /**
     * The text with each {@code {key}} filled, from pairs of key and value: {@code text("card_left", "tier", "Worn",
     * "n", "2")}. An unknown id gives the id in brackets, so a missing row shows in the game instead of crashing it.
     */
    public String text(String id, String... keysAndValues) {
        if (keysAndValues.length % 2 != 0) throw new IllegalArgumentException(id + ": a key without a value");
        String t = texts.get(id);
        if (t == null) return "[" + id + "]";
        for (int i = 0; i < keysAndValues.length; i += 2) t = t.replace("{" + keysAndValues[i] + "}", keysAndValues[i + 1]);
        return t;
    }
}
