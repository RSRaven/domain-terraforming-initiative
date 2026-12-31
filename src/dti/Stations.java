package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.api.impl.campaign.econ.ResourceDepositsCondition;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.impl.campaign.ids.Submarkets;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.submarkets.StoragePlugin;
import com.fs.starfarer.api.util.Misc;
import dti.logic.Area;
import dti.logic.BeltOre;
import dti.logic.Cells;
import dti.logic.StationPrice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** The stations of Colony Development: mining stations in asteroid belts, and old stations brought back. */
public final class Stations {
    private Stations() {}

    /** In the memory of a station DTI founded: the id of its belt's terrain, and its deposits (condition ids, by comma). */
    static final String BELT = "$dti_belt", DEPOSITS = "$dti_deposits";
    /** The AoTD tech of both kinds of stations; the techs of the hypershunt and the Orbital Habitat need it. */
    static final String TECH = "dti_tech_orbital_construction";
    /** The two switches (LunaSettings.csv). */
    static final String MINING_ON = "dti_enable_mining_stations", OLD_ON = "dti_enable_old_stations";
    /** Set in the sector memory while the tech gives something: the otherReq of its row in aotd_tech_options.csv. */
    static final String TECH_FLAG = "$dti_stationsOn";
    /** Their descriptions (descriptions.csv). */
    static final String MINING_TEXT = "dti_mining_station", OLD_TEXT = "dti_old_station", SPENT_TEXT = "dti_spent_station";
    /** The size of a new station colony. */
    public static final int SIZE = 3;

    /** What Mining makes of this deposit on a colony of this size, as the base game counts it. */
    public static int units(String deposit, int size) {
        return size + ResourceDepositsCondition.BASE_MODIFIER.get(ResourceDepositsCondition.COMMODITY.get(deposit)) + ResourceDepositsCondition.MODIFIER.get(deposit);
    }

    /** Colony Development and this setting are on, and the tech is there. */
    private static boolean on(String setting) {
        return DtiSettings.on(Area.COLONY.setting) && DtiSettings.on(setting) && Unlocks.tech(TECH);
    }

    /** The tech can be researched: one of the two kinds of stations is on, or the hypershunt or the Orbital Habitat, whose techs need this one. */
    static boolean researchable() {
        return DtiSettings.on(Area.COLONY.setting) && (DtiSettings.on(MINING_ON) || DtiSettings.on(OLD_ON) || DtiSettings.on(Hypershunts.ON)
                || DtiSettings.on(OrbitalHabitat.ON));
    }

    /** The belt whose menu this rock opens, or null: mining stations are off or not researched, or the rock has no belt. */
    public static Belt menu(SectorEntityToken asteroid) {
        if (!on(MINING_ON)) return null;
        Belt b = Belt.of(asteroid);
        return b == null || b.ore() == null ? null : b;
    }

    /** Why the belt can have no new station now, or null. */
    public static String blocked(Belt belt) {
        SectorEntityToken station = belt.station();
        if (station != null) return station.getName() + " mines this " + belt.kind() + " already. An " + belt.kind() + " has room for one mining station.";
        return unreachable(belt.entity().getStarSystem());
    }

    static String unreachable(StarSystemAPI system) {
        return system == null || system.getJumpPoints().isEmpty() || system.hasTag(Tags.SYSTEM_ABYSSAL) ? "No trade fleet can reach this system." : null;
    }

    /** What the fleet has too little of for this price: "credits", or the id of a good. */
    public static List<String> missing(StationPrice price) {
        CargoAPI cargo = Global.getSector().getPlayerFleet().getCargo();
        return price.missing(cargo.getCredits().get(), cargo::getCommodityQuantity);
    }

    public static boolean canFound(Belt belt) {
        return blocked(belt) == null && missing(StationPrice.MINING).isEmpty();
    }

