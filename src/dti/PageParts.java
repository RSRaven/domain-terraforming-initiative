package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.api.characters.MarketConditionSpecAPI;
import com.fs.starfarer.api.ui.BaseTooltipCreator;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipCreator;
import com.fs.starfarer.api.util.Misc;
import dti.logic.Survey;
import dti.ui.Ui;

/** The texts, tooltips and icons that the Your colonies and Known planets pages both read. */
final class PageParts {
    private PageParts() {}

    /** A terran world: the one planet type that is a goal of its own. */
    static final String TERRAN = Planner.TYPE + "terran";

    /** How a condition to click shows: with no mark, chosen, or the planet has it now. */
    enum Frame { NONE, LIT, NOW }

    /** A goal with no plan: the search stopped early ({@link Survey.Result#capped}), or it found no way. */
    static String noWay(Survey.Result r, String goal) {
        return r.capped ? "The search stopped early: this planet has too many ways to check, so a way to this goal may still exist."
                : "DTI finds no way to " + (Planner.CUSTOM.equals(goal) ? "these conditions" : Planner.goalName(goal)) + " here in " + Survey.MAX_STEPS + " steps or fewer."
                + (Planner.locked() ? " More DTI research opens more ways." : "");
    }

    /** A goal with no step: the planet (what: "colony" or "planet") has it, or no way was found. */
    static String noPlan(Survey.Result r, String goal, MarketAPI market, String what) {
        if (!Planner.reached(r, goal, market)) return noWay(r, goal);
        // With techs still to research, no step may only mean no researched structure.
        if (Planner.locked()) return "None of the structures you have researched takes this " + what + " closer to this goal.";
        boolean food = Planner.FOOD.equals(goal) || Planner.OCEAN.equals(goal);
        return "This " + what + (food ? " already has its best food." : " already has this goal.");
    }

    static String conditionName(String id) {
        MarketConditionSpecAPI spec = Global.getSettings().getMarketConditionSpec(id);
        return spec == null ? id : spec.getName();
    }

    /** The condition's icon, or null for one with none. */
    static String sprite(String condition) {
        MarketConditionSpecAPI spec = Global.getSettings().getMarketConditionSpec(condition);
        return spec == null || spec.getIcon() == null || spec.getIcon().isEmpty() ? null : spec.getIcon();
    }

    /** The planet's own tooltip for a condition it has (market may be null), else the name; then the state text when not null. */
    static TooltipCreator stateTip(MarketAPI market, final String id, final String state) {
        MarketConditionAPI c = market == null ? null : market.getCondition(id);
        final TooltipCreator own = c != null && c.getPlugin() != null ? Ui.conditionTip(c) : null;
        return new BaseTooltipCreator() {
            @Override
            public float getTooltipWidth(Object param) {
                return own != null ? own.getTooltipWidth(param) : 300f;
            }

            @Override
            public boolean isTooltipExpandable(Object param) {
                return own != null && own.isTooltipExpandable(param);
            }

            @Override
            public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, Object param) {
                if (own != null) own.createTooltip(tooltip, expanded, param);
                else tooltip.addPara(conditionName(id), Misc.getHighlightColor(), 0f);
                if (state != null) tooltip.addPara(state, Misc.getGrayColor(), 10f);
            }
        };
    }

    /** 1 for 100%. */
    static String percent(float hazard) {
        return Math.round(hazard * 100f) + "%";
    }

    static String stepCount(int n) {
        return n + (n == 1 ? " step" : " steps");
    }
}
