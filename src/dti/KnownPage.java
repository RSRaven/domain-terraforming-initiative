package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.api.characters.MarketConditionSpecAPI;
import com.fs.starfarer.api.loading.IndustrySpecAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.Fonts;
import com.fs.starfarer.api.ui.TextFieldAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipCreator;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation;
import com.fs.starfarer.api.util.Misc;
import dti.ProjectsIntel.Pick;
import dti.industry.ProjectStructure;
import dti.logic.Checking;
import dti.logic.Overview;
import dti.logic.Overview.KnownSort;
import dti.logic.Survey;
import dti.ui.Ui;
import dti.ui.Ui.Look;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

import static dti.PageParts.*;
import static dti.ProjectsIntel.*;

/**
 * The Known planets page: the filters on top, the list left, the open planet right. {@link #view} and {@link #find} read
 * the game; {@link #draw} and {@link #drawList} draw only what they get. {@link Live} follows the search field and the
 * searches: it draws only the list again, so the field keeps the keyboard. The entry keeps the state
 * ({@link ProjectsIntel}).
 */
final class KnownPage {
    private final ProjectsIntel intel;
    /** The planets that fit the words and the conditions, in the order of the planet now; set by {@link #check}. */
    private List<Planner.Known> pass;

    KnownPage(ProjectsIntel intel) {
        this.intel = intel;
    }

    /** Draws the page on its panel, w by h, and keeps its list up to date as long as shown says that it is on the screen. */
    void show(CustomPanelAPI panel, float w, float h, Ui.Clicks clicks, BooleanSupplier shown) {
        // A goal no longer offered (another planet type) falls back to Any, with the sorts that need a goal.
        if (intel.knownGoal != null && !GOALS.contains(intel.knownGoal)) {
            intel.knownGoal = null;
            intel.knownByAfter = intel.knownBySteps = false;
        }
        check();
        Found found = find();
        View v = view();
        v.list = rows(found);
        Drawn d = draw(panel, w, h, v, clicks, intel.lists());
        // A sibling of the list's box, so no panel changes its own children while the game walks them.
        panel.addComponent(panel.createCustomPanel(1f, 1f, new Live(d, found.key(), clicks, shown))).inTL(0f, 0f);
        // Last: a click builds the page anew, so all else on it has done its frame.
        panel.addComponent(panel.createCustomPanel(1f, 1f, clicks)).inTL(0f, 0f);
    }

    /** Each frame: a change in the search field, or a few more searches, and then the list again when it changed. */
    private final class Live extends BaseCustomUIPanelPlugin {
        private final Drawn page;
        private final Ui.Clicks clicks;
        private final BooleanSupplier onScreen;
        private String shown;

        Live(Drawn page, String shown, Ui.Clicks clicks, BooleanSupplier onScreen) {
            this.page = page;
            this.shown = shown;
            this.clicks = clicks;
            this.onScreen = onScreen;
        }

        @Override
        public void advance(float amount) {
            if (!onScreen.getAsBoolean()) return;
            String text = page.field.getText();
            boolean typed = !text.equals(intel.search == null ? "" : intel.search);
            if (typed) {
                intel.search = text;
                check();
            } else {
                if (intel.checking == null || intel.checking.done()) return;
                // Sorted by the planet now, the searches stop once the page has its rows.
                if (byNow() && !intel.knownWaits) return;
                // A few whole searches a frame, so the screen does not freeze.
                intel.checking.run(k -> k.result = Planner.explore(k.market), FRAME_NANOS, System::nanoTime);
            }
            Found found = find();
            String key = found.key();
            if (key.equals(shown)) return;
            shown = key;
            // Other words show the top of the list; more rows keep its place.
            if (!typed) intel.lists().keep();
            drawList(page, rows(found), clicks, intel.lists());
            intel.lists().drawn();
        }
    }

    // ---- which planets ----

    /** The time the searches of one frame may take: 5 ms. */
    private static final long FRAME_NANOS = 5_000_000L;
    /** The lowest hazard, a farm world, an aquaculture world and a terran world. */
    private static final List<String> GOALS = Arrays.asList(Planner.HAZARD, Planner.FOOD, Planner.OCEAN, TERRAN);

    /** The planets the list shows now, before their rows are made: cheap enough for each frame with a search. */
    private static final class Found {
        String title, note;
        boolean more;
        List<Planner.Known> rows = new ArrayList<>();

