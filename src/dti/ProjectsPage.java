package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.Fonts;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipCreator;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation;
import dti.ProjectsIntel.Pick;
import dti.industry.ProjectStructure;
import dti.logic.Overview;
import dti.logic.Overview.Group;
import dti.logic.Overview.Row;
import dti.logic.Overview.Sort;
import dti.logic.Overview.StateFilter;
import dti.logic.ProjectClock.State;
import dti.ui.Ui;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * The Projects page: the filters, then a box per colony with its running projects, under a heading per star system.
 * {@link View#of} reads the game; {@link #draw} draws only what the view holds.
 */
final class ProjectsPage {
    private ProjectsPage() {}

    // ---- what the page shows ----

    static final class View {
        /** The text in place of the page while no colony has a project, or null. */
        String empty;
        String summary;
        boolean problems;
        StateFilter state = StateFilter.ALL;
        Group group = Group.ALL;
        Sort sort = Sort.SYSTEM;
        final List<Section> sections = new ArrayList<>();

        static View of(ProjectsIntel intel) {
            View v = new View();
            boolean planner = intel.plannerShown();
            // A colony whose DTI structures run or wait in the queue gets its Custom plan before a click looks for one.
            if (planner) Planner.adopt(intel);
            List<Row> all = intel.allRows();
            if (all.isEmpty()) {
                String plans = intel.planStates();
                v.empty = !plans.isEmpty() ? "No project runs now. Your plans are in Your colonies: " + plans + "."
                        : "None of your colonies has a project now." + (planner ? " Plan one in Your colonies." : "");
                return v;
            }
            v.summary = Overview.summary(all);
            for (Row r : all) v.problems |= Overview.shows(StateFilter.PROBLEMS, r.state);
            v.state = intel.stateFilter;
            v.group = intel.group;
            v.sort = intel.sort;
            Section last = null;
            for (List<Row> box : Overview.byColony(Overview.view(all, v.state, v.group, v.sort)).values()) {
                MarketAPI market = Global.getSector().getEconomy().getMarket(box.get(0).marketId);
                if (market == null) continue;
                // Sorted by star system: a heading per system, as the colony list has.
                String system = v.sort != Sort.SYSTEM ? null : box.get(0).system.isEmpty() ? "Hyperspace" : box.get(0).system;
                if (last == null || system != null && !system.equals(last.system)) v.sections.add(last = new Section(system));
                last.colonies.add(colony(intel, planner, market, box, system == null));
            }
            return v;
        }
    }

    /** A star system's colonies, or with system null every colony, with no heading. */
    static final class Section {
        final String system;
        final List<Colony> colonies = new ArrayList<>();

        Section(String system) {
            this.system = system;
        }
    }

    static final class Colony {
        String id, name, type, hazard;
        PlanetAPI planet;
        /** A click opens its plan; else the colony screen. */
        boolean planned;
        final List<Icon> icons = new ArrayList<>();
        final List<Project> projects = new ArrayList<>();
    }

    /** A condition a DTI building can work on. */
    static final class Icon {
        final String name, sprite;
        final TooltipCreator tip;

        Icon(String name, String sprite, TooltipCreator tip) {
            this.name = name;
            this.sprite = sprite;
            this.tip = tip;
        }
    }

    static final class Project {
        /** line: its place in the plan, or what it works on; goods: what it lacks, or "". */
        String name, line, state, goods, picture;
        Color color;
        int percent;
        TooltipCreator tip;
    }

    /** where: with the star system after the type. */
    private static Colony colony(ProjectsIntel intel, boolean planner, MarketAPI market, List<Row> rows, boolean where) {
        Colony c = new Colony();
        c.id = market.getId();
        c.name = market.getName() + ", size " + market.getSize();
        c.planet = market.getPlanetEntity();
        c.type = c.planet == null ? "Station" : Terraform.typeName(c.planet.getTypeId());
        if (where) c.type += ", " + (market.getStarSystem() == null ? "hyperspace" : market.getStarSystem().getNameWithLowercaseType());
        c.hazard = Math.round(market.getHazardValue() * 100f) + "%";
        c.planned = planner && intel.plans().containsKey(c.id);
        for (MarketConditionAPI m : market.getConditions()) {
            // Only what a DTI building can work on, planetary or not (Decivilized Subpopulation): no population, no pirate activity.
            if (!DtiData.changeable(m.getId()) || m.getPlugin() == null || !m.getPlugin().showIcon()) continue;
            c.icons.add(new Icon(m.getName(), m.getPlugin().getIconName(), Ui.conditionTip(m)));
        }
        for (Row r : rows) c.projects.add(project(intel, c, market, r));
        return c;
    }

    private static Project project(ProjectsIntel intel, Colony c, MarketAPI market, Row r) {
        Project p = new Project();
        Industry built = market.getIndustry(r.industryId), industry = built == null ? market.instantiateIndustry(r.industryId) : built;
        p.name = r.structure;
        p.picture = industry.getCurrentImage();
        p.tip = Ui.buildingTip(industry);
        p.percent = r.percent;
        p.goods = r.shortGoods;
        int steps = c.planned ? Planner.cards(intel, c.id) : 0, at = c.planned ? intel.steps(c.id).indexOf(r.industryId) : -1;
        String place = at < 0 ? "" : "Plan step " + Planner.cards(intel, c.id, at + 1) + " of " + steps;
        if (!r.building && !(built instanceof ProjectStructure && ((ProjectStructure) built).running())) {
            // No work on the colony: the plan waits, and the row holds the reason.
            p.state = r.work;
            p.color = Ui.ORANGE;
            p.line = at < 0 ? "The plan needs it first" : place;
            return p;
        }
        p.state = r.building ? "Building" : ProjectsIntel.stateName(r.state);
        p.color = r.building ? Ui.CYAN : r.state == State.RUNNING ? Ui.GREEN : r.state == State.GOING_BACK ? Ui.RED : Ui.ORANGE;
        p.line = at < 0 || steps < 2 || intel.untouched(c.id) ? r.work : place;
        return p;
    }

    // ---- the drawing ----

    private static final float GAP = PlannerFrame.GAP, PAD = 10f, FILTER_GAP = 20f;
    /** The narrowest colony box beside another; a panel too narrow for two has one column. */
    private static final float MIN_CARD = 450f;

    /** The page on its panel, w by h. A click on a colony goes to clicks as an OPEN {@link Pick}. */
    static void draw(CustomPanelAPI panel, float w, float h, View v, Ui.Clicks clicks, Ui.Lists lists) {
        if (v.empty != null) {
            Ui.text(Ui.box(panel, 0f, 0f, w, h, Ui.BOX, Ui.FRAME), v.empty, Ui.SOFT, 14f, 14f, w - 28f);
            return;
        }
        panel.addComponent(panel.createCustomPanel(1f, 1f, clicks)).inTL(0f, 0f);
        float y = filters(panel, w, v) + GAP;
        CustomPanelAPI box = Ui.box(panel, 0f, y, w, h - y, Ui.BOX, Ui.FRAME);
        float sw = Ui.width(v.summary, Fonts.DEFAULT_SMALL);
        Ui.text(box, "Projects", Ui.CYAN, Fonts.ORBITRON_20AA, Alignment.TL, 14f, PAD, w - sw - 48f);
        Ui.text(box, v.summary, v.problems ? Ui.ORANGE : Ui.MUTED, Fonts.DEFAULT_SMALL, Alignment.TR, w - 14f - sw, PAD + 2f, sw);

        // What the list holds starts an inset in and ends an inset before its right edge.
        float top = PAD + 26f, in = w - 28f;
        TooltipMakerAPI list = box.createUIElement(in + 2f * Ui.INSET, h - y - top - PAD, true);
        if (v.sections.isEmpty()) Ui.para(list, "No project fits these filters.", Ui.SOFT, 4f);
        int columns = in >= 2f * MIN_CARD + GAP ? 2 : 1;
        float cw = (in - (columns - 1) * GAP) / columns;
        for (Section s : v.sections) {
            if (s.system != null) list.addCustom(heading(box, s, in), list.getHeightSoFar() > 0f ? 14f : 0f);
            for (int i = 0; i < s.colonies.size(); i += columns) {
                List<CustomPanelAPI> cards = new ArrayList<>();
                float lineH = 0f;
                for (Colony c : s.colonies.subList(i, Math.min(i + columns, s.colonies.size()))) {
                    CustomPanelAPI card = card(box, c, cw, clicks, list);
                    cards.add(card);
                    lineH = Math.max(lineH, card.getPosition().getHeight());
                }
                CustomPanelAPI line = box.createCustomPanel(in, lineH, null);
                for (int k = 0; k < cards.size(); k++) line.addComponent(cards.get(k)).inTL(k * (cw + GAP), 0f);
                list.addCustom(line, list.getHeightSoFar() > 0f ? GAP : 0f);
            }
        }
        box.addUIElement(list).inTL(14f - Ui.INSET, top);
        lists.scrolls("projects", list);
    }

    /** The bar of the filters and the sort, in two lines when one is too narrow. Returns its height. */
    private static float filters(CustomPanelAPI panel, float w, View v) {
        String[] states = {"All", "Running", "Problems"}, groups = {"All", "Terraforming", "Colony Development"}, sorts = {"Star system", "Closest to its end", "Colony"};
        float show = Ui.choicesWidth("Show", states), group = Ui.choicesWidth("Group", groups), sort = Ui.choicesWidth("Sort", sorts), pad = 12f, vpad = 8f;
        boolean one = 2f * pad + show + group + sort + 2f * FILTER_GAP <= w;
        float h = 2f * vpad + Ui.BUTTON_H + (one ? 0f : Ui.BUTTON_H + 6f);
        CustomPanelAPI bar = Ui.box(panel, 0f, 0f, w, h, Ui.BOX, Ui.FRAME);
        Ui.choices(bar, "Show", new Object[]{StateFilter.ALL, StateFilter.RUNNING, StateFilter.PROBLEMS}, states, v.state, pad, vpad);
        Ui.choices(bar, "Group", new Object[]{Group.ALL, Group.TERRAFORMING, Group.COLONY}, groups, v.group, pad + show + FILTER_GAP, vpad);
        Ui.choices(bar, "Sort", new Object[]{Sort.SYSTEM, Sort.END, Sort.COLONY}, sorts, v.sort, one ? w - pad - sort : pad, one ? vpad : vpad + Ui.BUTTON_H + 6f);
        return h;
    }

    private static CustomPanelAPI heading(CustomPanelAPI parent, Section s, float w) {
        CustomPanelAPI line = parent.createCustomPanel(w, 20f, null);
        int n = 0;
        for (Colony c : s.colonies) n += c.projects.size();
        String count = n == 1 ? "1 project" : n + " projects";
        float cw = Ui.width(count, Fonts.DEFAULT_SMALL), nw = Math.min(Ui.width(s.system, Fonts.ORBITRON_20AA), w - cw - 40f);
        Ui.text(line, s.system, Ui.CYAN, Fonts.ORBITRON_20AA, Alignment.TL, 0f, 0f, nw);
        Ui.divider(line, nw + 12f, 10f, w - nw - cw - 24f, Ui.FRAME);
        Ui.text(line, count, Ui.MUTED, w - cw, 3f, cw);
        return line;
    }

    static final float ICON = 24f;
    private static final float PLANET = 46f, ICON_STEP = ICON + 3f, HAZARD_W = 54f, PIC_W = 72f, PIC_H = 36f;

    /** A colony's box: the planet, its name, its conditions and hazard, then a row per project. The box is one button. */
    private static CustomPanelAPI card(CustomPanelAPI parent, Colony c, float w, Ui.Clicks clicks, TooltipMakerAPI list) {
        Pick open = new Pick(ProjectsIntel.OPEN, c.id);
        CustomPanelAPI card = parent.createCustomPanel(w, 1f, new Ui.Plate(Ui.CARD, Ui.CARD_LINE, clicks, open, list));
        float x = c.planet == null ? PAD : PAD + PLANET + PAD, iconsEnd = w - PAD - HAZARD_W - 8f;
        // The name keeps its line, up to half the box; the icons take what is left, and the rest of them one "+n".
        float name = Math.min(Ui.width(c.name, Fonts.DEFAULT_SMALL), w * 0.5f);
        int room = Math.max(1, (int) ((iconsEnd - x - name - 8f) / ICON_STEP)), cells = Math.min(room, c.icons.size());
        float iconsX = iconsEnd - cells * ICON_STEP, tw = iconsX - x - 8f;
        float nameH = Ui.height(c.name, Fonts.DEFAULT_SMALL, tw), typeH = Ui.height(c.type, Fonts.DEFAULT_SMALL, tw), headH = Math.max(PLANET, nameH + 3f + typeH) + 18f;
        Ui.tipArea(card, Ui.tip(c.planned ? "Click to open the plan of this colony." : "Click to open the colony screen."), TooltipLocation.BELOW, 1f, 1f, iconsX - 5f, headH - 2f);
        if (c.planet != null) Ui.planet(card, c.planet, PAD, (headH - PLANET) / 2f, PLANET, clicks, open, list);
        float ty = (headH - nameH - 3f - typeH) / 2f;
        Ui.text(card, c.name, Ui.WHITE, x, ty, tw);
        Ui.text(card, c.type, Ui.MUTED, x, ty + nameH + 3f, tw);
        icons(card, c.icons, iconsX, (headH - ICON) / 2f, cells * ICON_STEP - 3f);
        Ui.text(card, "Hazard", Ui.MUTED, Fonts.DEFAULT_SMALL, Alignment.TR, w - PAD - HAZARD_W, headH / 2f - 17f, HAZARD_W);
        Ui.text(card, c.hazard, Ui.WHITE, Fonts.DEFAULT_SMALL, Alignment.TR, w - PAD - HAZARD_W, headH / 2f + 1f, HAZARD_W);
        float y = headH;
        for (Project p : c.projects) y += row(card, p, y, w);
        card.getPosition().setSize(w, y);
        return card;
    }

    static String names(List<Icon> icons) {
        List<String> names = new ArrayList<>();
        for (Icon i : icons) names.add(i.name);
        return String.join(", ", names);
    }

    /** The conditions' icons in a line, those with no room as one "+n". */
    static void icons(CustomPanelAPI panel, List<Icon> icons, float x, float y, float w) {
        int room = Math.max(1, (int) ((w + 3f) / ICON_STEP)), shown = icons.size() <= room ? icons.size() : room - 1;
        for (int i = 0; i < shown; i++) Ui.picture(panel, icons.get(i).sprite, icons.get(i).tip, x + i * ICON_STEP, y, ICON, ICON);
        if (shown == icons.size()) return;
        List<Icon> rest = icons.subList(shown, icons.size());
        Ui.tipArea(panel, Ui.tip(names(rest)), TooltipLocation.BELOW, x + shown * ICON_STEP, y, ICON, ICON);
        Ui.text(panel, "+" + rest.size(), Ui.MUTED, Fonts.DEFAULT_SMALL, Alignment.TMID, x + shown * ICON_STEP, y + 5f, ICON);
    }

    /** A project at y of its colony's box: the picture, the name and its line, then the state over the bar. Returns its height. */
    private static float row(CustomPanelAPI card, Project p, float y, float w) {
        float x = PAD + PIC_W + PAD, tw = Math.max(150f, (w - x - PAD) * 0.38f), bx = x + tw + PAD, bw = w - PAD - bx, percentW = 40f;
        float nameH = Ui.height(p.name, Fonts.DEFAULT_SMALL, tw), lineH = Ui.height(p.line, Fonts.DEFAULT_SMALL, tw), left = nameH + 3f + lineH;
        float stateH = Ui.height(p.state, Fonts.DEFAULT_SMALL, bw - percentW), goodsH = p.goods.isEmpty() ? 0f : 4f + Ui.height(p.goods, Fonts.DEFAULT_SMALL, bw);
        float right = stateH + 4f + 8f + goodsH, h = Math.max(PIC_H, Math.max(left, right)) + 13f;
        Ui.divider(card, 1f, y, w - 2f, Ui.CARD_LINE);
        Ui.tipArea(card, p.tip, TooltipLocation.BELOW, 1f, y + 1f, w - 2f, h - 1f);
        Ui.picture(card, p.picture, null, PAD, y + (h - PIC_H) / 2f, PIC_W, PIC_H);
        float ty = y + (h - left) / 2f;
        Ui.text(card, p.name, Ui.WHITE, x, ty, tw);
        Ui.text(card, p.line, Ui.SOFT, x, ty + nameH + 3f, tw);
        float by = y + (h - right) / 2f;
        Ui.text(card, p.state, p.color, bx, by, bw - percentW);
        Ui.text(card, p.percent + "%", Ui.GOLD, Fonts.DEFAULT_SMALL, Alignment.TR, w - PAD - percentW, by, percentW);
        Ui.bar(card, p.percent / 100f, bx, by + stateH + 4f, bw, 8f);
        if (goodsH > 0f) Ui.text(card, p.goods, Ui.RED, bx, by + stateH + 4f + 8f + 4f, bw);
        return h;
    }
}
