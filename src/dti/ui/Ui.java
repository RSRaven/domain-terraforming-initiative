package dti.ui;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.CustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.impl.campaign.ids.Strings;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.BaseTooltipCreator;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.CutStyle;
import com.fs.starfarer.api.ui.Fonts;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.ScrollPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation;
import com.fs.starfarer.api.util.Misc;
import org.lwjgl.opengl.GL11;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The look DTI's windows share: the colors, the framed boxes, the buttons, the texts, pictures and bars, the click areas
 * and the lists that keep their place. Every x and y is where the thing shows, from the panel's left top corner: the
 * methods take the game's inset ({@link #INSET}) off.
 */
public final class Ui {
    private Ui() {}

    public static final Color BG = new Color(0x05090d), GRID = new Color(70, 160, 175, 13), BOX = new Color(0x07121a),
            FRAME = new Color(0x1d4d55), CARD = new Color(0x0a1820), CARD_HOVER = new Color(0x0f2430), CARD_OPEN = new Color(0x0f2a30), CARD_FRAME = new Color(0x1f5560),
            CARD_LINE = new Color(0x1a4650), ICON_BG = new Color(0x061015), ICON_FRAME = new Color(0x12323a), CYAN = new Color(0x5fd6e4),
            WHITE = new Color(0xe8f6f8), MUTED = new Color(0x7fa9b1), SOFT = new Color(0x9fbcc3), ORANGE = new Color(0xf0883e),
            RED = new Color(0xff6b5e), GREEN = new Color(0x7ed957), GOLD = new Color(0xffd75e), BAR = new Color(0x46b7c6),
            BAR_TRACK = new Color(0x123038), DIM = new Color(0, 0, 0, 140), OFF_BG = new Color(0x0b161c), OFF_FRAME = new Color(0x1a2d34),
            OFF_TEXT = new Color(0x5a7078);
    /** The game draws what a UI element holds this far right of the element's left edge; a scroller cuts what runs over its right edge. */
    public static final float INSET = 5f;
    /** The usual height of a button, and the room its text has on both sides together. */
    public static final float BUTTON_H = 26f, BUTTON_PAD = 22f;

    // ---- drawing ----

    /** A panel's plugin that others may lie on: a box, a click area. The layout check lets nothing lie on any other. */
    public interface Back extends CustomUIPanelPlugin {}

    /** Before the colored quads; {@link #end} after them puts the game's state back. */
    public static void begin() {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }

    public static void end() {
        GL11.glPopAttrib();
    }

    /** Fills the place; between {@link #begin} and {@link #end}. */
    public static void fill(PositionAPI p, Color c, float alphaMult) {
        Misc.renderQuad(p.getX(), p.getY(), p.getWidth(), p.getHeight(), c, alphaMult);
    }

    /** A 1 px frame at the edge of the place; between {@link #begin} and {@link #end}. */
    public static void frame(PositionAPI p, Color c, float alphaMult) {
        float x = p.getX(), y = p.getY(), w = p.getWidth(), h = p.getHeight();
        Misc.renderQuad(x, y, w, 1f, c, alphaMult);
        Misc.renderQuad(x, y + h - 1f, w, 1f, c, alphaMult);
        Misc.renderQuad(x, y, 1f, h, c, alphaMult);
        Misc.renderQuad(x + w - 1f, y, 1f, h, c, alphaMult);
    }

    /** The dark back of a window with its faint grid; between {@link #begin} and {@link #end}. */
    public static void grid(PositionAPI p, float alphaMult) {
        float x = p.getX(), y = p.getY(), w = p.getWidth(), h = p.getHeight();
        fill(p, BG, alphaMult);
        for (float gx = x + 24f; gx < x + w; gx += 24f) Misc.renderQuad(gx, y, 1f, h, GRID, alphaMult);
        for (float gy = y + 24f; gy < y + h; gy += 24f) Misc.renderQuad(x, gy, w, 1f, GRID, alphaMult);
    }

    /** A plugin that knows its place. */
    private abstract static class Drawn extends BaseCustomUIPanelPlugin {
        PositionAPI p;