        /** The same for two lists that look the same. */
        String key() {
            StringBuilder out = new StringBuilder(title + "|" + note + "|" + more);
            for (Planner.Known k : rows) out.append('|').append(k.market.getId());
            return out.toString();
        }
    }

    private KnownSort sort() {
        return intel.knownByAfter ? KnownSort.AFTER : intel.knownBySteps ? KnownSort.STEPS : intel.knownByHazard ? KnownSort.HAZARD : KnownSort.NEAR;
    }

    /** Sorted by the planet now (the nearest, the hazard now): the order needs no search. */
    private boolean byNow() {
        return sort() == KnownSort.NEAR || sort() == KnownSort.HAZARD;
    }

    /** The planets that pass the words and the conditions; with a goal, those with no result in the cache are to be searched. */
    private void check() {
        if (intel.known == null) intel.known = Planner.known();
        String q = intel.search == null ? "" : intel.search;
        pass = new ArrayList<>();
        for (Planner.Known k : intel.known) {
            if (Overview.matches(q, k.words) && Overview.fits(Terraform.conditionIds(k.market), intel.knownConditions(), intel.knownWithout())) pass.add(k);
        }
        // The searches go in the order of the rows, so the first page fills first.
        Overview.sortKnown(pass, sort(), false);
        intel.checking = null;
        if (intel.knownGoal == null) return;
        for (Planner.Known k : pass) if (k.result == null) k.result = Planner.cached(k.market);
        intel.checking = new Checking<>(pass, k -> k.result == null);
    }

    private Found find() {
        Found f = new Found();
        boolean goal = intel.knownGoal != null, done = !goal || intel.checking.done();
        int max = intel.knownRows();
        intel.knownWaits = false;
        if (!done && !byNow()) {
            f.title = checking();
            f.note = "This sort checks every planet first.";
            return f;
        }
        List<Planner.Known> fit;
        if (done) {
            fit = new ArrayList<>();
            for (Planner.Known k : pass) if (!goal || reaches(k)) fit.add(k);
            Overview.sortKnown(fit, sort(), goal);
            f.title = fit.size() == 1 ? "1 planet" : fit.size() + " planets";
            f.more = fit.size() > max;
        } else {
            // The first rows in the order of the planet now, searched only as far as they need: a full page stops the searches.
            Overview.Rows<Planner.Known> r = Overview.firstRows(pass, max, k -> k.result != null, this::reaches);
            fit = r.rows;
            intel.knownWaits = r.waits && fit.size() < max;
            f.more = !intel.knownWaits;
            f.title = intel.knownWaits ? checking() : "First " + max + " planets";
        }
        f.rows = fit.subList(0, Math.min(fit.size(), max));
        if (intel.knownWaits) f.note = "Checking more planets...";
        else if (intel.known.isEmpty()) f.note = "You know no planet for this list yet. It has every fully surveyed planet that nobody owns.";
        else if (fit.isEmpty()) f.note = goal && !pass.isEmpty() ? "No known planet here can reach " + Planner.goalName(intel.knownGoal) + "." : "No planet fits these filters.";
        else if (f.more && max >= KNOWN_MAX) f.note = "The list shows " + KNOWN_MAX + " planets at most. Add a filter or a search word to see the others.";
        f.more &= max < KNOWN_MAX;
        return f;
    }

    private String checking() {
        return "Checking: " + intel.checking.percent() + "%";
    }

    /** With a goal: the searched planet's plan reaches it, or it is of the goal's type already; sets its steps and hazard after. */
    private boolean reaches(Planner.Known k) {
        // A planet of the goal's type already is the best fit, with no steps.
        boolean already = intel.knownGoal.equals(Planner.TYPE + k.market.getPlanetEntity().getTypeId());
        Survey.Plan plan = Planner.plan(k.result, intel.knownGoal);
        if (!already && (plan == null || plan.steps.isEmpty())) return false;
        // A planet that has the goal: no steps, its hazard now.
        k.steps = plan == null ? 0 : plan.steps.size();
        k.after = plan == null ? k.hazard : plan.hazard;
        return true;
    }

    // ---- what the page shows ----

    static final class View {
        String search = "";
        /** The goal's id, or "" for any; the sort's id ({@link ProjectsIntel#KNOWN_SORT}). */
        String goal = "", sort = "near";
        /** The names of {@link #GOALS}. */
        final List<String> goals = new ArrayList<>();
        /** Every condition a known planet has, and every chosen one. */
        final List<Icon> filters = new ArrayList<>();
        PlanetList list;
        /** The planet on the right, or null. */
        Open open;
    }

