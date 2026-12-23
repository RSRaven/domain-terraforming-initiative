package dti.broker;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.CargoStackAPI;
import com.fs.starfarer.api.campaign.CustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.CustomVisualDialogDelegate;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.campaign.SpecialItemSpecAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.BaseTooltipCreator;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.CutStyle;
import com.fs.starfarer.api.ui.Fonts;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.ScrollPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import dti.logic.BrokerRules;
import dti.logic.BrokerTexts;
import dti.logic.BrokerTrade;
import dti.logic.BrokerWindow;
import dti.logic.Cells;
import dti.logic.Items;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The broker window: one big panel over the market dialog. Top: the title, the world, the credits and Leave; then the
 * broker with the spoken line, the standing box and the portrait; left the stock by tier as cards, right the DTI
 * items in the fleet's cargo. Every word comes from {@link BrokerWindow}; the trades are {@link BrokerTrade}.
 * <p>
 * A button press is kept until the next frame of the dialog, which runs the trade and draws the panel again.
 */
final class BrokerPanel extends BaseCustomUIPanelPlugin {
    private static final Color BG = new Color(0x05090d), GRID = new Color(70, 160, 175, 13), BOX = new Color(0x07121a),
            FRAME = new Color(0x1d4d55), CARD = new Color(0x0a1820), CARD_FRAME = new Color(0x1f5560),
            ICON_BG = new Color(0x061015), ICON_FRAME = new Color(0x12323a), LOCKED_BG = new Color(0x081319),
            LOCKED_FRAME = new Color(0x2a4a52), CYAN = new Color(0x5fd6e4), WHITE = new Color(0xe8f6f8),
            MUTED = new Color(0x7fa9b1), SOFT = new Color(0x9fbcc3), ORANGE = new Color(0xf0883e),
            SOLD_BY_YOU = new Color(0xe6c84a), GOLD_FRAME = new Color(0x6b5a1e), GREEN = new Color(0x7ed957),
            BAR = new Color(0x46b7c6), BAR_TRACK = new Color(0x123038), SWAP_BG = new Color(0x16130a),
            DIM = new Color(0, 0, 0, 140), OFF_BG = new Color(0x0b161c), OFF_FRAME = new Color(0x1a2d34), OFF_TEXT = new Color(0x5a7078);
    private static final float PAD = 14f, GAP = 12f, TOP_H = 52f, MID_H = 150f, BUTTON_H = 26f, COLUMNS = 5f;
    /** The game draws what a UI element holds this far right of the element's left edge; a scroller cuts what runs over its right edge. */
    private static final float INSET = 5f;

    private final BrokerWorld w;
    private final BrokerWindow m;
    private final BrokerTexts t;
    private final Runnable closed;
    private CustomPanelAPI root;
    private CustomVisualDialogDelegate.DialogCallbacks callbacks;
    private PositionAPI p;
    /** The broker's line: the greeting, then the reply to the last trade. */
    private String line, lineBeforeSwap;
    /** During a swap: the stock item the player wants, and the cargo row picked to give (its key), or null. */
    private BrokerWorld.Stock wanted;
    private String give;
    /** The count to sell of each cargo row, by its key. */
    private final Map<String, Integer> counts = new HashMap<>();
    private Act pending;
    /** The scrollers of the stock and the cargo lists, as last drawn. */
    private ScrollPanelAPI stockScroll, cargoScroll;
    /** The hover area of the standing box. */
    private ButtonAPI standingHover;
    /** The height of a card's icon: smaller on a small screen. */
    private float iconH = 96f;

    BrokerPanel(BrokerWorld w, Runnable closed) {
        this.w = w;
        this.t = Brokers.texts();
        this.m = new BrokerWindow(t);
        this.closed = closed;
        this.line = t.text(w.greeting);
    }

    /** The window's width and height on this screen. */
    static float[] size() {
        return BrokerWindow.size(Global.getSettings().getScreenWidth(), Global.getSettings().getScreenHeight());
    }

    CustomVisualDialogDelegate delegate() {
        return new CustomVisualDialogDelegate() {
            @Override
            public void init(CustomPanelAPI panel, DialogCallbacks c) {
                root = panel;
                callbacks = c;
                build();
            }

            @Override
            public CustomUIPanelPlugin getCustomPanelPlugin() {
                return BrokerPanel.this;
            }

            @Override
            public float getNoiseAlpha() {
                return 0f;
            }

            @Override
            public void advance(float amount) {
                if (pending == null || root == null) return;
                Act a = pending;
                pending = null;
                if (act(a)) {
                    // Both lists keep their scroll through the new drawing.
                    float stockY = stockScroll == null ? 0f : stockScroll.getYOffset();
                    float cargoY = cargoScroll == null ? 0f : cargoScroll.getYOffset();
                    root.clearChildren();
                    build();
                    if (stockScroll != null) stockScroll.setYOffset(stockY);
                    if (cargoScroll != null) cargoScroll.setYOffset(cargoY);
                }
            }

            @Override
            public void reportDismissed(int option) {
                closed.run();
            }
        };
    }

    // ---- the input and the trades ----

    /** What a button does, and on what: a stock item or a cargo row's key. */
    private static final class Act {
        final String kind;
        final Object on;

        Act(String kind, Object on) {
            this.kind = kind;
            this.on = on;
        }
    }

