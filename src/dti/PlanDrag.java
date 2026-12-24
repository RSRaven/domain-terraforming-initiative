package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.Fonts;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.ScrollPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import dti.logic.PlanSteps;
import dti.ui.Ui;
import org.lwjgl.input.Mouse;

import java.awt.Color;
import java.util.List;

/**
 * The drags and clicks of Your colonies: a plan in the plan order, a step in the plan, a structure into the plan. A
 * {@link Grip} on the thing takes the press. With the button held, a move past {@link PlanSteps#DRAG_START} makes it a
 * drag; with no such move the release is a click. From the press on it reads the mouse itself, because a list passes no
 * input from outside it, and a drag goes from one list to another. A card follows the mouse and a line shows the gap.
 * The right button ends a drag with no move. The click or the drop goes out in this plugin's own frame: the page may be
 * built again then, but not while the game walks the page's input.
 */
final class PlanDrag extends BaseCustomUIPanelPlugin {
    enum Kind { PLAN, STEP, ADD }

    /** Rows that take a drop. */
    static final class Rows {
        /** The rows' panel; the box to let go in; the list that scrolls the rows. */
        final CustomPanelAPI panel, box;
        final TooltipMakerAPI list;
        /** The rows' edges down from the top of the panel, and the entry each row starts with, then the count of the entries. */
        final float[] edges;
        final int[] starts;

        Rows(CustomPanelAPI panel, CustomPanelAPI box, TooltipMakerAPI list, float[] edges, int[] starts) {
            this.panel = panel;
            this.box = box;
            this.list = list;
            this.edges = edges;
            this.starts = starts;
        }

        /** The box shows this part of the list. */
        private PositionAPI shown() {
            return list.getExternalScroller() == null ? box.getPosition() : list.getExternalScroller().getPosition();
        }

        private float down(float y) {
            PositionAPI p = panel.getPosition();
            return p.getY() + p.getHeight() - y;
        }
    }

    /** Lies over a row or a card, on top of all but its buttons, and takes the press there. */
    static final class Grip extends BaseCustomUIPanelPlugin implements Ui.Back {
        final Kind kind;
        /** The colony, or the structure. */
        final String id;
        /** Its row; its first entry and how many it has. */
        final int row, at, count;
        /** What a click does, or null. */
        final Object click;
        /** The card that follows the mouse: the name, and the picture or null. */
        final String name, picture;
        private final PlanDrag drag;
        private final TooltipMakerAPI list;
        private PositionAPI p;

        Grip(PlanDrag drag, TooltipMakerAPI list, Kind kind, String id, int row, int at, int count, Object click, String name, String picture) {
            this.drag = drag;
            this.list = list;
            this.kind = kind;
            this.id = id;
            this.row = row;
            this.at = at;
            this.count = count;
            this.click = click;
            this.name = name;
            this.picture = picture;
        }

        @Override
        public void positionChanged(PositionAPI position) {
            p = position;
        }

        /** The press is not taken from the input: with no move it is a click like any other. */
        @Override
        public void processInput(List<InputEventAPI> events) {
            for (InputEventAPI e : events) {
                if (!e.isConsumed() && e.isLMBDownEvent() && Ui.shown(p, list, e.getX(), e.getY())) drag.press(this, e.getX(), e.getY());
            }
        }
    }

    private static final float CARD_W = 270f, CARD_H = 48f, PIC_W = 72f, PIC_H = 36f, EDGE = 24f;

    private final ColoniesPage.Acts acts;
    /** Holds the card that follows the mouse: a panel beside this one, so its children change safely. */
    private final CustomPanelAPI layer;
    /** The plan order and the steps; null when nothing can be let go there. */
    Rows plans, steps;
    private Grip held;
    private CustomPanelAPI card;
    private float pressX, pressY;

    PlanDrag(ColoniesPage.Acts acts, CustomPanelAPI layer) {
        this.acts = acts;
        this.layer = layer;
    }

    private void press(Grip grip, float x, float y) {
        if (held != null) return;
        held = grip;
        pressX = x;
        pressY = y;
    }

    private Rows target() {
        return held.kind == Kind.PLAN ? plans : steps;
    }