    /** A condition as a filter: must is 1 when a planet must have it, -1 when it must not, 0 for no filter. */
    static final class Icon {
        final String id, name, sprite;
        final int must;
        final TooltipCreator tip;

        Icon(String id, String name, String sprite, int must, TooltipCreator tip) {
            this.id = id;
            this.name = name;
            this.sprite = sprite;
            this.must = must;
            this.tip = tip;
        }
    }

    static final class PlanetList {
        /** note: the line under the rows, or null. */
        String title, note;
        boolean more;
        final List<Row> rows = new ArrayList<>();
    }

    static final class Row {
        /** where: its type and star system; result: the way to the goal, or null with no goal; claimed: null for a free planet. */
        String id, name, where, hazard, distance, result, claimed;
        PlanetAPI planet;
        TooltipCreator far;
        boolean open;
        final List<Icon> icons = new ArrayList<>();
    }

    static final class Open {
        /** after: the type and the hazard after the steps, null with no step; head and text: over the steps, text also in their place. */
        String id, name, where, claimed, type, hazard, afterType, afterHazard, head, text;
        /** The hazard goes down (-1), up (1) or stays. */
        int change;
        PlanetAPI planet;
        final List<Step> steps = new ArrayList<>();
    }

    static final class Step {
        final String name, effect, picture;
        final TooltipCreator tip;

        Step(String name, String effect, String picture, TooltipCreator tip) {
            this.name = name;
            this.effect = effect;
            this.picture = picture;
            this.tip = tip;
        }
    }

    /** All but the list. */
    private View view() {
        View v = new View();
        v.search = intel.search == null ? "" : intel.search;
        v.goal = intel.knownGoal == null ? "" : intel.knownGoal;
        for (String g : GOALS) v.goals.add(Planner.goalName(g));
        v.sort = intel.knownByAfter ? "after" : intel.knownBySteps ? "steps" : intel.knownByHazard ? "hazard" : "near";
        // The chosen ones too when no planet has them, so they can be turned off.
        Set<String> ids = new LinkedHashSet<>(intel.knownConditions());
        ids.addAll(intel.knownWithout());
        for (Planner.Known k : intel.known) {
            for (MarketConditionAPI c : k.market.getConditions()) if (shows(c)) ids.add(c.getId());
            if (k.market.getId().equals(intel.knownId)) v.open = open(k);
        }
        List<String> sorted = new ArrayList<>(ids);
        sorted.sort((a, b) -> {
            int d = Float.compare(order(a), order(b));
            return d != 0 ? d : conditionName(a).compareTo(conditionName(b));
        });
        for (String id : sorted) v.filters.add(icon(null, id));
        return v;
    }

    private static boolean shows(MarketConditionAPI c) {
        return c.getPlugin() != null && c.getPlugin().showIcon();
    }

    private static float order(String condition) {
        MarketConditionSpecAPI spec = Global.getSettings().getMarketConditionSpec(condition);
        return spec == null ? Float.MAX_VALUE : spec.getOrder();
    }

    /** market: the planet whose own tooltip the icon shows, or null for the condition's name. */
    private Icon icon(MarketAPI market, String id) {
        int must = intel.knownConditions().contains(id) ? 1 : intel.knownWithout().contains(id) ? -1 : 0;
        String state = must > 0 ? "A planet must have it. Click: it must not have it. Right-click: off."
                : must < 0 ? "A planet must not have it. Click: off. Right-click: it must have it."
                : "Click: a planet must have it. Right-click: it must not have it.";
        return new Icon(id, conditionName(id), sprite(id), must, stateTip(market, id, state));
    }

    private PlanetList rows(Found found) {
        PlanetList list = new PlanetList();
        list.title = found.title;
        list.note = found.note;
        list.more = found.more;
        String from = Misc.getPlayerMarkets(false).isEmpty() ? " light years from your fleet." : " light years from your nearest colony.";
        for (Planner.Known k : found.rows) {
            Row r = new Row();
            StarSystemAPI system = k.market.getStarSystem();
            r.id = k.market.getId();
            r.name = k.market.getName();
            r.planet = k.market.getPlanetEntity();
            r.where = Terraform.typeName(r.planet.getTypeId()) + (system == null ? "" : ", " + system.getBaseName());
            r.hazard = percent(k.hazard);
            String ly = Misc.getRoundedValueMaxOneAfterDecimal(k.distance);
            r.distance = ly + " ly";
            r.far = Ui.tip(ly + from, ly);
            r.claimed = k.claimed;
            r.open = r.id.equals(intel.knownId);
            for (MarketConditionAPI c : k.market.getConditions()) if (shows(c)) r.icons.add(icon(k.market, c.getId()));
            // The chosen filters first: a row may not have the room for every icon.
            r.icons.sort((a, b) -> Boolean.compare(a.must == 0, b.must == 0));
            if (intel.knownGoal != null) {
                Survey.Plan plan = Planner.plan(k.result, intel.knownGoal);
                r.result = plan == null || plan.steps.isEmpty() ? "Already " + Planner.goalName(intel.knownGoal)
                        : stepCount(plan.steps.size()) + ": " + Terraform.typeName(plan.type) + ", " + percent(plan.hazard);
            }
            list.rows.add(r);
        }
        return list;
    }

