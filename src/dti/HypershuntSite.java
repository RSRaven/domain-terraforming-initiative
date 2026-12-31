package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken.VisibilityLevel;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.impl.campaign.BaseCustomEntityPlugin;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import dti.industry.ProjectStructure;

/** The building site at the star: its progress in the tooltip, and its end when the Forge is gone (custom_entities.json). */
public class HypershuntSite extends BaseCustomEntityPlugin {
    private transient float days;

    @Override
    public void advance(float amount) {
        StarSystemAPI system = entity.getStarSystem();
        if (system == null) return;
        if (Hypershunts.closeTriple(system) && entity.isInCurrentLocation()) faceNearestStar(system);
        days += Global.getSector().getClock().convertToDays(amount);
        if (days < 1f) return;
        days = 0f;
        // The colony died, or another mod took the Forge away without a word to it.
        if (Hypershunts.forge(system) == null) Hypershunts.cancel(system);
    }

    /** As the game turns its own hypershunt in a close triple. */
    private void faceNearestStar(StarSystemAPI system) {
        PlanetAPI nearest = null;
        float min = Float.MAX_VALUE;
        for (PlanetAPI p : system.getPlanets()) {
            float d = p.isStar() ? Misc.getDistance(entity.getLocation(), p.getLocation()) : Float.MAX_VALUE;
            if (d >= min) continue;
            min = d;
            nearest = p;
        }
        if (nearest != null) entity.setFacing(Misc.getAngleInDegrees(entity.getLocation(), nearest.getLocation()) + 180f);
    }

    @Override
    public void appendToCampaignTooltip(TooltipMakerAPI tooltip, VisibilityLevel level) {
        String[] t = progress();
        if (t != null) tooltip.addPara(t[0], 10f, Misc.getHighlightColor(), t[1], t[2]);
    }

    /** The progress line and its two values, or null without a Forge. The name is a value: the player can write a % in it. */
    String[] progress() {
        Industry forge = Hypershunts.forge(entity.getStarSystem());
        if (!(forge instanceof ProjectStructure)) return null;
        String name = forge.getMarket().getName(), percent = (int) (100f * forge.getBuildOrUpgradeProgress()) + "%";
        return ((ProjectStructure) forge).running() ? new String[]{"Frame finished: %s. The Sunbreach Forge on %s builds it.", percent, name}
                : new String[]{"The Sunbreach Forge on %s is being built: %s done.", name, percent};
    }
}
