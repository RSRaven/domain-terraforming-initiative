package dti.industry;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import dti.Hypershunts;

import java.util.Arrays;
import java.util.List;

/**
 * The Sunbreach Forge: a project that changes nothing on the colony and builds a hypershunt at the star. From the first
 * day of its own construction a building site stands there ({@link Hypershunts}).
 */
public class SunbreachForge extends ProjectStructure {
    /** Days to the next look at the star; the first is at once, also after a load. */
    private transient float lookIn;

    @Override
    public void startBuilding() {
        super.startBuilding();
        if (Hypershunts.fits(market.getStarSystem())) Hypershunts.begin(market.getStarSystem());
    }

    @Override
    public void advance(float amount) {
        super.advance(amount);
        if (ended || !isBuilding()) return;
        lookIn -= Global.getSector().getClock().convertToDays(amount);
        if (lookIn > 0f) return;
        lookIn = 1f;
        StarSystemAPI system = market.getStarSystem();
        // Only a console command or another mod gets it here.
        if (!Hypershunts.fits(system)) endUnused("Nothing to do", "No star in this system can carry a hypershunt.");
        else if (Hypershunts.tap(system) != null) endUnused("Colony project ended", "This system has a hypershunt now. Nothing changed.");
        else Hypershunts.begin(system);
    }

    @Override
    protected void projectFinished(List<String> lines) {
        StarSystemAPI system = market.getStarSystem();
        if (Hypershunts.fits(system) && Hypershunts.finish(system)) lines.addAll(Arrays.asList(Hypershunts.doneLines(system)));
        else lines.add("No hypershunt was built: this system has one already, or no star for it");
    }

    @Override
    protected String endText() {
        return Hypershunts.endText();
    }

    @Override
    public void notifyBeingRemoved(MarketAPI.MarketInteractionMode mode, boolean forUpgrade) {
        super.notifyBeingRemoved(mode, forUpgrade);
        if (!forUpgrade) Hypershunts.cancel(market.getStarSystem());
    }

    // ---- build menu: hidden without a star for it, greyed out with the reason while the system has no room ----

    @Override
    public boolean isAvailableToBuild() {
        return super.isAvailableToBuild() && Hypershunts.fits(market.getStarSystem()) && Hypershunts.blocked(market) == null;
    }

    @Override
    public boolean showWhenUnavailable() {
        return super.showWhenUnavailable() && Hypershunts.fits(market.getStarSystem());
    }

    @Override
    public String getUnavailableReason() {
        String why = Hypershunts.fits(market.getStarSystem()) ? Hypershunts.blocked(market) : null;
        return why != null ? why : super.getUnavailableReason();
    }
}