    /** The open planet, searched now when it has no result yet; with no goal, the way to the lowest hazard. */
    private Open open(Planner.Known k) {
        Open o = new Open();
        StarSystemAPI system = k.market.getStarSystem();
        o.id = k.market.getId();
        o.name = k.market.getName();
        o.planet = k.market.getPlanetEntity();
        String type = o.planet.getTypeId(), goal = intel.knownGoal == null ? Planner.HAZARD : intel.knownGoal;
        o.type = Terraform.typeName(type);
        o.where = o.type + (system == null ? "" : ", " + system.getNameWithLowercaseType());
        o.claimed = k.claimed;
        o.hazard = percent(k.hazard);
        String pick = intel.knownGoal == null ? "Pick a goal above to see the steps to it." : null;
        if (k.result == null) k.result = Planner.explore(k.market);
        Survey.Plan plan = Planner.plan(k.result, goal);
        if (plan == null || plan.steps.isEmpty()) {
            o.head = Planner.goalName(goal);
            o.text = noPlan(k.result, goal, k.market, "planet") + (pick == null ? "" : " " + pick);
            return o;
        }
        o.head = stepCount(plan.steps.size()) + " to " + Planner.goalName(goal);
        o.text = pick;
        o.afterType = Terraform.typeName(plan.type);
        o.afterHazard = percent(plan.hazard);
        o.change = Integer.compare(Math.round(plan.hazard * 100f), Math.round(k.hazard * 100f));
        for (Survey.Step st : plan.steps) {
            DtiData.Project p = (DtiData.Project) st.row;
            IndustrySpecAPI spec = Global.getSettings().getIndustrySpec(p.structure);
            String does = ProjectStructure.does(p) + (st.type.equals(type) ? "" : ", to " + Terraform.typeName(st.type));
            o.steps.add(new Step(spec.getName(), Planner.effect(type, Collections.singletonList(st)), spec.getImageName(), Ui.tip(spec.getName() + ": " + does + ".", spec.getName())));
            type = st.type;
        }
        return o;
    }

    // ---- the drawing ----

    private static final float GAP = PlannerFrame.GAP, PAD = 14f, VPAD = 8f, LINE = 6f;
    /** The height the list keeps: with more filter icons than leave it, the icons scroll. */
    private static final float LIST_MIN = 260f;
    private static final float FILTER = 26f, FILTER_STEP = FILTER + 3f;

    /** The parts of the drawn page that {@link Live} needs. */
    static final class Drawn {
        TextFieldAPI field;
        private CustomPanelAPI box, list;
        private boolean small;
    }

    /** The caller puts clicks on the panel, after all else. */
    static Drawn draw(CustomPanelAPI panel, float w, float h, View v, Ui.Clicks clicks, Ui.Lists lists) {
        Drawn d = new Drawn();
        d.small = PlannerFrame.small(w);
        float y = filters(panel, w, h, v, d, clicks, lists) + GAP, side = d.small ? 290f : 372f;
        d.box = Ui.box(panel, 0f, y, w - side - GAP, h - y, Ui.BOX, Ui.FRAME);
        drawList(d, v.list, clicks, lists);
        CustomPanelAPI right = Ui.box(panel, w - side, y, side, h - y, Ui.BOX, Ui.FRAME);
        if (v.open != null) open(right, side, h - y, v.open, d.small, lists);
        else Ui.text(right, "Click a planet in the list to see it here." + (v.goal.isEmpty() ? " It shows the steps to the lowest hazard, or to a goal you pick above." : " It shows the steps to your goal."), Ui.SOFT, PAD, PAD, side - 2f * PAD);
        return d;
    }

    // ---- the filters ----

