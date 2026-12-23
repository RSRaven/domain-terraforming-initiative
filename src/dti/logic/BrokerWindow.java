package dti.logic;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * Every label of the broker window whose words or state depend on the game: the standing box, the stock cards, the
 * cargo rows, the swap and the broker's lines. A fixed label is read straight from the texts by id: window_title,
 * leave, broker_post, standing_heading, stock_worn_heading, stock_pristine_heading, card_locked, card_locked_text,
 * card_buy, card_swap, card_cancel_swap, cargo_heading, cargo_line, cargo_minus, cargo_plus, cargo_sell,
 * cargo_empty, cargo_footer, swap_heading, swap_confirm, swap_cancel, swap_bar_line, item_mark.
 * <p>
 * Prices come in already written as the game writes credits (100,000¢). Two levels matter: the standing level now
 * ({@code level}), and the level this world's stock was rolled at ({@code stockLevel}), which the stock shows until
 * the next restock.
 */
public final class BrokerWindow {
    private final BrokerTexts t;

    public BrokerWindow(BrokerTexts texts) {
        this.t = texts;
    }

    public BrokerTexts texts() {
        return t;
    }

    /** The window's full size, and the margin it keeps from the screen's edges when the screen is smaller. */
    public static final float WIDTH = 1600f, HEIGHT = 900f, MARGIN = 40f;

    /** The window's width and height on a screen of this size (the game's UI units): the full size, or the screen less the margin. */
    public static float[] size(float screenWidth, float screenHeight) {
        return new float[]{Math.min(WIDTH, screenWidth - MARGIN), Math.min(HEIGHT, screenHeight - MARGIN)};
    }

    // The top bar and the standing box.

    /** "{world}, {system} system". */
    public String place(String world, String system) {
        return t.text("window_place", "world", world, "system", system);
    }

    public String credits(String credits) {
        return t.text("window_credits", "credits", credits);
    }

    public String levelName(int level) {
        return t.text(BrokerRules.nameId(level));
    }

    /** "Level 3 · Regular", for the standing level now. */
    public String level(int points) {
        int level = BrokerRules.level(points);
        return t.text("standing_level", "n", String.valueOf(level), "level", levelName(level));
    }

    /** "12 / 20 points", or at the top level "60 points · highest level". */
    public String points(int points) {
        int next = BrokerRules.next(BrokerRules.level(points));
        if (next < 0) return t.text("standing_points_top", "points", String.valueOf(points));
        return t.text("standing_points", "points", String.valueOf(points), "next", String.valueOf(next));
    }

    /** The share of the way from this level to the next, 0 to 1, for the bar; 1 at the top level. */
    public static float progress(int points) {
        int level = BrokerRules.level(points), next = BrokerRules.next(level);
        if (next < 0) return 1f;
        int from = BrokerRules.threshold(level);
        return Math.max(0f, Math.min(1f, (points - from) / (float) (next - from)));
    }

    /** What the next level gives; during a swap, that a swap gives no points. */
    public String nextLevel(int points, boolean swapping) {
        if (swapping) return t.text("standing_swap");
        return t.text(BrokerRules.level(points) >= BrokerRules.TOP ? "standing_top" : "standing_next");
    }

    /** "Your new level shows here at the restock." when the level rose after this world's last restock, else null. */
    public String pending(int points, int stockLevel) {
        return BrokerRules.level(points) > stockLevel ? t.text("standing_pending") : null;
    }

    /** "New stock here in 12 days." ("in 1 day"); a restock due today reads as 1 day. */
    public String restock(int days) {
        if (days <= 1) return t.text("standing_restock_one");
        return t.text("standing_restock", "days", String.valueOf(days));
    }

    /** The standing box tooltip: a paragraph, 4 bullet lines, then the levels line. */
    public List<String> standingTooltip() {
        return Arrays.asList(t.text("standing_tip"), t.text("standing_tip_projects"), t.text("standing_tip_contracts"),
                t.text("standing_tip_sales"), t.text("standing_tip_never_lost"), t.text("standing_tip_levels"));
    }

    // The stock.

    public String tier(boolean pristine) {
        return t.text(pristine ? "tier_pristine" : "tier_worn");
    }

