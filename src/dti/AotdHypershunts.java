package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CustomCampaignEntityAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.aotd_entities.HypershuntReceiverEntityPlugin;
import com.fs.starfarer.api.util.Misc;
import data.kaysaar.aotd.vok.campaign.econ.megastructures.impl.sections.hypershunt.WormholeGenerator;
import data.kaysaar.aotd.vok.campaign.econ.megastructures.models.BaseMegastructureScript;

/** What AoTD knows of its hypershunts. Call it only after Unlocks.aotd() says AoTD is on. */
final class AotdHypershunts {
    private AotdHypershunts() {}

    private static boolean warned;

    /** The reach of every claimed hypershunt with a restored Collector, and the systems whose receiver gets power. */
    static void read(Ranges out) {
        try {
            for (MarketAPI m : Misc.getPlayerMarkets(true)) {
                SectorEntityToken e = m.getPrimaryEntity();
                BaseMegastructureScript s = e == null ? null : BaseMegastructureScript.getInstanceOfScriptFromEntityIfPresent(e, "coronal_hypershunt");
                if (s == null || !s.getSectionById("coronal_collector").isRestored) continue;
                // 10 light-years without the Wormhole.
                out.add(e, s.getSectionById("coronal_wormhole", WormholeGenerator.class).getCalculatedRange());
            }
            if (out.circles.isEmpty()) return;
            for (StarSystemAPI system : Global.getSector().getStarSystems()) {
                for (CustomCampaignEntityAPI r : system.getCustomEntitiesWithTag("aotd_hypershunt_receiver")) {
                    if (!((HypershuntReceiverEntityPlugin) r.getCustomPlugin()).isWithinRange()) continue;
                    out.receivers.add(system.getLocation());
                    break;
                }
            }
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                Global.getLogger(AotdHypershunts.class).error("DTI: could not read the AoTD hypershunts; the map shows no ranges", t);
            }
        }
    }
}