    private static final TooltipCreator SEARCH_HELP = Ui.tip("Type words to search the names, star systems, types and conditions."),
            CONDITION_HELP = Ui.tip("Click a condition: a planet must have it (green). Click it again: a planet must not have it (red). Click once more: the filter is off. "
                    + "A right click goes the other way. The icons in the list are the same filters.");

    /** Search and Goal, Sort, then the condition icons with Clear. Returns the height of the box. */
    private static float filters(CustomPanelAPI panel, float w, float h, View v, Drawn d, Ui.Clicks clicks, Ui.Lists lists) {
        String[] goals = new String[GOALS.size() + 1];
        Pick[] goalIds = new Pick[goals.length];
        Pick goal = null;
        for (int i = 0; i < goals.length; i++) {
            String id = i == 0 ? "" : GOALS.get(i - 1);
            goals[i] = i == 0 ? "Any" : v.goals.get(i - 1);
            goalIds[i] = new Pick(KNOWN_GOAL, id);
            if (id.equals(v.goal)) goal = goalIds[i];
        }
        float in = w - 2f * PAD, sw = Ui.width("Search", Fonts.DEFAULT_SMALL) + 5f, gw = Ui.choicesWidth("Goal", goals);
        float fw = Math.min(250f, in - sw - gw - 16f);
        boolean oneLine = fw >= 130f;
        if (!oneLine) fw = 250f;
        float sortY = VPAD + (oneLine ? 1f : 2f) * (Ui.BUTTON_H + LINE), iconY = sortY + Ui.BUTTON_H + LINE;

        float lw = Ui.width("Conditions", Fonts.DEFAULT_SMALL) + 6f, cw = Ui.buttonWidth("Clear"), iw = in - lw - cw - 10f;
        int perLine = Math.max(1, (int) ((iw + 3f) / FILTER_STEP)), lines = Math.max(1, (v.filters.size() + perLine - 1) / perLine);
        int room = Math.max(1, (int) ((h - iconY - VPAD - GAP - LIST_MIN + 3f) / FILTER_STEP));
        float iconsH = Math.min(lines, room) * FILTER_STEP - 3f, boxH = iconY + iconsH + VPAD;
        CustomPanelAPI box = Ui.box(panel, 0f, 0f, w, boxH, Ui.BOX, Ui.FRAME);

        Ui.text(box, "Search", Ui.MUTED, PAD, VPAD + (Ui.BUTTON_H - 15f) / 2f, sw);
        TooltipMakerAPI el = box.createUIElement(fw, Ui.BUTTON_H, false);
        d.field = el.addTextField(fw, Ui.BUTTON_H, Fonts.DEFAULT_SMALL, 0f);
        d.field.setBgColor(Ui.CARD);
        d.field.setBorderColor(Ui.CARD_FRAME);
        d.field.setText(v.search);
        el.addTooltipToPrevious(SEARCH_HELP, TooltipLocation.BELOW);
        box.addUIElement(el).inTL(PAD + sw - Ui.INSET, VPAD);
        Ui.choices(box, "Goal", goalIds, goals, goal, oneLine ? PAD + sw + fw + 16f : PAD, oneLine ? VPAD : VPAD + Ui.BUTTON_H + LINE);

        // The steps and the hazard after need a goal.
        int n = v.goal.isEmpty() ? 2 : 4;
        String[] sortIds = Arrays.copyOf(new String[]{"near", "hazard", "steps", "after"}, n);
        Pick[] sorts = new Pick[n];
        Pick sort = null;
        for (int i = 0; i < n; i++) {
            sorts[i] = new Pick(KNOWN_SORT, sortIds[i]);
            if (sortIds[i].equals(v.sort)) sort = sorts[i];
        }
        Ui.choices(box, "Sort", sorts, Arrays.copyOf(new String[]{"Nearest", "Lowest hazard", "Fewest steps", "Lowest hazard after"}, n), sort, PAD, sortY);

        Ui.tipArea(box, CONDITION_HELP, TooltipLocation.BELOW, PAD, iconY, lw - 6f, FILTER);
        Ui.text(box, "Conditions", Ui.MUTED, PAD, iconY + (FILTER - 15f) / 2f, lw);
        boolean chosen = false;
        for (Icon i : v.filters) chosen |= i.must != 0;
        if (lines > room) {
            // A scroller's bar is at its right edge, right of the icons.
            TooltipMakerAPI list = box.createUIElement(iw + 2f * Ui.INSET, iconsH, true);
            CustomPanelAPI all = box.createCustomPanel(iw, lines * FILTER_STEP - 3f, null);
            icons(all, v.filters, 0f, 0f, perLine, FILTER, 3f, clicks, list);
            list.addCustom(all, 0f);
            box.addUIElement(list).inTL(PAD + lw - Ui.INSET, iconY);
            lists.scrolls("filters", list);
        } else icons(box, v.filters, PAD + lw, iconY, perLine, FILTER, 3f, clicks, null);
        Ui.button(box, "Clear", new Pick(KNOWN_CLEAR, ""), chosen ? Look.LIVE : Look.OFF, null, w - PAD - cw, iconY, cw, Ui.BUTTON_H);
        return boxH;
    }