    /**
     * The line of a stock row: "{n} items in this stock. ...", "1 item" for 1. For the Worn row, {@code items} counts
     * the Worn items left in the stock, on all its cards, those sold by the player included; the same for the
     * Pristine row below level 5.
     */
    public String stockLine(int items) {
        if (items == 1) return t.text("stock_worn_line_one");
        return t.text("stock_worn_line", "n", String.valueOf(items));
    }

    /**
     * The Pristine row's line. At a stock level with Pristine stock: "Rare stock, for trusted buyers.". Below it, a
     * Pristine item the player sold or swapped in is in the stock: the stock line with the Pristine items left
     * ({@code pristineLeft}); with none, "No Pristine item at your standing.".
     */
    public String pristineLine(int stockLevel, int pristineLeft) {
        if (BrokerRules.pristine(stockLevel) > 0) return t.text("stock_pristine_line");
        return pristineLeft > 0 ? stockLine(pristineLeft) : t.text("stock_pristine_none");
    }

    /**
     * The Pristine row shows the locked card while this world's stock level gives no Pristine item, also beside the
     * cards of Pristine items the player sold or swapped in: level 5 still opens the broker's own Pristine stock.
     */
    public static boolean locked(int stockLevel) {
        return BrokerRules.pristine(stockLevel) == 0;
    }

    /**
     * A card's status: "Swapping" for the card picked for a swap; "Sold" when none is left; else "Worn · 2 left",
     * with "· sold by you" when the player sold one of them here ("Worn · sold by you" for the last one).
     */
    public String cardStatus(boolean pristine, int left, boolean soldByYou, boolean swapping) {
        if (swapping) return t.text("card_swapping");
        if (left <= 0) return t.text("card_sold");
        String tier = tier(pristine), n = String.valueOf(left);
        if (!soldByYou) return t.text("card_left", "tier", tier, "n", n);
        if (left == 1) return t.text("card_sold_by_you", "tier", tier);
        return t.text("card_left_sold_by_you", "tier", tier, "n", n);
    }

    /** The effect line of an item: Worn speed; Pristine speed and more yield or fewer goods. */
    public String effect(String itemId) {
        if (!Items.pristine(itemId)) return t.text("card_effect_worn");
        return t.text(Items.yields(itemId) ? "card_effect_yield" : "card_effect_goods");
    }

    /** "Fits: {structures}", the names already joined. */
    public String fits(String structures) {
        return t.text("card_fits", "structures", structures);
    }

    /** The grey tooltip of Buy when the credits do not cover the price, else null. */
    public String buyTooltip(float credits, int price) {
        return credits < price ? t.text("card_buy_short") : null;
    }

    /** The buttons of a stock card: Buy and Swap while in stock, Cancel swap on the card picked for a swap, none when sold. */
    public List<String> cardButtons(int left, boolean swapping) {
        if (swapping) return Collections.singletonList(t.text("card_cancel_swap"));
        if (left <= 0) return Collections.emptyList();
        return Arrays.asList(t.text("card_buy"), t.text("card_swap"));
    }

    /** Swap is live when the cargo holds an item it can give for {@code wantedId}: the same tier, another item. */
    public static boolean canSwap(Collection<String> cargoItemIds, String wantedId) {
        for (String id : cargoItemIds) if (BrokerTrade.canGive(id, wantedId)) return true;
        return false;
    }

    /**
     * The grey tooltip of Swap when the cargo holds no item to give for {@code wantedId} ({@link #canSwap}), or when the
     * credits do not cover the fee; else null.
     */
    public String swapTooltip(Collection<String> cargoItemIds, String wantedId, float credits, int fee) {
        if (!canSwap(cargoItemIds, wantedId)) return t.text("card_swap_none", "tier", tier(Items.pristine(wantedId)));
        return confirmTooltip(credits, fee);
    }

    // The cargo and the sale.

    public String sellFor(String price) {
        return t.text("cargo_sell_for", "price", price);
    }

    /** "+1 point", "+3 points", or "Bought from a broker · no points" for a marked item. */
    public String rowPoints(boolean pristine, boolean marked) {
        if (marked) return t.text("cargo_marked");
        int points = BrokerRules.salePoints(pristine, false);
        return points == 1 ? t.text("cargo_point") : t.text("cargo_points", "n", String.valueOf(points));
    }

