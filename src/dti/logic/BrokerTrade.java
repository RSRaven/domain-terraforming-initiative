package dti.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * The trades at a broker's table over a plain stock: buy, sell and swap. Each trade checks what it needs, changes the
 * stock, and says what the game must then move: the credits, the standing points, the item the player gets (always
 * with the mark, {@link BrokerRules#MARK}) and the item the player gives. A trade that cannot happen changes nothing
 * and gives null.
 */
public final class BrokerTrade {
    private BrokerTrade() {}

    /** One item of a world's stock: how many are left, and how many of those the player sold here. */
    public static class Lot {
        public final String itemId;
        public int left, soldByYou;

        public Lot(String itemId, int left) {
            this.itemId = itemId;
            this.left = left;
        }
    }

    /** What the game moves after a trade. */
    public static final class Result {
        /** Credits to the player: positive for a sale, negative for a buy or a swap fee. */
        public final int credits;
        /** Standing points the trade gives. */
        public final int points;
        /** The item the player gets, marked; null for a sale. */
        public final String got;
        /** The item the player gives, and how many; null and 0 for a buy. */
        public final String gave;
        public final int count;

        Result(int credits, int points, String got, String gave, int count) {
            this.credits = credits;
            this.points = points;
            this.got = got;
            this.gave = gave;
            this.count = count;
        }
    }

    /**
     * Buys one item of this lot at twice its base price: one left fewer. The broker's own items go first, so the
     * "sold by you" count drops only when nothing else is left. The card stays, as "Sold", until the restock.
     */
    public static Result buy(Lot lot, int basePrice, float credits) {
        int price = BrokerRules.buyPrice(basePrice);
        if (lot.left <= 0 || credits < price) return null;
        take(lot);
        return new Result(-price, 0, lot.itemId, null, 0);
    }

    /**
     * Sells {@code count} of the player's {@code carried} items of one stack at the base price. Points per item:
     * Worn 1, Pristine 3, none for a marked item. The items join this world's stock as sold by the player, Pristine
     * items too, until the restock.
     */
    public static <L extends Lot> Result sell(List<L> stock, Function<String, L> newLot, String itemId, boolean marked,
                                              int count, int carried, int basePrice) {
        if (Items.family(itemId) == null || count < 1 || count > carried) return null;
        join(stock, newLot, itemId, count);
        int points = BrokerRules.salePoints(Items.pristine(itemId), marked) * count;
        return new Result(BrokerRules.sellPrice(basePrice) * count, points, null, itemId, count);
    }

    /**
     * Swaps one of the player's items for one item of the {@code wanted} lot, for a fee of 20% of the wanted item's
     * base price. The item given must be of the same tier and another item ({@link #canGive}); it joins this world's
     * stock as sold by the player. A swap gives no points.
     */
    public static <L extends Lot> Result swap(List<L> stock, Function<String, L> newLot, Lot wanted, String giveId,
                                              int carried, int wantedBasePrice, float credits) {
        int fee = BrokerRules.swapFee(wantedBasePrice);
        if (wanted.left <= 0 || carried < 1 || !canGive(giveId, wanted.itemId) || credits < fee) return null;
        take(wanted);
        join(stock, newLot, giveId, 1);
        return new Result(-fee, BrokerRules.SWAP_POINTS, wanted.itemId, giveId, 1);
    }

    /** An item the player can give for {@code wantedId} in a swap: a DTI item of the same tier, and another item. */
    public static boolean canGive(String giveId, String wantedId) {
        return Items.family(giveId) != null && Items.family(wantedId) != null
                && Items.pristine(giveId) == Items.pristine(wantedId) && !giveId.equals(wantedId);
    }

    /** The count to sell after a press of - or +: from 1 to the items carried. */
    public static int count(int count, int delta, int carried) {
        return Math.max(1, Math.min(carried, count + delta));
    }

    /** The lots of one tier, in stock order. */
    public static <L extends Lot> List<L> tier(List<L> stock, boolean pristine) {
        List<L> out = new ArrayList<>();
        for (L l : stock) if (Items.pristine(l.itemId) == pristine) out.add(l);
        return out;
    }

    /** The items left in one tier, on all its lots. */
    public static int left(List<? extends Lot> stock, boolean pristine) {
        int n = 0;
        for (Lot l : stock) if (Items.pristine(l.itemId) == pristine) n += Math.max(0, l.left);
        return n;
    }

    private static void take(Lot lot) {
        lot.left--;
        lot.soldByYou = Math.min(lot.soldByYou, lot.left);
    }

    /** Items the player gives join the lot of the same item, or a new lot at the end. */
    private static <L extends Lot> void join(List<L> stock, Function<String, L> newLot, String itemId, int count) {
        L lot = null;
        for (L l : stock) if (l.itemId.equals(itemId)) lot = l;
        if (lot == null) {
            lot = newLot.apply(itemId);
            lot.left = 0;
            lot.soldByYou = 0;
            stock.add(lot);
        }
        lot.left += count;
        lot.soldByYou += count;
    }
}