    /** The icons in lines of perLine, each a filter: a click moves it on, a right click moves it back. */
    private static void icons(CustomPanelAPI panel, List<Icon> icons, float x, float y, int perLine, float size, float gap, Ui.Clicks clicks, TooltipMakerAPI list) {
        for (int i = 0; i < icons.size(); i++) {
            Icon c = icons.get(i);
            Ui.IconButton button = new Ui.IconButton(c.sprite, c.must > 0 ? Ui.GREEN : c.must < 0 ? Ui.RED : null, clicks, new Pick(KNOWN_CONDITION, c.id), new Pick(KNOWN_BACK, c.id), list);
            CustomPanelAPI icon = panel.createCustomPanel(size, size, button);
            if (c.sprite == null) letters(icon, c.name, size);
            Ui.put(panel, icon, c.tip, TooltipLocation.BELOW, x + i % perLine * (size + gap), y + i / perLine * (size + gap));
        }
    }

    /** A condition with no picture, such as a chosen one of a mod that is gone: the first letters of its name. */
    private static void letters(CustomPanelAPI icon, String name, float size) {
        String s = name.isEmpty() ? "?" : name.substring(0, Math.min(2, name.length()));
        if (Ui.width(s, Fonts.DEFAULT_SMALL) > size) s = s.substring(0, 1);
        Ui.text(icon, s, Ui.WHITE, Fonts.DEFAULT_SMALL, Alignment.TMID, 0f, (size - 15f) / 2f, size);
    }

    // ---- the list ----

    private static final String HINT = "Green: must have it. Red: must not. Click a planet for its steps.";

    /**
     * The count and the rows, in a panel of their own in the page's box: a list that scrolls sits in a scroller, so this
     * panel is what leaves the box when the list is drawn again.
     */
    static void drawList(Drawn d, PlanetList v, Ui.Clicks clicks, Ui.Lists lists) {
        float w = d.box.getPosition().getWidth(), h = d.box.getPosition().getHeight(), in = w - 2f * PAD, top = 36f;
        if (d.list != null) d.box.removeComponent(d.list);
        CustomPanelAPI box = d.list = d.box.createCustomPanel(w, h, null);
        d.box.addComponent(box).inTL(0f, 0f);
        float tw = Ui.width(v.title, Fonts.ORBITRON_20AA), hw = Ui.width(HINT, Fonts.DEFAULT_SMALL);
        Ui.text(box, v.title, Ui.CYAN, Fonts.ORBITRON_20AA, Alignment.TL, PAD, 9f, tw);
        if (tw + hw + 20f <= in) Ui.text(box, HINT, Ui.MUTED, w - PAD - hw, 12f, hw);

        TooltipMakerAPI list = box.createUIElement(in + 2f * Ui.INSET, h - top - 10f, true);
        for (Row r : v.rows) list.addCustom(row(box, r, in, d.small, clicks, list), list.getHeightSoFar() > 0f ? 5f : 0f);
        if (v.note != null) Ui.para(list, v.note, Ui.SOFT, v.rows.isEmpty() ? 4f : 10f);
        if (v.more) {
            String more = "Show " + PAGE + " more";
            float bw = Ui.buttonWidth(more);
            CustomPanelAPI line = box.createCustomPanel(in, Ui.BUTTON_H, null);
            Ui.button(line, more, new Pick(KNOWN_MORE, ""), Look.LIVE, null, (in - bw) / 2f, 0f, bw, Ui.BUTTON_H);
            list.addCustom(line, 10f);
        }
        box.addUIElement(list).inTL(PAD - Ui.INSET, top);
        lists.scrolls("known", list);
    }

    private static final float GLOBE = 44f, ICON = 22f, ICON_GAP = 3f;