    /** Takes the price and founds a mining station with this name in place of this asteroid. Null, and nothing taken, when it cannot. */
    public static SectorEntityToken found(Belt belt, SectorEntityToken asteroid, String name) {
        if (!canFound(belt)) return null;
        pay(StationPrice.MINING);
        StarSystemAPI system = belt.entity().getStarSystem();
        SectorEntityToken station = system.addCustomEntity("dti_mining_station_" + Misc.genUID(), name, "station_mining00", Factions.PLAYER);
        // The rocks of a belt circle its terrain, which stands on the star or the planet in the middle.
        SectorEntityToken center = belt.field() || belt.entity().getOrbitFocus() == null ? belt.entity() : belt.entity().getOrbitFocus();
        float days = asteroid.getCircularOrbitPeriod();
        station.setCircularOrbitPointingDown(center, Misc.getAngleInDegreesStrict(center.getLocation(), asteroid.getLocation()),
                Misc.getDistance(center.getLocation(), asteroid.getLocation()), days > 0 ? days : 100f);
        station.setCustomDescriptionId(MINING_TEXT);
        BeltOre.Step ore = belt.ore();
        station.getMemoryWithoutUpdate().set(BELT, belt.entity().getId());
        station.getMemoryWithoutUpdate().set(DEPOSITS, ore.ore + "," + ore.rareOre);
        colony(station, Arrays.asList(ore.ore, ore.rareOre));
        belt.remove(asteroid);
        return station;
    }

    /**
     * An abandoned station the player can bring back: one with the game's mark for it, that belongs to nobody and is no
     * Nexerelin outpost.
     */
    public static boolean old(SectorEntityToken station) {
        if (!on(OLD_ON)) return false;
        MarketAPI market = station.getMarket();
        return market != null && market.hasCondition(Conditions.ABANDONED_STATION) && station.hasTag(Tags.STATION) && !station.hasTag("nex_playerOutpost")
                && station.getFaction().isNeutralFaction();
    }

    /** The conditions its colony starts with: its own for a station DTI founded, else its row in old_stations.csv. */
    public static List<String> deposits(SectorEntityToken station) {
        String own = station.getMemoryWithoutUpdate().getString(DEPOSITS);
        if (own != null) return Cells.list(own);
        for (Map.Entry<String, List<String>> r : DtiData.oldStations().entrySet()) {
            if (r.getKey().equals(station.getId()) || station.hasTag(r.getKey())) return r.getValue();
        }
        return Collections.emptyList();
    }

    /** Why this old station cannot come back now, or null: its belt has another mining station, or no way in. */
    public static String oldBlocked(SectorEntityToken station) {
        if (Belt.hasOre(deposits(station))) {
            for (Belt b : Belt.in(station.getContainingLocation())) {
                SectorEntityToken other = b.holds(station) ? b.station() : null;
                if (other != null) return other.getName() + " mines the " + b.kind() + " around this station.";
            }
        }
        return unreachable(station.getStarSystem());
    }

    public static boolean canRestore(SectorEntityToken station) {
        return old(station) && oldBlocked(station) == null && missing(StationPrice.OLD).isEmpty();
    }

    /** Takes the price and makes the old station a colony with this name, with what is in its storage. False, and nothing taken, when it cannot. */
    public static boolean restore(SectorEntityToken station, String name) {
        if (!canRestore(station)) return false;
        pay(StationPrice.OLD);
        CargoAPI stored = Misc.getStorageCargo(station.getMarket());
        station.getMemoryWithoutUpdate().unset("$abandonedStation");
        station.setInteractionImage("illustrations", "orbital_construction");
        // Its own text may say that it is abandoned.
        station.setCustomDescriptionId(!station.getMemoryWithoutUpdate().contains(DEPOSITS) ? OLD_TEXT : Belt.hasOre(deposits(station)) ? MINING_TEXT : SPENT_TEXT);
        station.setName(name);
        colony(station, deposits(station));
        if (stored != null) Misc.getStorageCargo(station.getMarket()).addAll(stored, true);
        return true;
    }