        @Override
        public void positionChanged(PositionAPI position) {
            p = position;
        }
    }

    /** The back of a window: {@link #grid}. */
    public static final class Grid extends Drawn implements Back {
        @Override
        public void renderBelow(float alphaMult) {
            if (p == null) return;
            begin();
            grid(p, alphaMult);
            end();
        }
    }

    /**
     * A box: its fill and a 1 px frame below the contents, null for none; dim lays a dark veil over them. In a dialog, it
     * passes the presses of the buttons on it to presses; in the Intel screen the entry gets them, and presses is null.
     */
    public static final class Box extends Drawn implements Back {
        private final Color fill, edge;
        private final boolean dim;
        private final CustomUIPanelPlugin presses;

        public Box(Color fill, Color edge) {
            this(fill, edge, false, null);
        }

        public Box(Color fill, Color edge, boolean dim, CustomUIPanelPlugin presses) {
            this.fill = fill;
            this.edge = edge;
            this.dim = dim;
            this.presses = presses;
        }

        @Override
        public void renderBelow(float alphaMult) {
            if (p == null) return;
            begin();
            if (fill != null) fill(p, fill, alphaMult);
            if (edge != null) frame(p, edge, alphaMult);
            end();
        }

        @Override
        public void render(float alphaMult) {
            if (p == null || !dim) return;
            begin();
            fill(p, DIM, alphaMult);
            end();
        }

        @Override
        public void buttonPressed(Object buttonId) {
            if (presses != null) presses.buttonPressed(buttonId);
        }
    }

    /** A 1 px frame over what lies below it; it takes no click. */
    private static final class Edge extends Drawn implements Back {
        private final Color color;

        Edge(Color color) {
            this.color = color;
        }

        @Override
        public void render(float alphaMult) {
            if (p == null) return;
            begin();
            frame(p, color, alphaMult);
            end();
        }
    }

    /** The back of a button that is off. */
    public static final class Off extends Drawn {
        @Override
        public void renderBelow(float alphaMult) {
            if (p == null) return;
            begin();
            fill(p, OFF_BG, alphaMult);
            frame(p, OFF_FRAME, alphaMult);
            end();
        }
    }

    /** A picture at the panel's size less a pad, on a dark back with a frame, null for none. square: as wide as high, in the middle. */
    public static final class Pic extends Drawn {
        private final SpriteAPI sprite;
        private final float pad, alpha;
        private final Color tint, back, edge;
        private final boolean square;

        public Pic(String sprite, float pad, Color tint, float alpha, Color back, Color edge, boolean square) {
            this.sprite = sprite == null ? null : Global.getSettings().getSprite(sprite);
            this.pad = pad;
            this.tint = tint;
            this.alpha = alpha;
            this.back = back;
            this.edge = edge;
            this.square = square;
        }

        @Override
        public void render(float alphaMult) {
            if (p == null) return;
            float w = p.getWidth(), h = p.getHeight();
            if (back != null || edge != null) {
                begin();
                if (back != null) fill(p, back, alphaMult);
                if (edge != null) frame(p, edge, alphaMult);
                end();
            }
            if (sprite == null) return;
            float side = Math.min(w, h);
            sprite.setColor(tint);
            sprite.setAlphaMult(alphaMult * alpha);
            sprite.setSize((square ? side : w) - 2f * pad, (square ? side : h) - 2f * pad);
            sprite.renderAtCenter(p.getX() + w / 2f, p.getY() + h / 2f);
        }
    }

    /** A thin progress bar with a frame; done from 0 to 1. */
    public static final class Bar extends Drawn {
        private final float done;

        public Bar(float done) {
            this.done = Math.max(0f, Math.min(1f, done));
        }

        @Override
        public void renderBelow(float alphaMult) {
            if (p == null) return;
            begin();
            fill(p, BAR_TRACK, alphaMult);
            Misc.renderQuad(p.getX(), p.getY(), p.getWidth() * done, p.getHeight(), BAR, alphaMult);
            frame(p, FRAME, alphaMult);
            end();
        }
    }

