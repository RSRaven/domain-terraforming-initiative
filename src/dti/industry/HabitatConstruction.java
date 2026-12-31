package dti.industry;

import com.fs.starfarer.api.impl.campaign.econ.impl.BaseIndustry;
import com.fs.starfarer.api.impl.campaign.econ.impl.ConstructionQueue.ConstructionQueueItem;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import dti.OrbitalHabitat;
import dti.Terraform;

/**
 * The building that makes an Orbital Habitat. It has no project and needs no goods: when it is finished, the planet gets the
 * condition {@link OrbitalHabitat}, and the building goes. A shutdown before that gives the money back, as for any building.
 */
public class HabitatConstruction extends BaseIndustry {
    /** The colony size it needs. */
    static final int SIZE = 6;
    /** AoTD's Cryorevival Facility: it has its own way to more colony size. */
    static final String REAWAKENING = "reawakening_facility";

    @Override
    public void apply() {
        super.apply(true);
    }

    @Override
    public void advance(float amount) {
        super.advance(amount);
        // Also when a console command or another mod added it as a finished building.
        if (isBuilding()) return;
        if (!market.hasCondition(OrbitalHabitat.ID)) Terraform.addCondition(market, OrbitalHabitat.ID);
        market.reapplyConditions();
        market.reapplyIndustries();
        ProjectStructure.close(this, "Construction completed", "Stations now circle the planet", "The planet has an Orbital Habitat for good");
    }

    /** Its own message says it. */
    @Override
    protected void sendBuildOrUpgradeMessage() {
    }

    @Override
    public boolean canInstallAICores() {
        return false;
    }

    @Override
    public boolean canImprove() {
        return false;
    }

    // ---- build menu: hidden where it can never be, greyed out with the reason while the colony does not fit ----

    private boolean offered() {
        return market.getPlanetEntity() != null && ProjectStructure.menuAllows(getId(), market) && !market.hasCondition(OrbitalHabitat.ID)
                && Misc.getMaxMarketSize(market) < OrbitalHabitat.LIMIT;
    }

    /** Why this colony cannot build it now, or null. */
    private String blocked() {
        if (market.getSize() != SIZE) return "Only a colony of size " + SIZE + " can build it.";
        boolean reawakening = market.hasIndustry(REAWAKENING);
        for (ConstructionQueueItem q : market.getConstructionQueue().getItems()) reawakening |= REAWAKENING.equals(q.id);
        return reawakening ? "Not on a colony with a Cryorevival Facility." : null;
    }

    @Override
    public boolean isAvailableToBuild() {
        return super.isAvailableToBuild() && offered() && blocked() == null;
    }

    @Override
    public boolean showWhenUnavailable() {
        return super.showWhenUnavailable() && offered();
    }

    @Override
    public String getUnavailableReason() {
        String why = blocked();
        return why != null ? why : super.getUnavailableReason();
    }

    @Override
    protected void addPostDescriptionSection(TooltipMakerAPI tooltip, IndustryTooltipMode mode) {
        super.addPostDescriptionSection(tooltip, mode);
        tooltip.addPara("Maximum colony size: %s", 10f, Misc.getHighlightColor(), "+1");
        tooltip.addPara("Population growth: %s", 3f, Misc.getHighlightColor(), "+" + OrbitalHabitat.GROWTH);
        tooltip.addPara("Orbital Works production: %s", 3f, Misc.getHighlightColor(), "+" + OrbitalHabitat.SUPPLY);
        OrbitalHabitat.cryosleeper(tooltip);
        // The build menu gives it as the reason when the colony does not fit.
        if (Terraform.example(market)) tooltip.addPara("Only a planet with a colony of size %s can have it.", 10f, Misc.getHighlightColor(), "" + SIZE);
    }
}
