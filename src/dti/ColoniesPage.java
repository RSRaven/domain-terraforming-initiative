package dti;

import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.Fonts;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipCreator;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation;
import dti.ColoniesView.Bar;
import dti.ColoniesView.Button;
import dti.ColoniesView.Cond;
import dti.ColoniesView.Family;
import dti.ColoniesView.Fit;
import dti.ColoniesView.Goal;
import dti.ColoniesView.Row;
import dti.ColoniesView.Side;
import dti.ColoniesView.Step;
import dti.ColoniesView.Strip;
import dti.ColoniesView.Value;
import dti.PageParts.Frame;
import dti.PlanDrag.Grip;
import dti.PlanDrag.Kind;
import dti.PlanDrag.Rows;
import dti.ProjectsIntel.Pick;
import dti.ui.Ui;
import dti.ui.Ui.Look;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Your colonies: the colonies on the left, the plan of the open one in the middle, what to add to it on the right. Each
 * list scrolls on its own. {@link ColoniesView#of} reads the game; {@link #draw} draws only what the view holds.
 */
final class ColoniesPage {
    /** Where a click and a drop go. */
    interface Acts {
        /** The page is on the screen; false from the moment it is built anew. */
        boolean shown();

        void click(Object id);

        /** The thing was let go before the entry gap of its list. */
        void drop(Grip grip, int gap);
    }

    /** The backs and the frame of what is new or not applied yet, of what is not possible, and of what waits. */
    static final Color NEW_BG = new Color(0x16130a), NEW_EDGE = new Color(0xb8952a), BAD_BG = new Color(0x1c0d0c), WAIT_BG = new Color(0x1a110a);
    private static final Color DARK_BG = new Color(0x081319), DARK_EDGE = new Color(0x1a2d34), DARK_TEXT = new Color(0x8fa5ac), WHY = new Color(0xc98a5c);
    private static final String SMALL = Fonts.DEFAULT_SMALL, BIG = Fonts.ORBITRON_20AA;
    private static final float ICON = ProjectsPage.ICON, STEP_BUTTON_H = 22f;
    /** The searches of a frame stop after this long: the page stays smooth. */
    private static final long FRAME_NANOS = 8_000_000L;

    private final ColoniesView v;
    private final Acts acts;
    private final Ui.Lists lists;
    private final Ui.Clicks clicks;
    private final PlanDrag drag;
    private final boolean small;
    /** The gap between the boxes, and the room inside them at the left and the right. */
    private final float gap, pad;

    private ColoniesPage(ColoniesView v, Acts acts, Ui.Lists lists, PlanDrag drag, boolean small) {
        this.v = v;
        this.acts = acts;
        this.lists = lists;
        this.drag = drag;
        this.small = small;
        clicks = new Ui.Clicks(acts::click);
        gap = small ? 8f : PlannerFrame.GAP;
        pad = small ? 8f : 12f;
    }

    /** The page on its panel, w by h. */
    static void draw(CustomPanelAPI panel, float w, float h, ColoniesView v, Acts acts, Ui.Lists lists) {
        if (v.empty != null) {
            Ui.text(Ui.box(panel, 0f, 0f, w, h, Ui.BOX, Ui.FRAME), v.empty, Ui.SOFT, 14f, 14f, w - 28f);
            return;
        }
        CustomPanelAPI layer = panel.createCustomPanel(1f, 1f, null);
        PlanDrag drag = new PlanDrag(acts, layer);
        ColoniesPage p = new ColoniesPage(v, acts, lists, drag, PlannerFrame.small(w));
        float left = !p.small ? 236f : w >= 950f ? 190f : 176f, right = !p.small ? 336f : w >= 950f ? 258f : 240f, mid = w - left - right - 2f * p.gap;
        p.colonies(Ui.box(panel, 0f, 0f, left, h, Ui.BOX, Ui.FRAME), left, h);
        CustomPanelAPI middle = panel.createCustomPanel(mid, h, null);
        panel.addComponent(middle).inTL(left + p.gap, 0f);
        p.middle(middle, mid, h);
        p.right(Ui.box(panel, w - right, 0f, right, h, Ui.BOX, Ui.FRAME), right, h);
        // Over the columns, so the card and the line of a drag show.
        panel.addComponent(panel.createCustomPanel(1f, 1f, drag)).inTL(0f, 0f);
        panel.addComponent(layer).inTL(0f, 0f);
        // After all that works each frame: a click builds the page anew.
        panel.addComponent(panel.createCustomPanel(1f, 1f, p.clicks)).inTL(0f, 0f);
    }

    /** A list with content w wide; {@link #scrolls} puts it on the box. */
    private static TooltipMakerAPI list(CustomPanelAPI box, float w, float h) {
        return box.createUIElement(w + 2f * Ui.INSET, h, true);
    }

    private void scrolls(CustomPanelAPI box, TooltipMakerAPI list, String name, float x, float y) {
        box.addUIElement(list).inTL(x - Ui.INSET, y);
        lists.scrolls(name, list);
    }

    // ---- the colonies ----

    private void colonies(CustomPanelAPI box, float w, float h) {
        float in = w - 2f * pad;
        TooltipMakerAPI list = list(box, in, h - 2f * pad);
        if (!v.plans.isEmpty()) {
            list.addCustom(heading(box, "Plans", "top pays first", in), 0f);
            CustomPanelAPI rows = box.createCustomPanel(in, 1f, null);
            float[] edges = new float[v.plans.size() + 1];
            int[] starts = new int[edges.length];
            float y = 0f;
            for (int i = 0; i < v.plans.size(); i++) {
                y = row(rows, list, v.plans.get(i), i, y, in) + 6f;
                edges[i + 1] = y;
                starts[i + 1] = i + 1;
            }
            rows.getPosition().setSize(in, y);
            list.addCustom(rows, 6f);
            drag.plans = new Rows(rows, box, list, edges, starts);
        }
        if (!v.free.isEmpty()) {
            list.addCustom(heading(box, "No plan yet", "", in), v.plans.isEmpty() ? 0f : 12f);
            CustomPanelAPI rows = box.createCustomPanel(in, 1f, null);
            float y = 0f;
            for (Row r : v.free) y = row(rows, list, r, -1, y, in) + 6f;
            rows.getPosition().setSize(in, y);
            list.addCustom(rows, 6f);
        }
        scrolls(box, list, "colonies", pad, pad);
        if (v.checking != null) box.addComponent(box.createCustomPanel(1f, 1f, new Searches())).inTL(0f, 0f);
    }

    /** The labels of the rows whose best hazard is still searched for. */
    private final Map<Row, LabelAPI> waiting = new HashMap<>();

    /** Searches the colonies with no plan, a few each frame, and writes each one's best hazard in its row. */
    private final class Searches extends BaseCustomUIPanelPlugin {
        @Override
        public void advance(float amount) {
            if (acts.shown() && !v.checking.done()) v.checking.run(this::search, FRAME_NANOS, System::nanoTime);
        }

        private void search(Row r) {
            String best = ColoniesView.best(r.market, Planner.explore(r.market));
            waiting.get(r).setText(shortBest(best));
        }
    }

    /** A narrow column: "Best: 75%". */
    private String shortBest(String line) {
        return small ? line.replace("hazard ", "") : line;
    }

    private static CustomPanelAPI heading(CustomPanelAPI parent, String text, String note, float w) {
        CustomPanelAPI line = parent.createCustomPanel(w, 22f, null);
        float tw = Ui.width(text, BIG), nw = Ui.width(note, SMALL);
        Ui.text(line, text, Ui.CYAN, BIG, Alignment.TL, 0f, 0f, tw);
        if (!note.isEmpty() && tw + 8f + nw <= w) Ui.text(line, note, Ui.MUTED, SMALL, Alignment.TR, w - nw, 4f, nw);
        return line;
    }

    /** A colony at y; at: its place in the plan order, or -1 for one with no plan. Returns its bottom. */
    private float row(CustomPanelAPI rows, TooltipMakerAPI list, Row r, int at, float y, float w) {
        float planet = small ? 38f : 44f, px = small ? 24f : 30f, x = px + planet + (small ? 6f : 8f), tw = w - x - (small ? 2f : 6f);
        String line = shortBest(r.line);
        float nameH = Ui.height(r.name, SMALL, tw), lineH = Ui.height(line, SMALL, tw), text = nameH + 3f + lineH + (r.percent < 0 ? 0f : 9f), h = Math.max(planet, text) + 14f;
        Pick open = new Pick(ProjectsIntel.COLONY, r.id);
        CustomPanelAPI card = rows.createCustomPanel(w, h, new Ui.Plate(r.open ? Ui.CARD_OPEN : Ui.CARD, r.open ? Ui.CYAN : Ui.CARD_LINE, at < 0 ? clicks : null, open, list));
        rows.addComponent(card).inTL(0f, y);
        if (at < 0) Ui.tipArea(card, r.tip, TooltipLocation.BELOW, 0f, 0f, w, h);
        if (r.planet != null) {
            if (at < 0) Ui.planet(card, r.planet, px, (h - planet) / 2f, planet, clicks, open, list);
            else Ui.planet(card, r.planet, px, (h - planet) / 2f, planet);
        }
        if (at >= 0) {
            grip(card, new Grip(drag, list, Kind.PLAN, r.id, at, at, 1, r.planet == null ? null : open, r.name, null), r.tip, w, h);
            String n = String.valueOf(at + 1);
            Ui.text(card, n, Ui.WHITE, SMALL, Alignment.TMID, 4f, (h - 15f) / 2f, px - 6f);
        }
        float ty = (h - text) / 2f;
        Ui.text(card, r.name, Ui.WHITE, x, ty, tw);
        if (v.checking != null && line.equals("...")) {
            TooltipMakerAPI el = Ui.texts(card, SMALL, tw);
            waiting.put(r, el.addPara(line, r.color, 0f));
            card.addUIElement(el).inTL(x - Ui.INSET, ty + nameH + 3f);
        } else Ui.text(card, line, r.color, x, ty + nameH + 3f, tw);
        if (r.percent >= 0) Ui.bar(card, r.percent / 100f, x, ty + nameH + 3f + lineH + 4f, tw, 5f);
        return y + h;
    }

    /** The grip over the left w of the card. */
    private static void grip(CustomPanelAPI card, Grip grip, TooltipCreator tip, float w, float h) {
        Ui.put(card, card.createCustomPanel(w, h, grip), tip, TooltipLocation.BELOW, 0f, 0f);
    }

    // ---- the plan ----

    private void middle(CustomPanelAPI panel, float w, float h) {
        float y = head(panel, w) + gap;
        if (v.cards) {
            cards(panel, y, w, h - y);
            return;
        }
        y += goals(panel, y, w) + gap;
        float bar = bar(panel, w, 0f, false);
        steps(panel, y, w, h - bar - gap - y);
        bar(panel, w, h - bar, true);
    }

    /** The name, the planet now and after the plan, and what the plan does now. Returns its height. */
    private float head(CustomPanelAPI panel, float w) {
        float p = small ? 10f : 14f, in = w - 2f * p, bw = Ui.buttonWidth("Colony screen"), room = in - bw - 10f;
        CustomPanelAPI box = Ui.box(panel, 0f, 0f, w, 1f, Ui.BOX, Ui.FRAME);
        float nw = Math.min(Ui.width(v.name, BIG), room), nameH = Ui.height(v.name, BIG, nw), ww = Ui.width(v.where, SMALL), y = small ? 8f : 12f;
        Ui.text(box, v.name, Ui.WHITE, BIG, Alignment.TL, p, y + 2f, nw);
        Ui.button(box, "Colony screen", new Pick(ProjectsIntel.SCREEN, v.id), Look.LIVE, null, w - p - bw, y, bw, Ui.BUTTON_H);
        if (nw + 8f + ww <= room) {
            Ui.text(box, v.where, Ui.MUTED, p + nw + 8f, y + 6f, ww);
            y += Math.max(Ui.BUTTON_H, nameH + 2f);
        } else {
            float whereH = Ui.text(box, v.where, Ui.MUTED, p, y + 2f + nameH + 1f, room);
            y += Math.max(Ui.BUTTON_H, nameH + 3f + whereH);
        }
        y += small ? 6f : 10f;
        float arrow = 34f, half = (in - arrow - 20f) / 2f, sideH = side(box, v.now, "Now", p, y, half), ax = p + half + 10f, afterX = ax + arrow + 10f;
        if (v.after != null) sideH = Math.max(sideH, side(box, v.after, "After the plan", afterX, y, half));
        float planet = small ? 48f : 64f;
        Ui.arrow(box, ax, y + (planet - Ui.ARROW_H) / 2f, arrow);
        if (v.after == null) Ui.text(box, v.afterText, Ui.MUTED, afterX, y + (planet - Ui.height(v.afterText, SMALL, half)) / 2f, half);
        y += sideH + (small ? 6f : 8f);
        y += strip(box, v.strip, p, y, in) + (small ? 8f : 12f);
        box.getPosition().setSize(w, y);
        return y;
    }

    /** A planet with its type, its hazard and its conditions. Returns its height. */
    private float side(CustomPanelAPI box, Side s, String label, float x, float y, float w) {
        float planet = small ? 48f : 64f, tx = x + planet + 10f, tw = w - planet - 10f;
        float typeH = Ui.height(s.type, SMALL, tw), text = 15f + 3f + typeH + 2f + 20f, h = Math.max(planet, text), ty = y + (h - text) / 2f;
        if (small && !s.icons.isEmpty()) Ui.tipArea(box, Ui.tip("Conditions DTI can change: " + ProjectsPage.names(s.icons) + "."), TooltipLocation.BELOW, tx, y, tw, h);
        if (s.planet != null) Ui.planet(box, s.planet, x, y + (h - planet) / 2f, planet);
        Ui.text(box, label, Ui.MUTED, tx, ty, tw);
        Ui.text(box, s.type, s.typeColor, tx, ty + 18f, tw);
        hazard(box, s.hazard, s.hazardColor, tx, ty + 20f + typeH, tw);
        if (small) return h;
        ProjectsPage.icons(box, s.icons, x, y + h + 6f, w);
        // Both sides keep the room, so the line under them stays in its place while a plan changes.
        return h + 6f + ICON;
    }

    private static void hazard(CustomPanelAPI box, String hazard, Color color, float x, float y, float w) {
        float lw = Ui.width("Hazard", SMALL);
        Ui.text(box, "Hazard", Ui.MUTED, x, y + 4f, lw);
        Ui.text(box, hazard, color, BIG, Alignment.TL, x + lw + 5f, y, w - lw - 5f);
    }

    /** Returns its height. */
    private static float strip(CustomPanelAPI box, Strip s, float x, float y, float w) {
        String percent = s.percent + "%";
        float bw = s.button == null ? 0f : Ui.buttonWidth(s.button.text), pw = s.percent < 0 ? 0f : Ui.width(percent, SMALL);
        // The bar keeps 60 px.
        float room = w - 20f - (bw > 0f ? bw + 10f : 0f) - (pw > 0f ? pw + 80f : 0f), tw = Math.min(Ui.width(s.text, SMALL), room), textH = Ui.height(s.text, SMALL, tw);
        float h = Math.max(32f, textH + 12f);
        CustomPanelAPI in = Ui.box(box, x, y, w, h, s.back, s.edge);
        if (s.tip != null) Ui.tipArea(in, s.tip, TooltipLocation.BELOW, 0f, 0f, w, h);
        Ui.text(in, s.text, s.color, 10f, (h - textH) / 2f, tw);
        if (pw > 0f) {
            Ui.bar(in, s.percent / 100f, 10f + tw + 10f, (h - 8f) / 2f, w - 20f - tw - pw - 20f, 8f);
            Ui.text(in, percent, Ui.GOLD, SMALL, Alignment.TR, w - 10f - pw, (h - 15f) / 2f, pw);
        }
        if (bw > 0f) Ui.button(in, s.button.text, s.button.id, s.button.look, s.button.tip, w - 5f - bw, (h - STEP_BUTTON_H) / 2f, bw, STEP_BUTTON_H);
        return h;
    }

    /** The goals as a row of buttons, in more lines when one is too narrow. Returns its height. */
    private float goals(CustomPanelAPI panel, float y, float w) {
        float lw = Ui.width("Goal", SMALL), from = lw + 8f, x = from, top = y;
        Ui.text(panel, "Goal", Ui.MUTED, 0f, y + (Ui.BUTTON_H - 15f) / 2f, lw);
        for (Goal g : v.goals) {
            String name = small ? g.name.replace("Aquaculture world", "Aquaculture") : g.name;
            float bw = Ui.buttonWidth(name) - (small ? 8f : 0f);
            if (x + bw > w && x > from) {
                x = from;
                y += Ui.BUTTON_H + 5f;
            }
            Ui.button(panel, name, new Pick(ProjectsIntel.GOAL, g.id), g.chosen ? Look.CHOSEN : Look.LIVE, g.tip, x, y, bw, Ui.BUTTON_H);
            x += bw + 5f;
        }
        return y + Ui.BUTTON_H - top;
    }

    // ---- the goals of a colony with no plan ----

    private void cards(CustomPanelAPI panel, float y, float w, float h) {
        float p = small ? 10f : 14f, in = w - 2f * p;
        CustomPanelAPI box = Ui.box(panel, 0f, y, w, h, Ui.BOX, Ui.FRAME);
        Ui.text(box, "What do you want here?", Ui.CYAN, BIG, Alignment.TL, p, 10f, in);
        float top = 38f;
        TooltipMakerAPI list = list(box, in, h - top - 8f);
        CustomPanelAPI rows = box.createCustomPanel(in, 1f, null);
        float at = 0f, hazardW = 0f, priceW = 0f;
        for (Goal g : v.goals) {
            if (g.steps == null) continue;
            priceW = Math.max(priceW, Math.max(Ui.width(g.price, SMALL), Math.max(Ui.width(g.steps, SMALL), Ui.width(g.time, SMALL))));
            hazardW = Math.max(hazardW, Math.max(Ui.width("Hazard", SMALL) + 5f + Ui.width(g.hazard, BIG), Math.min(110f, Ui.width(g.type, SMALL))));
        }
        for (Goal g : v.goals) at = goal(rows, list, g, at, in, hazardW, priceW) + 6f;
        rows.getPosition().setSize(in, at);
        list.addCustom(rows, 0f);
        scrolls(box, list, "goals:" + v.id, p, top);
        // A structure let go here is the plan's first step.
        drag.steps = new Rows(rows, box, list, new float[]{0f}, new int[]{0});
    }

    /** hazardW, priceW: the columns at the right, the same on every card. Returns its bottom. */
    private float goal(CustomPanelAPI rows, TooltipMakerAPI list, Goal g, float y, float w, float hazardW, float priceW) {
        boolean plan = g.steps != null, live = plan || Planner.CUSTOM.equals(g.id);
        Pick pick = new Pick(ProjectsIntel.GOAL, g.id);
        float planet = 46f, x = plan ? 12f + planet + 14f : 12f;
        float priceX = w - 12f - priceW, hazardX = priceX - 14f - hazardW, tw = (plan ? hazardX - 12f : w - 12f) - x;
        float nameH = Ui.height(g.name, SMALL, tw), textH = Ui.height(g.text, SMALL, tw), typeH = plan ? Ui.height(g.type, SMALL, hazardW) : 0f;
        float left = nameH + 3f + textH + (g.icons.isEmpty() ? 0f : 5f + ICON), h = Math.max(Math.max(left, plan ? 51f : 0f), 20f + 3f + typeH) + 14f;
        CustomPanelAPI card = rows.createCustomPanel(w, h, live ? new Ui.Plate(Ui.CARD, Ui.CARD_LINE, clicks, pick, list) : new Ui.Box(DARK_BG, DARK_EDGE));
        rows.addComponent(card).inTL(0f, y);
        Ui.tipArea(card, g.tip, TooltipLocation.BELOW, 0f, 0f, w, h);
        if (plan && g.planet != null) Ui.planet(card, g.planet, 12f, (h - planet) / 2f, planet, clicks, pick, list);
        float ty = (h - left) / 2f;
        Ui.text(card, g.name, live ? Ui.WHITE : DARK_TEXT, x, ty, tw);
        Ui.text(card, g.text, live ? Ui.SOFT : WHY, x, ty + nameH + 3f, tw);
        ProjectsPage.icons(card, g.icons, x, ty + nameH + 3f + textH + 5f, tw);
        if (plan) {
            float hy = (h - 23f - typeH) / 2f;
            hazard(card, g.hazard, Ui.GREEN, hazardX, hy, hazardW);
            Ui.text(card, g.type, Ui.SOFT, hazardX, hy + 23f, hazardW);
            float py = (h - 51f) / 2f;
            Ui.text(card, g.steps, Ui.WHITE, SMALL, Alignment.TR, priceX, py, priceW);
            Ui.text(card, g.price, Ui.GOLD, SMALL, Alignment.TR, priceX, py + 18f, priceW);
            Ui.text(card, g.time, Ui.MUTED, SMALL, Alignment.TR, priceX, py + 36f, priceW);
        }
        return y + h;
    }

    // ---- the steps ----

    private void steps(CustomPanelAPI panel, float y, float w, float h) {
        float p = small ? 10f : 14f, in = w - 2f * p, top = small ? 32f : 36f;
        CustomPanelAPI box = Ui.box(panel, 0f, y, w, h, Ui.BOX, Ui.FRAME);
        String title = v.title == null ? "No steps yet" : v.title, help = "drag a step to move it", again = "Search again";
        float tw = Ui.width(title, BIG), hw = Ui.width(help, SMALL), bw = v.searchAgain ? Ui.buttonWidth(again) - 6f : 0f, ty = small ? 6f : 9f;
        Ui.text(box, title, Ui.CYAN, BIG, Alignment.TL, p, ty, tw);
        if (!v.steps.isEmpty() && tw + 12f + hw + 8f + bw <= in) Ui.text(box, help, Ui.MUTED, p + tw + 12f, ty + 4f, hw);
        if (v.searchAgain) Ui.button(box, again, new Pick(ProjectsIntel.SEARCH, v.id), Look.LIVE, Ui.tip("Searches the goal's plan anew from the planet as it is now."), w - p - bw, ty - 1f, bw, STEP_BUTTON_H);
        TooltipMakerAPI list = list(box, in, h - top - 8f);
        CustomPanelAPI rows = box.createCustomPanel(in, 1f, null);
        int control = !v.steps.isEmpty() && v.steps.get(0).at < 0 ? 1 : 0, n = v.steps.size() - control;
        float[] edges = new float[n + 1], bottoms = new float[v.steps.size()];
        int[] starts = new int[n + 1];
        starts[n] = v.entries;
        float at = 0f, priceW = 0f;
        for (Step s : v.steps) priceW = Math.max(priceW, Math.max(Ui.width(s.price, SMALL), Math.min(112f, Ui.width(s.state, SMALL))));
        for (int i = 0; i < v.steps.size(); i++) {
            if (i >= control) {
                edges[i - control] = at;
                starts[i - control] = v.steps.get(i).at;
            }
            at = step(rows, list, v.steps.get(i), i, i - control, at, in, priceW) + 6f;
            bottoms[i] = at;
        }
        edges[n] = at;
        if (v.hint != null) at += Ui.text(rows, v.hint, Ui.SOFT, 0f, at + 2f, in) + 4f;
        rows.getPosition().setSize(in, Math.max(1f, at));
        list.addCustom(rows, 0f);
        scrolls(box, list, "steps:" + v.id, p, top);
        if (v.show >= 0) Ui.Lists.show(list, v.show == 0 ? 0f : bottoms[v.show - 1], bottoms[v.show]);
        drag.steps = new Rows(rows, box, list, edges, starts);
    }

    /** The card of a build; n: its place among all cards; row: among the ones a drag moves. Returns its bottom. */
    private float step(CustomPanelAPI rows, TooltipMakerAPI list, Step s, int n, int row, float y, float w, float priceW) {
        boolean tiny = w < 460f;
        float buttonW = Math.max(Ui.buttonWidth("Pay up to here"), Ui.buttonWidth("Remove")) - 8f, picW = tiny ? 60f : small ? 72f : 84f, picH = picW / 2f;
        float numberW = 24f, x = numberW + 8f + picW + 8f, buttons = w - 8f - buttonW, priceX = buttons - 8f - priceW, tw = priceX - 8f - x;
        String number = String.valueOf(v.ended + n + 1);
        float tagW = s.fresh ? tagWidth() : 0f, nameW = Ui.width(s.name, SMALL);
        // The tag beside the name, or under the text when the name needs its line.
        boolean beside = s.fresh && nameW + 8f + tagW <= tw;
        float nameH = Ui.height(s.name, SMALL, tw), effectH = Ui.height(s.effect, SMALL, tw), text = nameH + 3f + effectH + (s.fresh && !beside ? 19f : 0f);
        float priceH = Ui.height(s.price, SMALL, priceW), stateH = Ui.height(s.state, SMALL, priceW);
        float h = Math.max(58f, Math.max(Math.max(text, priceH + 3f + stateH) + 12f, picH + 12f));
        Color back = s.bad ? BAD_BG : s.fresh ? NEW_BG : Ui.CARD, edge = s.bad ? Ui.RED : s.fresh ? Ui.GOLD : s.running ? Ui.CYAN : s.waits ? Ui.ORANGE : Ui.CARD_LINE;
        CustomPanelAPI card = rows.createCustomPanel(w, h, new Ui.Plate(back, edge, null, null, list));
        rows.addComponent(card).inTL(0f, y);
        if (s.at < 0) Ui.tipArea(card, s.tip, TooltipLocation.BELOW, 0f, 0f, buttons - 4f, h);
        else grip(card, new Grip(drag, list, Kind.STEP, s.id, row, s.at, s.count, null, s.name, s.picture), s.tip, buttons - 4f, h);
        Ui.text(card, number, Ui.MUTED, SMALL, Alignment.TMID, 4f, (h - 15f) / 2f, numberW);
        Ui.picture(card, s.picture, null, numberW + 8f, (h - picH) / 2f, picW, picH);
        float ty = (h - text) / 2f;
        Ui.text(card, s.name, Ui.WHITE, x, ty, tw);
        Ui.text(card, s.effect, s.bad ? Ui.RED : Ui.SOFT, x, ty + nameH + 3f, tw);
        if (beside) tag(card, x + nameW + 8f, ty);
        else if (s.fresh) tag(card, x, ty + nameH + 3f + effectH + 3f);
        float py = (h - priceH - 3f - stateH) / 2f;
        Ui.text(card, s.price, Ui.GOLD, SMALL, Alignment.TR, priceX, py, priceW);
        Ui.text(card, s.state, s.stateColor, SMALL, Alignment.TR, priceX, py + priceH + 3f, priceW);
        int count = (s.pay ? 1 : 0) + (s.remove ? 1 : 0);
        float by = (h - count * STEP_BUTTON_H - Math.max(0, count - 1) * 4f) / 2f;
        String at = String.valueOf(s.at);
        if (s.pay) {
            Ui.button(card, "Pay up to here", new Pick(ProjectsIntel.PAY, at), Look.LIVE, s.payTip, buttons, by, buttonW, STEP_BUTTON_H);
            by += STEP_BUTTON_H + 4f;
        }
        if (s.remove) Ui.button(card, "Remove", new Pick(ProjectsIntel.REMOVE, at), Look.LIVE, null, buttons, by, buttonW, STEP_BUTTON_H);
        return y + h;
    }

    private static float tagWidth() {
        return Ui.width("NEW", SMALL) + 10f;
    }

    /** The gold mark of a thing the last change made new. Gold on dark: the game's black text shadow blurs a dark text on gold. */
    private static void tag(CustomPanelAPI panel, float x, float y) {
        float w = tagWidth();
        Ui.text(Ui.box(panel, x, y, w, 17f, NEW_BG, Ui.GOLD), "NEW", Ui.GOLD, SMALL, Alignment.TMID, 0f, 0f, w);
    }

    // ---- the bottom bar ----

    /**
     * What is not applied yet, the plan's numbers and the buttons. In one line when it fits; a message has the numbers on
     * a line of their own. Returns its height; draws at y only when draw is true.
     */
    private float bar(CustomPanelAPI panel, float w, float y, boolean draw) {
        Bar b = v.bar;
        float p = small ? 10f : 14f, in = w - 2f * p, bh = Ui.BUTTON_H, buttonsW = -6f;
        for (Button o : b.buttons) buttonsW += 6f + Ui.buttonWidth(o.text);
        List<Value> values = new ArrayList<>();
        for (Value o : b.values) if (!small || !o.wide) values.add(o);
        boolean message = b.message != null;
        float valuesW = 0f, tw = 0f, textH = 0f, h;
        for (Value o : values) valuesW += valueWidth(o, message) + 14f;
        boolean beside;
        if (message) {
            tw = Math.min(Ui.width(b.message, SMALL), in);
            beside = tw + 10f + buttonsW <= in;
            textH = Ui.height(b.message, SMALL, tw);
            h = 10f + (beside ? Math.max(bh, textH) : textH + 5f + bh) + (values.isEmpty() ? 0f : 6f + lines(values, in) * 18f) + 8f;
        } else {
            beside = valuesW + buttonsW <= in;
            h = 9f + (values.isEmpty() ? bh : beside ? Math.max(bh, 33f) : 33f + 6f + bh) + 9f;
        }
        if (!draw) return h;
        CustomPanelAPI box = Ui.box(panel, 0f, y, w, h, b.bad ? BAD_BG : message ? NEW_BG : Ui.BOX, b.bad ? Ui.RED : message ? NEW_EDGE : Ui.FRAME);
        float x = w - p - buttonsW, by = message ? 10f + (beside ? 0f : textH + 5f) : beside ? (h - bh) / 2f : h - 9f - bh;
        for (Button o : b.buttons) {
            float bw = Ui.buttonWidth(o.text);
            Ui.button(box, o.text, o.id, o.look, o.tip, x, by, bw, bh);
            x += bw + 6f;
        }
        if (message) Ui.text(box, b.message, b.bad ? Ui.RED : Ui.GOLD, p, 10f + (beside ? (Math.max(bh, textH) - textH) / 2f : 0f), tw);
        float vx = p, vy = message ? by + bh + 6f : 9f;
        for (Value o : values) {
            float vw = valueWidth(o, message);
            if (message && vx + vw > p + in && vx > p) {
                vx = p;
                vy += 18f;
            }
            Ui.tipArea(box, o.tip, TooltipLocation.ABOVE, vx, vy, vw, message ? 16f : 33f);
            float lw = Ui.width(o.label, SMALL);
            Ui.text(box, o.label, Ui.MUTED, vx, vy, lw);
            Ui.text(box, o.text, o.color, message ? vx + lw + 5f : vx, message ? vy : vy + 17f, Ui.width(o.text, SMALL));
            vx += vw + 14f;
        }
        return h;
    }

    private static int lines(List<Value> values, float w) {
        int lines = 1;
        float x = 0f;
        for (Value o : values) {
            float vw = valueWidth(o, true);
            if (x + vw > w && x > 0f) {
                x = 0f;
                lines++;
            }
            x += vw + 14f;
        }
        return lines;
    }

    private static float valueWidth(Value o, boolean inline) {
        float l = Ui.width(o.label, SMALL), t = Ui.width(o.text, SMALL);
        return inline ? l + 5f + t : Math.max(l, t);
    }

    // ---- what to add ----

    private void right(CustomPanelAPI box, float w, float h) {
        float in = w - 2f * pad, tab = (in - 6f) / 2f, y = small ? 8f : 11f;
        Ui.text(box, "Add to the plan", Ui.CYAN, BIG, Alignment.TL, pad, y, in);
        y += 27f;
        Ui.button(box, "Structures", new Pick(ProjectsIntel.TAB, "structures"), v.conditions ? Look.LIVE : Look.CHOSEN, null, pad, y, tab, Ui.BUTTON_H);
        Ui.button(box, "Conditions", new Pick(ProjectsIntel.TAB, ProjectsIntel.CONDITIONS), v.conditions ? Look.CHOSEN : Look.LIVE, null, pad + tab + 6f, y, tab, Ui.BUTTON_H);
        y += Ui.BUTTON_H + 7f;
        TooltipMakerAPI list = list(box, in, h - y - 8f);
        CustomPanelAPI rows = box.createCustomPanel(in, 1f, null);
        float bottom = v.conditions ? conditions(rows, list, in) : structures(rows, list, in);
        rows.getPosition().setSize(in, bottom);
        list.addCustom(rows, 0f);
        scrolls(box, list, (v.conditions ? "conditions:" : "structures:") + v.id, pad, y);
        lists.hides((v.conditions ? "structures:" : "conditions:") + v.id);
    }

    private float structures(CustomPanelAPI rows, TooltipMakerAPI list, float w) {
        float y = Ui.text(rows, v.fitsTitle, Ui.CYAN, 0f, 0f, w) + 5f;
        for (Fit f : v.fits) y = fit(rows, list, f, y, w) + 6f;
        if (!v.not.isEmpty()) {
            y += 8f;
            y += Ui.text(rows, v.notTitle, Ui.MUTED, 0f, y, w) + 5f;
            for (Fit f : v.not) y = fit(rows, list, f, y, w) + 6f;
        }
        return y;
    }

    /** A structure: one that fits has its price and Add; the others are dark and tell why. Returns its bottom. */
    private float fit(CustomPanelAPI rows, TooltipMakerAPI list, Fit f, float y, float w) {
        boolean fits = f.price != null;
        float picW = small ? 56f : 76f, picH = picW / 2f, addW = fits ? Ui.buttonWidth("Add") - 4f : 0f, x = 6f + picW + 8f, addX = w - 7f - addW, tw = (fits ? addX - 6f : w - 8f) - x;
        // In a narrow column the name has the whole line over the picture.
        float nameX = small ? 7f : x, nameW = small ? w - 14f - (f.fresh ? tagWidth() + 6f : 0f) : tw, nameH = Ui.height(f.name, SMALL, nameW), effectH = Ui.height(f.effect, SMALL, tw);
        float hazardH = f.hazard == null ? 0f : 1f + Ui.height(f.hazard, SMALL, tw), priceH = fits ? 1f + Ui.height(f.price, SMALL, tw) : 0f;
        float body = effectH + hazardH + priceH, addH = STEP_BUTTON_H + (f.fresh && !small ? 20f : 0f), h, by, ny;
        if (small) {
            float bodyH = Math.max(body, Math.max(picH, addH));
            h = 6f + nameH + 3f + bodyH + 7f;
            ny = 6f;
            by = 6f + nameH + 3f + (bodyH - body) / 2f;
        } else {
            float text = nameH + 2f + body;
            h = Math.max(text, Math.max(picH, addH)) + 12f;
            ny = (h - text) / 2f;
            by = ny + nameH + 2f;
        }
        CustomPanelAPI card = rows.createCustomPanel(w, h, fits ? new Ui.Plate(f.fresh ? NEW_BG : Ui.CARD, f.fresh ? NEW_EDGE : Ui.CARD_LINE, null, null, list) : new Ui.Box(DARK_BG, DARK_EDGE));
        rows.addComponent(card).inTL(0f, y);
        grip(card, new Grip(drag, list, Kind.ADD, f.id, -1, -1, 1, fits ? new Pick(ProjectsIntel.ADD, f.id) : null, f.name, f.picture), f.tip, fits ? addX - 3f : w, h);
        float midTop = small ? 6f + nameH + 3f : 0f, midH = small ? h - midTop - 7f : h;
        card.addComponent(card.createCustomPanel(picW, picH, new Ui.Pic(f.picture, 1f, Color.WHITE, fits ? 1f : 0.4f, null, Ui.ICON_FRAME, false))).inTL(6f, midTop + (midH - picH) / 2f);
        Ui.text(card, f.name, fits ? Ui.WHITE : DARK_TEXT, nameX, ny, nameW);
        Ui.text(card, f.effect, fits ? Ui.SOFT : WHY, x, by, tw);
        if (f.hazard != null) Ui.text(card, f.hazard, f.hazardColor, x, by + effectH + 1f, tw);
        if (!fits) return y + h;
        Ui.text(card, f.price, Ui.GOLD, x, by + effectH + hazardH + 1f, tw);
        float ay = midTop + (midH - addH) / 2f;
        if (f.fresh && small) tag(card, w - 7f - tagWidth(), 6f);
        else if (f.fresh) {
            tag(card, addX + (addW - tagWidth()) / 2f, ay);
            ay += 20f;
        }
        Ui.button(card, "Add", new Pick(ProjectsIntel.ADD, f.id), Look.LIVE, null, addX, ay, addW, STEP_BUTTON_H);
        return y + h;
    }

    // ---- the conditions ----

    private float conditions(CustomPanelAPI rows, TooltipMakerAPI list, float w) {
        float y = Ui.text(rows, "What must the planet have after the plan?", Ui.SOFT, 0f, 0f, w) + 6f;
        for (Family f : v.families) y = family(rows, list, f, y, w) + 10f;
        y = toggles(rows, list, "Remove", v.remove, y, w);
        return toggles(rows, list, "Add", v.add, y, w);
    }

    private float family(CustomPanelAPI rows, TooltipMakerAPI list, Family f, float y, float w) {
        float nw = Ui.width(f.name, SMALL), now = Ui.width(f.now, SMALL);
        Ui.text(rows, f.name, Ui.WHITE, 0f, y, nw);
        Ui.text(rows, f.now, Ui.MUTED, nw + 8f, y, now);
        y += 20f;
        float widest = 0f, icon = 34f, h = icon + 27f;
        for (Cond c : f.levels) widest = Math.max(widest, Ui.width(c.name, SMALL));
        int columns = f.levels.size();
        // Names too wide for one line of tiles: two lines of them.
        if (widest + 4f > (w - (columns - 1) * 6f) / columns) columns = (columns + 1) / 2;
        float tw = (w - (columns - 1) * 6f) / columns;
        for (int i = 0; i < f.levels.size(); i++) {
            Cond c = f.levels.get(i);
            float ty = y + i / columns * (h + 5f);
            CustomPanelAPI tile = tile(rows, list, c, i % columns * (tw + 6f), ty, tw, h);
            if (c.sprite != null) Ui.picture(tile, c.sprite, null, (tw - icon) / 2f, 5f, icon, icon);
            Ui.text(tile, c.name, c.frame == Frame.LIT ? Ui.GOLD : Ui.WHITE, SMALL, Alignment.TMID, 0f, icon + 8f, tw);
        }
        return y + ((f.levels.size() - 1) / columns + 1) * (h + 5f) - 5f;
    }

    /** The box of a condition to click: gold when chosen, with a light frame when the planet has it now. */
    private CustomPanelAPI tile(CustomPanelAPI rows, TooltipMakerAPI list, Cond c, float x, float y, float w, float h) {
        Color back = c.frame == Frame.LIT ? NEW_BG : Ui.CARD, edge = c.frame == Frame.LIT ? Ui.GOLD : c.frame == Frame.NOW ? Ui.SOFT : Ui.CARD_LINE;
        CustomPanelAPI tile = rows.createCustomPanel(w, h, new Ui.Plate(back, edge, clicks, c.pick, list));
        rows.addComponent(tile).inTL(x, y);
        Ui.tipArea(tile, c.tip, TooltipLocation.BELOW, 0f, 0f, w, h);
        return tile;
    }

    private float toggles(CustomPanelAPI rows, TooltipMakerAPI list, String title, List<Cond> conditions, float y, float w) {
        if (conditions.isEmpty()) return y;
        y += Ui.text(rows, title, Ui.WHITE, 0f, y, w) + 5f;
        float icon = 30f, x = 7f + icon + 9f, tw = w - x - 7f;
        for (Cond c : conditions) {
            float nameH = Ui.height(c.name, SMALL, tw), lineH = Ui.height(c.line, SMALL, tw), text = nameH + 1f + lineH, h = Math.max(icon, text) + 12f;
            CustomPanelAPI tile = tile(rows, list, c, 0f, y, w, h);
            if (c.sprite != null) Ui.picture(tile, c.sprite, null, 7f, (h - icon) / 2f, icon, icon);
            Ui.text(tile, c.name, Ui.WHITE, x, (h - text) / 2f, tw);
            Ui.text(tile, c.line, c.frame == Frame.LIT ? Ui.GOLD : Ui.MUTED, x, (h - text) / 2f + nameH + 1f, tw);
            y += h + 6f;
        }
        return y + 6f;
    }
}
