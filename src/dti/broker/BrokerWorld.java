package dti.broker;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import dti.logic.BrokerTrade;
import dti.logic.BrokerVisit;
import dti.logic.BrokerWorlds;

import java.util.ArrayList;
import java.util.List;

/** One broker's world and all the player knows and has done there. Saved with the game inside {@link Brokers}. */
public class BrokerWorld {
    /** One item of the stock: how many are left, and how many of those the player sold here. */
    public static class Stock extends BrokerTrade.Lot {
        Stock(String itemId, int left) {
            super(itemId, left);
        }
    }

    public String marketId;
    public BrokerWorlds.Kind kind;
    /** The world's and its system's names, kept for the texts after the world is destroyed. */
    public String name, system;
    public final PersonAPI broker;
    public boolean heard, unlocked;
    /** The player looked for the broker before and has not paid: the "back again" text. */
    public boolean asked;
    public final List<Stock> stock = new ArrayList<>();
    /** The game clock timestamp of the next restock. */
    public long restockAt;
    /** The standing level the stock was rolled at. */
    public int stockLevel;
    /** A window opened here before; the stock level at the last window; a window opened since the last restock. */
    public boolean windowed, seen;
    public int windowLevel;
    /** The turn of the three other greetings. */
    public int greetingTurn;
    /** The greeting of the window open now. */
    public String greeting;
    /** "New stock on {date}": the date of the restock, written when a window opens; null before the first window. */
    public String newStockDate;
    /** The world the broker last left when it was destroyed, once the player knows of the broker; null before. */
    public String oldWorld;
    /** The rumor: the bar's world, the teller's "man" or "woman", and the world and system the teller named. */
    public String barWorld, teller, rumorWorld, rumorSystem;
    /** The Intel note, made when the rumor is heard. */
    public BrokerIntel intel;

    BrokerWorld(MarketAPI market, BrokerWorlds.Kind kind) {
        this.kind = kind;
        moveTo(market, kind);
        broker = market.getFaction().createRandomPerson();
    }

    void moveTo(MarketAPI market, BrokerWorlds.Kind kind) {
        marketId = market.getId();
        this.kind = kind;
        name = market.getName();
        system = system(market);
    }

    static String system(MarketAPI market) {
        return market.getStarSystem() == null ? market.getContainingLocation().getName() : market.getStarSystem().getBaseName();
    }

    /** The market while it is in the economy, else null. */
    public MarketAPI market() {
        MarketAPI m = Global.getSector().getEconomy().getMarket(marketId);
        return m == null || !m.isInEconomy() ? null : m;
    }

    /** Gone from the economy, or decivilized. */
    boolean destroyed() {
        MarketAPI m = market();
        return m == null || m.hasCondition(Conditions.DECIVILIZED);
    }

    /** Keeps the names up to date while the world lives. */
    void refreshNames() {
        MarketAPI m = market();
        if (m == null) return;
        name = m.getName();
        system = system(m);
    }

    public boolean stockEmpty() {
        for (Stock s : stock) if (s.left > 0) return false;
        return true;
    }

    public int daysToRestock() {
        return BrokerVisit.daysLeft(restockAt, Global.getSector().getClock().getTimestamp());
    }

    /** The broker's name, "Ilse Varga". */
    public String brokerName() {
        return broker.getNameString();
    }
}
