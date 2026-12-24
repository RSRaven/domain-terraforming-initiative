package dti;

import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.Fonts;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation;
import com.fs.starfarer.api.util.Misc;
import dti.ProjectsIntel.Page;
import dti.ProjectsIntel.Pick;
import dti.ui.Ui;
import dti.ui.Ui.Look;

/**
 * What every page of the DTI Projects entry sits in: the grid behind, and the bar on top with the page buttons and the
 * terraforming fund.
 */
final class PlannerFrame {
    private PlannerFrame() {}

    /** What the bar shows. */
    static final class View {
        final Page page;
        final int fund;
        final float credits;

        View(Page page, int fund, float credits) {
            this.page = page;
            this.fund = fund;
            this.credits = credits;
        }
    }

    /** The gap between the boxes of a page. */
    static final float GAP = 10f;
    private static final float BAR_H = 46f, PAD = 10f, PAGE_H = 30f;

    /** A panel this narrow leaves out what its tooltips tell too. */
    static boolean small(float width) {
        return width < 1100f;
    }

    /** Draws the frame and returns the panel for the page, as large as what is left. view null: no bar, before the planner's unlock. */
    static CustomPanelAPI draw(CustomPanelAPI panel, float width, float height, View view) {
        panel.addComponent(panel.createCustomPanel(width, height, new Ui.Grid())).inTL(0f, 0f);
        float top = 0f;
        if (view != null) {
            bar(panel, width, view);
            top = BAR_H + GAP;
        }
        CustomPanelAPI page = panel.createCustomPanel(width, height - top, null);
        panel.addComponent(page).inTL(0f, top);
        return page;
    }

    private static void bar(CustomPanelAPI panel, float width, View v) {
        CustomPanelAPI bar = Ui.box(panel, 0f, 0f, width, BAR_H, Ui.BOX, Ui.FRAME);
        Page[] pages = {Page.PROJECTS, Page.COLONIES, Page.KNOWN};
        String[] names = {"Projects", "Your colonies", "Known planets"};
        float x = PAD;
        for (int i = 0; i < pages.length; i++) {
            float w = Ui.buttonWidth(names[i]) + (small(width) ? 0f : 10f);
            Ui.button(bar, names[i], pages[i], pages[i] == v.page ? Look.CHOSEN : Look.LIVE, null, x, (BAR_H - PAGE_H) / 2f, w, PAGE_H);
            x += w + 6f;
        }
        fund(bar, width, v);
    }

    /** The fund at the right end: its name and money, then what adds to it and takes from it. Placed from the right. */
    private static void fund(CustomPanelAPI bar, float width, View v) {
        float x = width - PAD;
        x = move(bar, x, "All", ProjectsIntel.ALL, -v.fund, v);
        x = move(bar, x, "1M", "-1000000", -1000000, v);
        x = move(bar, x, "100k", "-100000", -100000, v);
        x = label(bar, x, "Take") - 6f;
        x = move(bar, x, "1M", "1000000", 1000000, v);
        x = move(bar, x, "100k", "100000", 100000, v);
        x = label(bar, x, "Add") - 6f;
        String money = Ui.credits(v.fund), name = small(width) ? "Fund" : "Terraforming fund";
        float mw = Ui.width(money, Fonts.ORBITRON_20AA), nw = Ui.width(name, Fonts.DEFAULT_SMALL);
        Ui.tipArea(bar, HELP, TooltipLocation.BELOW, x - mw - 8f - nw, 4f, nw + 8f + mw, BAR_H - 8f);
        Ui.text(bar, money, Ui.GOLD, Fonts.ORBITRON_20AA, Alignment.TL, x - mw, (BAR_H - 20f) / 2f, mw);
        Ui.text(bar, name, Ui.MUTED, x - mw - 8f - nw, (BAR_H - 15f) / 2f, nw);
    }

    private static final TooltipMakerAPI.TooltipCreator HELP = Ui.tip("Plans pay from this fund, one structure at a time, the top plan of the plan order first. "
            + "Pay up to here moves money from the fund to one plan, for its steps. A step the fund cannot pay stops the steps after it, in its plan and in the plans below it.");

    /** A button that moves credits, its right edge at x; off when there is nothing to move. Returns the x left of it. */
    private static float move(CustomPanelAPI bar, float x, String text, String value, int amount, View v) {
        boolean add = amount > 0;
        // No more than the credits or the fund have, as ProjectsIntel.toFund moves it.
        int moves = add ? (int) Math.min(amount, v.credits) : Math.min(-amount, v.fund);
        TooltipMakerAPI.TooltipCreator tip = moves <= 0 ? Ui.tip(add ? "You have no credits to add." : "The fund is empty.")
                : Ui.tip(add ? "Moves " + Misc.getDGSCredits(moves) + " from your credits to the fund." : "Moves " + Misc.getDGSCredits(moves) + " from the fund back to your credits.",
                Misc.getDGSCredits(moves));
        float w = Ui.buttonWidth(text) - 6f;
        Ui.button(bar, text, new Pick(ProjectsIntel.FUND, value), moves <= 0 ? Look.OFF : Look.LIVE, tip, x - w, (BAR_H - Ui.BUTTON_H) / 2f, w, Ui.BUTTON_H);
        return x - w - 6f;
    }

    private static float label(CustomPanelAPI bar, float x, String text) {
        float w = Ui.width(text, Fonts.DEFAULT_SMALL);
        Ui.text(bar, text, Ui.MUTED, x - w, (BAR_H - 15f) / 2f, w);
        return x - w - 6f;
    }
}
