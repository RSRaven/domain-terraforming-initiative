package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.campaign.CampaignTerrainAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.impl.campaign.terrain.BaseTerrain;

import java.util.EnumSet;

/**
 * Draws the {@link Ranges} on the sector map: a terrain may draw on a map. One stands in hyperspace, and it has no place
 * there: no shape, no effect, no tooltip. The map's Starscape view draws no terrain; there {@link RangesButton} does it.
 */
public class RangesTerrain extends BaseTerrain {
    static final String TYPE = "dti_hypershunt_ranges";

    /** After a load: one stands in hyperspace, in an old save too. */
    static void ensure() {
        Ranges.forget();
        LocationAPI hyperspace = Global.getSector().getHyperspace();
        boolean there = false;
        for (CampaignTerrainAPI t : hyperspace.getTerrainCopy()) {
            if (!TYPE.equals(t.getType())) continue;
            if (there) hyperspace.removeEntity(t);
            there = true;
        }
        if (!there) hyperspace.addTerrain(TYPE, null);
    }

    @Override
    public void renderOnMapAbove(float factor, float alphaMult, boolean radarMode) {
        if (!radarMode) Ranges.draw(0f, 0f, factor, alphaMult);
    }

    @Override
    public void advance(float amount) {
        // It affects no fleet.
    }

    @Override
    public String getEffectCategory() {
        // The game's own terrain throws without one.
        return null;
    }

    @Override
    public EnumSet<CampaignEngineLayers> getActiveLayers() {
        return EnumSet.noneOf(CampaignEngineLayers.class);
    }

    @Override
    public float getRenderRange() {
        return 0f;
    }
}