    /** A planet's row: the row is one button, the icons on it are filters. */
    private static CustomPanelAPI row(CustomPanelAPI parent, Row r, float w, boolean small, Ui.Clicks clicks, TooltipMakerAPI list) {
        float gap = small ? 8f : 10f;
        Pick open = new Pick(KNOWN_PLANET, r.id);
        CustomPanelAPI row = parent.createCustomPanel(w, 1f, new Ui.Plate(r.open ? Ui.CARD_OPEN : Ui.CARD, r.open ? Ui.CYAN : Ui.CARD_LINE, clicks, open, list));
        int perLine = small ? 4 : 6, cells = 2 * perLine;
        float iconsW = perLine * (ICON + ICON_GAP) - ICON_GAP, hazardW = 86f, x = gap + GLOBE + gap;
        float texts = w - x - iconsW - hazardW - 4f * gap, nameW = Math.round(texts * (small ? 0.42f : 0.45f)), resultW = texts - nameW;
        String claim = r.claimed == null ? "Free" : "Claimed by " + r.claimed;
        float nameH = height(r.name, nameW), whereH = height(r.where, nameW), resultH = r.result == null ? 0f : height(r.result, resultW) + 2f, claimH = height(claim, resultW);
        float h = Math.max(GLOBE, Math.max(nameH + 2f + whereH, resultH + claimH)) + 10f;

        if (r.planet != null) Ui.planet(row, r.planet, gap, (h - GLOBE) / 2f, GLOBE, clicks, open, list);
        float y = (h - nameH - 2f - whereH) / 2f;
        Ui.text(row, r.name, Ui.WHITE, x, y, nameW);
        Ui.text(row, r.where, Ui.MUTED, x, y + nameH + 2f, nameW);
        x += nameW + gap;

        // Up to two lines of icons; of the ones past them, the names under a "+n".
        int shown = r.icons.size() <= cells ? r.icons.size() : cells - 1;
        float iconsY = (h - (r.icons.size() > perLine ? 2f * ICON + ICON_GAP : ICON)) / 2f;
        icons(row, r.icons.subList(0, shown), x, iconsY, perLine, ICON, ICON_GAP, clicks, list);
        if (shown < r.icons.size()) {
            List<String> rest = new ArrayList<>();
            for (Icon i : r.icons.subList(shown, r.icons.size())) rest.add(i.name);
            float rx = x + (perLine - 1) * (ICON + ICON_GAP), ry = iconsY + ICON + ICON_GAP;
            Ui.tipArea(row, Ui.tip(String.join(", ", rest)), TooltipLocation.BELOW, rx, ry, ICON, ICON);
            Ui.text(row, "+" + rest.size(), Ui.MUTED, Fonts.DEFAULT_SMALL, Alignment.TMID, rx, ry + 4f, ICON);
        }
        x += iconsW + gap;

        Ui.tipArea(row, r.far, TooltipLocation.BELOW, x, 5f, hazardW, h - 10f);
        Ui.text(row, "Hazard " + r.hazard, Ui.WHITE, x, h / 2f - 16f, hazardW);
        Ui.text(row, r.distance, Ui.MUTED, x, h / 2f + 1f, hazardW);
        x += hazardW + gap;

        y = (h - resultH - claimH) / 2f;
        if (r.result != null) Ui.text(row, r.result, Ui.WHITE, x, y, resultW);
        Ui.text(row, claim, r.claimed == null ? Ui.MUTED : Ui.ORANGE, x, y + resultH, resultW);
        row.getPosition().setSize(w, h);
        return row;
    }

    private static float height(String text, float w) {
        return Ui.height(text, Fonts.DEFAULT_SMALL, w);
    }

    // ---- the open planet ----

