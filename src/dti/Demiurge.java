package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.AsteroidAPI;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CampaignTerrainAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.FleetDataAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.RingBandAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.CoreReputationPlugin.CustomRepImpact;
import com.fs.starfarer.api.impl.campaign.CoreReputationPlugin.RepActionEnvelope;
import com.fs.starfarer.api.impl.campaign.CoreReputationPlugin.RepActions;
import com.fs.starfarer.api.impl.campaign.procgen.StarGenDataSpec;
import com.fs.starfarer.api.util.Misc;
import dti.logic.BeltOre;
import dti.logic.Firsts;
import dti.logic.NewWorld;
import dti.logic.Standing;
import dti.logic.TechBonus;
import org.lwjgl.util.vector.Vector2f;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The Demiurge: who can have one, and what it does with an asteroid belt. */
public final class Demiurge {
    private Demiurge() {}

    /** The hull (hulls/ship_data.csv), and its switch (LunaSettings.csv). */
    public static final String HULL = "dti_demiurge";
    static final String ON = "dti_enable_planet_creation";
    /** The free space between the new world and what is next to it. */
    static final float GAP = 100f;
    private static final float PLANET_RADIUS = 120f, MOON_RADIUS = 60f;
    /** The habitable zone of a star type without a row in star_gen_data.csv: a yellow star's. */
    private static final float HABITABLE = 3f;

    // ---- where the ship comes from ----

    /** The player can have new ones built. A Demiurge that the player has works also when this is off. */
    public static boolean offered() {
        return DtiSettings.terraforming() && DtiSettings.on(ON) && Unlocks.tech(TechBonus.PLANETARY_SYNTHESIS);
    }

    /** Custom production offers the hulls that the player's faction knows. With AoTD the ship comes from a project instead. */
    public static void teach() {
        if (Global.getSector() == null) return;
        FactionAPI player = Global.getSector().getPlayerFaction();
        if (offered() && !Unlocks.aotd()) player.addKnownShip(HULL, false);
        else player.removeKnownShip(HULL);
    }

