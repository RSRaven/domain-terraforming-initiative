package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.CoronalTapParticleScript;
import com.fs.starfarer.api.impl.campaign.econ.impl.ConstructionQueue.ConstructionQueueItem;
import com.fs.starfarer.api.impl.campaign.econ.impl.ItemEffectsRepo;
import com.fs.starfarer.api.impl.campaign.ids.Entities;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.intel.misc.HypershuntIntel;
import com.fs.starfarer.api.impl.campaign.procgen.StarSystemGenerator.StarSystemType;
import com.fs.starfarer.api.impl.campaign.procgen.themes.BaseThemeGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.themes.MiscellaneousThemeGenerator.MakeCoronalTapFaceNearestStar;
import com.fs.starfarer.api.util.Misc;
import dti.logic.Area;

import java.util.List;

/**
 * The hypershunt a Sunbreach Forge builds: where it may stand, its building site, and the finished one. A system has room
 * for one. The finished one is the game's own coronal_tap, so the game, AoTD and other mods treat it as any other.
 */
public final class Hypershunts {
    private Hypershunts() {}

    /** The building that makes it (structures.csv), and its switch (LunaSettings.csv). */
    public static final String FORGE = "dti_sunbreach_forge";
    static final String ON = "dti_enable_hypershunt";
    /** Set in the sector memory while its tech can be researched: the otherReq of its row in aotd_tech_options.csv. */
    static final String TECH_FLAG = "$dti_hypershuntOn";
    /** The type and the tag of the building site (custom_entities.json). */
    static final String SITE = "dti_hypershunt_site";
    /** In the memory of a site: the system got its hypershunt tag from DTI, so the tag goes with the site. */
    static final String TAGGED = "$dti_taggedSystem";

    static boolean researchable() {
        return DtiSettings.on(Area.COLONY.setting) && DtiSettings.on(ON);
    }

    // ---- where it may stand ----

    /** Three stars close together: the hypershunt stands between them, as the game places its own. */
    static boolean closeTriple(StarSystemAPI system) {
        return system.getType() == StarSystemType.TRINARY_2CLOSE;
    }

    /** The first star of a type in hypershunt_stars.csv (the main star, then the second and the third), or null. */
    static PlanetAPI star(StarSystemAPI system) {
        for (PlanetAPI star : new PlanetAPI[]{system.getStar(), system.getSecondary(), system.getTertiary()}) {
            if (star != null && DtiData.hypershuntStars().contains(star.getTypeId())) return star;
        }
        return null;
    }

    /** The system has a star, or three close ones, that can carry a hypershunt; false in hyperspace. */
    public static boolean fits(StarSystemAPI system) {
        return system != null && (closeTriple(system) || star(system) != null);
    }

    /** Why this colony cannot start a hypershunt in its system now, or null. The system {@link #fits}. */
    public static String blocked(MarketAPI colony) {
        StarSystemAPI system = colony.getStarSystem();
        for (MarketAPI m : Global.getSector().getEconomy().getMarketsCopy()) {
            // The build menu's tooltip asks with a copy of the colony, and the preview stands in both: they share one list.
            if (colony.getId().equals(m.getId()) || m.getStarSystem() != system) continue;
            boolean queued = false;
            for (ConstructionQueueItem q : m.getConstructionQueue().getItems()) queued |= FORGE.equals(q.id);
            if (queued || m.getIndustry(FORGE) != null) return m.getName() + " already has a Sunbreach Forge. A system has room for one hypershunt.";
        }
        return tap(system) != null || system.hasTag(Tags.HAS_CORONAL_TAP) ? "This system already has a hypershunt." : null;
    }

    /** The Forge that works in this system, or null. */
    static Industry forge(StarSystemAPI system) {
        for (MarketAPI m : Global.getSector().getEconomy().getMarketsCopy()) {
            Industry forge = m.getStarSystem() == system ? m.getIndustry(FORGE) : null;
            if (forge != null) return forge;
        }
        return null;
    }

    /** The system's hypershunt, of the game, of DTI or of another mod, or null. */
    public static SectorEntityToken tap(StarSystemAPI system) {
        return first(system, Tags.CORONAL_TAP);
    }

    static SectorEntityToken site(StarSystemAPI system) {
        return first(system, SITE);
    }

    private static SectorEntityToken first(StarSystemAPI system, String tag) {
        List<SectorEntityToken> all = system.getEntitiesWithTag(tag);
        return all.isEmpty() ? null : all.get(0);
    }

