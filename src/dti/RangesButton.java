package dti;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.api.campaign.CoreUITabId;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.Fonts;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import dti.ui.Ui;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.function.Function;

/**
 * The Hypershunts button on the map tab, next to the game's Fuel range, and the ranges in the map's Starscape view. The
 * game has no call for either, so this looks through the open screen for the Fuel range button and the map. When it does
 * not find them, the log gets one line for each load; the setting and the plain map view still work.
 */
final class RangesButton implements EveryFrameScript {
    private static final String FUEL = "Fuel range", ID = "dti_hypershunt_ranges";
    /** The space between the game's buttons there. */
    private static final float GAP = 3f;
    /** So many frames may the map tab take to open. */
    static final int PATIENCE = 120;

    /** The log has its line. */
    private static boolean warned;

    /** Nothing more to do until the map tab opens again: the parts are there, or could not be found. */
    private boolean done;
    private boolean gaveUp;
    private int frames;

    RangesButton() {
        warned = false;
    }

    @Override
    public void advance(float amount) {
        if (gaveUp) return;
        try {
            CampaignUIAPI ui = Global.getSector().getCampaignUI();
            // A mod's call for the map tab can mark the tab and open no screen. The next map then opens with the tab still marked.
            if (ui == null || ui.getCurrentCoreTab() != CoreUITabId.MAP || !ui.isShowingDialog() || !DtiSettings.on(Ranges.SETTING)) {
                done = false;
                frames = 0;
                return;
            }
            if (done) return;
            done = add(ui.getCore2());
            if (done || ++frames < PATIENCE) return;
            done = true;
            warn("no Hypershunts button on the map, the map screen is not as expected");
        } catch (Throwable t) {
            gaveUp = true;
            warn("no Hypershunts button on the map: " + t);
        }
    }

    private static void warn(String what) {
        if (!warned) Global.getLogger(RangesButton.class).warn("DTI: " + what);
        warned = true;
    }

    /** False when the screen has no Fuel range button (yet). */
    private static boolean add(Object screen) {
        ButtonAPI fuel = first(screen, c -> c instanceof ButtonAPI && text((ButtonAPI) c).startsWith(FUEL) ? (ButtonAPI) c : null);
        if (fuel == null || fuel.getParent() == null) return false;
        if (!has(fuel.getParent(), Toggle.class)) button(fuel);
        // The campaign screen has more maps, such as the radar. The map of this tab is the one nearest to its button.
        View view = null;
        for (UIPanelAPI p = fuel.getParent(); p != null && view == null; p = p.getParent()) view = first(p, View::of);
        if (view == null) warn("no hypershunt ranges in the map's Starscape view, the map screen is not as expected");
        else if (!has(view.panel, View.class)) view.panel.addComponent(Global.getSettings().createCustom(1f, 1f, view)).inBL(0f, 0f);
        return true;
    }

    /**
     * What {@code wanted} makes of the first component it knows, from the top of this screen down, or null. The newest
     * comes first: a closed tab stays on the screen while it fades, and the game adds the new one after it.
     */
    private static <T> T first(Object screen, Function<Object, T> wanted) {
        Deque<Object> next = new ArrayDeque<>();
        next.add(screen);
        while (!next.isEmpty()) {
            Object c = next.poll();
            T found = wanted.apply(c);
            if (found != null) return found;
            if (!(c instanceof UIPanelAPI)) continue;
            List<UIComponentAPI> children = ((UIPanelAPI) c).getChildrenCopy2();
            for (int i = children.size() - 1; i >= 0; i--) next.add(children.get(i));
        }
        return null;
    }

    /** This panel has our part already: the game showed the same screen again. */
    private static boolean has(UIPanelAPI panel, Class<?> plugin) {
        for (UIComponentAPI c : panel.getChildrenCopy2()) {
            if (c instanceof CustomPanelAPI && plugin.isInstance(((CustomPanelAPI) c).getPlugin())) return true;
        }
        return false;
    }

    /** What the player reads on it, with the shortcut: "Fuel range [2]". Empty for a button that does not tell. */
    private static String text(ButtonAPI b) {
        String text = null;
        try {
            text = b.getText();
            // The map's buttons are a panel with a label, and getText knows only the plain kind.
            if (text == null) text = first(panel(b), c -> c instanceof LabelAPI ? ((LabelAPI) c).getText() : null);
        } catch (Throwable e) {
            // Another kind of button.
        }
        return text == null ? "" : text;
    }