    private static final String LEAVE = "leave", BUY = "buy", SWAP = "swap", CANCEL = "cancel", GIVE = "give", CONFIRM = "confirm",
            MINUS = "minus", PLUS = "plus", SELL = "sell", STANDING = "standing";

    @Override
    public void buttonPressed(Object buttonId) {
        if (buttonId instanceof Act) pending = (Act) buttonId;
    }

    /** Runs a press; true when the panel must be drawn again. */
    private boolean act(Act a) {
        switch (a.kind) {
            case LEAVE:
                callbacks.dismissDialog();
                return false;
            case BUY: {
                BrokerWorld.Stock lot = (BrokerWorld.Stock) a.on;
                BrokerTrade.Result r = BrokerTrade.buy(lot, basePrice(lot.itemId), credits());
                if (r != null) {
                    move(r, null);
                    line = m.replyBuy(Items.pristine(lot.itemId));
                }
                return true;
            }
            case SWAP: {
                BrokerWorld.Stock lot = (BrokerWorld.Stock) a.on;
                if (lot.left <= 0 || swapTip(cargoIds(rows()), lot) != null) return true;
                wanted = lot;
                give = null;
                lineBeforeSwap = line;
                line = m.swapStart();
                return true;
            }
            case CANCEL:
                endSwap();
                line = lineBeforeSwap;
                return true;
            case GIVE:
                give = (String) a.on;
                return true;
            case CONFIRM: {
                Row row = row(give);
                if (wanted == null || row == null) return true;
                BrokerTrade.Result r = BrokerTrade.swap(w.stock, BrokerPanel::newLot, wanted, row.itemId, row.count, basePrice(wanted.itemId), credits());
                if (r != null) {
                    move(r, row.data);
                    line = m.replySwap();
                    endSwap();
                }
                return true;
            }
            case MINUS:
            case PLUS: {
                Row row = row((String) a.on);
                if (row != null) counts.put(row.key, BrokerTrade.count(count(row), MINUS.equals(a.kind) ? -1 : 1, row.count));
                return true;
            }
            case SELL: {
                Row row = row((String) a.on);
                if (row == null) return true;
                BrokerTrade.Result r = BrokerTrade.sell(w.stock, BrokerPanel::newLot, row.itemId, row.marked, count(row), row.count, basePrice(row.itemId));
                if (r != null) {
                    move(r, row.data);
                    line = m.replySale(row.marked);
                    counts.remove(row.key);
                }
                return true;
            }
            case STANDING:
                // The box only shows its tooltip: a click changes nothing, and the hover area does not stay lit.
                if (standingHover != null) standingHover.setChecked(false);
                return false;
            default:
                return true;
        }
    }

    /** Why this stock item cannot be swapped for now, or null when it can. */
    private String swapTip(List<String> cargoIds, BrokerWorld.Stock lot) {
        return m.swapTooltip(cargoIds, lot.itemId, credits(), BrokerRules.swapFee(basePrice(lot.itemId)));
    }

    private void endSwap() {
        wanted = null;
        give = null;
    }

    private static BrokerWorld.Stock newLot(String itemId) {
        return new BrokerWorld.Stock(itemId, 0);
    }

    /**
     * Moves what a trade says: the item given leaves the fleet's cargo (with its own data, so a marked stack loses a
     * marked item), the item got comes in with the mark, the credits change, and sale points go to the standing.
     */
    private static void move(BrokerTrade.Result r, String gaveData) {
        CargoAPI cargo = Global.getSector().getPlayerFleet().getCargo();
        if (r.gave != null) cargo.removeItems(CargoAPI.CargoItemType.SPECIAL, new SpecialItemData(r.gave, gaveData), r.count);
        if (r.got != null) cargo.addSpecial(new SpecialItemData(r.got, BrokerRules.MARK), 1);
        if (r.credits > 0) cargo.getCredits().add(r.credits);
        else if (r.credits < 0) cargo.getCredits().subtract(-r.credits);
        if (r.points > 0) Brokers.get().addPoints(r.points);
    }

    private static float credits() {
        return Global.getSector().getPlayerFleet().getCargo().getCredits().get();
    }

    private static SpecialItemSpecAPI spec(String itemId) {
        return Global.getSettings().getSpecialItemSpec(itemId);
    }

    private static int basePrice(String itemId) {
        return (int) spec(itemId).getBasePrice();
    }

    private static String name(String itemId) {
        return spec(itemId).getName();
    }

    /** The structures an item fits, by name: the item's plugin params hold their ids. */
    private static String fits(String itemId) {
        List<String> names = new ArrayList<>();
        for (String id : Cells.list(spec(itemId).getParams())) {
            try {
                names.add(Global.getSettings().getIndustrySpec(id).getName());
            } catch (RuntimeException e) {
                // Another mod's id that is not loaded: left out.
            }
        }
        return String.join(", ", names);
    }

    /** One stack of DTI items in the fleet's cargo: a marked and an unmarked copy of one item are two rows. */
    private static final class Row {
        final String itemId, data, key;
        final boolean marked;
        int count;

        Row(String itemId, String data) {
            this.itemId = itemId;
            this.data = data;
            this.key = itemId + "|" + data;
            this.marked = BrokerRules.marked(data);
        }
    }

