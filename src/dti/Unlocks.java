package dti;

import com.fs.starfarer.api.Global;
import dti.logic.UnlockRule;

/** Is a DTI structure unlocked for the player? Every other class asks here. */
public final class Unlocks {
    private Unlocks() {}

    /** Save flag, set by DTI_Unlock (later by the quests). */
    public static final String FLAG = "$dti_unlocked";

    public static boolean flag() {
        return Global.getSector().getMemoryWithoutUpdate().getBoolean(FLAG);
    }

    public static boolean aotd() {
        return Global.getSettings().getModManager().isModEnabled("aotd_vok");
    }

    /** The tech's name on the AoTD research screen. */
    public static String techName(String techId) {
        return AotdResearch.name(techId);
    }

    /** The name of the AoTD tech the player must research to use this structure, or null: unlocked, no tech, or no AoTD. */
    public static String needs(String structureId) {
        if (!aotd() || unlocked(structureId)) return null;
        DtiData.Structure s = DtiData.structure(structureId);
        return s != null && !s.tech.isEmpty() ? techName(s.tech) : null;
    }

    /** A feature that is no structure, behind this tech: the rule of {@link #unlocked}. */
    static boolean tech(String techId) {
        return UnlockRule.unlocked(false, flag(), DtiSettings.on("dti_unlockWithoutQuests"), aotd(), DtiSettings.on("dti_unlockWithoutResearch"), () -> AotdResearch.researched(techId));
    }

    public static boolean unlocked(String structureId) {
        DtiData.Structure s = DtiData.structure(structureId);
        return UnlockRule.unlocked(s != null && s.noAotd, flag(), DtiSettings.on("dti_unlockWithoutQuests"), aotd(), DtiSettings.on("dti_unlockWithoutResearch"),
                () -> s != null && (s.tech.isEmpty() || AotdResearch.researched(s.tech)));
    }
}