    /** The Sell tooltip: "2 items for 100,000¢ and 2 standing points.", with "1 item", "1 standing point", "no standing points". */
    public String sellTooltip(int items, String total, int points) {
        String i = items == 1 ? t.text("sell_items_one") : t.text("sell_items", "n", String.valueOf(items));
        String p = points <= 0 ? t.text("sell_points_none")
                : points == 1 ? t.text("sell_points_one") : t.text("sell_points", "n", String.valueOf(points));
        return t.text("sell_tip", "items", i, "total", total, "points", p);
    }

    // The swap.

    /** The stock row line in place of the Worn or Pristine line: "Swap for the {item}. ...". */
    public String swapStockLine(String itemName) {
        return t.text("swap_stock_line", "item", itemName);
    }

    /** "Only Worn items: a swap keeps the tier." */
    public String swapLine(boolean pristine) {
        return t.text("swap_line", "tier", tier(pristine));
    }

    /** A cargo row during a swap: its note, and whether it is grey (it cannot be given). */
    public static final class SwapRow {
        public final String note;
        public final boolean grey;

        SwapRow(String note, boolean grey) {
            this.note = note;
            this.grey = grey;
        }
    }

    /**
     * A cargo row during a swap for {@code wantedId}: another tier or the same item is grey ("Not the same tier",
     * "The same item"); else "{n} in cargo", with "· bought from a broker" for a marked stack.
     */
    public SwapRow swapRow(String rowItemId, boolean marked, int count, String wantedId) {
        if (Items.pristine(rowItemId) != Items.pristine(wantedId)) return new SwapRow(t.text("swap_other_tier"), true);
        if (rowItemId.equals(wantedId)) return new SwapRow(t.text("swap_same_item"), true);
        String n = String.valueOf(count);
        return new SwapRow(marked ? t.text("swap_in_cargo_marked", "n", n) : t.text("swap_in_cargo", "n", n), false);
    }

    /** The button of a row that can be given: "Give this", or "Selected" for the picked one. */
    public String swapButton(boolean selected) {
        return t.text(selected ? "swap_selected" : "swap_give");
    }

    /** "You give {give} · You get {get} · Fee {fee}". */
    public String swapBar(String give, String get, String fee) {
        return t.text("swap_bar", "give", give, "get", get, "fee", fee);
    }

    /** The grey tooltip of Confirm swap when the credits do not cover the fee, else null. */
    public String confirmTooltip(float credits, int fee) {
        return credits < fee ? t.text("swap_fee_short") : null;
    }

    // The broker's lines.

    /**
     * The greeting when the window opens: the first row that fits. {@code firstWindow}: the first window after the
     * unlock. {@code newLevelHere}: the stock shows a higher level than at the last window on this world.
     * {@code stockEmpty}: nothing left in the stock. {@code newStock}: the first window after a restock. {@code turn}
     * counts the other visits, for the three lines in turn.
     */
    public String greeting(boolean firstWindow, int stockLevel, boolean newLevelHere, boolean stockEmpty, boolean newStock, int turn) {
        return t.text(greetingId(firstWindow, stockLevel, newLevelHere, stockEmpty, newStock, turn));
    }

    public static String greetingId(boolean firstWindow, int stockLevel, boolean newLevelHere, boolean stockEmpty, boolean newStock, int turn) {
        if (firstWindow) return "greet_first";
        if (newLevelHere && stockLevel >= BrokerRules.TOP) return "greet_level5";
        if (newLevelHere) return "greet_new_level";
        if (stockEmpty) return "greet_empty";
        if (newStock) return "greet_restock";
        return "greet_other_" + (Math.floorMod(turn, 3) + 1);
    }

    public String swapStart() {
        return t.text("greet_swap");
    }

    public String replyBuy(boolean pristine) {
        return t.text(pristine ? "reply_buy_pristine" : "reply_buy_worn");
    }

    public String replySale(boolean marked) {
        return t.text(marked ? "reply_sale_marked" : "reply_sale");
    }

    public String replySwap() {
        return t.text("reply_swap");
    }

    // The side message when the standing rises (not a window text, but built from the same level names).

    /** "Standing with the brokers: Regular". */
    public String levelUpTitle(int level) {
        return t.text("msg_level_title", "level", levelName(level));
    }

    /** The two lines of the level-up message; the top level has its own pair. */
    public List<String> levelUpLines(int level) {
        if (level >= BrokerRules.TOP) return Arrays.asList(t.text("msg_level_5"), t.text("msg_level_5_more"));
        return Arrays.asList(t.text("msg_level_" + Math.max(2, level)), t.text("msg_level_more"));
    }
}