    /** An arrow to the right. */
    private static final class Arrow extends Drawn {
        @Override
        public void render(float alphaMult) {
            if (p == null) return;
            float right = p.getX() + p.getWidth(), mid = p.getY() + p.getHeight() / 2f;
            begin();
            Misc.renderQuad(p.getX(), mid - 1f, p.getWidth() - 1f, 2f, CYAN, alphaMult);
            for (int i = 1; i <= 5; i++) {
                Misc.renderQuad(right - 2f - i, mid + i - 1f, 2f, 1.5f, CYAN, alphaMult);
                Misc.renderQuad(right - 2f - i, mid - i - 0.5f, 2f, 1.5f, CYAN, alphaMult);
            }
            end();
        }
    }

    // ---- boxes, pictures and lines ----

    /** A box on the panel ({@link Box}); the contents go on the panel it returns. */
    public static CustomPanelAPI box(CustomPanelAPI panel, float x, float y, float w, float h, Color fill, Color edge) {
        CustomPanelAPI b = panel.createCustomPanel(w, h, new Box(fill, edge));
        panel.addComponent(b).inTL(x, y);
        return b;
    }

    /** A thin line across. */
    public static void divider(CustomPanelAPI panel, float x, float y, float w, Color color) {
        box(panel, x, y, w, 1f, color, null);
    }

    /** Puts the thing, made by the panel, on it, with a tooltip when tip is not null. */
    public static void put(CustomPanelAPI panel, CustomPanelAPI thing, TooltipMakerAPI.TooltipCreator tip, TooltipLocation where, float x, float y) {
        if (tip == null) {
            panel.addComponent(thing).inTL(x, y);
            return;
        }
        TooltipMakerAPI el = panel.createUIElement(thing.getPosition().getWidth(), thing.getPosition().getHeight(), false);
        el.addCustom(thing, 0f);
        el.addTooltipToPrevious(tip, where);
        panel.addUIElement(el).inTL(x - INSET, y);
    }

    /** A tooltip for a part of the panel; put it before the texts there, so they lie on it. */
    public static void tipArea(CustomPanelAPI panel, TooltipMakerAPI.TooltipCreator tip, TooltipLocation where, float x, float y, float w, float h) {
        put(panel, panel.createCustomPanel(w, h, new Box(null, null)), tip, where, x, y);
    }

    /** A structure's picture or a condition's icon at this size, with a thin frame. */
    public static void picture(CustomPanelAPI panel, String sprite, TooltipMakerAPI.TooltipCreator tip, float x, float y, float w, float h) {
        put(panel, panel.createCustomPanel(w, h, new Pic(sprite, 1f, Color.WHITE, 1f, null, ICON_FRAME, false)), tip, TooltipLocation.BELOW, x, y);
    }

    /** The planet as a turning globe: the game draws it anew each frame, so not too many on one page. It keeps the clicks on it: a {@link Plate} with no fill over it takes them. */
    public static void planet(CustomPanelAPI panel, PlanetAPI planet, float x, float y, float size) {
        TooltipMakerAPI el = panel.createUIElement(size, size, false);
        el.showPlanetInfo(planet, size, size, false, 0f);
        panel.addUIElement(el).inTL(x - INSET, y);
    }

    /** The planet with a {@link Plate} over it: a click on it goes to clicks with the id. list: as for a plate. */
    public static void planet(CustomPanelAPI panel, PlanetAPI planet, float x, float y, float size, Clicks clicks, Object id, TooltipMakerAPI list) {
        planet(panel, planet, x, y, size);
        panel.addComponent(panel.createCustomPanel(size, size, new Plate(null, null, clicks, id, list))).inTL(x, y);
    }

    /** The height of an {@link #arrow}. */
    public static final float ARROW_H = 13f;

    /** An arrow from what is now to what comes after. */
    public static void arrow(CustomPanelAPI panel, float x, float y, float w) {
        panel.addComponent(panel.createCustomPanel(w, ARROW_H, new Arrow())).inTL(x, y);
    }

    public static void bar(CustomPanelAPI panel, float done, float x, float y, float w, float h) {
        panel.addComponent(panel.createCustomPanel(w, h, new Bar(done))).inTL(x, y);
    }

