package dti.logic;

import java.util.function.Function;

/**
 * The money the plans may spend: the terraforming fund, and what Pay up to here set aside for a plan. The plans take
 * in the plan order the player sets, the top plan first, each plan's steps in order: a step takes from its plan's own
 * money first, then from the fund. The first price it cannot pay stops it: every later step, in that plan and in the
 * plans below it, waits for that one; a step its plan's own money pays waits only for its own plan.
 */
public final class Budget {
    public static final String EARLIER = "Waits: an earlier step pays first";

    private final Function<Float, String> money;
    private float left;
    /** The money set aside for the plan now taking; a step of it could not be paid. */
    private float own;
    private boolean waits;
    /** The plan now taking, counted from 1, and its colony. */
    private int plan = 1;
    private String colony;
    /** The plan whose price could not be paid, and its colony; 0 while none. */
    private int stopped;
    private String stoppedAt;
    private float needs;

    /** money writes an amount of credits for the player. */
    public Budget(float fund, Function<Float, String> money) {
        this.money = money;
        left = fund;
    }

    /** The next plan takes from now on, with the money set aside for it. */
    public void plan(String colony, float own) {
        plan++;
        this.colony = colony;
        this.own = own;
        waits = false;
    }

    /** Takes the price of the plan's next step: null when it is paid, else why the step waits. */
    public String take(float price) {
        if (waits) return EARLIER;
        if (price <= own) {
            own -= price;
            return null;
        }
        float rest = price - own;
        if (stopped == 0 && rest <= left) {
            left -= rest;
            own = 0f;
            return null;
        }
        // The plan pays its steps in order: the steps after this one wait for it, its own money or not.
        waits = true;
        if (stopped != 0) return "Waits: the plan at " + stoppedAt + " pays first";
        stopped = plan;
        stoppedAt = colony;
        needs = rest - left;
        return "Cannot start: the fund needs " + money.apply(needs) + " more";
    }

    public float left() {
        return left;
    }

    /** The plan taking now could not pay a step. */
    public boolean stoppedHere() {
        return stopped == plan;
    }

    /** The credits the step that stopped the budget needs more; 0 while none stopped it. */
    public float needs() {
        return needs;
    }
}