    /** The planet, what it becomes and its steps, in one list, as a small panel has little room; Show on map stays under it. */
    private static void open(CustomPanelAPI box, float w, float h, Open o, boolean small, Ui.Lists lists) {
        float in = w - 2f * PAD, mapY = h - PAD - 30f;
        Ui.button(box, "Show on map", new Pick(KNOWN_MAP, o.id), Look.MAIN, null, PAD, mapY, in, 30f);
        TooltipMakerAPI list = box.createUIElement(in + 2f * Ui.INSET, mapY - 8f - PAD, true);

        float globe = small ? 48f : 64f, x = globe + 12f, tw = in - x, y = 0f;
        CustomPanelAPI head = box.createCustomPanel(in, 1f, null);
        if (o.planet != null) Ui.planet(head, o.planet, 0f, 0f, globe);
        y += Ui.text(head, o.name, Ui.WHITE, Fonts.ORBITRON_20AA, Alignment.TL, x, y, tw) + 2f;
        y += Ui.text(head, o.where, Ui.MUTED, x, y, tw) + 2f;
        if (o.claimed != null) y += Ui.text(head, "Claimed by " + o.claimed, Ui.ORANGE, x, y, tw);
        y = Math.max(y, globe) + 10f;
        y += change(head, o, 0f, y, in) + 12f;
        if (o.head != null) y += Ui.text(head, o.head, Ui.CYAN, Fonts.ORBITRON_20AA, Alignment.TL, 0f, y, in) + 6f;
        if (o.text != null) y += Ui.text(head, o.text, Ui.SOFT, 0f, y, in) + (o.steps.isEmpty() ? 0f : 8f);
        head.getPosition().setSize(in, y);
        list.addCustom(head, 0f);
        for (int i = 0; i < o.steps.size(); i++) list.addCustom(step(box, i + 1, o.steps.get(i), in, small), i == 0 ? 0f : 5f);
        if (!o.steps.isEmpty()) Ui.para(list, "Colonize it first. Then make this plan in Your colonies.", Ui.MUTED, 10f);
        box.addUIElement(list).inTL(PAD - Ui.INSET, PAD);
        lists.scrolls("steps", list);
    }

    /** The hazard and the type now, an arrow, and after the steps; with no step only now. Returns the height. */
    private static float change(CustomPanelAPI panel, Open o, float x, float y, float w) {
        float arrow = 30f, room = w - 20f - arrow - 20f;
        String now = o.hazard + "  " + o.type, after = o.afterHazard + "  " + o.afterType;
        // The arrow follows a short text on the left. A long one gets half the box, or what its longest word needs.
        float nowW = o.afterType == null ? w - 20f : Math.min(room / 2f, Ui.width(now, Fonts.DEFAULT_SMALL));
        for (String word : now.split(" ")) nowW = Math.max(nowW, Ui.width(word, Fonts.DEFAULT_SMALL));
        float afterW = room - nowW;
        float nowH = height(now, nowW), afterH = o.afterType == null ? 0f : height(after, afterW), h = Math.max(nowH, afterH) + 18f;
        CustomPanelAPI box = Ui.box(panel, x, y, w, h, Ui.CARD, Ui.CARD_FRAME);
        value(box, now, o.hazard, o.change < 0 ? Ui.ORANGE : Ui.WHITE, 10f, (h - nowH) / 2f, nowW);
        if (o.afterType == null) return h;
        Ui.arrow(box, 10f + nowW + 10f, (h - Ui.ARROW_H) / 2f, arrow);
        value(box, after, o.afterHazard, o.change < 0 ? Ui.GREEN : o.change > 0 ? Ui.ORANGE : Ui.WHITE, 10f + nowW + arrow + 20f, (h - afterH) / 2f, afterW);
        return h;
    }

    /** A soft text with one value in a color of its own. */
    private static void value(CustomPanelAPI panel, String text, String value, Color color, float x, float y, float w) {
        TooltipMakerAPI el = Ui.texts(panel, Fonts.DEFAULT_SMALL, w);
        Ui.para(el, text, Ui.SOFT, 0f, color, value);
        panel.addUIElement(el).inTL(x - Ui.INSET, y);
    }

    private static CustomPanelAPI step(CustomPanelAPI parent, int n, Step s, float w, boolean small) {
        float pw = small ? 60f : 72f, ph = pw / 2f, x = 8f + 20f + 4f + pw + 9f, tw = w - x - 6f;
        float nameH = height(s.name, tw), effectH = height(s.effect, tw), h = Math.max(ph, nameH + 2f + effectH) + 10f, y = (h - nameH - 2f - effectH) / 2f;
        CustomPanelAPI card = parent.createCustomPanel(w, h, new Ui.Box(Ui.CARD, Ui.CARD_LINE));
        Ui.tipArea(card, s.tip, TooltipLocation.BELOW, 1f, 1f, w - 2f, h - 2f);
        Ui.text(card, "" + n, Ui.MUTED, Fonts.DEFAULT_SMALL, Alignment.TMID, 6f, (h - 15f) / 2f, 22f);
        Ui.picture(card, s.picture, null, 32f, (h - ph) / 2f, pw, ph);
        Ui.text(card, s.name, Ui.WHITE, x, y, tw);
        Ui.text(card, s.effect, Ui.SOFT, x, y + nameH + 2f, tw);
        return card;
    }
}
