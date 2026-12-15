package dti;

import com.fs.starfarer.api.GameState;
import com.fs.starfarer.api.Global;
import dti.logic.TechBonus;

/** Which DTI bonus techs count for the player ({@link TechBonus#counts}). */
public final class ResearchBonus {
    private ResearchBonus() {}

    /** False on the title screen (the Codex): there is no game, so no research. */
    public static boolean has(String techId) {
        if (Global.getCurrentState() == GameState.TITLE || Global.getSector() == null) return false;
        return TechBonus.counts(Unlocks.aotd(), Unlocks.flag(), DtiSettings.on("dti_unlockWithoutResearch"), () -> AotdResearch.researchedForBonus(techId));
    }
}