    /** The DTI items in the fleet's cargo (not colony storage): Worn first, then by name, the unmarked copy first. */
    private static List<Row> rows() {
        Map<String, Row> rows = new LinkedHashMap<>();
        for (CargoStackAPI s : Global.getSector().getPlayerFleet().getCargo().getStacksCopy()) {
            SpecialItemData d = s.getSpecialDataIfSpecial();
            if (d == null || Items.family(d.getId()) == null) continue;
            Row r = new Row(d.getId(), d.getData());
            Row had = rows.get(r.key);
            if (had == null) rows.put(r.key, had = r);
            had.count += (int) s.getSize();
        }
        List<Row> out = new ArrayList<>();
        for (Row r : rows.values()) if (r.count > 0) out.add(r);
        out.sort(Comparator.comparing((Row r) -> Items.pristine(r.itemId)).thenComparing(r -> name(r.itemId)).thenComparing(r -> r.marked));
        return out;
    }

    private static List<String> cargoIds(List<Row> rows) {
        List<String> out = new ArrayList<>();
        for (Row r : rows) out.add(r.itemId);
        return out;
    }

    private static Row row(String key) {
        for (Row r : rows()) if (r.key.equals(key)) return r;
        return null;
    }

    private int count(Row row) {
        Integer c = counts.get(row.key);
        return BrokerTrade.count(c == null ? 1 : c, 0, row.count);
    }

    // ---- the drawing ----

    @Override
    public void positionChanged(PositionAPI position) {
        p = position;
    }

    @Override
    public void renderBelow(float alphaMult) {
        if (p == null) return;
        float x = p.getX(), y = p.getY(), wd = p.getWidth(), h = p.getHeight();
        gl();
        Misc.renderQuad(x, y, wd, h, BG, alphaMult);
        for (float gx = x + 24f; gx < x + wd; gx += 24f) Misc.renderQuad(gx, y, 1f, h, GRID, alphaMult);
        for (float gy = y + 24f; gy < y + h; gy += 24f) Misc.renderQuad(x, gy, wd, 1f, GRID, alphaMult);
        frame(x, y, wd, h, FRAME, alphaMult);
    }

    private static void gl() {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }

    private static void frame(float x, float y, float wd, float h, Color c, float alphaMult) {
        Misc.renderQuad(x, y, wd, 1f, c, alphaMult);
        Misc.renderQuad(x, y + h - 1f, wd, 1f, c, alphaMult);
        Misc.renderQuad(x, y, 1f, h, c, alphaMult);
        Misc.renderQuad(x + wd - 1f, y, 1f, h, c, alphaMult);
    }

    /** A box: its fill and a 1 px frame below the contents; dim lays a dark veil over them. It passes button presses on. */
    private final class Box extends BaseCustomUIPanelPlugin {
        private final Color fill, edge;
        private final boolean dim;
        private PositionAPI bp;

        Box(Color fill, Color edge, boolean dim) {
            this.fill = fill;
            this.edge = edge;
            this.dim = dim;
        }

        @Override
        public void positionChanged(PositionAPI position) {
            bp = position;
        }

        @Override
        public void renderBelow(float alphaMult) {
            if (bp == null) return;
            gl();
            if (fill != null) Misc.renderQuad(bp.getX(), bp.getY(), bp.getWidth(), bp.getHeight(), fill, alphaMult);
            if (edge != null) frame(bp.getX(), bp.getY(), bp.getWidth(), bp.getHeight(), edge, alphaMult);
        }

        @Override
        public void render(float alphaMult) {
            if (bp == null || !dim) return;
            gl();
            Misc.renderQuad(bp.getX(), bp.getY(), bp.getWidth(), bp.getHeight(), DIM, alphaMult);
        }

        @Override
        public void buttonPressed(Object buttonId) {
            BrokerPanel.this.buttonPressed(buttonId);
        }
    }

    /** The back of a button that is off. */
    private static final class Off extends BaseCustomUIPanelPlugin {
        private PositionAPI op;

        @Override
        public void positionChanged(PositionAPI position) {
            op = position;
        }

        @Override
        public void renderBelow(float alphaMult) {
            if (op == null) return;
            gl();
            Misc.renderQuad(op.getX(), op.getY(), op.getWidth(), op.getHeight(), OFF_BG, alphaMult);
            frame(op.getX(), op.getY(), op.getWidth(), op.getHeight(), OFF_FRAME, alphaMult);
        }
    }

    /** A picture at the panel's size less a pad, on a dark back with a frame. */
    private static final class Pic extends BaseCustomUIPanelPlugin {
        private final SpriteAPI sprite;
        private final float pad, alpha;
        private final Color tint, back, edge;
        private PositionAPI pp;

        Pic(String sprite, float pad, Color tint, float alpha, Color back, Color edge) {
            this.sprite = sprite == null ? null : Global.getSettings().getSprite(sprite);
            this.pad = pad;
            this.tint = tint;
            this.alpha = alpha;
            this.back = back;
            this.edge = edge;
        }

        @Override
        public void positionChanged(PositionAPI position) {
            pp = position;
        }

        @Override
        public void render(float alphaMult) {
            if (pp == null) return;
            float x = pp.getX(), y = pp.getY(), wd = pp.getWidth(), h = pp.getHeight();
            if (back != null || edge != null) gl();
            if (back != null) Misc.renderQuad(x, y, wd, h, back, alphaMult);
            if (edge != null) frame(x, y, wd, h, edge, alphaMult);
            if (sprite == null) return;
            float size = Math.min(wd, h) - 2f * pad;
            sprite.setColor(tint);
            sprite.setAlphaMult(alphaMult * alpha);
            sprite.setSize(size, size);
            sprite.renderAtCenter(x + wd / 2f, y + h / 2f);
        }
    }