    // ---- texts ----

    /** An element for texts w wide: the game keeps an {@link #INSET} free on each side of them. Put it at x - INSET. */
    public static TooltipMakerAPI texts(CustomPanelAPI panel, String font, float w) {
        TooltipMakerAPI el = panel.createUIElement(w + 2f * INSET, 1f, false);
        el.setParaFont(font);
        return el;
    }

    /** Credits as the game writes them, right to the last digit in large sums too. */
    public static String credits(int n) {
        return Misc.getFormat().format((long) n) + Strings.C;
    }

    /** The width that holds the text in one line in this font. */
    public static float width(String text, String font) {
        TooltipMakerAPI el = Global.getSettings().createCustom(10f, 10f, null).createUIElement(10f, 10f, false);
        el.setParaFont(font);
        return (float) Math.ceil(el.computeStringWidth(text)) + 2f;
    }

    /** The height of the text wrapped at this width. */
    public static float height(String text, String font, float w) {
        TooltipMakerAPI el = texts(Global.getSettings().createCustom(w, 10f, null), font, w);
        para(el, text, WHITE, 0f);
        return el.getHeightSoFar();
    }

    /** A text in the game's font, wrapped at w. Returns its height. */
    public static float text(CustomPanelAPI panel, String text, Color color, float x, float y, float w) {
        return text(panel, text, color, Fonts.DEFAULT_SMALL, Alignment.TL, x, y, w);
    }

    /** The same in another font, or at the middle or the right (TR) of w. */
    public static float text(CustomPanelAPI panel, String text, Color color, String font, Alignment align, float x, float y, float w) {
        TooltipMakerAPI el = texts(panel, font, w);
        LabelAPI l = para(el, text, color, 0f);
        l.setAlignment(align);
        panel.addUIElement(el).inTL(x - INSET, y);
        return el.getHeightSoFar();
    }

    public static LabelAPI para(TooltipMakerAPI el, String text, Color color, float pad) {
        return para(el, text, color, pad, color);
    }

