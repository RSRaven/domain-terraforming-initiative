package dti.rules;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.OptionPanelAPI;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemKeys;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.impl.campaign.rulecmd.FireAll;
import com.fs.starfarer.api.impl.campaign.rulecmd.ShowDefaultVisual;
import com.fs.starfarer.api.util.Misc;
import dti.broker.BrokerWindowOpen;
import dti.broker.BrokerWorld;
import dti.broker.Brokers;
import dti.logic.BrokerRules;
import dti.logic.BrokerTexts;
import dti.logic.BrokerVisit;

import java.util.List;
import java.util.Map;

/**
 * The terraforming broker in a market's dialog (the dtiBroker rows of data/campaign/rules.csv). Conditions: "DtiBroker
 * canLook", "DtiBroker canVisit" (each also sets the option's text). Actions on an option: look, pay, leave, back,
 * visit, stock. The texts are broker_texts.csv.
 */
public class DtiBroker extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null || params.isEmpty()) return false;
        String command = params.get(0).getString(memoryMap);
        MarketAPI market = dialog.getInteractionTarget().getMarket();
        if (market == null) return false;
        BrokerWorld w = Brokers.get().world(market.getId());
        if (w == null) return false;
        BrokerTexts t = Brokers.texts();
        switch (command) {
            case "canLook": {
                boolean on = BrokerVisit.look(Brokers.access(), w.heard, w.unlocked, Global.getSector().getPlayerFleet().isTransponderOn(), hostile(market));
                if (on) memoryMap.get(MemKeys.LOCAL).set("$dtiBroker_lookText", t.text("visit_look"), 0f);
                return on;
            }
            case "canVisit": {
                boolean on = BrokerVisit.visit(Brokers.access(), w.unlocked);
                if (on) memoryMap.get(MemKeys.LOCAL).set("$dtiBroker_visitText", t.text("visit_broker"), 0f);
                return on;
            }
            case "look":
                look(dialog, w, t);
                return true;
            case "pay":
                pay(dialog, w, t);
                return true;
            case "leave":
                dialog.getTextPanel().addPara(t.text("visit_leave_reply"));
                backToMarket(dialog, memoryMap);
                return true;
            case "back":
                backToMarket(dialog, memoryMap);
                return true;
            case "visit":
                if (hostile(market)) {
                    dialog.getTextPanel().addPara(t.text("visit_sealed", "broker", w.brokerName()));
                    OptionPanelAPI options = dialog.getOptionPanel();
                    options.clearOptions();
                    options.addOption(t.text("leave"), "dtiBroker_back");
                    return true;
                }
                openWindow(dialog, w, memoryMap);
                return true;
            case "stock":
                openWindow(dialog, w, memoryMap);
                return true;
            default:
                return false;
        }
    }

    /** The market is hostile after the player's attack, as the game's market rows read it. */
    private static boolean hostile(MarketAPI market) {
        return market.getMemoryWithoutUpdate().getBoolean(MemFlags.MEMORY_KEY_PLAYER_HOSTILE_ACTIVITY_NEAR_MARKET);
    }

    private static void look(InteractionDialogAPI dialog, BrokerWorld w, BrokerTexts t) {
        TextPanelAPI text = dialog.getTextPanel();
        String person = w.broker.getManOrWoman(), heOrShe = Misc.ucFirst(w.broker.getHeOrShe());
        if (w.asked) {
            text.addPara(t.text("visit_again", "person", person));
        } else {
            text.addPara(t.text("visit_first", "person", person));
            text.addPara(t.text("visit_first_offer", "HeOrShe", heOrShe));
            w.asked = true;
        }
        OptionPanelAPI options = dialog.getOptionPanel();
        options.clearOptions();
        options.addOption(t.text("visit_pay"), "dtiBroker_pay");
        if (credits() < BrokerRules.UNLOCK_FEE) {
            options.setEnabled("dtiBroker_pay", false);
            options.setTooltip("dtiBroker_pay", t.text("visit_pay_short"));
        }
        options.addOption(t.text("leave"), "dtiBroker_leave");
    }

    private static void pay(InteractionDialogAPI dialog, BrokerWorld w, BrokerTexts t) {
        if (credits() < BrokerRules.UNLOCK_FEE) return;
        Global.getSector().getPlayerFleet().getCargo().getCredits().subtract(BrokerRules.UNLOCK_FEE);
        TextPanelAPI text = dialog.getTextPanel();
        text.addPara(t.text("visit_paid", "HeOrShe", Misc.ucFirst(w.broker.getHeOrShe()), "broker", w.brokerName()));
        AddRemoveCommodity.addCreditsLossText(BrokerRules.UNLOCK_FEE, text);
        w.unlocked = true;
        // The name and the face only after the payment.
        dialog.getVisualPanel().showPersonInfo(w.broker, true);
        OptionPanelAPI options = dialog.getOptionPanel();
        options.clearOptions();
        options.addOption(t.text("visit_see_stock"), "dtiBroker_stock");
        options.addOption(t.text("leave"), "dtiBroker_back");
    }

    private static float credits() {
        return Global.getSector().getPlayerFleet().getCargo().getCredits().get();
    }

    /** The broker window; when it closes, the market options come back. */
    private static void openWindow(final InteractionDialogAPI dialog, BrokerWorld w, final Map<String, MemoryAPI> memoryMap) {
        BrokerWindowOpen.open(dialog, w, () -> backToMarket(dialog, memoryMap));
    }

    private static void backToMarket(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        dialog.getOptionPanel().clearOptions();
        new ShowDefaultVisual().execute(null, dialog, Misc.tokenize(""), memoryMap);
        FireAll.fire(null, dialog, memoryMap, "PopulateOptions");
    }
}
