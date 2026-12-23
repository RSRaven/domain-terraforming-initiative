package dti.broker;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SpecialItemSpecAPI;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.comm.CommMessageAPI.MessageClickAction;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.impl.campaign.intel.MessageIntel;
import com.fs.starfarer.api.util.Misc;
import dti.DtiData;
import dti.DtiSettings;
import dti.logic.BrokerRules;
import dti.logic.BrokerRumor;
import dti.logic.BrokerStock;
import dti.logic.BrokerTexts;
import dti.logic.BrokerVisit;
import dti.logic.BrokerWindow;
import dti.logic.BrokerWorlds;
import dti.logic.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;

/**
 * The terraforming brokers of one game: the 4 worlds, the standing points and the rumors given. Kept in the sector's
 * persistent data; a save from before 0.5.5 picks its worlds on its first load and starts at 0 points.
 */
public class Brokers {
    static final String KEY = "dti_brokers";
    /** The LunaLib switch of the brokers. */
    public static final String SETTING = "dti_brokers";

    public final List<BrokerWorld> worlds = new ArrayList<>();
    public int points;
    /** Rumors heard so far: the next one takes the next of the 4 versions. */
    public int rumorsGiven;

    /** The brokers of this game, made on the first call. */
    public static Brokers get() {
        Object o = Global.getSector().getPersistentData().get(KEY);
        if (o instanceof Brokers) return (Brokers) o;
        Brokers b = new Brokers();
        Random random = new Random();
        for (BrokerWorlds.Pick p : BrokerWorlds.pick(candidates(), random)) {
            MarketAPI m = Global.getSector().getEconomy().getMarket(p.marketId);
            BrokerWorld w = new BrokerWorld(m, p.kind);
            b.restock(w, random);
            b.worlds.add(w);
        }
        Global.getSector().getPersistentData().put(KEY, b);
        return b;
    }

    /** Both switches on: terraforming content and the brokers. */
    public static boolean access() {
        return DtiSettings.terraforming() && DtiSettings.on(SETTING);
    }

    public static BrokerTexts texts() {
        return DtiData.brokerTexts();
    }

    /** The world of this market, or null. */
    public BrokerWorld world(String marketId) {
        for (BrokerWorld w : worlds) if (w.marketId.equals(marketId)) return w;
        return null;
    }

    public boolean anyUnlocked() {
        for (BrokerWorld w : worlds) if (w.unlocked) return true;
        return false;
    }

    public int level() {
        return BrokerRules.level(points);
    }

    /** The markets a broker could trade at, in plain rows for {@link BrokerWorlds}. */
    static List<BrokerWorlds.Candidate> candidates() {
        List<BrokerWorlds.Candidate> out = new ArrayList<>();
        for (MarketAPI m : Global.getSector().getEconomy().getMarketsCopy()) {
            if (m.getPrimaryEntity() == null) continue;
            boolean player = m.isPlayerOwned() || Factions.PLAYER.equals(m.getFactionId());
            out.add(new BrokerWorlds.Candidate(m.getId(), Factions.PIRATES.equals(m.getFactionId()), m.isFreePort(), m.isHidden(), player));
        }
        return out;
    }

    /** The 12 item families, from the game's Worn item specs. */
    static List<String> families() {
        TreeSet<String> out = new TreeSet<>();
        for (SpecialItemSpecAPI s : Global.getSettings().getAllSpecialItemSpecs()) {
            String f = Items.family(s.getId());
            if (f != null && !Items.pristine(s.getId())) out.add(f);
        }
        return new ArrayList<>(out);
    }

    /** A new stock at the level now, and a new 60 to 90 day draw. */
    void restock(BrokerWorld w, Random random) {
        w.stock.clear();
        w.stockLevel = level();
        for (String id : BrokerStock.roll(w.stockLevel, families(), random)) w.stock.add(new BrokerWorld.Stock(id, 1));
        w.restockAt = BrokerVisit.restockAt(Global.getSector().getClock().getTimestamp(), BrokerRules.restockDays(random));
        w.seen = false;
    }

    /** A finished terraforming project or contract, or one step of a repeat structure. */
    public static void projectDone(boolean tier2) {
        get().addPoints(BrokerRules.projectPoints(tier2));
    }

    /** Points never go down; a new level sends the side message once a broker is unlocked. */
    public void addPoints(int gain) {
        int before = points;
        points = BrokerRules.add(points, gain);
        int level = BrokerVisit.levelUp(before, points, anyUnlocked());
        if (level > 0 && access()) levelUpMessage(level);
    }