    /** The thin bar to the next level. */
    private static final class Bar extends BaseCustomUIPanelPlugin {
        private final float done;
        private PositionAPI bp;

        Bar(float done) {
            this.done = done;
        }

        @Override
        public void positionChanged(PositionAPI position) {
            bp = position;
        }

        @Override
        public void renderBelow(float alphaMult) {
            if (bp == null) return;
            gl();
            Misc.renderQuad(bp.getX(), bp.getY(), bp.getWidth(), bp.getHeight(), BAR_TRACK, alphaMult);
            Misc.renderQuad(bp.getX(), bp.getY(), bp.getWidth() * done, bp.getHeight(), BAR, alphaMult);
            frame(bp.getX(), bp.getY(), bp.getWidth(), bp.getHeight(), FRAME, alphaMult);
        }
    }

    /** The game's own tooltip of an item, as in cargo; a marked item's own data goes to its plugin. */
    private static TooltipMakerAPI.TooltipCreator itemTip(final String itemId, final String data) {
        return new BaseTooltipCreator() {
            private com.fs.starfarer.api.campaign.SpecialItemPlugin plugin;

            private com.fs.starfarer.api.campaign.SpecialItemPlugin plugin() {
                if (plugin == null) {
                    CargoAPI c = Global.getFactory().createCargo(true);
                    c.addSpecial(new SpecialItemData(itemId, data), 1);
                    plugin = c.getStacksCopy().get(0).getPlugin();
                }
                return plugin;
            }

            @Override
            public float getTooltipWidth(Object param) {
                return plugin().getTooltipWidth();
            }

            @Override
            public boolean isTooltipExpandable(Object param) {
                return plugin().isTooltipExpandable();
            }

            @Override
            public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, Object param) {
                try {
                    plugin().createTooltip(tooltip, expanded, null, null);
                } catch (RuntimeException e) {
                    Global.getLogger(BrokerPanel.class).warn("DTI: no item tooltip in the broker window", e);
                    tooltip.addPara(name(itemId), 0f);
                }
            }
        };
    }

    private static TooltipMakerAPI.TooltipCreator textTip(final List<String> lines) {
        return new BaseTooltipCreator() {
            @Override
            public float getTooltipWidth(Object param) {
                return 420f;
            }

            @Override
            public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, Object param) {
                for (int i = 0; i < lines.size(); i++) {
                    String text = lines.get(i);
                    boolean bullet = i > 0 && i < lines.size() - 1;
                    para(tooltip, (bullet ? BULLET : "") + text, Misc.getTextColor(), i == 0 ? 0f : 6f);
                }
            }
        };
    }

    private static final String BULLET = com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin.BULLET;

    /**
     * A paragraph in one color, with each value in {@code hl} (in order of their place in the text). Every piece of the
     * text goes in as a value of the game's formatting, each with its color, so a % in a text shows as it is.
     */
    private static LabelAPI para(TooltipMakerAPI el, String text, Color color, float pad, Color hl, String... values) {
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

    private static LabelAPI para(TooltipMakerAPI el, String text, Color color, float pad) {
        return para(el, text, color, pad, color);
    }

    /**
     * A button with its left edge at x, y of the panel; with a tooltip when one is given (the grey tooltips, and the
     * sale's). One that is off is a drawn dark box, not a button, because the game draws a disabled button lighter than
     * a live one; then this returns null.
     */
    private static ButtonAPI button(CustomPanelAPI panel, String text, Object id, boolean gold, boolean on, String tip,
                                    float x, float y, float wd, float h) {
        return button(panel, text, id, gold, on, tip, x, y, wd, h, false);
    }

    /** The same, in the large font when {@code large}: the signs of the count. */
    private static ButtonAPI button(CustomPanelAPI panel, String text, Object id, boolean gold, boolean on, String tip,
                                    float x, float y, float wd, float h, boolean large) {
        TooltipMakerAPI el = panel.createUIElement(wd, h, false);
        if (!on) {
            CustomPanelAPI off = panel.createCustomPanel(wd, h, new Off());
            TooltipMakerAPI label = off.createUIElement(wd, h, false);
            label.setParaFont(large ? Fonts.ORBITRON_20AA : Fonts.ORBITRON_12);
            para(label, text, OFF_TEXT, 0f).setAlignment(Alignment.MID);
            off.addUIElement(label).inTL(0f, (h - label.getHeightSoFar()) / 2f);
            el.addCustom(off, 0f);
            if (tip != null) el.addTooltipToPrevious(textTip(Collections.singletonList(tip)), TooltipMakerAPI.TooltipLocation.BELOW);
            panel.addUIElement(el).inTL(x - INSET, y);
            return null;
        }
        if (large) el.setButtonFontOrbitron20();
        else el.setButtonFontDefault();
        Color base = gold ? Misc.getHighlightColor() : Misc.getBasePlayerColor();
        Color bg = gold ? Misc.scaleColorOnly(Misc.getHighlightColor(), 0.2f) : Misc.getDarkPlayerColor();
        ButtonAPI b = el.addButton(text, id, base, bg, Alignment.MID, CutStyle.NONE, wd, h, 0f);
        if (tip != null) el.addTooltipToPrevious(textTip(Collections.singletonList(tip)), TooltipMakerAPI.TooltipLocation.BELOW);
        panel.addUIElement(el).inTL(x - INSET, y);
        return b;
    }

    private CustomPanelAPI box(CustomPanelAPI parent, float x, float y, float wd, float h, Color fill, Color edge, boolean dim) {
        CustomPanelAPI b = parent.createCustomPanel(wd, h, new Box(fill, edge, dim));
        parent.addComponent(b).inTL(x, y);
        return b;
    }

    private void build() {
        float wd = root.getPosition().getWidth(), h = root.getPosition().getHeight();
        float inner = wd - 2f * PAD;
        topBar(inner);
        float midY = PAD + TOP_H + GAP;
        float standW = Math.min(430f, inner * 0.27f), portrait = MID_H;
        float brokerW = inner - standW - portrait - 2f * GAP;
        brokerBox(PAD, midY, brokerW);
        standingBox(PAD + brokerW + GAP, midY, standW);
        CustomPanelAPI face = root.createCustomPanel(portrait, MID_H, new Pic(w.broker.getPortraitSprite(), 0f, Color.WHITE, 1f, new Color(0x0c1d25), FRAME));
        root.addComponent(face).inTL(PAD + brokerW + GAP + standW + GAP, midY);
        float lowY = midY + MID_H + GAP, lowH = h - lowY - PAD;
        iconH = lowH >= 600f ? 96f : 64f;
        float cargoW = Math.min(440f, inner * 0.28f), stockW = inner - cargoW - GAP;
        List<Row> rows = rows();
        stockBox(PAD, lowY, stockW, lowH, rows);
        cargoBox(PAD + stockW + GAP, lowY, cargoW, lowH, rows);
    }

    private void topBar(float wd) {
        CustomPanelAPI bar = box(root, PAD, PAD, wd, TOP_H, BOX, FRAME, false);
        TooltipMakerAPI left = bar.createUIElement(wd * 0.6f, TOP_H, false);
        left.setParaFont(Fonts.ORBITRON_20AA);
        para(left, t.text("window_title"), WHITE, 0f);
        left.setParaFontDefault();
        para(left, m.place(w.name, w.system), MUTED, 2f);
        bar.addUIElement(left).inTL(18f, 6f);
        float leaveW = 90f;
        String credits = Misc.getDGSCredits(credits());
        TooltipMakerAPI right = bar.createUIElement(260f, TOP_H, false);
        LabelAPI c = para(right, m.credits(credits), MUTED, 0f, Misc.getHighlightColor(), credits);
        c.setAlignment(Alignment.RMID);
        bar.addUIElement(right).inTL(wd - 18f - leaveW - 18f - 260f, (TOP_H - 16f) / 2f);
        ButtonAPI leave = button(bar, t.text("leave"), new Act(LEAVE, null), false, true, null, wd - 18f - leaveW, (TOP_H - BUTTON_H) / 2f, leaveW, BUTTON_H);
        leave.setShortcut(Keyboard.KEY_ESCAPE, false);
    }

    private void brokerBox(float x, float y, float wd) {
        CustomPanelAPI b = box(root, x, y, wd, MID_H, BOX, FRAME, false);
        TooltipMakerAPI el = b.createUIElement(wd - 40f, MID_H - 28f, false);
        el.setParaFont(Fonts.ORBITRON_20AABOLD);
        para(el, w.brokerName(), CYAN, 0f);
        el.setParaFontDefault();
        para(el, t.text("broker_post"), MUTED, 2f);
        para(el, line, Misc.getTextColor(), 10f);
        b.addUIElement(el).inTL(20f, 14f);
    }

    private void standingBox(float x, float y, float wd) {
        CustomPanelAPI b = box(root, x, y, wd, MID_H, BOX, FRAME, false);
        // Under the texts, a wide hover area for the standing tooltip.
        TooltipMakerAPI hover = b.createUIElement(wd, MID_H, false);
        standingHover = hover.addAreaCheckbox("", new Act(STANDING, null), Misc.getBasePlayerColor(), BOX, Misc.getDarkPlayerColor(), wd, MID_H, 0f);
        hover.addTooltipToPrevious(textTip(m.standingTooltip()), TooltipMakerAPI.TooltipLocation.BELOW);
        b.addUIElement(hover).inTL(0f, 0f);
        int points = Brokers.get().points;
        float in = wd - 40f;
        TooltipMakerAPI head = b.createUIElement(in, 20f, false);
        para(head, t.text("standing_heading"), MUTED, 0f);
        b.addUIElement(head).inTL(20f, 12f);
        // The points cell is as wide as its text, so "60 points · highest level" does not wrap onto the bar.
        String pointsText = m.points(points);
        float ptsW = Math.min(in * 0.6f, b.createUIElement(in, 24f, false).computeStringWidth(pointsText) + 12f);
        TooltipMakerAPI level = b.createUIElement(in - ptsW, 24f, false);
        // The large body font: Orbitron has no middle dot.
        level.setParaFont(Fonts.INSIGNIA_LARGE);
        para(level, m.level(points), WHITE, 0f);
        b.addUIElement(level).inTL(20f, 32f);
        TooltipMakerAPI pts = b.createUIElement(ptsW, 24f, false);
        LabelAPI pl = para(pts, pointsText, Misc.getHighlightColor(), 0f);
        pl.setAlignment(Alignment.RMID);
        b.addUIElement(pts).inTL(20f + in - ptsW, 36f);
        b.addComponent(b.createCustomPanel(in, 8f, new Bar(BrokerWindow.progress(points)))).inTL(20f, 62f);
        TooltipMakerAPI lines = b.createUIElement(in, 70f, false);
        para(lines, m.nextLevel(points, wanted != null), SOFT, 0f);
        String pending = m.pending(points, w.stockLevel);
        if (pending != null) para(lines, pending, SOFT, 2f);
        int days = Math.max(1, w.daysToRestock());
        String restock = m.restock(days);
        para(lines, restock, SOFT, 2f, Misc.getHighlightColor(), String.valueOf(days));
        b.addUIElement(lines).inTL(20f, 76f);
    }

    // ---- the stock ----

    private void stockBox(float x, float y, float wd, float h, List<Row> rows) {
        CustomPanelAPI b = box(root, x, y, wd, h, BOX, FRAME, false);
        float scrollW = wd - 36f, in = scrollW - 2f * INSET;
        TooltipMakerAPI sc = b.createUIElement(scrollW, h - 32f, true);
        List<String> cargoIds = cargoIds(rows);
        if (wanted == null) {
            tierRow(b, sc, in, false, cargoIds, t.text("stock_worn_heading"), m.stockLine(BrokerTrade.left(w.stock, false)));
            int pristineLeft = BrokerTrade.left(w.stock, true);
            String pristineLine = BrokerTrade.tier(w.stock, true).isEmpty() || !BrokerWindow.locked(w.stockLevel)
                    ? m.pristineLine(w.stockLevel, pristineLeft) : m.stockLine(pristineLeft);
            tierRow(b, sc, in, true, cargoIds, t.text("stock_pristine_heading"), pristineLine);
            if (BrokerWindow.locked(w.stockLevel)) sc.addCustom(lockedCard(b, Math.min(380f, in)), 10f);
        } else {
            boolean pristine = Items.pristine(wanted.itemId);
            tierRow(b, sc, in, pristine, cargoIds, t.text(pristine ? "stock_pristine_heading" : "stock_worn_heading"), m.swapStockLine(name(wanted.itemId)));
            Row row = give == null ? null : row(give);
            if (row != null) swapBar(b, sc, in, row);
        }
        b.addUIElement(sc).inTL(18f, 16f);
        stockScroll = sc.getExternalScroller();
    }

    private void heading(TooltipMakerAPI el, String text, float pad) {
        el.setParaFont(Fonts.ORBITRON_20AA);
        para(el, text, CYAN, pad);
        el.setParaFontDefault();
    }

    /** A tier's heading, its line and its cards, 5 to a line. */
    private void tierRow(CustomPanelAPI b, TooltipMakerAPI sc, float wd, boolean pristine, List<String> cargoIds, String heading, String text) {
        heading(sc, heading, sc.getHeightSoFar() > 0f ? 16f : 0f);
        para(sc, text, SOFT, 4f);
        List<BrokerWorld.Stock> lots = BrokerTrade.tier(w.stock, pristine);
        if (lots.isEmpty()) return;
        float cw = (wd - (COLUMNS - 1f) * 10f) / COLUMNS, top = 0f;
        // A dry run on a scratch panel measures the cards, so a line of cards shares the height of its tallest.
        CustomPanelAPI scratch = Global.getSettings().createCustom(cw, 10f, null);
        for (BrokerWorld.Stock l : lots) {
            TooltipMakerAPI el = scratch.createUIElement(cw - 20f, 10f, false);
            cardTop(scratch, el, l, cw - 20f);
            top = Math.max(top, el.getHeightSoFar());
        }
        float ch = 10f + top + 8f + 20f + 6f + BUTTON_H + 10f;
        int lines = (int) Math.ceil(lots.size() / COLUMNS);
        CustomPanelAPI grid = b.createCustomPanel(wd, lines * ch + (lines - 1) * 10f, new Box(null, null, false));
        for (int i = 0; i < lots.size(); i++) {
            float cx = (i % (int) COLUMNS) * (cw + 10f), cy = (i / (int) COLUMNS) * (ch + 10f);
            card(grid, lots.get(i), cx, cy, cw, ch, cargoIds);
        }
        sc.addCustom(grid, 10f);
    }

    /** The upper part of a card: the name, the status, the icon with the item's tooltip, the effect, the structures. */
    private void cardTop(CustomPanelAPI card, TooltipMakerAPI el, BrokerWorld.Stock l, float wd) {
        boolean swapping = l == wanted;
        para(el, name(l.itemId), CYAN, 0f);
        Color status = swapping ? Misc.getHighlightColor() : l.left <= 0 ? Misc.getGrayColor() : l.soldByYou > 0 ? SOLD_BY_YOU : ORANGE;
        para(el, m.cardStatus(Items.pristine(l.itemId), l.left, l.soldByYou > 0, swapping), status, 4f);
        el.addCustom(card.createCustomPanel(wd, iconH, new Pic(spec(l.itemId).getIconName(), 8f, Color.WHITE, 1f, ICON_BG, ICON_FRAME)), 6f);
        el.addTooltipToPrevious(itemTip(l.itemId, null), TooltipMakerAPI.TooltipLocation.BELOW);
        para(el, m.effect(l.itemId), Misc.getTextColor(), 6f);
        para(el, m.fits(fits(l.itemId)), MUTED, 4f);
    }

    private void card(CustomPanelAPI grid, BrokerWorld.Stock l, float x, float y, float cw, float ch, List<String> cargoIds) {
        boolean swapping = l == wanted, soldOut = l.left <= 0;
        boolean dim = soldOut || (wanted != null && !swapping);
        Color edge = swapping ? Misc.getHighlightColor() : l.soldByYou > 0 && !soldOut ? GOLD_FRAME : CARD_FRAME;
        CustomPanelAPI card = grid.createCustomPanel(cw, ch, new Box(CARD, edge, dim));
        grid.addComponent(card).inTL(x, y);
        float in = cw - 20f;
        TooltipMakerAPI el = card.createUIElement(in, ch, false);
        cardTop(card, el, l, in);
        card.addUIElement(el).inTL(10f - INSET, 10f);
        int price = BrokerRules.buyPrice(basePrice(l.itemId));
        TooltipMakerAPI pr = card.createUIElement(in + 2f * INSET, 20f, false);
        LabelAPI pl = para(pr, Misc.getDGSCredits(price), Misc.getHighlightColor(), 0f);
        pl.setAlignment(Alignment.RMID);
        card.addUIElement(pr).inTL(10f - INSET, ch - 10f - BUTTON_H - 6f - 20f);
        List<String> buttons = m.cardButtons(l.left, swapping);
        float by = ch - 10f - BUTTON_H;
        if (buttons.size() == 1) {
            button(card, buttons.get(0), new Act(CANCEL, null), false, true, null, 10f, by, in, BUTTON_H);
        } else if (buttons.size() == 2) {
            float bw = (in - 6f) / 2f;
            boolean free = wanted == null;
            String buyTip = free ? m.buyTooltip(credits(), price) : null;
            String swapTip = free ? swapTip(cargoIds, l) : null;
            button(card, buttons.get(0), new Act(BUY, l), true, free && buyTip == null, buyTip, 10f, by, bw, BUTTON_H);
            button(card, buttons.get(1), new Act(SWAP, l), false, free && swapTip == null, swapTip, 10f + bw + 6f, by, bw, BUTTON_H);
        }
    }

    /** The locked card of the Pristine row, below level 5. */
    private CustomPanelAPI lockedCard(CustomPanelAPI b, float wd) {
        float h = 96f;
        CustomPanelAPI card = b.createCustomPanel(wd, h, new Box(LOCKED_BG, LOCKED_FRAME, false));
        String icon = null;
        for (SpecialItemSpecAPI s : Global.getSettings().getAllSpecialItemSpecs()) {
            if (Items.pristine(s.getId())) {
                icon = s.getIconName();
                break;
            }
        }
        card.addComponent(card.createCustomPanel(72f, 72f, new Pic(icon, 0f, Color.GRAY, 0.22f, null, null))).inTL(14f, 12f);
        TooltipMakerAPI el = card.createUIElement(wd - 110f, h - 20f, false);
        para(el, t.text("card_locked"), SOFT, 0f);
        para(el, t.text("card_locked_text"), ORANGE, 4f);
        card.addUIElement(el).inTL(100f, 24f);
        return card;
    }

    /** The swap bar under the cards: what the player gives and gets, the fee, Confirm swap and Cancel, and its line. */
    private void swapBar(CustomPanelAPI b, TooltipMakerAPI sc, float wd, Row row) {
        float h = 56f, bw = 130f;
        CustomPanelAPI bar = b.createCustomPanel(wd, h, new Box(SWAP_BG, Misc.getHighlightColor(), false));
        int fee = BrokerRules.swapFee(basePrice(wanted.itemId));
        String feeText = Misc.getDGSCredits(fee);
        TooltipMakerAPI el = bar.createUIElement(wd - 2f * bw - 50f, h - 10f, false);
        para(el, m.swapBar(name(row.itemId), name(wanted.itemId), feeText), WHITE, 0f, Misc.getHighlightColor(), feeText);
        bar.addUIElement(el).inTL(18f, (h - 18f) / 2f);
        String tip = m.confirmTooltip(credits(), fee);
        button(bar, t.text("swap_confirm"), new Act(CONFIRM, null), true, tip == null, tip, wd - 2f * bw - 24f, (h - BUTTON_H) / 2f, bw, BUTTON_H);
        button(bar, t.text("swap_cancel"), new Act(CANCEL, null), false, true, null, wd - bw - 16f, (h - BUTTON_H) / 2f, bw, BUTTON_H);
        sc.addCustom(bar, 14f);
        para(sc, t.text("swap_bar_line"), SOFT, 8f);
    }

    // ---- the fleet's cargo ----

    private void cargoBox(float x, float y, float wd, float h, List<Row> rows) {
        CustomPanelAPI b = box(root, x, y, wd, h, BOX, FRAME, false);
        float in = wd - 32f;
        TooltipMakerAPI head = b.createUIElement(in, 60f, false);
        heading(head, t.text(wanted == null ? "cargo_heading" : "swap_heading"), 0f);
        para(head, wanted == null ? t.text("cargo_line") : m.swapLine(Items.pristine(wanted.itemId)), SOFT, 4f);
        b.addUIElement(head).inTL(16f, 16f);
        float headH = 16f + head.getHeightSoFar() + 10f, footH = wanted == null ? 40f : 0f;
        TooltipMakerAPI sc = b.createUIElement(in, h - headH - footH - 12f, true);
        if (rows.isEmpty()) para(sc, t.text("cargo_empty"), SOFT, 0f);
        float rowW = in - 2f * INSET;
        for (Row r : rows) sc.addCustom(wanted == null ? saleRow(b, r, rowW) : swapRow(b, r, rowW), sc.getHeightSoFar() > 0f ? 8f : 0f);
        b.addUIElement(sc).inTL(16f, headH);
        cargoScroll = sc.getExternalScroller();
        if (wanted == null) {
            TooltipMakerAPI foot = b.createUIElement(in, footH, false);
            para(foot, t.text("cargo_footer"), MUTED, 0f);
            b.addUIElement(foot).inTL(16f, h - footH);
        }
    }

    private void rowIcon(CustomPanelAPI row, Row r, float h) {
        TooltipMakerAPI el = row.createUIElement(56f, 56f, false);
        el.addCustom(row.createCustomPanel(56f, 56f, new Pic(spec(r.itemId).getIconName(), 2f, Color.WHITE, 1f, null, null)), 0f);
        el.addTooltipToPrevious(itemTip(r.itemId, r.data), TooltipMakerAPI.TooltipLocation.LEFT);
        row.addUIElement(el).inTL(10f, (h - 56f) / 2f);
    }

    /** A row of the sale: the item, its price and points, the count with - and +, and Sell. */
    private CustomPanelAPI saleRow(CustomPanelAPI b, Row r, float wd) {
        float sellW = 70f, tx = 76f, tw = wd - tx - sellW - 20f;
        // A dry run measures the texts, which wrap on a narrow window: the count row goes below them.
        TooltipMakerAPI dry = Global.getSettings().createCustom(tw, 10f, null).createUIElement(tw, 10f, false);
        saleText(dry, r);
        float textH = dry.getHeightSoFar(), h = Math.max(104f, 10f + textH + 6f + 24f + 10f);
        CustomPanelAPI row = b.createCustomPanel(wd, h, new Box(CARD, new Color(0x1a4650), false));
        rowIcon(row, r, h);
        boolean pristine = Items.pristine(r.itemId);
        int base = basePrice(r.itemId), n = count(r);
        TooltipMakerAPI el = row.createUIElement(tw, textH, false);
        saleText(el, r);
        row.addUIElement(el).inTL(tx, 10f);
        // The count starts under the texts, which the game draws an inset in.
        float cy = 10f + textH + 6f, cx = tx + INSET;
        button(row, t.text("cargo_minus"), new Act(MINUS, r.key), false, n > 1, null, cx, cy, 36f, 24f, true);
        TooltipMakerAPI num = row.createUIElement(44f, 24f, false);
        LabelAPI nl = para(num, String.valueOf(n), GREEN, 4f);
        nl.setAlignment(Alignment.MID);
        row.addUIElement(num).inTL(cx + 40f, cy);
        button(row, t.text("cargo_plus"), new Act(PLUS, r.key), false, n < r.count, null, cx + 88f, cy, 36f, 24f, true);
        int points = BrokerRules.salePoints(pristine, r.marked) * n;
        String tip = m.sellTooltip(n, Misc.getDGSCredits(BrokerRules.sellPrice(base) * n), points);
        button(row, t.text("cargo_sell"), new Act(SELL, r.key), true, true, tip, wd - sellW - 10f, (h - BUTTON_H) / 2f, sellW, BUTTON_H);
        return row;
    }

    private void saleText(TooltipMakerAPI el, Row r) {
        String price = Misc.getDGSCredits(BrokerRules.sellPrice(basePrice(r.itemId)));
        para(el, name(r.itemId), WHITE, 0f);
        para(el, m.sellFor(price), SOFT, 3f, Misc.getHighlightColor(), price);
        para(el, m.rowPoints(Items.pristine(r.itemId), r.marked), r.marked ? ORANGE : GREEN, 3f);
    }

    /** A row during a swap: grey for an item of the other tier or the same item, else Give this or Selected. */
    private CustomPanelAPI swapRow(CustomPanelAPI b, Row r, float wd) {
        float bw = 100f, tw = wd - 76f - bw - 20f;
        BrokerWindow.SwapRow s = m.swapRow(r.itemId, r.marked, r.count, wanted.itemId);
        boolean selected = r.key.equals(give);
        TooltipMakerAPI dry = Global.getSettings().createCustom(tw, 10f, null).createUIElement(tw, 10f, false);
        swapText(dry, r, s, selected);
        float textH = dry.getHeightSoFar(), h = Math.max(76f, textH + 20f);
        CustomPanelAPI row = b.createCustomPanel(wd, h, new Box(CARD, selected ? Misc.getHighlightColor() : new Color(0x1a4650), s.grey));
        rowIcon(row, r, h);
        TooltipMakerAPI el = row.createUIElement(tw, textH, false);
        swapText(el, r, s, selected);
        row.addUIElement(el).inTL(76f, (h - textH) / 2f);
        if (!s.grey) button(row, m.swapButton(selected), new Act(GIVE, r.key), selected, true, null, wd - bw - 10f, (h - BUTTON_H) / 2f, bw, BUTTON_H);
        return row;
    }

    private void swapText(TooltipMakerAPI el, Row r, BrokerWindow.SwapRow s, boolean selected) {
        para(el, name(r.itemId), WHITE, 0f);
        para(el, s.note, s.grey ? ORANGE : selected ? Misc.getHighlightColor() : SOFT, 4f);
    }
}
