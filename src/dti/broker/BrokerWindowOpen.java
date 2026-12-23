package dti.broker;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import dti.logic.BrokerVisit;

/** The one way into the broker window, from "See the stock" and "Visit the terraforming broker". */
public final class BrokerWindowOpen {
    private BrokerWindowOpen() {}

    /**
     * Opens the broker window on this world: picks the greeting, writes "New stock on {date}" into the Intel note,
     * keeps the stock level and the restock as seen, and shows the window over the dialog. {@code closed} runs when
     * the window closes. Returns the greeting's text id.
     */
    public static String open(InteractionDialogAPI dialog, BrokerWorld w, Runnable closed) {
        String greeting = BrokerVisit.greeting(w.windowed, w.windowLevel, w.stockLevel, w.stockEmpty(), w.seen, w.greetingTurn);
        w.greetingTurn = BrokerVisit.nextTurn(greeting, w.greetingTurn);
        w.greeting = greeting;
        w.windowed = true;
        w.windowLevel = w.stockLevel;
        w.seen = true;
        w.newStockDate = Global.getSector().getClock().createClock(w.restockAt).getDateString();
        dialog.getOptionPanel().clearOptions();
        float[] size = BrokerPanel.size();
        dialog.showCustomVisualDialog(size[0], size[1], new BrokerPanel(w, closed).delegate());
        return greeting;
    }
}
