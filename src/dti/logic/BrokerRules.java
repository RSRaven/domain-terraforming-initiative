package dti.logic;

import java.util.Random;

/**
 * The numbers of the terraforming brokers: the standing levels and the stock each level shows, the standing points,
 * the prices, the unlock fee and the days between restocks.
 */
public final class BrokerRules {
    private BrokerRules() {}

    /** The highest level, Trusted. */
    public static final int TOP = 5;
    /** Per level, from level 1: the points it needs, the Worn items and the Pristine items of each world's stock. */
    private static final int[][] LEVELS = {
            {0, 2, 0},
            {8, 3, 0},
            {20, 4, 0},
            {35, 5, 0},
            {55, 5, 1},
    };

    /** The fee of the first visit, paid once per world. */
    public static final int UNLOCK_FEE = 100000;
    /** Days from one restock of a world to the next: a new draw each time, both ends possible. */
    public static final int RESTOCK_MIN = 60, RESTOCK_MAX = 90;

    /** The level of these points: 1 to {@link #TOP}. */
    public static int level(int points) {
        int level = 1;
        while (level < TOP && points >= LEVELS[level][0]) level++;
        return level;
    }

    /** The points a level needs: 0 for level 1. */
    public static int threshold(int level) {
        return LEVELS[clamp(level) - 1][0];
    }

    /** The points the next level needs, or -1 at the top level. */
    public static int next(int level) {
        return clamp(level) >= TOP ? -1 : threshold(clamp(level) + 1);
    }

    /** The Worn items in each world's stock at this level. */
    public static int worn(int level) {
        return LEVELS[clamp(level) - 1][1];
    }

    /** The Pristine items in each world's stock at this level. */
    public static int pristine(int level) {
        return LEVELS[clamp(level) - 1][2];
    }

    /** The text id of the level's name (broker_texts.csv). */
    public static String nameId(int level) {
        return "level_" + clamp(level);
    }

    private static int clamp(int level) {
        return Math.max(1, Math.min(TOP, level));
    }

    /** A finished terraforming project, or one step of a repeat structure, or a finished contract: a tier 2 structure gives 2. */
    public static int projectPoints(boolean tier2) {
        return tier2 ? 2 : 1;
    }

    /** An item sold to a broker: Worn 1, Pristine 3, none for an item bought from a broker. */
    public static int salePoints(boolean pristine, boolean marked) {
        if (marked) return 0;
        return pristine ? 3 : 1;
    }

    /** The data of a SpecialItemData that marks a DTI item as bought from a broker: every item a broker gives carries it. */
    public static final String MARK = "dti_broker_bought";

    /** An item's data marks it as bought from a broker. */
    public static boolean marked(Object data) {
        return MARK.equals(data);
    }

    /** A swap is a trade, not a sale. */
    public static final int SWAP_POINTS = 0;

    /** The points after a gain: points are never lost, so a negative gain changes nothing. */
    public static int add(int points, int gain) {
        long sum = (long) points + Math.max(0, gain);
        return (int) Math.min(Integer.MAX_VALUE, sum);
    }

    /** A broker sells at twice the item's base price. */
    public static int buyPrice(int basePrice) {
        return basePrice * 2;
    }

    /** A broker buys at the base price, as the game's black market. */
    public static int sellPrice(int basePrice) {
        return basePrice;
    }

    /** The fee of a swap: 20% of the base price of the item the player gets. */
    public static int swapFee(int basePrice) {
        return basePrice / 5;
    }

    /** The days to a world's next restock: 60 to 90, both ends possible. */
    public static int restockDays(Random random) {
        return RESTOCK_MIN + random.nextInt(RESTOCK_MAX - RESTOCK_MIN + 1);
    }
}
