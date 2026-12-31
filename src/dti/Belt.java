package dti;

import com.fs.starfarer.api.campaign.AsteroidAPI;
import com.fs.starfarer.api.campaign.CampaignTerrainAPI;
import com.fs.starfarer.api.campaign.CampaignTerrainPlugin;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.RingBandAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.econ.ResourceDepositsCondition;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.terrain.AsteroidBeltTerrainPlugin;
import com.fs.starfarer.api.impl.campaign.terrain.AsteroidFieldTerrainPlugin;
import com.fs.starfarer.api.impl.campaign.terrain.BaseRingTerrain;
import com.fs.starfarer.api.impl.campaign.terrain.RingSystemTerrainPlugin;
import com.fs.starfarer.api.util.Misc;
import dti.logic.BeltOre;
import dti.logic.NewWorld;

import java.util.ArrayList;
import java.util.List;

/** An asteroid belt or field: its rocks, what a mining station gets there, and the mining station it has. */
public final class Belt {
    private final AsteroidBeltTerrainPlugin terrain;

    private Belt(AsteroidBeltTerrainPlugin terrain) {
        this.terrain = terrain;
    }

    /**
     * The belt or field an asteroid circles, or null for a rock with none. Not from Misc.getAsteroidSource: the game takes
     * that off an asteroid that it keeps in the save.
     */
    public static Belt of(SectorEntityToken asteroid) {
        SectorEntityToken center = asteroid.getOrbitFocus();
        CampaignTerrainPlugin plugin = center instanceof CampaignTerrainAPI ? ((CampaignTerrainAPI) center).getPlugin() : null;
        return plugin instanceof AsteroidBeltTerrainPlugin ? new Belt((AsteroidBeltTerrainPlugin) plugin) : null;
    }

    public static List<Belt> in(LocationAPI location) {
        List<Belt> out = new ArrayList<>();
        for (CampaignTerrainAPI t : location.getTerrainCopy()) {
            if (t.getPlugin() instanceof AsteroidBeltTerrainPlugin) out.add(new Belt((AsteroidBeltTerrainPlugin) t.getPlugin()));
        }
        return out;
    }

    /** The terrain's entity: its rocks orbit it. */
    public SectorEntityToken entity() {
        return terrain.getEntity();
    }

    public boolean field() {
        return terrain instanceof AsteroidFieldTerrainPlugin;
    }

    /** What the belt circles: a star, a planet or the middle of two stars. The same for a field; null for one that stands still. */
    SectorEntityToken center() {
        return entity().getOrbitFocus();
    }

    /** The radius of the middle of a belt; not for a field. */
    float middle() {
        return terrain.params.middleRadius;
    }

    /** As the player reads it. */
    public String kind() {
        return field() ? "asteroid field" : "asteroid belt";
    }

    /**
     * How many rocks it has: the asteroids there. The terrain's own number goes down each time the game keeps one of its
     * asteroids in the save, and it is all there is before the asteroids are made; so the larger of the two.
     */
    public int rocks() {
        int planned = field() ? ((AsteroidFieldTerrainPlugin) terrain).params.numAsteroids : terrain.params.numAsteroids, there = 0;
        for (SectorEntityToken a : entity().getContainingLocation().getAsteroids()) if (a.getOrbitFocus() == entity()) there++;
        return Math.max(planned, there);
    }

    /**
     * Takes a rock out of the belt, which stays as rich as it was: the terrain makes all its rocks anew on the next load, and
     * its number goes back up for a rock that the game kept in the save.
     */
    void remove(SectorEntityToken asteroid) {
        if (Misc.getAsteroidSource(asteroid) == null) {
            if (field()) ((AsteroidFieldTerrainPlugin) terrain).params.numAsteroids++;
            else terrain.params.numAsteroids++;
        }
        entity().getContainingLocation().removeEntity(asteroid);
    }

    /** The deposits of a mining station here; null when belt_ore.csv has no good row. */
    public BeltOre.Step ore() {
        return DtiData.beltOre().of(rocks());
    }