    @Override
    public void advance(float amount) {
        if (held == null || !acts.shown()) return;
        float x = Global.getSettings().getMouseX(), y = Global.getSettings().getMouseY();
        if (Mouse.isButtonDown(1)) {
            stop();
            return;
        }
        if (card == null && target() != null && PlanSteps.dragStarts(x - pressX, y - pressY)) card = card();
        if (Mouse.isButtonDown(0)) {
            if (card == null) return;
            // Below the mouse: the line at the gap stays in sight.
            card.getPosition().inTL(x - layer.getPosition().getX() - CARD_W / 2f, layer.getPosition().getY() + layer.getPosition().getHeight() - y + 14f);
            scroll(target(), x, y, amount);
            return;
        }
        Grip grip = held;
        boolean dragged = card != null || PlanSteps.dragStarts(x - pressX, y - pressY);
        int gap = dragged && target() != null ? gap(target(), x, y) : -1;
        stop();
        if (gap >= 0) acts.drop(grip, gap);
        else if (!dragged && grip.click != null) {
            Global.getSoundPlayer().playUISound("ui_button_pressed", 1f, 1f);
            acts.click(grip.click);
        }
    }

    private void stop() {
        held = null;
        if (card != null) layer.removeComponent(card);
        card = null;
    }

    /** The entry the thing goes before when it is let go at x, y; -1 outside the box. For a plan or a step: its row's place in the move. */
    private int gap(Rows rows, float x, float y) {
        return Ui.in(rows.box.getPosition(), x, y) ? rows.starts[row(rows, y)] : -1;
    }

    private int row(Rows rows, float y) {
        float down = rows.down(y);
        return held.kind == Kind.ADD ? PlanSteps.insertGap(down, rows.edges) : PlanSteps.dropGap(down, rows.edges, held.row);
    }

    /** At the top or the bottom of what the list shows, it scrolls on. */
    private static void scroll(Rows rows, float x, float y, float amount) {
        ScrollPanelAPI s = rows.list.getExternalScroller();
        if (s == null || !Ui.in(rows.box.getPosition(), x, y)) return;
        PositionAPI p = s.getPosition();
        float by = y > p.getY() + p.getHeight() - EDGE ? -300f * amount : y < p.getY() + EDGE ? 300f * amount : 0f;
        if (by != 0f) s.setYOffset(Math.max(0f, Math.min(s.getYOffset() + by, rows.list.getHeightSoFar() - p.getHeight())));
    }

    /** The card that follows the mouse. */
    private CustomPanelAPI card() {
        CustomPanelAPI c = layer.createCustomPanel(CARD_W, CARD_H, new Ui.Box(ColoniesPage.NEW_BG, Ui.GOLD));
        float x = 6f;
        if (held.picture != null) {
            Ui.picture(c, held.picture, null, x, 6f, PIC_W, PIC_H);
            x += PIC_W + 8f;
        }
        float w = CARD_W - x - 6f, h = Ui.height(held.name, Fonts.DEFAULT_SMALL, w);
        Ui.text(c, held.name, Ui.WHITE, x, (CARD_H - h) / 2f, w);
        layer.addComponent(c).inTL(0f, 0f);
        return c;
    }

    /** The row dragged goes dark; a yellow line shows the gap, none over its own place. With no row yet, the box lights up. */
    @Override
    public void render(float alphaMult) {
        if (held == null || card == null) return;
        Rows rows = target();
        PositionAPI view = rows.shown(), p = rows.panel.getPosition();
        float top = p.getY() + p.getHeight(), y = Global.getSettings().getMouseY();
        boolean over = Ui.in(rows.box.getPosition(), Global.getSettings().getMouseX(), y);
        Ui.begin();
        if (held.kind != Kind.ADD) quad(view, p.getX(), top - rows.edges[held.row + 1], p.getWidth(), rows.edges[held.row + 1] - rows.edges[held.row], Ui.DIM, alphaMult);
        if (over && rows.edges.length < 2) Ui.frame(rows.box.getPosition(), Ui.GOLD, alphaMult);
        else if (over) {
            int row = row(rows, y);
            float edge = Math.max(rows.edges[row] - 3f, 0f);
            if (held.kind == Kind.ADD || row != held.row) quad(view, p.getX(), top - edge - 3f, p.getWidth(), 3f, Ui.GOLD, alphaMult);
        }
        Ui.end();
    }

    /** The part of the quad that the list shows. */
    private static void quad(PositionAPI view, float x, float y, float w, float h, Color c, float alphaMult) {
        float from = Math.max(y, view.getY()), to = Math.min(y + h, view.getY() + view.getHeight());
        if (to > from) Misc.renderQuad(x, from, w, to - from, c, alphaMult);
    }
}