    /**
     * The belt of this station is gone, and its ore for good; the station stays what it is. The orbital station of a colony
     * on a planet has the planet's own market: that ore is the planet's, not the belt's.
     */
    static void loseOre(SectorEntityToken station) {
        MarketAPI market = station.getMarket();
        if (market != null && market.getPlanetEntity() == null) {
            List<String> ids = new ArrayList<>();
            for (MarketConditionAPI c : market.getConditions()) ids.add(c.getId());
            for (String id : ids) if (Belt.isOre(id)) Terraform.removeCondition(market, id);
            // A Mantle Bore supplies without its ore until its industry is applied again.
            for (Industry i : market.getIndustries()) i.reapply();
        }
        // A station DTI founded: this is what it would come back with.
        if (!station.getMemoryWithoutUpdate().contains(DEPOSITS)) return;
        List<String> kept = new ArrayList<>();
        for (String d : deposits(station)) if (!Belt.isOre(d)) kept.add(d);
        station.getMemoryWithoutUpdate().set(DEPOSITS, String.join(",", kept));
        station.setCustomDescriptionId(SPENT_TEXT);
    }

    private static void pay(StationPrice price) {
        CargoAPI cargo = Global.getSector().getPlayerFleet().getCargo();
        cargo.getCredits().subtract(price.credits);
        for (Map.Entry<String, Integer> g : price.goods.entrySet()) cargo.removeCommodity(g.getKey(), g.getValue());
    }

    /** The name the player is offered for an old station: its own, without the word that says nobody lives there. */
    public static String oldName(SectorEntityToken station) {
        return station.getName().replaceFirst("^Abandoned ", "");
    }

    /** The name the player is offered for a new station: "Corvus Mining Station", then "Corvus Mining Station II" and so on. */
    public static String newName(Belt belt) {
        StarSystemAPI system = belt.entity().getStarSystem();
        String first = system.getBaseName() + " Mining Station", name = first;
        for (int i = 2; taken(system, name); i++) name = first + " " + Global.getSettings().getRoman(i);
        return name;
    }

    private static boolean taken(StarSystemAPI system, String name) {
        for (SectorEntityToken e : system.getEntitiesWithTag(Tags.STATION)) if (name.equals(e.getName())) return true;
        return false;
    }

    /** A new player colony of the smallest size on this station, as the base game founds one on a planet. */
    private static void colony(SectorEntityToken station, List<String> deposits) {
        station.setFaction(Factions.PLAYER);
        MarketAPI market = Global.getFactory().createMarket("dti_station_" + Misc.genUID(), station.getName(), SIZE);
        market.setPrimaryEntity(station);
        market.setFactionId(Factions.PLAYER);
        market.setPlayerOwned(true);
        market.addCondition(Conditions.POPULATION_3);
        for (String d : deposits) market.addCondition(d);
        Misc.setFullySurveyed(market, null, false);
        market.addIndustry(Industries.POPULATION);
        market.addSubmarket(Submarkets.LOCAL_RESOURCES);
        market.addSubmarket(Submarkets.SUBMARKET_STORAGE);
        ((StoragePlugin) market.getSubmarket(Submarkets.SUBMARKET_STORAGE).getPlugin()).setPlayerPaidToUnlock(true);
        market.getTariff().modifyFlat("default_tariff", market.getFaction().getTariffFraction());
        // Nexerelin reads here who founded a colony; its own listener hears only of planets.
        market.getMemoryWithoutUpdate().set("$startingFactionId", Factions.PLAYER);
        station.setMarket(market);
        Global.getSector().getEconomy().addMarket(market, true);
        Global.getSector().getEconomy().tripleStep();
        market.getConstructionQueue().addToEnd(Industries.SPACEPORT, 0);
        for (String d : deposits) {
            if (!Industries.MINING.equals(ResourceDepositsCondition.INDUSTRY.get(ResourceDepositsCondition.COMMODITY.get(d)))) continue;
            market.getConstructionQueue().addToEnd(Industries.MINING, 0);
            break;
        }
        Global.getSector().addTransientScript(new Opening(station));
    }
}