    /**
     * A paragraph in one color, with each value in {@code hl} (in order of their place in the text). Every piece of the
     * text goes in as a value of the game's formatting, each with its color, so a % in a text shows as it is.
     */
    public static LabelAPI para(TooltipMakerAPI el, String text, Color color, float pad, Color hl, String... values) {
        List<String> parts = new ArrayList<>();
        List<Color> colors = new ArrayList<>();
        int from = 0;
        for (String v : values) {
            int at = v == null || v.isEmpty() ? -1 : text.indexOf(v, from);
            if (at < 0) continue;
            piece(parts, colors, text.substring(from, at), color);
            piece(parts, colors, v, hl);
            from = at + v.length();
        }
        piece(parts, colors, text.substring(from), color);
        if (parts.isEmpty()) piece(parts, colors, " ", color);
        StringBuilder format = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) format.append("%s");
        return el.addPara(format.toString(), pad, colors.toArray(new Color[0]), parts.toArray(new String[0]));
    }

    private static void piece(List<String> parts, List<Color> colors, String text, Color color) {
        if (text.isEmpty()) return;
        parts.add(text);
        colors.add(color);
    }

    // ---- tooltips ----

    /** A tooltip of one paragraph, with the values in the highlight color. */
    public static TooltipMakerAPI.TooltipCreator tip(final String text, final String... values) {
        return new BaseTooltipCreator() {
            @Override
            public float getTooltipWidth(Object param) {
                return 420f;
            }

            @Override
            public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, Object param) {
                para(tooltip, text, Misc.getTextColor(), 0f, Misc.getHighlightColor(), values);
            }
        };
    }

    /** The building's own tooltip, as in the colony screen. */
    public static TooltipMakerAPI.TooltipCreator buildingTip(final Industry industry) {
        return new BaseTooltipCreator() {
            @Override
            public float getTooltipWidth(Object param) {
                return 450f;
            }

            @Override
            public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, Object param) {
                try {
                    industry.createTooltip(Industry.IndustryTooltipMode.NORMAL, tooltip, expanded);
                } catch (RuntimeException e) {
                    // ponytail: the colony screen is the building tooltip's home; if it breaks here, a plain line instead.
                    Global.getLogger(Ui.class).warn("DTI: no building tooltip in DTI Projects", e);
                    tooltip.addPara(industry.getCurrentName(), 0f);
                }
            }
        };
    }

    /** The condition's own tooltip, as in the colony screen. */
    public static TooltipMakerAPI.TooltipCreator conditionTip(final MarketConditionAPI c) {
        return new BaseTooltipCreator() {
            @Override
            public float getTooltipWidth(Object param) {
                return c.getPlugin().getTooltipWidth();
            }

            @Override
            public boolean isTooltipExpandable(Object param) {
                return c.getPlugin().isTooltipExpandable();
            }

            @Override
            public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, Object param) {
                try {
                    c.getPlugin().createTooltip(tooltip, expanded);
                } catch (RuntimeException e) {
                    // ponytail: a mod's condition may expect a colony here; then its name only.
                    Global.getLogger(Ui.class).warn("DTI: no condition tooltip in DTI Projects", e);
                    tooltip.addPara(c.getName(), 0f);
                }
            }
        };
    }

    // ---- buttons ----

    /** A button's state: live, the chosen one of a row, gold for the main one, off. */
    public enum Look {
        LIVE(new Color(0xbfeff5), new Color(0x0f2a30), new Color(0x2b7b86)), CHOSEN(Color.WHITE, new Color(0x1f6472), CYAN),
        MAIN(GOLD, new Color(0x2a2309), new Color(0xb8952a)), OFF(OFF_TEXT, OFF_BG, OFF_FRAME);

        final Color text, back, edge;

        Look(Color text, Color back, Color edge) {
            this.text = text;
            this.back = back;
            this.edge = edge;
        }
    }

    /** The width a button needs for its text. */
    public static float buttonWidth(String text) {
        return width(text, Fonts.ORBITRON_12) + BUTTON_PAD;
    }

    /** A button; its press goes to the Intel entry's buttonPressConfirmed with the id, or to the panel's plugin in a dialog. tip may be null. */
    public static void button(CustomPanelAPI panel, String text, Object id, Look look, TooltipMakerAPI.TooltipCreator tip, float x, float y, float w, float h) {
        if (look == Look.OFF) {
            offButton(panel, text, tip, x, y, w, h);
            return;
        }
        TooltipMakerAPI el = panel.createUIElement(w, h, false);
        el.addButton(text, id, look.text, look.back, Alignment.MID, CutStyle.NONE, w, h, 0f);
        if (tip != null) el.addTooltipToPrevious(tip, TooltipLocation.BELOW);
        panel.addUIElement(el).inTL(x - INSET, y);
        panel.addComponent(panel.createCustomPanel(w, h, new Edge(look.edge))).inTL(x, y);
    }

    /**
     * A button that is off: a drawn dark box, not a button, because the game draws a disabled button lighter than a live
     * one.
     */
    private static void offButton(CustomPanelAPI panel, String text, TooltipMakerAPI.TooltipCreator tip, float x, float y, float w, float h) {
        TooltipMakerAPI el = panel.createUIElement(w, h, false);
        CustomPanelAPI off = panel.createCustomPanel(w, h, new Off());
        TooltipMakerAPI label = texts(off, Fonts.ORBITRON_12, w);
        para(label, text, OFF_TEXT, 0f).setAlignment(Alignment.MID);
        off.addUIElement(label).inTL(-INSET, (h - label.getHeightSoFar()) / 2f);
        el.addCustom(off, 0f);
        if (tip != null) el.addTooltipToPrevious(tip, TooltipLocation.BELOW);
        panel.addUIElement(el).inTL(x - INSET, y);
    }

    /** The gap between a row's buttons, and between its label and the first. */
    private static final float ROW_GAP = 5f;

    /** The width {@link #choices} takes. */
    public static float choicesWidth(String label, String[] names) {
        float w = width(label, Fonts.DEFAULT_SMALL);
        for (String n : names) w += ROW_GAP + buttonWidth(n);
        return w;
    }

    /** A label and a row of buttons, one of them chosen. */
    public static void choices(CustomPanelAPI panel, String label, Object[] ids, String[] names, Object chosen, float x, float y) {
        float lw = width(label, Fonts.DEFAULT_SMALL);
        text(panel, label, MUTED, x, y + (BUTTON_H - 15f) / 2f, lw);
        x += lw + ROW_GAP;
        for (int i = 0; i < ids.length; i++) {
            float w = buttonWidth(names[i]);
            button(panel, names[i], ids[i], ids[i].equals(chosen) ? Look.CHOSEN : Look.LIVE, null, x, y, w, BUTTON_H);
            x += w + ROW_GAP;
        }
    }

    // ---- click areas ----

    /** x, y is in the place. */
    public static boolean in(PositionAPI p, float x, float y) {
        return p != null && x >= p.getX() && x < p.getX() + p.getWidth() && y >= p.getY() && y < p.getY() + p.getHeight();
    }

    /** x, y is in the place, on the part the list that holds it shows; list may be null. */
    public static boolean shown(PositionAPI p, TooltipMakerAPI list, float x, float y) {
        return in(p, x, y) && (list == null || list.getExternalScroller() == null || in(list.getExternalScroller().getPosition(), x, y));
    }

    /**
     * Takes the clicks of the {@link Plate}s and gives them on in its next frame, not while the game walks the page's
     * input: the click may draw the page again. Put it on the page once, 1 by 1, beside the plates.
     */
    public static final class Clicks extends BaseCustomUIPanelPlugin {
        private final Consumer<Object> act;
        private Object pending;

        public Clicks(Consumer<Object> act) {
            this.act = act;
        }

        void click(Object id) {
            pending = id;
            Global.getSoundPlayer().playUISound("ui_button_pressed", 1f, 1f);
        }

        @Override
        public void advance(float amount) {
            if (pending == null) return;
            Object id = pending;
            pending = null;
            act.accept(id);
        }
    }

    /**
     * A box that is one big button: it lights up under the mouse, and a click goes to {@link Clicks}, with no question
     * before it. Drawn here, because the game paints a button that large black over what it lies on. In a list, only the
     * part the list shows takes the mouse. With no fill it draws nothing: such a one goes over what keeps clicks to
     * itself, as the turning planet does.
     */
    public static final class Plate extends Drawn implements Back {
        private final Color fill, edge;
        private final Clicks clicks;
        private final Object id;
        private final TooltipMakerAPI list;
        private boolean pressed;

        /** clicks null: it only lights up. list: the element that scrolls and holds the plate, or null. */
        public Plate(Color fill, Color edge, Clicks clicks, Object id, TooltipMakerAPI list) {
            this.fill = fill;
            this.edge = edge;
            this.clicks = clicks;
            this.id = id;
            this.list = list;
        }

        private boolean over(float x, float y) {
            return shown(p, list, x, y);
        }

        @Override
        public void processInput(List<InputEventAPI> events) {
            if (clicks == null) return;
            for (InputEventAPI e : events) {
                if (e.isConsumed()) continue;
                if (e.isLMBDownEvent()) pressed = over(e.getX(), e.getY());
                else if (e.isLMBUpEvent()) {
                    if (pressed && over(e.getX(), e.getY())) {
                        e.consume();
                        clicks.click(id);
                    }
                    pressed = false;
                }
            }
        }

        @Override
        public void renderBelow(float alphaMult) {
            if (p == null || fill == null) return;
            boolean lit = over(Global.getSettings().getMouseX(), Global.getSettings().getMouseY());
            begin();
            fill(p, lit ? CARD_HOVER : fill, alphaMult);
            frame(p, edge, alphaMult);
            end();
        }
    }

    /**
     * A picture that is a button, with a click for each mouse button ({@link Clicks}): it has a thin frame, or a thick one
     * in the color given. In a list, only the part the list shows takes the mouse.
     */
    public static final class IconButton extends Drawn {
        private final Plate mouse;
        private final Pic pic;
        final Color chosen;
        private final Clicks clicks;
        private final Object right;

        /** sprite and chosen may be null; list: as for a {@link Plate}. */
        public IconButton(String sprite, Color chosen, Clicks clicks, Object left, Object right, TooltipMakerAPI list) {
            mouse = new Plate(null, null, clicks, left, list);
            pic = new Pic(sprite, 1f, Color.WHITE, 1f, null, null, false);
            this.chosen = chosen;
            this.clicks = clicks;
            this.right = right;
        }

        @Override
        public void positionChanged(PositionAPI position) {
            super.positionChanged(position);
            mouse.positionChanged(position);
            pic.positionChanged(position);
        }

        @Override
        public void processInput(List<InputEventAPI> events) {
            mouse.processInput(events);
            for (InputEventAPI e : events) {
                if (e.isConsumed() || !e.isRMBDownEvent() || !mouse.over(e.getX(), e.getY())) continue;
                e.consume();
                clicks.click(right);
            }
        }

        /** Below what lies on it: the text of one with no picture. */
        @Override
        public void renderBelow(float alphaMult) {
            if (p == null) return;
            begin();
            fill(p, ICON_BG, alphaMult);
            end();
        }

        @Override
        public void render(float alphaMult) {
            if (p == null) return;
            pic.render(alphaMult);
            boolean lit = mouse.over(Global.getSettings().getMouseX(), Global.getSettings().getMouseY());
            float x = p.getX(), y = p.getY(), w = p.getWidth(), h = p.getHeight(), t = chosen == null ? 1f : 2f;
            Color c = chosen != null ? chosen : lit ? CYAN : ICON_FRAME;
            begin();
            Misc.renderQuad(x, y, w, t, c, alphaMult);
            Misc.renderQuad(x, y + h - t, w, t, c, alphaMult);
            Misc.renderQuad(x, y, t, h, c, alphaMult);
            Misc.renderQuad(x + w - t, y, t, h, c, alphaMult);
            end();
        }
    }

    // ---- lists ----

    /**
     * The lists of a page and where each is scrolled, by name: {@link #keep} before the page is drawn again, then
     * {@link #scrolls} puts each back. A list behind the tab shown ({@link #hides}) keeps its place too.
     */
    public static final class Lists {
        private final Map<String, TooltipMakerAPI> shown = new HashMap<>();
        private final Map<String, Float> places = new HashMap<>();
        private final Set<String> hidden = new HashSet<>();

        /** The next drawing puts each list back where it is now. */
        public void keep() {
            for (Map.Entry<String, TooltipMakerAPI> e : shown.entrySet()) {
                ScrollPanelAPI s = e.getValue().getExternalScroller();
                if (s != null) places.put(e.getKey(), s.getYOffset());
            }
        }

        /** After {@link #keep}: the next drawing shows the top of this list. */
        public void top(String name) {
            places.remove(name);
        }

        /** A new drawing begins: the lists of the last one are gone, their kept places stay. */
        public void clear() {
            shown.clear();
            hidden.clear();
        }

        /** The page being drawn has this list behind another tab: its kept place stays for the drawing that shows it. */
        public void hides(String name) {
            hidden.add(name);
        }

        /** The drawing ended: a place kept for a list the page does not have is of no use. */
        public void drawn() {
            places.keySet().retainAll(hidden);
        }

        /**
         * el is the list of this name, just added to its panel: it goes back to the kept place, if any, but not past its
         * end (the game's scroller does not stop there), so a list that got shorter shows no blank space under it.
         */
        public void scrolls(String name, TooltipMakerAPI el) {
            shown.put(name, el);
            Float at = places.remove(name);
            ScrollPanelAPI s = el.getExternalScroller();
            if (at != null && s != null) s.setYOffset(Math.max(0f, Math.min(at, el.getHeightSoFar() - s.getPosition().getHeight())));
        }

        /** After {@link #scrolls}: el scrolls as little as it takes to show what lies from top to bottom in it. */
        public static void show(TooltipMakerAPI el, float top, float bottom) {
            ScrollPanelAPI s = el.getExternalScroller();
            if (s == null) return;
            float at = Math.min(Math.max(s.getYOffset(), bottom - s.getPosition().getHeight()), top);
            s.setYOffset(Math.max(0f, at));
        }
    }
}
