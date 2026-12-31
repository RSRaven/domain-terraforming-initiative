package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketImmigrationModifier;
import com.fs.starfarer.api.combat.StatBonus;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.econ.impl.BaseIndustry;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.population.PopulationComposition;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import dti.logic.Area;
import dti.logic.HabitatAngles;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Orbital Habitat: a condition of the planet that stays for good. The colony may grow one size more, but never above
 * {@link #LIMIT} by this; it grows faster, and its Orbital Works make more. Three stations circle the planet.
 */
public class OrbitalHabitat extends BaseMarketConditionPlugin implements MarketImmigrationModifier {
    /** The condition (market_conditions.csv), which has the id of the building that brings it. */
    public static final String ID = "dti_orbital_habitat";
    /** Its switch (LunaSettings.csv). */
    static final String ON = "dti_enable_orbital_habitat";
    /** Set in the sector memory while its tech can be researched: the otherReq of its row in aotd_tech_options.csv. */
    static final String TECH_FLAG = "$dti_orbitalHabitatOn";
    /** The biggest size that the habitat makes possible. */
    public static final int LIMIT = 7;
    public static final int GROWTH = 5, SUPPLY = 1;
    /** Orbital Works and AoTD's two upgrades of it. */
    static final List<String> WORKS = Arrays.asList(Industries.ORBITALWORKS, "triheavy", "hegeheavy");
    /** The types of its stations, and their tag (custom_entities.json). */
    static final List<String> STATIONS = Arrays.asList("dti_habitat_ring", "dti_habitat_pods", "dti_habitat_tower");
    static final String TAG = "dti_habitat_station";
    /** From the planet's surface to the middle of a station: inside the orbits of the game's stations and lamps, and of DTI's shades. */
    static final float HEIGHT = 45f;

    /** The game applies it now: the condition is surveyed, and nothing suppresses it. */
    private boolean applied;
    /** Days to the next look at the stations; the first is at once, also after a load. */
    private float lookIn;

    static boolean researchable() {
        return DtiSettings.on(Area.COLONY.setting) && DtiSettings.on(ON);
    }

    /** Dreams of Past, where a Cryosleeper takes a colony to size 7. */
    public static boolean dreamsOfPast() {
        return Global.getSettings().getModManager().isModEnabled("Cryo_but_better");
    }

    @Override
    public void apply(String id) {
        super.apply(id);
        applied = true;
        raiseLimit();
        market.addTransientImmigrationModifier(this);
        // The game applies the industries after the conditions, and each counts this bonus in then.
        for (BaseIndustry i : works()) i.getSupplyBonusFromOther().modifyFlat(id, SUPPLY, condition.getName());
    }

    @Override
    public void unapply(String id) {
        super.unapply(id);
        applied = false;
        limit().unmodifyFlat(id);
        market.removeTransientImmigrationModifier(this);
        for (BaseIndustry i : works()) i.getSupplyBonusFromOther().unmodifyFlat(id);
    }

    private StatBonus limit() {
        return market.getStats().getDynamic().getMod(Stats.MAX_MARKET_SIZE);
    }

    /** One size more while the limit without it is below {@link #LIMIT}. The domes and other mods change the limit at any time. */
    private void raiseLimit() {
        limit().unmodifyFlat(getModId());
        if (Misc.getMaxMarketSize(market) < LIMIT) limit().modifyFlat(getModId(), 1f, condition.getName());
    }

    private List<BaseIndustry> works() {
        List<BaseIndustry> out = new ArrayList<>();
        for (Industry i : market.getIndustries()) if (WORKS.contains(i.getId()) && i instanceof BaseIndustry) out.add((BaseIndustry) i);
        return out;
    }

    @Override
    public void modifyIncoming(MarketAPI market, PopulationComposition incoming) {
        incoming.getWeight().modifyFlat(getModId(), GROWTH, condition.getName());
    }

    @Override
    public void advance(float amount) {
        super.advance(amount);
        if (applied) {
            raiseLimit();
            // A new building, or the upgrade of an old one, came after the conditions were applied.
            for (BaseIndustry i : works()) {
                if (i.getSupplyBonusFromOther().getFlatStatMod(getModId()) != null) continue;
                i.getSupplyBonusFromOther().modifyFlat(getModId(), SUPPLY, condition.getName());
                i.reapply();
            }
        }
        lookIn -= Global.getSector().getClock().convertToDays(amount);
        if (lookIn > 0f) return;
        lookIn = 1f;
        if (market.getPlanetEntity() != null) placeStations(market.getPlanetEntity());
    }

    // ---- the stations; a station takes itself away when the condition is gone (HabitatStation) ----

    /**
     * Exactly one of each kind around this planet, with the planet's own gaps between them: when they are not, all go and
     * three new ones come. In an early 0.6.3 they stood evenly.
     */
    static void placeStations(PlanetAPI planet) {
        LocationAPI location = planet.getContainingLocation();
        // A colony can keep a planet that another mod took away: the stations would go and come again every day.
        if (location == null || !location.getPlanets().contains(planet)) return;
        List<SectorEntityToken> there = new ArrayList<>();
        List<String> types = new ArrayList<>();
        for (SectorEntityToken e : location.getEntitiesWithTag(TAG)) {
            if (e.getOrbitFocus() != planet) continue;
            there.add(e);
            types.add(e.getCustomEntityType());
        }
        float[] angles = HabitatAngles.of(planet.getId());
        if (types.size() == STATIONS.size() && types.containsAll(STATIONS)) {
            float[] now = new float[angles.length];
            for (SectorEntityToken e : there) now[STATIONS.indexOf(e.getCustomEntityType())] = e.getCircularOrbitAngle();
            if (HabitatAngles.fit(now, angles)) return;
        }
        for (SectorEntityToken e : there) location.removeEntity(e);
        float radius = planet.getRadius() + HEIGHT;
        for (int i = 0; i < STATIONS.size(); i++) {
            SectorEntityToken e = location.addCustomEntity(null, null, STATIONS.get(i), Factions.NEUTRAL);
            e.setCircularOrbitPointingDown(planet, angles[i], radius, radius / 10f);
            e.addTag(Tags.NON_CLICKABLE);
            e.addTag(Tags.NO_ENTITY_TOOLTIP);
        }
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
        super.createTooltipAfterDescription(tooltip, expanded);
        // In the Codex there is no colony to ask.
        if (Global.CODEX_TOOLTIP_MODE || !applied || limit().getFlatBonus(getModId()) != null) {
            tooltip.addPara("%s maximum colony size", 10f, Misc.getHighlightColor(), "+1");
        } else {
            tooltip.addPara("No change to the maximum colony size: it is %s or more without the habitat", 10f, Misc.getHighlightColor(), "" + LIMIT);
        }
        tooltip.addPara("%s population growth", 3f, Misc.getHighlightColor(), "+" + GROWTH);
        tooltip.addPara("%s production for Orbital Works", 3f, Misc.getHighlightColor(), "+" + SUPPLY);
        cryosleeper(tooltip);
    }

    /** The warning about AoTD's Cryosleeper, as the condition and the building show it. */
    public static void cryosleeper(TooltipMakerAPI tooltip) {
        if (dreamsOfPast()) tooltip.addPara("A Cryosleeper gives no more size to a colony that is already size %s.", 10f, Misc.getNegativeHighlightColor(), Misc.getHighlightColor(), "" + LIMIT);
    }
}