    /** The Demiurge that the player's fleet would use up: one that is not the flagship, if it can choose. Null when it has none. */
    public static FleetMemberAPI ship() {
        FleetMemberAPI out = null;
        for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) {
            if (is(m) && (out == null || out.isFlagship())) out = m;
        }
        return out;
    }

    private static boolean is(FleetMemberAPI m) {
        return m.getHullSpec() != null && (HULL.equals(m.getHullSpec().getHullId()) || HULL.equals(m.getHullSpec().getBaseHullId()));
    }

    // ---- what it makes ----

    /** The planet that a belt would become. */
    public static final class World {
        public final String type;
        /** Its conditions without the ore. */
        public final List<String> place;
        /** The deposits; the rare ore can be null. */
        public final BeltOre.Step ore;
        /** The planet whose moon it is, or null. */
        public final PlanetAPI parent;

        private World(String type, List<String> place, BeltOre.Step ore, PlanetAPI parent) {
            this.type = type;
            this.place = place;
            this.ore = ore;
            this.parent = parent;
        }
    }

    /** The belt whose menu this rock opens for the Demiurge, or null: no Demiurge in the fleet, or the rock has no belt. */
    public static Belt menu(SectorEntityToken asteroid) {
        if (ship() == null) return null;
        Belt b = Belt.of(asteroid);
        return b == null || b.ore() == null ? null : b;
    }

    /** Why the belt cannot become a planet now, or null. */
    public static String blocked(Belt belt) {
        FleetMemberAPI ship = ship();
        boolean another = false;
        for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) another |= m != ship && keepsFleet(m);
        if (!another) return "The Demiurge is used up. Your fleet needs another ship with a crew.";
        return Stations.unreachable(belt.entity().getStarSystem());
    }

    /**
     * The player can fly on in this ship. The same rule as the game's own (CampaignFleet.isValidPlayerFleet): with no such
     * ship the game takes the whole fleet away. A mothballed ship is enough.
     */
    private static boolean keepsFleet(FleetMemberAPI m) {
        return !Misc.isAutomated(m) && !m.isFighterWing() && !Misc.isUnremovable(m.getCaptain());
    }

    /** The same world each time for a belt, so the player sees before what comes after. */
    public static World world(Belt belt) {
        long seed = (Global.getSector().getSeedString() + belt.entity().getId()).hashCode();
        PlanetAPI parent = belt.center() instanceof PlanetAPI && !((PlanetAPI) belt.center()).isStar() ? (PlanetAPI) belt.center() : null;
        List<String> place = place(belt, parent);
        return new World(NewWorld.type(place, seed), place, DtiSettings.randomOre() ? NewWorld.randomOre(seed) : belt.ore(), parent);
    }

    private static List<String> place(Belt belt, PlanetAPI parent) {
        StarSystemAPI system = belt.entity().getStarSystem();
        SectorEntityToken e = belt.center();
        while (e != null && !(e instanceof PlanetAPI && ((PlanetAPI) e).isStar())) e = e.getOrbitFocus();
        // Two close stars: their middle is the middle of the system.
        Vector2f middle = e == null ? new Vector2f() : e.getLocation();
        PlanetAPI star = e != null ? (PlanetAPI) e : system == null ? null : system.getStar();
        if (star == null) return NewWorld.starless();
        float distance = parent != null ? Misc.getDistance(middle, parent.getLocation()) : belt.field() ? Misc.getDistance(middle, belt.entity().getLocation()) : belt.middle();
        Object spec = Global.getSettings().getSpec(StarGenDataSpec.class, star.getTypeId(), true);
        return NewWorld.conditions(NewWorld.orbit(distance, e == null ? 0f : star.getRadius(), parent == null ? PLANET_RADIUS : parent.getRadius()),
                spec instanceof StarGenDataSpec ? ((StarGenDataSpec) spec).getHabZoneStart() : HABITABLE);
    }

    /** The player owns this mining station: it is no act of war to take its belt. */
    public static boolean own(SectorEntityToken station) {
        return station.getMarket().isPlayerOwned() || station.getFaction() != null && station.getFaction().isPlayerFaction();
    }

    /** The factions whose mining stations lose this belt. */
    public static List<FactionAPI> enemies(Belt belt) {
        Set<FactionAPI> out = new LinkedHashSet<>();
        for (SectorEntityToken s : belt.stations()) {
            FactionAPI f = s.getMarket().getFaction();
            if (!own(s) && f != null && !f.isNeutralFaction()) out.add(f);
        }
        return new ArrayList<>(out);
    }

    /** What each of them takes from the player's standing, in points, -200 to 0; 0 changes nothing. */
    public static int loss() {
        return DtiSettings.integer("dti_planetWar", -200);
    }

    /** The standing with a faction whose station lost its belt. */
    public static float standingAfter(FactionAPI f) {
        return Standing.after(f.getRelToPlayer().getRel(), loss());
    }

    /** The name the player is offered: "Corvus I", "Corvus II" and so on, the first that no planet there has. */
    public static String newName(Belt belt) {
        StarSystemAPI system = belt.entity().getStarSystem();
        Set<String> taken = new LinkedHashSet<>();
        for (PlanetAPI p : system.getPlanets()) taken.add(p.getName());
        for (int i = 1; ; i++) {
            String name = system.getBaseName() + " " + Global.getSettings().getRoman(i);
            if (!taken.contains(name)) return name;
        }
    }

    /** Uses one Demiurge up and turns the belt into a planet with this name. Null, and nothing changed, when it cannot. */
    public static PlanetAPI create(Belt belt, SectorEntityToken asteroid, String name) {
        FleetMemberAPI ship = ship();
        if (ship == null || blocked(belt) != null) return null;
        World w = world(belt);
        List<FactionAPI> enemies = enemies(belt);
        useUp(ship);
        PlanetAPI planet = place(belt, asteroid, w, name);
        MarketAPI market = planet.getMarket();
        for (String c : w.place) Terraform.addCondition(market, c);
        Terraform.addCondition(market, w.ore.ore);
        if (w.ore.rareOre != null) Terraform.addCondition(market, w.ore.rareOre);
        Misc.setFullySurveyed(market, null, true);
        belt.vanish(planet);
        for (FactionAPI f : enemies) {
            CustomRepImpact impact = new CustomRepImpact();
            impact.delta = standingAfter(f) - f.getRelToPlayer().getRel();
            // Nexerelin starts its war from this change: it counts a standing of -50 or lower as war.
            if (impact.delta < 0f) Global.getSector().adjustPlayerReputation(new RepActionEnvelope(RepActions.CUSTOM, impact), f.getId());
        }
        Global.getSector().getMemoryWithoutUpdate().set("$" + Firsts.FROM_DUST, true);
        return planet;
    }

    /**
     * The player moves to another ship when the Demiurge is the flagship: best one with no officer, then one with an
     * officer, who stays in the fleet, and last a mothballed one.
     */
    private static void useUp(FleetMemberAPI ship) {
        FleetDataAPI fleet = Global.getSector().getPlayerFleet().getFleetData();
        if (ship.isFlagship()) {
            FleetMemberAPI next = null;
            for (FleetMemberAPI m : fleet.getMembersListCopy()) {
                if (m == ship || !keepsFleet(m)) continue;
                if (next == null || worse(m) < worse(next)) next = m;
            }
            if (next != null) fleet.setFlagship(next);
        }
        fleet.removeFleetMember(ship);
    }

    private static int worse(FleetMemberAPI m) {
        return m.isMothballed() ? 2 : m.getCaptain() == null || m.getCaptain().isDefault() ? 0 : 1;
    }

    /** A field: where it is, on its orbit. A belt: in its middle, at the rock the fleet stands at. Not on top of anything that is there. */
    private static PlanetAPI place(Belt belt, SectorEntityToken asteroid, World w, String name) {
        StarSystemAPI system = belt.entity().getStarSystem();
        SectorEntityToken center = belt.center(), at = belt.field() ? belt.entity() : asteroid;
        float size = w.parent == null ? PLANET_RADIUS : MOON_RADIUS, angle = 0f, radius = 0f, days = at.getCircularOrbitPeriod();
        if (center != null) {
            radius = belt.field() ? Misc.getDistance(center, at) : belt.middle();
            // As fast as a mining station in the belt, so that they never meet.
            if (!belt.field() && belt.station() != null) days = belt.station().getCircularOrbitPeriod();
            angle = free(belt, center.getLocation(), Misc.getAngleInDegreesStrict(center.getLocation(), at.getLocation()), radius, size);
        }
        PlanetAPI planet = system.addPlanet("dti_planet_" + Misc.genUID(), center, name, w.type, angle, size, radius, days > 0 ? days : 100f);
        if (center == null) planet.setFixedLocation(at.getLocation().x, at.getLocation().y);
        return planet;
    }

    /** The angle nearest to this one where the world stands clear of everything else on its orbit. */
    private static float free(Belt belt, Vector2f center, float angle, float radius, float size) {
        List<SectorEntityToken> others = new ArrayList<>();
        for (SectorEntityToken e : belt.entity().getContainingLocation().getAllEntities()) {
            boolean moves = e instanceof AsteroidAPI || e instanceof CampaignFleetAPI || e instanceof CampaignTerrainAPI || e instanceof RingBandAPI;
            // What circles a field gets a new orbit around the world.
            if (!moves && e != belt.center() && !(belt.field() && e.getOrbitFocus() == belt.entity())) others.add(e);
        }
        float step = (float) Math.toDegrees(size / radius);
        for (int i = 0; i * step <= 180f; i++) {
            for (int side = i == 0 ? 1 : -1; side <= 1; side += 2) {
                float a = angle + side * i * step;
                Vector2f spot = Misc.getUnitVectorAtDegreeAngle(a);
                spot.scale(radius);
                Vector2f.add(spot, center, spot);
                boolean clear = true;
                for (SectorEntityToken e : others) clear &= Misc.getDistance(spot, e.getLocation()) >= size + e.getRadius() + GAP;
                if (clear) return a;
            }
        }
        return angle;
    }
}