    /**
     * The panel that a button of the game is drawn with, or null. No API names the method, and a look-up must name the
     * class it returns: that is the game's base class of all panels, so it is one of those the button's parent extends.
     */
    private static Object panel(ButtonAPI b) throws Throwable {
        for (Class<?> c = b.getParent().getClass(); c != null; c = c.getSuperclass()) {
            MethodHandle get;
            try {
                get = MethodHandles.publicLookup().findVirtual(b.getClass(), "getPanel", MethodType.methodType(c));
            } catch (NoSuchMethodException | IllegalAccessException e) {
                continue;
            }
            return get.invoke(b);
        }
        return null;
    }

    /** Puts the button to the right of Fuel range; the rest of the row moves over. */
    private static void button(ButtonAPI fuel) {
        UIPanelAPI row = fuel.getParent();
        PositionAPI at = fuel.getPosition();
        List<UIComponentAPI> after = new ArrayList<>();
        for (UIComponentAPI c : row.getChildrenCopy2()) {
            if (c instanceof ButtonAPI && c.getPosition().getX() > at.getX() && Math.abs(c.getPosition().getY() - at.getY()) <= 1f) after.add(c);
        }
        after.sort(Comparator.comparing(c -> c.getPosition().getX()));
        float w = at.getWidth(), h = at.getHeight();
        Toggle toggle = new Toggle();
        CustomPanelAPI panel = Global.getSettings().createCustom(w, h, toggle);
        FactionAPI player = Global.getSector().getPlayerFaction();
        TooltipMakerAPI el = panel.createUIElement(w, h, false);
        el.setAreaCheckboxFont(Fonts.DEFAULT_SMALL);
        toggle.box = el.addAreaCheckbox("Hypershunts", ID, player.getBaseUIColor(), player.getDarkUIColor(), player.getBrightUIColor(), w, h, 0f);
        toggle.box.setChecked(!Ranges.hidden());
        el.addTooltipToPrevious(Ui.tip("The reach of every working hypershunt you know." + (Unlocks.aotd() ? " A small ring marks a system with a working receiver." : "")),
                TooltipMakerAPI.TooltipLocation.ABOVE);
        panel.addUIElement(el).inTL(-Ui.INSET, 0f);
        row.addComponent(panel).rightOfMid(fuel, GAP);
        // Each one: a button of the game does not follow when the one before it moves.
        UIComponentAPI last = panel;
        for (UIComponentAPI c : after) {
            c.getPosition().rightOfMid(last, GAP);
            last = c;
        }
    }

    private static final class Toggle extends BaseCustomUIPanelPlugin {
        private ButtonAPI box;

        @Override
        public void buttonPressed(Object id) {
            if (!ID.equals(id)) return;
            Ranges.hide(!Ranges.hidden());
            box.setChecked(!Ranges.hidden());
        }
    }

    /** The map itself, a panel of the game, and its methods that no API names. It draws the ranges in the Starscape view. */
    static final class View extends BaseCustomUIPanelPlugin {
        private final UIPanelAPI panel;
        private final MethodHandle factor, starscape;
        private boolean broken;

        private View(UIPanelAPI panel, MethodHandle factor, MethodHandle starscape) {
            this.panel = panel;
            this.factor = factor;
            this.starscape = starscape;
        }

        /** Null when this is not a map, or the radar, which is the same panel in another mode. */
        static View of(Object c) {
            if (!(c instanceof UIPanelAPI)) return null;
            UIPanelAPI panel = (UIPanelAPI) c;
            try {
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                if ((boolean) lookup.findVirtual(panel.getClass(), "isRadarMode", MethodType.methodType(boolean.class)).invoke(panel)) return null;
                return new View(panel, lookup.findVirtual(panel.getClass(), "getFactor", MethodType.methodType(float.class)),
                        lookup.findVirtual(panel.getClass(), "isStarscapeMode", MethodType.methodType(boolean.class)));
            } catch (Throwable e) {
                return null;
            }
        }

        @Override
        public void render(float alphaMult) {
            if (broken) return;
            try {
                // The plain view draws RangesTerrain.
                if (!(boolean) starscape.invoke(panel)) return;
                PositionAPI p = panel.getPosition();
                Ranges.draw(p.getCenterX(), p.getCenterY(), (float) factor.invoke(panel), alphaMult);
            } catch (Throwable t) {
                broken = true;
                warn("no hypershunt ranges in the map's Starscape view: " + t);
            }
        }
    }

    @Override
    public boolean isDone() {
        return false;
    }

    @Override
    public boolean runWhilePaused() {
        return true;
    }
}
