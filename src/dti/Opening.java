package dti;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.util.Misc;

/**
 * After the dialog that founded a station closes: the first colony of a game asks for the faction's name and flag, as the
 * base game does on a planet; then the station's own dialog opens. Transient.
 */
final class Opening implements EveryFrameScript {
    private final SectorEntityToken station;
    private boolean done;

    Opening(SectorEntityToken station) {
        this.station = station;
    }

    @Override
    public void advance(float amount) {
        CampaignUIAPI ui = Global.getSector().getCampaignUI();
        if (done || ui.isShowingDialog() || ui.isShowingMenu()) return;
        if (Misc.isPlayerFactionSetUp()) {
            done = ui.showInteractionDialog(station);
            return;
        }
        Global.getSector().setPaused(true);
        if (ui.showPlayerFactionConfigDialog()) Global.getSector().getMemoryWithoutUpdate().set("$shownFactionConfigDialog", true);
    }

    @Override
    public boolean isDone() {
        return done;
    }

    @Override
    public boolean runWhilePaused() {
        return true;
    }
}
