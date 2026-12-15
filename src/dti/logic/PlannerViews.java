package dti.logic;

/** Which views of the DTI Projects entry show. Pure: the entry feeds it the settings, the unlock and the plans. */
public final class PlannerViews {
    private PlannerViews() {}

    /**
     * The planner's views (Your colonies, Known planets) show: terraforming is on, and the Terraforming Control is
     * unlocked or the player already has a plan. Else only Projects shows.
     */
    public static boolean shown(boolean terraforming, boolean controlUnlocked, boolean hasPlan) {
        return terraforming && (controlUnlocked || hasPlan);
    }
}
