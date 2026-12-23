package dti.console;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import dti.broker.BrokerWorld;
import dti.broker.Brokers;
import dti.logic.BrokerRules;
import dti.logic.BrokerTexts;
import dti.logic.BrokerWorlds;
import org.lazywizard.console.BaseCommand;
import org.lazywizard.console.CommonStrings;
import org.lazywizard.console.Console;

import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * DTI_BlackMarket list|rumor|unlock|restock|points &lt;n&gt;: for tests. The texts are the console rows of
 * broker_texts.csv. With the brokers or terraforming content off, it only says so.
 */
public class DtiBlackMarket implements BaseCommand {
    @Override
    public CommandResult runCommand(String args, CommandContext context) {
        if (!context.isInCampaign()) {
            Console.showMessage(CommonStrings.ERROR_CAMPAIGN_ONLY);
            return CommandResult.WRONG_CONTEXT;
        }
        String[] words = args.trim().toLowerCase().split("\\s+");
        BrokerTexts t = Brokers.texts();
        if (!Brokers.access()) {
            Console.showMessage(t.text("console_off"));
            return CommandResult.SUCCESS;
        }
        Brokers b = Brokers.get();
        switch (words[0]) {
            case "list":
                if (words.length != 1) return CommandResult.BAD_SYNTAX;
                for (BrokerWorld w : b.worlds) {
                    String state = w.unlocked ? "console_unlocked" : w.heard ? "console_heard" : "console_not_heard";
                    Console.showMessage(t.text("console_list", "world", w.name, "system", w.system, "kind",
                            t.text(w.kind == BrokerWorlds.Kind.PIRATE ? "console_pirate" : "console_free_port"), "state", t.text(state),
                            "days", String.valueOf(w.daysToRestock())));
                }
                Console.showMessage(t.text("console_standing", "points", String.valueOf(b.points), "n", String.valueOf(b.level()),
                        "level", t.text(BrokerRules.nameId(b.level()))));
                return CommandResult.SUCCESS;
            case "rumor":
                if (words.length != 1) return CommandResult.BAD_SYNTAX;
                return rumor(b, context.getMarket(), t);
            case "unlock":
                if (words.length != 1) return CommandResult.BAD_SYNTAX;
                return unlock(b, context.getMarket(), t);
            case "restock":
                if (words.length != 1) return CommandResult.BAD_SYNTAX;
                Console.showMessage(t.text("console_restock", "n", String.valueOf(b.restockAll(new Random()))));
                return CommandResult.SUCCESS;
            case "points":
                if (words.length != 2) return CommandResult.BAD_SYNTAX;
                int n;
                try {
                    n = Integer.parseInt(words[1]);
                } catch (NumberFormatException e) {
                    return CommandResult.BAD_SYNTAX;
                }
                // Through the one way points come, so a new level sends its message.
                b.addPoints(n);
                Console.showMessage(t.text("console_points", "points", String.valueOf(b.points), "n", String.valueOf(b.level())));
                return CommandResult.SUCCESS;
            default:
                return CommandResult.BAD_SYNTAX;
        }
    }

    /** The rumor of one broker not heard of, told in the bar of the market docked at, or of a random market that has no broker. */
    private static CommandResult rumor(Brokers b, MarketAPI docked, BrokerTexts t) {
        Random random = new Random();
        BrokerWorld w = b.nextRumor(random);
        if (w == null) {
            Console.showMessage(t.text("console_rumor_none"));
            return CommandResult.SUCCESS;
        }
        MarketAPI bar = docked != null && b.world(docked.getId()) == null ? docked : null;
        if (bar == null) {
            List<MarketAPI> markets = Global.getSector().getEconomy().getMarketsCopy();
            Collections.shuffle(markets, random);
            for (MarketAPI m : markets) {
                if (!m.isHidden() && m.getPrimaryEntity() != null && b.world(m.getId()) == null) {
                    bar = m;
                    break;
                }
            }
        }
        if (bar == null) bar = w.market();
        b.hear(w, bar, random.nextBoolean() ? "man" : "woman", null);
        Console.showMessage(t.text("console_rumor", "world", w.name));
        return CommandResult.SUCCESS;
    }

    /** Docked: the broker of this market. Not docked: every broker heard of. */
    private static CommandResult unlock(Brokers b, MarketAPI docked, BrokerTexts t) {
        int n = 0;
        for (BrokerWorld w : b.worlds) {
            boolean pick = docked != null ? w.marketId.equals(docked.getId()) : w.heard;
            if (!pick || w.unlocked) continue;
            b.unlock(w, null);
            Console.showMessage(t.text("console_unlock", "world", w.name));
            n++;
        }
        if (n == 0) Console.showMessage(t.text("console_unlock_none"));
        return CommandResult.SUCCESS;
    }
}