    // ---- the site and the finished hypershunt ----

    /**
     * Places the building site, once. The system gets the game's hypershunt tag now, so a mod that offers a hypershunt by
     * that tag offers none here.
     */
    public static void begin(StarSystemAPI system) {
        if (site(system) != null || tap(system) != null) return;
        SectorEntityToken site = system.addCustomEntity(null, null, SITE, Factions.NEUTRAL);
        place(system, site, Misc.random.nextFloat() * 360f);
        if (system.hasTag(Tags.HAS_CORONAL_TAP)) return;
        system.addTag(Tags.HAS_CORONAL_TAP);
        site.getMemoryWithoutUpdate().set(TAGGED, true);
    }

    /** The work ended unfinished: takes the site away, and the tag DTI gave the system. No site: does nothing. */
    public static void cancel(StarSystemAPI system) {
        SectorEntityToken site = system == null ? null : site(system);
        if (site == null) return;
        boolean ours = site.getMemoryWithoutUpdate().getBoolean(TAGGED);
        system.removeEntity(site);
        if (ours && tap(system) == null) system.removeTag(Tags.HAS_CORONAL_TAP);
    }

    /**
     * Puts the game's hypershunt in the place of the site, without guards, and tells the player's Intel about it. Without
     * AoTD it works at once. With AoTD it stands as one whose guards are beaten: AoTD offers to claim and restore that.
     * False, and nothing built, when the system has a hypershunt already.
     */
    public static boolean finish(StarSystemAPI system) {
        SectorEntityToken site = site(system);
        float angle = site == null ? Misc.random.nextFloat() * 360f : site.getCircularOrbitAngle();
        if (site != null) system.removeEntity(site);
        if (tap(system) != null) return false;
        SectorEntityToken tap = BaseThemeGenerator.addSalvageEntity(Misc.random, system, Entities.CORONAL_TAP, Factions.NEUTRAL);
        place(system, tap, angle);
        if (closeTriple(system)) system.addScript(new MakeCoronalTapFaceNearestStar(tap));
        system.addScript(new CoronalTapParticleScript(tap));
        system.addTag(Tags.HAS_CORONAL_TAP);
        // The player built it: nothing to discover.
        tap.setDiscoverable(null);
        tap.setSensorProfile(null);
        MemoryAPI memory = tap.getMemoryWithoutUpdate();
        // Else the game makes guards for it on the first visit.
        memory.set("$defenderFleetDefeated", true);
        // The game's own mark of a working hypershunt.
        if (!Unlocks.aotd()) memory.set("$usable", true);
        // It adds itself; a Hypershunt Tap looks for hypershunts there.
        new HypershuntIntel(tap, null);
        return true;
    }

    /** Where the game puts a hypershunt: close above its star, spike down, or in the middle of a close triple. */
    private static void place(StarSystemAPI system, SectorEntityToken e, float angle) {
        if (closeTriple(system)) {
            e.setOrbit(null);
            e.getLocation().set(0f, 0f);
            return;
        }
        // A data file that lost a type while the work ran: the main star does.
        PlanetAPI star = star(system) == null ? system.getStar() : star(system);
        if (star == null) return;
        float radius = star.getRadius() + Global.getSettings().getCustomEntitySpec(Entities.CORONAL_TAP).getDefaultRadius() + 100f;
        e.setCircularOrbitPointingDown(star, angle, radius, radius / 20f);
    }

    /** One line for the Forge's tooltip: what the finished hypershunt gives. */
    public static String endText() {
        return Unlocks.aotd() ? "The finished hypershunt gives nothing until you claim it at the star and restore it there."
                : "The finished hypershunt has no guards. Every colony within " + ItemEffectsRepo.CORONAL_TAP_LIGHT_YEARS + " light-years can use it with a Hypershunt Tap.";
    }

    /** The lines of the finish message. */
    public static String[] doneLines(StarSystemAPI system) {
        return Unlocks.aotd()
                ? new String[]{"The frame of the hypershunt stands in the " + system.getBaseName() + " system", "Fly to it to claim it, then restore it"}
                : new String[]{"The hypershunt in the " + system.getBaseName() + " system works",
                        "Colonies within " + ItemEffectsRepo.CORONAL_TAP_LIGHT_YEARS + " light-years can use it with a Hypershunt Tap"};
    }
}