    /**
     * The live mining station of this belt, whoever built it, or null: a station colony with ore or transplutonic ore. A lost
     * station has none.
     */
    public SectorEntityToken station() {
        List<SectorEntityToken> all = stations();
        return all.isEmpty() ? null : all.get(0);
    }

    /** All its live mining stations: other mods can put more than one in a belt. */
    public List<SectorEntityToken> stations() {
        List<SectorEntityToken> out = new ArrayList<>();
        for (SectorEntityToken e : entity().getContainingLocation().getEntitiesWithTag(Tags.STATION)) {
            if (mines(e.getMarket()) && holds(e)) out.add(e);
        }
        return out;
    }

    /**
     * Takes the whole belt away: its terrain, its rocks and the rings drawn in it; its mining stations lose their ore, also
     * the lost ones that can come back. What circled a field circles the new world from now on.
     */
    void vanish(PlanetAPI world) {
        LocationAPI location = entity().getContainingLocation();
        for (SectorEntityToken e : location.getEntitiesWithTag(Tags.STATION)) if (holds(e)) Stations.loseOre(e);
        List<Float> others = new ArrayList<>();
        for (CampaignTerrainAPI t : location.getTerrainCopy()) {
            if (!(t.getPlugin() instanceof RingSystemTerrainPlugin || t.getPlugin() instanceof AsteroidBeltTerrainPlugin) || t.getPlugin() == terrain || t.getPlugin() instanceof AsteroidFieldTerrainPlugin) continue;
            BaseRingTerrain.RingParams ring = ((BaseRingTerrain) t.getPlugin()).getRingParams();
            if (ring != null && t.getOrbitFocus() == center()) others.add(ring.middleRadius);
        }
        for (SectorEntityToken a : new ArrayList<>(location.getAsteroids())) if (a.getOrbitFocus() == entity()) location.removeEntity(a);
        for (SectorEntityToken e : new ArrayList<>(location.getAllEntities())) {
            if (e instanceof RingBandAPI) {
                RingBandAPI ring = (RingBandAPI) e;
                if (ring.getFocus() == entity() || !field() && ring.getFocus() == center() && NewWorld.ofBelt(ring.getMiddleRadius(), middle(), terrain.params.bandWidthInEngine, others)) location.removeEntity(e);
            } else if (e.getOrbitFocus() == entity() && !(e instanceof AsteroidAPI)) {
                SectorEntityToken focus = field() || center() == null ? world : center();
                float apart = Misc.getDistance(focus, e);
                if (focus == world) apart = Math.max(apart, world.getRadius() + e.getRadius() + Demiurge.GAP);
                e.setCircularOrbitPointingDown(focus, Misc.getAngleInDegreesStrict(focus.getLocation(), e.getLocation()), apart, e.getCircularOrbitPeriod());
            }
        }
        location.removeEntity(entity());
    }

    /**
     * DTI founded the station for this belt, or another station stands in it: its middle, so that it does not also take a
     * belt next to it. A field gets a new size on every load, up to its largest.
     */
    boolean holds(SectorEntityToken station) {
        MemoryAPI memory = station.getMemoryWithoutUpdate();
        if (memory.contains(Stations.BELT)) return entity().getId().equals(memory.getString(Stations.BELT));
        if (field()) return Misc.getDistance(entity(), station) <= ((AsteroidFieldTerrainPlugin) terrain).params.maxRadius;
        return terrain.containsPoint(station.getLocation(), 0);
    }

    private static boolean mines(MarketAPI market) {
        if (market == null || market.getPlanetEntity() != null || market.isPlanetConditionMarketOnly()) return false;
        List<String> conditions = new ArrayList<>();
        for (MarketConditionAPI c : market.getConditions()) conditions.add(c.getId());
        return hasOre(conditions);
    }

    static boolean hasOre(List<String> conditions) {
        for (String c : conditions) if (isOre(c)) return true;
        return false;
    }

    /** Ore or transplutonic ore: what a belt gives. */
    static boolean isOre(String condition) {
        String good = ResourceDepositsCondition.COMMODITY.get(condition);
        return Commodities.ORE.equals(good) || Commodities.RARE_ORE.equals(good);
    }
}
