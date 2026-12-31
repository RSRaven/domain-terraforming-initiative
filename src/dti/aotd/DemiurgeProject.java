package dti.aotd;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.SubmarketAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Submarkets;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import data.kaysaar.aotd.vok.scripts.specialprojects.models.AoTDSpecialProject;
import data.kaysaar.aotd.vok.scripts.specialprojects.models.AoTDSpecialProjectStage;
import dti.Demiurge;

/**
 * The Black Site project that builds a Demiurge. Only AoTD makes it, by its name in aotd_projects.csv: no DTI class may name
 * it, because without AoTD it cannot load.
 */
public class DemiurgeProject extends AoTDSpecialProject {
    @Override
    public boolean checkIfProjectShouldUnlock() {
        return Demiurge.offered();
    }

    /** AoTD lists the project while this is true. With planet creation off only one that is paid for stays, to its end. */
    @Override
    public boolean wasEverDiscovered() {
        return super.wasEverDiscovered() && (Demiurge.offered() || begun());
    }

    private boolean begun() {
        if (wasCompleted) return false;
        for (AoTDSpecialProjectStage s : getStages()) if (s.isPaidForStage() || s.isCompleted() || s.getProgress() > 0f) return true;
        return false;
    }

    /** Into the storage of the gathering point of custom production; to the player's fleet when no colony has a storage. */
    @Override
    public Object grantReward() {
        FactionAPI player = Global.getSector().getPlayerFaction();
        MarketAPI market = player.getProduction().getGatheringPoint();
        if (market == null && !Misc.getPlayerMarkets(true).isEmpty()) market = Misc.getPlayerMarkets(true).get(0);
        SubmarketAPI storage = market == null ? null : market.getSubmarket(Submarkets.SUBMARKET_STORAGE);
        FleetMemberAPI ship = (storage == null ? Global.getSector().getPlayerFleet().getFleetData() : storage.getCargo().getMothballedShips()).addFleetMember(Demiurge.HULL + "_Hull");
        ship.setShipName(player.pickRandomShipName());
        return ship;
    }

    @Override
    public void createRewardSection(TooltipMakerAPI tooltip, float width) {
        tooltip.addPara("One Demiurge. It makes one planet.", Misc.getPositiveHighlightColor(), 5f);
    }
}