    private void levelUpMessage(int level) {
        BrokerWindow window = new BrokerWindow(texts());
        MessageIntel intel = new MessageIntel(window.levelUpTitle(level), Misc.getBasePlayerColor());
        for (String line : window.levelUpLines(level)) intel.addLine(BaseIntelPlugin.BULLET + line);
        intel.setIcon(Global.getSector().getPlayerFaction().getCrest());
        intel.setSound(BaseIntelPlugin.getSoundStandardUpdate());
        BrokerIntel note = null;
        for (BrokerWorld w : worlds) if (w.unlocked && w.intel != null && note == null) note = w.intel;
        Global.getSector().getCampaignUI().addMessage(intel, MessageClickAction.INTEL_TAB, note);
    }

    /** The world the next rumor names, or null when every broker is heard of. */
    public BrokerWorld nextRumor(Random random) {
        List<String> ids = new ArrayList<>(), heard = new ArrayList<>();
        for (BrokerWorld w : worlds) {
            if (w.market() == null) continue;
            ids.add(w.marketId);
            if (w.heard) heard.add(w.marketId);
        }
        String id = BrokerRumor.next(ids, heard, random);
        return id == null ? null : world(id);
    }

    /** The rumor of a world is heard: the world, the bar and the teller go into its Intel note. */
    public void hear(BrokerWorld w, MarketAPI bar, String teller, TextPanelAPI text) {
        w.heard = true;
        w.barWorld = bar.getName();
        w.teller = teller;
        w.rumorWorld = w.name;
        w.rumorSystem = w.system;
        rumorsGiven++;
        BrokerIntel.ensure(w, text);
    }

    /** For tests: the broker is heard of and unlocked, with its Intel note. */
    public void unlock(BrokerWorld w, TextPanelAPI text) {
        w.heard = true;
        w.unlocked = true;
        BrokerIntel.ensure(w, text);
    }

    /** For tests: every world is due now and restocks, as on its own restock day. Returns the number of worlds. */
    public int restockAll(Random random) {
        long now = Global.getSector().getClock().getTimestamp();
        for (BrokerWorld w : worlds) w.restockAt = now;
        daily(random);
        // A note that shows "New stock on {date}" gets the new date, as a window would write it.
        for (BrokerWorld w : worlds) {
            if (w.newStockDate != null) w.newStockDate = Global.getSector().getClock().createClock(w.restockAt).getDateString();
        }
        return worlds.size();
    }

    /** Each day: restock the worlds that are due, and move a broker whose world was destroyed. */
    void daily(Random random) {
        long now = Global.getSector().getClock().getTimestamp();
        for (BrokerWorld w : worlds) {
            w.refreshNames();
            if (w.restockAt > now) continue;
            if (w.destroyed()) move(w, random);
            restock(w, random);
        }
    }

    private void move(BrokerWorld w, Random random) {
        List<String> taken = new ArrayList<>();
        for (BrokerWorld o : worlds) taken.add(o.marketId);
        BrokerWorlds.Pick p = BrokerWorlds.replace(w.kind, candidates(), taken, random);
        if (p == null) return;
        String old = w.name;
        // The player knows of the old world only after the rumor.
        if (w.heard) w.oldWorld = old;
        w.moveTo(Global.getSector().getEconomy().getMarket(p.marketId), p.kind);
        // With the brokers off, no broker gets in touch.
        if (!access()) return;
        BrokerTexts t = texts();
        MessageIntel intel;
        if (w.unlocked) {
            intel = new MessageIntel(t.text("msg_moved_title", "broker", w.brokerName()), Misc.getBasePlayerColor());
            intel.addLine(BaseIntelPlugin.BULLET + t.text("msg_moved", "oldWorld", old, "world", w.name, "system", w.system));
        } else if (w.heard) {
            intel = new MessageIntel(t.text("msg_moved_rumor_title", "oldWorld", old), Misc.getBasePlayerColor());
            intel.addLine(BaseIntelPlugin.BULLET + t.text("msg_moved_rumor", "world", w.name, "system", w.system));
        } else {
            return;
        }
        intel.setIcon(Global.getSector().getPlayerFaction().getCrest());
        intel.setSound(BaseIntelPlugin.getSoundStandardUpdate());
        Global.getSector().getCampaignUI().addMessage(intel, MessageClickAction.INTEL_TAB, w.intel);
    }

    /** Once a day, on the game clock. */
    public static final class Daily implements EveryFrameScript {
        private float days;

        @Override
        public boolean isDone() {
            return false;
        }

        @Override
        public boolean runWhilePaused() {
            return false;
        }

        @Override
        public void advance(float amount) {
            days += Global.getSector().getClock().convertToDays(amount);
            if (days < 1f) return;
            days = 0f;
            get().daily(new Random());
        }
    }
}
