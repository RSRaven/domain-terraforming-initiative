package dti.broker;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.OptionPanelAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.impl.campaign.intel.bar.PortsideBarEvent;
import com.fs.starfarer.api.impl.campaign.intel.bar.events.BarEventManager;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionBarEventWrapper;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionWithBarEvent;
import com.fs.starfarer.api.util.Misc;
import dti.logic.BrokerRumor;
import dti.logic.BrokerTexts;
import dti.logic.Firsts;

import java.util.List;
import java.util.Map;

/**
 * The bar rumor of a broker's world (data/campaign/bar_events.csv "dtiBrokerRumor"). It is never accepted: the talk
 * itself marks the world as heard and makes its Intel note, so Leave at once still keeps it. The four versions come
 * in turn. The dialog rows are the dtiBrokerRumor rows of data/campaign/rules.csv; the texts are broker_texts.csv.
 */
public class BrokerRumorMission extends HubMissionWithBarEvent {
    public enum Stage {TALK}

    protected String worldId;
    protected int version;

    @Override
    protected boolean create(MarketAPI createdAt, boolean barEvent) {
        if (!barEvent || createdAt == null || !Brokers.access()) return false;
        if (!Global.getSector().getMemoryWithoutUpdate().getBoolean("$" + Firsts.FIRST_STEP)) return false;
        Brokers b = Brokers.get();
        if (b.world(createdAt.getId()) != null) return false;
        BrokerWorld w = b.nextRumor(genRandom);
        if (w == null) return false;
        setGiverRank(Ranks.CITIZEN);
        setGiverPost(Ranks.POST_CITIZEN);
        setGiverFaction(createdAt.getFactionId());
        findOrCreateGiver(createdAt, false, false);
        PersonAPI person = getPerson();
        if (person == null || !setPersonMissionRef(person, "$dtiBrokerRumor_ref")) return false;
        worldId = w.marketId;
        version = BrokerRumor.version(b.rumorsGiven);
        setStartingStage(Stage.TALK);
        return true;
    }

    private BrokerTexts t() {
        return Brokers.texts();
    }

    /** A part of this version's texts, with the teller's words filled. */
    private String text(String part) {
        PersonAPI p = getPerson();
        BrokerWorld w = Brokers.get().world(worldId);
        return t().text(BrokerRumor.textId(version, part), "person", p.getManOrWoman(), "heOrShe", p.getHeOrShe(), "HeOrShe",
                Misc.ucFirst(p.getHeOrShe()), "world", w == null ? "" : w.name, "system", w == null ? "" : w.system);
    }

    @Override
    protected void updateInteractionDataImpl() {
        set("$dtiBrokerRumor_blurb", text(BrokerRumor.BAR));
        set("$dtiBrokerRumor_option", text(BrokerRumor.OPTION));
    }

    /** "talk": the rumor, the world heard, its note made. "ask": the teller's reply. */
    @Override
    protected boolean callAction(String action, String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        OptionPanelAPI options = dialog.getOptionPanel();
        if ("talk".equals(action)) {
            Brokers b = Brokers.get();
            BrokerWorld w = b.world(worldId);
            dialog.getTextPanel().addPara(text(BrokerRumor.TALK));
            if (w != null && !w.heard) b.hear(w, dialog.getInteractionTarget().getMarket(), getPerson().getManOrWoman(), dialog.getTextPanel());
            leftBar();
            options.clearOptions();
            options.addOption(text(BrokerRumor.ASK), "dtiBrokerRumor_ask");
            options.addOption(t().text("leave"), "dtiBrokerRumor_leave");
            return true;
        }
        if ("leave".equals(action)) {
            // The talk is over: the mission, its teller and the ref go, so nothing stays in the save.
            abort();
            return true;
        }
        if ("ask".equals(action)) {
            dialog.getTextPanel().addPara(text(BrokerRumor.REPLY));
            options.clearOptions();
            options.addOption(t().text("leave"), "dtiBrokerRumor_leave");
            return true;
        }
        return false;
    }

    /** The talk happened: the bar event goes, as after an accepted mission, so the same bar does not tell a second rumor at once. */
    private void leftBar() {
        for (PortsideBarEvent e : BarEventManager.getInstance().getActive().getItems()) {
            if (e instanceof HubMissionBarEventWrapper && ((HubMissionBarEventWrapper) e).getMission() == this) {
                BarEventManager.getInstance().notifyWasInteractedWith(e);
                return;
            }
        }
    }
}
