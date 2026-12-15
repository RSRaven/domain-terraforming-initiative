package dti.logic;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * The bonus techs of the DTI research tab: each changes one number on top of its LunaLib setting. Pure: dti.ResearchBonus
 * says which techs count, as a predicate on the tech id.
 */
public final class TechBonus {
    private TechBonus() {}

    public static final String RESERVE_STOCKPILES = "dti_tech_reserve_stockpiles", MODULAR_CONSTRUCTION = "dti_tech_modular_construction",
            CIVIC_RELATIONS = "dti_tech_civic_relations", PROJECT_SCHEDULING = "dti_tech_project_scheduling", FAIL_SAFE = "dti_tech_fail_safe",
            CORE_INTEGRATION = "dti_tech_core_integration", MATERIAL_EFFICIENCY = "dti_tech_material_efficiency",
            PLANETARY_SYNTHESIS = "dti_tech_planetary_synthesis";

    /** More shortage days before a project goes back. */
    public static final float EXTRA_SHORTAGE_DAYS = 30f;
    public static final float BUILD_COST_MULT = 0.9f;
    /** Less stability penalty while a project is stopped or goes back. */
    public static final int UNREST_CUT = 1;
    /** Fewer days of work; the two techs add up. */
    public static final float SCHEDULING_CUT = 0.1f, SYNTHESIS_CUT = 0.25f;
    public static final float GOING_BACK_MULT = 0.5f;
    /** The speed bonus of an AI core in the project building, times this. */
    public static final float CORE_BONUS_MULT = 1.25f;
    public static final float GOODS_MULT = 0.75f;

    /**
     * Does a bonus tech count? Only with AoTD: without it the base numbers are the balance. With AoTD, the tech's
     * research, "Unlock without AoTD research" or the DTI_Unlock save flag.
     *
     * @param researched the AoTD research of the tech; asked only with AoTD
     */
    public static boolean counts(boolean aotd, boolean cheat, boolean withoutResearch, BooleanSupplier researched) {
        return aotd && (cheat || withoutResearch || researched.getAsBoolean());
    }

    /** Days of work after the time setting ({@code days}), never below 1. */
    public static float days(float days, Predicate<String> has) {
        float cut = (has.test(PROJECT_SCHEDULING) ? SCHEDULING_CUT : 0f) + (has.test(PLANETARY_SYNTHESIS) ? SYNTHESIS_CUT : 0f);
        return Math.max(1f, days * (1f - cut));
    }

    /** A build price after the build cost setting. */
    public static float buildCost(float cost, Predicate<String> has) {
        return has.test(MODULAR_CONSTRUCTION) ? cost * BUILD_COST_MULT : cost;
    }

    /** The goods multiplier after the goods setting; {@link Cells#scaled} rounds and keeps 1 as the least. */
    public static float goodsMult(float mult, Predicate<String> has) {
        return has.test(MATERIAL_EFFICIENCY) ? mult * GOODS_MULT : mult;
    }

    /** Changes the rules read from the settings. */
    public static void apply(ProjectClock.Rules r, Predicate<String> has) {
        if (has.test(RESERVE_STOCKPILES)) r.declineAfterDays += EXTRA_SHORTAGE_DAYS;
        if (has.test(CIVIC_RELATIONS)) {
            r.unrestStopped = Math.max(0, r.unrestStopped - UNREST_CUT);
            r.unrestGoingBack = Math.max(0, r.unrestGoingBack - UNREST_CUT);
        }
        if (has.test(FAIL_SAFE)) {
            for (int i = 0; i < r.goingBack.length; i++) r.goingBack[i] *= GOING_BACK_MULT;
        }
        if (has.test(CORE_INTEGRATION)) {
            for (int i = 0; i < r.speedBonus.length; i++) r.speedBonus[i] *= CORE_BONUS_MULT;
        }
    }
}
