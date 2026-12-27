package dti.logic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/** What a station costs: credits, and goods from the fleet's cargo. */
public final class StationPrice {
    public final int credits;
    /** Commodity id to units. */
    public final Map<String, Integer> goods;

    /** A new mining station. */
    public static final StationPrice MINING = new StationPrice(750000, Cells.goods("crew:1000,metals:1000,heavy_machinery:300,rare_metals:250"));
    /** An old station brought back: half. */
    public static final StationPrice OLD = MINING.half();

    private StationPrice(int credits, Map<String, Integer> goods) {
        this.credits = credits;
        this.goods = Collections.unmodifiableMap(goods);
    }

    private StationPrice half() {
        Map<String, Integer> half = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> g : goods.entrySet()) half.put(g.getKey(), g.getValue() / 2);
        return new StationPrice(credits / 2, half);
    }

    /** What the fleet has too little of: "credits", or the id of a good. */
    public List<String> missing(float fleetCredits, ToDoubleFunction<String> fleetGoods) {
        List<String> out = new ArrayList<>();
        if (fleetCredits < credits) out.add("credits");
        for (Map.Entry<String, Integer> g : goods.entrySet()) if (fleetGoods.applyAsDouble(g.getKey()) < g.getValue()) out.add(g.getKey());
        return out;
    }
}
