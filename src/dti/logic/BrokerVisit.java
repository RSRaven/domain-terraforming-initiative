package dti.logic;

/**
 * When the player can reach a broker, what the window greets with, the days to a restock, and when the standing's
 * side message comes.
 */
public final class BrokerVisit {
    private BrokerVisit() {}

    /** Game clock timestamps count milliseconds of game time. */
    public static final long MS_PER_DAY = 24L * 60L * 60L * 1000L;

    /**
     * The market option "Look for the terraforming broker": the player heard the rumor, has not paid yet, flies with
     * the transponder off, and the market is not hostile after the player's attack. {@code access}: both switches on.
     */
    public static boolean look(boolean access, boolean heard, boolean unlocked, boolean transponderOn, boolean hostile) {
        return access && heard && !unlocked && !transponderOn && !hostile;
    }

    /** The market option "Visit the terraforming broker": after the unlock, also with the transponder on or while hostile. */
    public static boolean visit(boolean access, boolean unlocked) {
        return access && unlocked;
    }

    /**
     * The greeting when the window opens ({@link BrokerWindow#greetingId}). {@code windowed}: a window opened on this
     * world before; {@code windowLevel}: the stock level at that window; {@code seen}: a window opened since the last
     * restock.
     */
    public static String greeting(boolean windowed, int windowLevel, int stockLevel, boolean stockEmpty, boolean seen, int turn) {
        return BrokerWindow.greetingId(!windowed, stockLevel, windowed && stockLevel > windowLevel, stockEmpty, !seen, turn);
    }

    /** The turn of the three other greetings moves on only when one of them was said. */
    public static int nextTurn(String greetingId, int turn) {
        return greetingId.startsWith("greet_other_") ? turn + 1 : turn;
    }

    /** The timestamp of a restock {@code days} from {@code now}. */
    public static long restockAt(long now, int days) {
        return now + days * MS_PER_DAY;
    }

    /** Whole days to a restock, rounded up; 0 when it is due. */
    public static int daysLeft(long restockAt, long now) {
        if (restockAt <= now) return 0;
        return (int) ((restockAt - now + MS_PER_DAY - 1) / MS_PER_DAY);
    }

    /** The level of the side message when points rise from {@code before} to {@code after}, or 0 for none: only after the first unlock. */
    public static int levelUp(int before, int after, boolean anyUnlocked) {
        int from = BrokerRules.level(before), to = BrokerRules.level(after);
        return anyUnlocked && to > from ? to : 0;
    }
}
