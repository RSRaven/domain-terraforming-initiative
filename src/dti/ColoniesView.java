package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.api.ui.BaseTooltipCreator;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipCreator;
import com.fs.starfarer.api.util.Misc;
import dti.PageParts.Frame;
import dti.ProjectsIntel.Pick;
import dti.ProjectsPage.Icon;
import dti.industry.ProjectStructure;
import dti.logic.Checking;
import dti.logic.CustomGoal;
import dti.logic.PlanFit;
import dti.logic.PlanSteps;
import dti.logic.PlanTime;
import dti.logic.ProjectClock;
import dti.logic.Survey;
import dti.ui.Ui;
import dti.ui.Ui.Look;

import java.awt.Color;
import java.util.*;
import java.util.function.Supplier;

import static dti.PageParts.*;
import static dti.ProjectsIntel.*;

/** What the Your colonies page shows, read from the game by {@link #of}. {@link ColoniesPage} draws only what it holds. */
final class ColoniesView {
    /** The text in place of the page while the player has no colony on a planet, or null. */
    String empty;
    /** The colonies with a plan, in the plan order, and the ones with none. */
    final List<Row> plans = new ArrayList<>(), free = new ArrayList<>();
    /** The searches the rows of free wait for, a few each frame; null when none does. */
    Checking<Row> checking;

    // ---- the open colony ----

    String id, name, where;
    Side now, after;
    /** In place of after, while there is no plan. */
    String afterText;
    Strip strip;
    List<Goal> goals = new ArrayList<>();
    /** The goals show as big cards in place of the goal row and the steps. */
    boolean cards;
    /** The title of the steps; the text in place of them, or under them while only running structures are there; or null. */
    String title, hint;
    boolean searchAgain;
    /** The Terraforming Control's card is the first, when the plan needs one. */
    final List<Step> steps = new ArrayList<>();
    /** The number of steps in the plan's list: a structure dropped on an empty one is the first. */
    int entries;
    /** This card scrolls into view: the step the last change added, or -1. */
    int show = -1;
    /** The ended steps of the plan shown: the cards are numbered from the one after them. */
    int ended;
    Bar bar;

    // ---- the right column ----

    boolean conditions;
    String fitsTitle, notTitle;
    final List<Fit> fits = new ArrayList<>(), not = new ArrayList<>();
    final List<Family> families = new ArrayList<>();
    final List<Cond> remove = new ArrayList<>(), add = new ArrayList<>();

    /** A colony in the left column. */
    static final class Row {
        String id, name, line;
        Color color = Ui.SOFT;
        PlanetAPI planet;
        boolean open;
        /** The progress of the step under way in percent, or -1. */
        int percent = -1;
        TooltipCreator tip;
        MarketAPI market;
    }

    /** The planet now, or after the plan. */
    static final class Side {
        PlanetAPI planet;
        String type, hazard;
        Color typeColor = Ui.WHITE, hazardColor;
        final List<Icon> icons = new ArrayList<>();
    }

    /** The line under the planets: what the plan does now, or why it waits. */
    static final class Strip {
        String text;
        Color color = Ui.WHITE, back = Ui.CARD, edge = Ui.CARD_FRAME;
        int percent = -1;
        /** The button that adds money to the fund, or null. */
        Button button;
        TooltipCreator tip;
    }

    static final class Goal {
        String id, name;
        boolean chosen;
        TooltipCreator tip;
        /** For its card: what it is, the planet after, its steps, price and time. steps null: no plan, and text tells why. */
        String text, type, hazard, steps, price, time;
        PlanetAPI planet;
        final List<Icon> icons = new ArrayList<>();
    }

    /** The card of one build: one step, or a repeat structure's steps one after another. */
    static final class Step {
        /** Its place in the list and how many steps it has; at -1: the Terraforming Control, which stays first. */
        int at, count = 1;
        String id, name, effect, price, state, picture;
        Color stateColor = Ui.MUTED;
        boolean running, waits, bad, fresh, remove, pay;
        TooltipCreator tip, payTip;
    }

    static final class Bar {
        /** Null: nothing to apply. */
        String message;
        boolean bad;
        final List<Value> values = new ArrayList<>();
        final List<Button> buttons = new ArrayList<>();
    }

    /** A number of the plan. wide: a small panel leaves it out. */
    static final class Value {
        final String label, text;
        final Color color;
        final boolean wide;
        final TooltipCreator tip;

        Value(String label, String text, Color color, boolean wide, TooltipCreator tip) {
            this.label = label;
            this.text = text;
            this.color = color;
            this.wide = wide;
            this.tip = tip;
        }
    }

    static final class Button {
        final String text;
        final Object id;
        final Look look;
        final TooltipCreator tip;

        Button(String text, Object id, Look look, TooltipCreator tip) {
            this.text = text;
            this.id = id;
            this.look = look;
            this.tip = tip;
        }
    }

    /** A structure of the right column; price null: it does not fit at the end of the plan, and effect tells why. */
    static final class Fit {
        String id, name, effect, price, hazard, picture;
        Color hazardColor;
        boolean fresh;
        TooltipCreator tip;
    }

    static final class Family {
        String name, now;
        final List<Cond> levels = new ArrayList<>();
    }

    /** A condition to click. NOW: the planet has it now. */
    static final class Cond {
        Pick pick;
        String name, line, sprite;
        Frame frame = Frame.NONE;
        TooltipCreator tip;
    }

    // ---- reading the game ----

    static ColoniesView of(ProjectsIntel intel) {
        ColoniesView v = new ColoniesView();
        List<MarketAPI> colonies = planetColonies();
        if (colonies.isEmpty()) {
            v.empty = "You have no colony on a planet.";
            return v;
        }
        // A colony whose DTI structures run or wait in the queue gets its Custom plan before the rows and the plan order show.
        Planner.adopt(intel);
        MarketAPI market = open(intel, colonies);
        Map<String, Planner.Status> glance = Planner.statuses(intel);
        // The open colony first: its search is made here, so its row does not wait for one.
        new Reader(v, intel, market, glance.get(market.getId())).read();
        v.rows(intel, colonies, glance);
        return v;
    }

    /** The player's colonies on a planet, by star system, then by name. */
    private static List<MarketAPI> planetColonies() {
        List<MarketAPI> out = new ArrayList<>();
        for (MarketAPI m : Misc.getPlayerMarkets(false)) if (m.getPlanetEntity() != null) out.add(m);
        Collections.sort(out, (a, b) -> {
            String sa = a.getStarSystem() == null ? "" : a.getStarSystem().getBaseName(), sb = b.getStarSystem() == null ? "" : b.getStarSystem().getBaseName();
            return sa.equals(sb) ? a.getName().compareTo(b.getName()) : sa.compareTo(sb);
        });
        return out;
    }

    /** The open colony; with none open, or a lost one, the top plan's colony opens, else the first one. */
    private static MarketAPI open(ProjectsIntel intel, List<MarketAPI> colonies) {
        Map<String, MarketAPI> byId = new LinkedHashMap<>();
        for (MarketAPI m : colonies) byId.put(m.getId(), m);
        if (!byId.containsKey(intel.colonyId)) {
            String top = colonies.get(0).getId();
            for (String id : intel.plans().keySet()) {
                if (!byId.containsKey(id)) continue;
                top = id;
                break;
            }
            intel.open(top);
        }
        return byId.get(intel.colonyId);
    }

    private void rows(ProjectsIntel intel, List<MarketAPI> colonies, Map<String, Planner.Status> glance) {
        for (String id : intel.plans().keySet()) {
            MarketAPI m = Global.getSector().getEconomy().getMarket(id);
            Row r = row(id, m == null ? "A lost colony" : m.getName(), m);
            Planner.Status st = glance.get(id);
            String name = Planner.goalName(intel.plans().get(id));
            boolean paused = intel.paused().contains(id);
            String why = st == null ? null : PlanSteps.waits(st.steps, st.control);
            int ended = intel.done(id), all = Planner.cards(intel, id);
            if (intel.unstarted().contains(id)) r.line = "Not started";
            else if (paused) {
                r.line = "Paused";
                r.color = Ui.GOLD;
            } else if (why != null) {
                boolean money = PlanSteps.waitsForMoney(st.steps, st.control, st.controlMoney);
                r.line = PlanSteps.waitsFor(st.control != null || st.steps.isEmpty() ? null : st.steps.get(0).why, money);
                r.color = Ui.ORANGE;
            } else r.line = "Step " + (ended + 1) + " of " + all;
            if (m != null) {
                for (String s : intel.steps(id)) if (r.percent < 0) r.percent = progress(m.getIndustry(s));
            }
            r.tip = Ui.tip((intel.unstarted().contains(id) ? "Plan: " + name + " (not started)" : PlanSteps.glance(name, ended, all - ended, paused, why))
                    + ". The top plan pays first. Drag a plan to change the order.");
            r.open = id.equals(this.id);
            plans.add(r);
        }
        List<Row> wait = new ArrayList<>();
        for (MarketAPI m : colonies) {
            if (intel.plans().containsKey(m.getId())) continue;
            Row r = row(m.getId(), m.getName(), m);
            Survey.Result found = Planner.cached(m);
            r.line = found == null ? "..." : best(m, found);
            r.open = m.getId().equals(id);
            r.tip = Ui.tip("No plan yet. Best: the lowest hazard DTI can reach here.");
            if (found == null) wait.add(r);
            free.add(r);
        }
        if (!wait.isEmpty()) checking = new Checking<>(wait, r -> true);
    }

    private static Row row(String id, String name, MarketAPI m) {
        Row r = new Row();
        r.id = id;
        r.name = name;
        r.market = m;
        r.planet = m == null ? null : m.getPlanetEntity();
        return r;
    }

    /** The best hazard of a colony with no plan, from its search. */
    static String best(MarketAPI m, Survey.Result found) {
        Planner.Status s = Planner.status(m, found.lowest.structures(), false, Planner.budget(get()), true);
        return "Best: hazard " + percent(Planner.cost(m, s).upkeep.hazard);
    }

    /** The progress in percent of a structure being built or of its running project; -1 for neither. */
    private static int progress(Industry i) {
        return i == null || !i.isBuilding() ? -1 : (int) (100f * i.getBuildOrUpgradeProgress());
    }

    /** A tooltip of a few lines. */
    private static TooltipCreator lines(final List<String> lines) {
        return new BaseTooltipCreator() {
            @Override
            public float getTooltipWidth(Object param) {
                return 420f;
            }

            @Override
            public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, Object param) {
                float pad = 0f;
                for (String l : lines) {
                    line(tooltip, l, Misc.getTextColor(), pad);
                    pad = 5f;
                }
            }
        };
    }

    /** Credits in a narrow place: "18k". The tooltip has them in full. */
    private static String brief(float credits) {
        return credits < 1000f ? String.valueOf(Math.round(credits)) : Math.round(credits / 1000f) + "k";
    }

    private static String name(String structure) {
        return Global.getSettings().getIndustrySpec(structure).getName();
    }

    private static String picture(String structure) {
        return Global.getSettings().getIndustrySpec(structure).getImageName();
    }

    static boolean repeats(String structure) {
        DtiData.Structure s = DtiData.structure(structure);
        return s != null && s.repeat;
    }

    /** The plan's full price: the Terraforming Control when the colony has none, then each step; a repeat structure's later steps are in its build. */
    private static float fullPrice(MarketAPI market, Planner.Status s) {
        return fullPrice(market, s, false);
    }

    /** fresh: only the steps not under way, as a goal's own steps. */
    private static float fullPrice(MarketAPI market, Planner.Status s, boolean fresh) {
        float full = s.control != null ? market.instantiateIndustry(DtiData.CONTROL).getBuildCost() : 0f;
        Set<String> built = new HashSet<>();
        for (PlanSteps.View v : s.steps) {
            DtiData.Project p = (DtiData.Project) v.step.row;
            // Seen first: a repeat structure's next step after a running one is in the same build, for nothing.
            boolean newBuild = built.add(p.structure) || !repeats(p.structure);
            if (fresh && v.kind == PlanSteps.Kind.UNDER_WAY) continue;
            if (newBuild) full += ProjectStructure.price(p, Global.getSettings().getIndustrySpec(p.structure));
        }
        return full;
    }

    /** Reads the open colony into the view. */
    private static final class Reader {
        private final ColoniesView v;
        private final ProjectsIntel intel;
        private final MarketAPI market;
        /** The status of its running plan, walked with every plan's, or null. */
        private final Planner.Status glance;
        private final String id;
        /** The colony's plan, or null; the goal shown. */
        private final String plan, goal;
        /** The draft changes the plan; the plan shown is paused; it is kept before its start. */
        private final boolean change, paused, kept;
        private Survey.Result found;
        private List<String> list;
        /** The status of the list; null for an empty one. */
        private Planner.Status status;
        private Planner.Cost cost;
        private float hazard;
        /** A step is not possible where it is: its card's number, or 0. */
        private int bad;

        Reader(ColoniesView v, ProjectsIntel intel, MarketAPI market, Planner.Status glance) {
            this.v = v;
            this.intel = intel;
            this.market = market;
            this.glance = glance;
            id = market.getId();
            plan = intel.plans().get(id);
            goal = intel.draft != null ? intel.draftGoal : plan;
            change = intel.draft != null && intel.draftChange && plan != null;
            paused = intel.draft == null && intel.paused().contains(id);
            kept = intel.draft == null && intel.unstarted().contains(id);
        }

        void read() {
            found = Planner.explore(market);
            // A saved plan, and a colony with no plan, show the structures running there first; a draft holds them from its
            // start, and takes in the ones that started since.
            intel.syncDraft(market);
            list = intel.draft != null ? intel.draft : Planner.withRunning(market, plan != null ? intel.steps(id) : new ArrayList<String>());
            // The step buttons act on the list by place: the list holds only what the replay shows.
            Planner.clean(list);
            // The running plan's status from the plan order, with the same budget; a draft walks its own.
            status = list.isEmpty() ? null : intel.draft == null && glance != null ? glance
                    : Planner.status(market, list, false, Planner.budget(intel, id, intel.draft != null && plan != null && !change), intel.draft != null);
            cost = status == null ? null : Planner.cost(market, status);
            hazard = status == null ? market.getHazardValue() : cost.upkeep.hazard;
            v.id = id;
            v.name = market.getName();
            v.where = "size " + market.getSize() + ", " + (market.getStarSystem() == null ? "hyperspace" : market.getStarSystem().getBaseName());
            v.entries = list.size();
            v.cards = plan == null && intel.draft == null;
            // A new plan in place of this one counts from the start.
            v.ended = plan != null && (intel.draft == null || change) ? intel.done(id) : 0;
            v.conditions = intel.conditionsTab;
            List<PlanFit> fits = Planner.fits(market, status, hazard);
            intel.news().update(id, list, PlanFit.fitting(fits));
            fits = PlanFit.first(fits, intel.news().fresh());
            steps();
            planets();
            goals();
            strip();
            bar();
            fits(fits);
            conditions();
        }

        // ---- the planets ----

        private void planets() {
            PlanetAPI planet = market.getPlanetEntity();
            Side now = v.now = new Side();
            now.planet = planet;
            now.type = Terraform.typeName(planet.getTypeId());
            now.hazard = percent(market.getHazardValue());
            now.hazardColor = market.getHazardValue() > 1.005f ? Ui.ORANGE : Ui.GREEN;
            for (MarketConditionAPI m : market.getConditions()) {
                if (!DtiData.changeable(m.getId()) || m.getPlugin() == null || !m.getPlugin().showIcon()) continue;
                now.icons.add(new Icon(m.getName(), m.getPlugin().getIconName(), Ui.conditionTip(m)));
            }
            if (status == null) {
                v.afterText = v.cards ? "Pick a goal, a condition or a structure" : "Add the first structure or condition";
                return;
            }
            Side after = v.after = new Side();
            after.planet = look(status.plan.type);
            if (bad > 0) {
                after.type = "Not possible";
                after.typeColor = after.hazardColor = Ui.RED;
                after.hazard = "?";
                return;
            }
            after.type = Terraform.typeName(status.plan.type);
            after.hazard = percent(hazard);
            after.hazardColor = hazard <= 1.005f || hazard < market.getHazardValue() - 0.005f ? Ui.GREEN : Ui.ORANGE;
            icons(status.plan.conditions, after.icons);
        }

        /** The icons of the conditions a DTI building can work on: the ones there now first. */
        private void icons(Set<String> conditions, List<Icon> out) {
            List<String> ids = new ArrayList<>();
            for (MarketConditionAPI m : market.getConditions()) if (conditions.contains(m.getId())) ids.add(m.getId());
            for (String c : new TreeSet<>(conditions)) if (!ids.contains(c)) ids.add(c);
            for (String c : ids) {
                if (!DtiData.changeable(c) || DtiData.ladder().marker(c)) continue;
                String sprite = sprite(c);
                if (sprite != null) out.add(new Icon(conditionName(c), sprite, stateTip(market, c, null)));
            }
        }

        private PlanetAPI look(String type) {
            return intel.look(market.getPlanetEntity(), type);
        }

        // ---- the goals ----

        /**
         * The goals: the lowest hazard, a farm world, an aquaculture world, a terran world when the search reaches one, then
         * Custom. Other planet types give nothing a goal above does not.
         */
        private void goals() {
            List<String> ids = new ArrayList<>(Arrays.asList(Planner.HAZARD, Planner.FOOD, Planner.OCEAN));
            if (found.byType.containsKey("terran")) ids.add(TERRAN);
            ids.add(Planner.CUSTOM);
            for (String g : ids) {
                Goal o = new Goal();
                o.id = g;
                o.name = Planner.goalName(g);
                o.chosen = g.equals(goal);
                o.tip = goalTip(g);
                if (v.cards) card(o);
                v.goals.add(o);
            }
        }

        private void card(Goal o) {
            if (Planner.CUSTOM.equals(o.id)) {
                o.text = "Add structures or conditions from the right, one by one.";
                return;
            }
            Survey.Plan p = Planner.plan(found, o.id);
            if (p == null || p.steps.isEmpty()) {
                o.text = noPlan(found, o.id, market, "colony");
                return;
            }
            Planner.Status s = goalStatus(p);
            Planner.Cost c = Planner.cost(market, s);
            o.text = Planner.HAZARD.equals(o.id) ? "The safest planet you can get" : Planner.FOOD.equals(o.id) ? "The best farmland"
                    : Planner.OCEAN.equals(o.id) ? "Water and the best marine life" : "The shortest way to a Terran planet";
            o.type = Terraform.typeName(s.plan.type);
            o.hazard = percent(c.upkeep.hazard);
            o.steps = count(p, s);
            o.price = Misc.getDGSCredits(fullPrice(market, s, true));
            o.time = c.steps ? PlanTime.duration(c.days) : "";
            o.planet = look(s.plan.type);
            icons(s.plan.conditions, o.icons);
        }

        private Planner.Status goalStatus(Survey.Plan p) {
            return Planner.status(market, Planner.afterRunning(market, p.structures()), false, Planner.budget(intel), true);
        }

        /** The goal's own steps as cards: the builds, and the Terraforming Control it needs. */
        private String count(Survey.Plan p, Planner.Status s) {
            return stepCount(PlanSteps.builds(p.structures(), ColoniesView::repeats).size() + (s.control == null ? 0 : 1));
        }

        /** A goal button's tooltip, worked out when it shows: the steps, the type and hazard after, the full price and the time to the goal. */
        private TooltipCreator goalTip(final String g) {
            return new BaseTooltipCreator() {
                @Override
                public float getTooltipWidth(Object param) {
                    return 360f;
                }

                @Override
                public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, Object param) {
                    if (Planner.CUSTOM.equals(g)) {
                        line(tooltip, "Choose the conditions the planet must have and must not have: DTI finds the plan with the fewest steps.", Misc.getTextColor(), 0f);
                        return;
                    }
                    Survey.Plan p = Planner.plan(found, g);
                    if (p == null || p.steps.isEmpty()) {
                        line(tooltip, noPlan(found, g, market, "colony"), Misc.getGrayColor(), 0f);
                        return;
                    }
                    Planner.Status s = goalStatus(p);
                    Planner.Cost c = Planner.cost(market, s);
                    tooltip.addPara("%s to " + Terraform.typeName(p.type) + ", hazard %s. Full price: %s.", 0f, Misc.getTextColor(), Misc.getHighlightColor(),
                            count(p, s), percent(c.upkeep.hazard), Misc.getDGSCredits(fullPrice(market, s, true)));
                    if (c.steps) line(tooltip, "Time to goal: " + PlanTime.duration(c.days) + (c.research ? ", after the research." : "."), Misc.getTextColor(), 3f);
                }
            };
        }

        // ---- the steps ----

        /** The credits set aside for the plan shown: a draft in place of the plan gets none. */
        private float own() {
            return intel.draft == null || plan == null || change ? intel.paid(id) : 0f;
        }

        private void steps() {
            v.searchAgain = intel.draft == null && plan != null && !Planner.CUSTOM.equals(plan);
            v.hint = hint();
            if (status == null) return;
            boolean waits = plan != null && intel.unstarted().contains(id), stops = plan != null && intel.paused().contains(id);
            // A change keeps the plan's state: its steps go in the queue as the plan's would.
            boolean atOnce = intel.draft != null && !change || waits;
            float own = own();
            if (status.control != null) control(atOnce, stops, own);
            List<int[]> builds = builds();
            Set<String> built = new HashSet<>();
            String type = market.getPlanetEntity().getTypeId();
            for (int[] b : builds) {
                PlanSteps.View first = status.steps.get(b[0]);
                DtiData.Project p = (DtiData.Project) first.step.row;
                Industry there = market.getIndustry(p.structure);
                boolean underWay = first.kind == PlanSteps.Kind.UNDER_WAY;
                // The first step of the build that cannot run there; a build under way does the steps it can.
                PlanSteps.View wrong = null;
                for (int i = b[0]; i <= b[1] && wrong == null && !underWay; i++) if (PlanSteps.issue(status.steps.get(i))) wrong = status.steps.get(i);
                boolean issue = wrong != null;
                // A structure in repeat mode does its next step in the same build.
                boolean sameBuild = !built.add(p.structure) && repeats(p.structure);
                boolean building = there != null && there.isBuilding() && !there.isUpgrading();
                Step s = new Step();
                s.id = p.structure;
                s.at = b[0];
                s.count = b[1] - b[0] + 1;
                s.name = name(p.structure);
                s.picture = picture(p.structure);
                List<Survey.Step> steps = new ArrayList<>();
                StringBuilder does = new StringBuilder();
                String before = type;
                for (int i = b[0]; i <= b[1]; i++) {
                    Survey.Step st = status.steps.get(i).step;
                    // It does nothing there.
                    if (i > b[0] && !st.fits) continue;
                    steps.add(st);
                    if (i > b[0]) does.append(", then ");
                    does.append(ProjectStructure.does((DtiData.Project) st.row)).append(st.type.equals(type) ? "" : ", to " + Terraform.typeName(st.type));
                    type = st.type;
                }
                Survey.Step tells = issue ? wrong.step : first.step;
                s.effect = tells.fits ? Planner.effect(before, steps) : Planner.reason(market, tells);
                float upTo = toPay(market, status, b[0]);
                // Paid: what was set aside for the plan covers this step and every one above it.
                boolean paidAhead = own > 0f && !underWay && upTo <= own;
                String price = Misc.getDGSCredits(sameBuild ? 0f : ProjectStructure.price(p, Global.getSettings().getIndustrySpec(p.structure)));
                s.price = underWay || paidAhead ? "Paid" : sameBuild ? "Same build" : price;
                // A structure still being built can go, with its price back; one whose project runs shuts down at Start or
                // Change plan. A repeat structure's later steps away from its tile run in its build.
                s.remove = there == null || building || !sameBuild || issue;
                s.running = underWay;
                s.bad = issue;
                if (issue && bad == 0) bad = v.ended + v.steps.size() + 1;
                state(s, issue ? wrong : first, there, v.steps.size(), atOnce, stops);
                s.pay = (intel.draft == null || plan == null) && !paidAhead && !underWay;
                if (s.pay) s.payTip = Ui.tip("Moves " + Misc.getDGSCredits(Math.max(0f, upTo - own))
                        + " from the terraforming fund to this plan: what it still has to pay up to this step. Its steps pay from it first.", Misc.getDGSCredits(Math.max(0f, upTo - own)));
                List<String> tip = new ArrayList<>();
                tip.add(s.name + ": " + does + ", " + (sameBuild ? "in the same build" : price) + ".");
                String full = full(issue ? wrong : first, there, atOnce, stops, issue ? s.effect : null);
                if (!full.isEmpty()) tip.add((paidAhead ? "Paid. " : "") + full);
                if (underWay && !s.remove) tip.add("To stop it, shut it down in the colony screen.");
                tip.add("Drag a step to move it.");
                s.tip = lines(tip);
                int news = intel.news().added();
                if (news >= b[0] && news <= b[1]) {
                    s.fresh = true;
                    if (intel.showAdded) v.show = v.steps.size();
                }
                v.steps.add(s);
            }
            int n = v.steps.size();
            v.title = v.ended == 0 ? stepCount(n) : n + " of " + stepCount(v.ended + n) + " left";
        }

        /**
         * The builds of the list, each a card. In a draft, the copies after a step under way that are not possible there
         * are a card of their own: the player can take them out and leave the build.
         */
        private List<int[]> builds() {
            List<int[]> out = new ArrayList<>();
            for (int[] b : PlanSteps.builds(list, ColoniesView::repeats)) {
                int wrong = b[0] + 1;
                while (wrong <= b[1] && !PlanSteps.issue(status.steps.get(wrong))) wrong++;
                if (intel.draft != null && status.steps.get(b[0]).kind == PlanSteps.Kind.UNDER_WAY && wrong <= b[1]) {
                    out.add(new int[]{b[0], wrong - 1});
                    out.add(new int[]{wrong, b[1]});
                } else out.add(b);
            }
            return out;
        }

        /** The Terraforming Control the plan buys first. */
        private void control(boolean atOnce, boolean stops, float own) {
            float price = market.instantiateIndustry(DtiData.CONTROL).getBuildCost();
            Step s = new Step();
            s.at = -1;
            s.id = DtiData.CONTROL;
            s.name = name(DtiData.CONTROL);
            s.picture = picture(DtiData.CONTROL);
            s.effect = "Every plan needs it first";
            boolean queue = market.getConstructionQueue().hasItem(DtiData.CONTROL);
            s.price = queue || own >= price ? "Paid" : Misc.getDGSCredits(price);
            s.running = queue;
            if (!status.control.isEmpty()) {
                s.state = status.controlMoney ? "Waits: fund" : "Not possible now";
                s.stateColor = Ui.ORANGE;
                s.waits = true;
            } else if (queue) s.state = "In the queue";
            else ready(s, atOnce, stops);
            s.tip = lines(Arrays.asList("The Terraforming Control runs the projects of a colony: a plan builds it first.",
                    status.control.isEmpty() ? queue ? "In the build queue." : ready(atOnce, stops) : sentence(status.control)));
            v.steps.add(s);
        }

        private static void ready(Step s, boolean atOnce, boolean stops) {
            s.state = atOnce ? "Can start at once" : stops ? "After Resume" : "Next";
            if (atOnce) s.stateColor = Ui.GREEN;
        }

        private static String ready(boolean atOnce, boolean stops) {
            return atOnce ? "Can start at once." : stops ? "Goes in the queue when you resume the plan." : "Goes in the queue.";
        }

        /** The short state of a card; before: the number of cards above it. */
        private void state(Step s, PlanSteps.View view, Industry there, int before, boolean atOnce, boolean stops) {
            if (view.kind == PlanSteps.Kind.UNDER_WAY) {
                int percent = progress(there);
                ProjectClock.State state = there instanceof ProjectStructure && ((ProjectStructure) there).running() ? ((ProjectStructure) there).state() : null;
                if (there == null) s.state = "In the queue";
                else if (percent < 0) s.state = "Built";
                else if (state == null || state == ProjectClock.State.RUNNING) {
                    s.state = (state == null ? "Building, " : "Running, ") + percent + "%";
                    s.stateColor = Ui.GREEN;
                } else {
                    s.state = stateName(state) + " at " + percent + "%";
                    s.stateColor = Ui.ORANGE;
                }
            } else if (view.kind == PlanSteps.Kind.READY) ready(s, atOnce, stops);
            else if (s.bad) {
                s.state = view.step.fits ? "Not possible now" : "Not possible here";
                s.stateColor = Ui.RED;
            } else if (view.money && !EARLIER_WAITS.equals(view.why)) {
                s.state = "Waits: fund";
                s.stateColor = Ui.ORANGE;
                s.waits = true;
            } else if (view.why.startsWith(PlanSteps.NEEDS_RESEARCH)) {
                s.state = "Needs research";
                s.stateColor = Ui.ORANGE;
            } else s.state = before > 0 && IN_ORDER.contains(view.why) ? "After step " + (v.ended + before) : PlanSteps.waitsFor(view.why, false);
        }

        /** The state in full, as a sentence; reason: why the step is not possible there, or null. */
        private String full(PlanSteps.View view, Industry there, boolean atOnce, boolean stops, String reason) {
            if (view.kind == PlanSteps.Kind.READY) return ready(atOnce, stops);
            if (view.kind == PlanSteps.Kind.UNDER_WAY) {
                if (there == null) return "In the build queue.";
                String why = there instanceof ProjectStructure ? ((ProjectStructure) there).reason() : "";
                return progress(there) < 0 ? "Built." : (there.isUpgrading() ? "The work is at " : "The build is at ") + progress(there) + "%." + (why.isEmpty() ? "" : " " + why);
            }
            return sentence(view.why) + (reason == null || !PlanSteps.MISPLACED.equals(view.why) ? "" : " " + sentence(reason) + " Move it or remove it.");
        }

        private static String sentence(String s) {
            return s.endsWith(".") ? s : s + ".";
        }

        /** The text while no step beyond the running structures is there, or null. */
        private String hint() {
            if (v.cards || !Planner.onlyRunning(market, list)) return null;
            if (intel.draft == null) return list.isEmpty() ? "This plan has no steps." : null;
            if (intel.chosen && Planner.CUSTOM.equals(goal)) {
                Survey.Result r = lastSearch();
                if (r != null && r.lowest == null) return noWay(r, goal);
                if (r != null && r.lowest.steps.isEmpty()) return "The planet already fits.";
            } else if (!change && !Planner.CUSTOM.equals(goal)) {
                Survey.Plan p = Planner.plan(found, goal);
                if (p == null || p.steps.isEmpty()) return noPlan(found, goal, market, "colony");
            }
            if (!list.isEmpty()) return change ? "No step after the running structures: Change plan keeps only them." : "No step after the running structures. Add a step or pick a goal.";
            return change ? "The changed plan has no steps: Change plan ends it." : "Click a structure on the right, or open the Conditions tab.";
        }

        /** The last search on the conditions chosen, from the cache; null before one. */
        private Survey.Result lastSearch() {
            return Planner.reach(market, intel.customHave(), intel.customWithout(), false);
        }

        // ---- the strip ----

        private void strip() {
            Strip s = v.strip = new Strip();
            if (intel.payShort != null) {
                warn(s, intel.payShort);
                return;
            }
            if (status == null) {
                s.text = v.cards ? "No plan yet. Pick a goal, a condition or a structure." : "The plan has no steps.";
                s.color = Ui.SOFT;
                return;
            }
            if (!paused && underWay(s)) return;
            if (bad > 0) {
                s.text = "Step " + bad + " is not possible at its place. Move it or remove it.";
                s.color = s.edge = Ui.RED;
                s.back = ColoniesPage.BAD_BG;
                return;
            }
            if (paused) {
                s.text = "Paused. No new step starts.";
                s.color = Ui.GOLD;
                s.edge = ColoniesPage.NEW_EDGE;
                s.back = ColoniesPage.NEW_BG;
                return;
            }
            boolean fresh = kept || intel.draft != null && !change;
            String why = PlanSteps.waits(status.steps, status.control);
            if (why != null) {
                boolean money = PlanSteps.waitsForMoney(status.steps, status.control, status.controlMoney);
                warn(s, (fresh ? "Not started: " : "Waits: ") + why);
                if (!money) s.button = null;
            } else if (fresh) {
                s.text = status.pays > 0f ? "Not started. The fund can pay step 1 now." : "Not started.";
                s.color = Ui.SOFT;
                if (status.pays > 0f) s.tip = Ui.tip("The fund pays " + Misc.getDGSCredits(status.pays) + " now, for the first structure.", Misc.getDGSCredits(status.pays));
            } else {
                s.text = "The next step goes in the build queue.";
                s.color = Ui.SOFT;
            }
        }

        /** An orange line with a button that adds money to the fund. */
        private void warn(Strip s, String text) {
            s.text = text;
            s.color = s.edge = Ui.ORANGE;
            s.back = ColoniesPage.WAIT_BG;
            float credits = Global.getSector().getPlayerFleet().getCargo().getCredits().get();
            String moves = Misc.getDGSCredits(Math.min(1000000f, credits));
            s.button = new Button("Add 1M", new Pick(FUND, "1000000"), credits < 1f ? Look.OFF : Look.MAIN,
                    credits < 1f ? Ui.tip("You have no credits to add.") : Ui.tip("Moves " + moves + " from your credits to the fund.", moves));
        }

        /** What is being built or runs now; false when nothing is. */
        private boolean underWay(Strip s) {
            Industry control = market.getIndustry(DtiData.CONTROL);
            List<String> ids = new ArrayList<>();
            if (control != null && control.isBuilding() && !control.isUpgrading()) ids.add(DtiData.CONTROL);
            for (PlanSteps.View p : status.steps) if (p.kind == PlanSteps.Kind.UNDER_WAY) ids.add(p.step.row.structure);
            if (ids.isEmpty()) {
                if (!"".equals(status.control) || !market.getConstructionQueue().hasItem(DtiData.CONTROL)) return false;
                ids.add(DtiData.CONTROL);
            }
            Industry there = market.getIndustry(ids.get(0));
            s.percent = progress(there);
            String more = ids.size() == 1 ? "" : ", and " + (ids.size() - 1) + " more";
            ProjectStructure p = there instanceof ProjectStructure ? (ProjectStructure) there : null;
            if (there == null) s.text = name(ids.get(0)) + " is in the build queue" + more;
            else if (p != null && p.running() && p.state() != ProjectClock.State.RUNNING) {
                s.text = name(ids.get(0)) + ": " + stateName(p.state()).toLowerCase() + more;
                s.color = Ui.ORANGE;
                s.tip = Ui.tip(p.reason().isEmpty() ? s.text + "." : p.reason());
            } else s.text = name(ids.get(0)) + (p != null && p.running() ? " runs" : s.percent < 0 ? " is built" : " is being built") + more;
            if (ids.size() > 1 && s.tip == null) {
                List<String> names = new ArrayList<>();
                for (String i : ids) names.add(name(i));
                s.tip = Ui.tip("At work: " + PlanSteps.names(names) + ".");
            }
            return true;
        }

        // ---- the bottom bar ----

        private void bar() {
            if (v.cards) return;
            Bar b = v.bar = new Bar();
            boolean bare = Planner.onlyRunning(market, list), draft = intel.draft != null;
            if (draft) {
                Survey.Result r = intel.chosen && Planner.CUSTOM.equals(goal) ? lastSearch() : null;
                b.message = change ? PlanSteps.changed(intel.steps(id), list) + ". Not applied yet."
                        : plan != null ? "New plan. It replaces " + Planner.goalName(plan) + "." : "New plan. Not started yet.";
                if (intel.history().canUndo()) b.buttons.add(new Button("Undo", new Pick(UNDO, id), Look.LIVE, Ui.tip("Takes back the last change.")));
                b.buttons.add(new Button(change ? "Keep the plan as it was" : plan != null ? "Keep the current plan" : "Clear", new Pick(KEEP, id), Look.LIVE,
                        Ui.tip(plan != null ? "Drops all the changes." : "Drops this new plan.")));
                // A condition click whose search found no plan, or found the planet as it is: no plan to change to.
                if (!bare || change && r == null) b.buttons.add(start(change ? "Change plan" : "Start plan"));
            } else if (kept) {
                b.message = "Not started yet.";
                b.buttons.add(new Button("Cancel plan", new Pick(CANCEL, id), Look.LIVE, null));
                b.buttons.add(start("Start plan"));
            } else if (paused) {
                b.buttons.add(new Button("Cancel plan", new Pick(CANCEL, id), Look.LIVE, null));
                b.buttons.add(new Button("Resume", new Pick(RESUME, id), Look.MAIN, Ui.tip("The plan and its running projects go on.")));
            } else {
                b.buttons.add(new Button("Pause", new Pick(PAUSE, id), Look.LIVE, Ui.tip("No new step starts, and the running projects of this plan pause.")));
                b.buttons.add(new Button("Cancel plan", new Pick(CANCEL, id), Look.LIVE, null));
            }
            if (bad > 0) b.message = "Step " + bad + " cannot run there.";
            b.bad = bad > 0;
            if (status != null) values(b);
        }

        /** Start plan or Change plan: off while a step is not possible where it is. What the fund pays now in its tooltip. */
        private Button start(String text) {
            if (bad > 0) return new Button(text, new Pick(START, id), Look.OFF, Ui.tip("Step " + bad + " is not possible at its place: move it or remove it."));
            String pays = Misc.getDGSCredits(status == null ? 0f : status.pays);
            return new Button(text, new Pick(START, id), Look.MAIN, status != null && status.pays > 0f ? Ui.tip("The fund pays " + pays + " now, for the first structure.", pays) : null);
        }

        private void values(Bar b) {
            float left = toPay(market, status, status.steps.size() - 1), own = own();
            String full = Misc.getDGSCredits(fullPrice(market, status)), rest = Misc.getDGSCredits(left), ahead = Misc.getDGSCredits(own);
            b.values.add(new Value("Full price", full, Ui.GOLD, true, Ui.tip("The price of all the steps shown.")));
            String first = first();
            b.values.add(new Value("Still to pay", rest, Ui.GOLD, false, Ui.tip("Full price: " + full + ". Still to pay: " + rest + (first == null ? "" : ", the first step " + first) + "."
                    + (own > 0f ? " Paid ahead: " + ahead + ", from the terraforming fund." : ""), full, rest)));
            if (own > 0f) b.values.add(new Value("Paid ahead", ahead, Ui.GOLD, false, Ui.tip("Pay up to here moved it from the terraforming fund to this plan.")));
            if (cost.days <= 0f) return;
            PlanTime.Upkeep u = cost.upkeep;
            float saved = cost.now - u.after;
            String upkeep = "Upkeep a month: now " + Misc.getDGSCredits(cost.now) + "; while the plan runs about " + Misc.getDGSCredits(u.middle) + ", at most "
                    + Misc.getDGSCredits(u.high) + "; after " + Misc.getDGSCredits(u.after)
                    + (saved >= 1f ? " (" + Misc.getDGSCredits(saved) + " less)" : saved <= -1f ? " (" + Misc.getDGSCredits(-saved) + " more)" : "") + "."
                    + (saved >= 1f && left > 0f ? " It pays back in " + PlanTime.duration(left / saved * PlanTime.MONTH) + "." : "") + " Farm income is not counted.";
            b.values.add(new Value("Upkeep", brief(cost.now) + ", most " + brief(u.high), Ui.WHITE, true, Ui.tip(upkeep)));
            if (cost.steps) b.values.add(new Value("Time left", PlanTime.duration(cost.days), Ui.WHITE, false,
                    Ui.tip("Time to goal: " + PlanTime.duration(cost.days) + (cost.research ? ", after the research." : ".") + " " + upkeep)));
        }

        /** The price of the first step still to pay, or null. */
        private String first() {
            Set<String> built = new HashSet<>();
            for (PlanSteps.View s : status.steps) {
                String structure = s.step.row.structure;
                boolean sameBuild = !built.add(structure) && repeats(structure);
                if (s.kind != PlanSteps.Kind.UNDER_WAY && !sameBuild) {
                    return Misc.getDGSCredits(ProjectStructure.price((DtiData.Project) s.step.row, Global.getSettings().getIndustrySpec(structure)));
                }
            }
            return null;
        }

        // ---- the right column ----

        private void fits(List<PlanFit> all) {
            int last = v.steps.isEmpty() ? 0 : v.ended + v.steps.size();
            for (PlanFit f : all) {
                Fit o = new Fit();
                o.id = f.structure;
                Industry i = market.instantiateIndustry(f.structure);
                o.name = i.getCurrentName();
                o.picture = i.getCurrentImage();
                o.effect = f.text;
                List<String> tip = new ArrayList<>();
                if (f.fits()) {
                    boolean sameBuild = repeats(f.structure) && list.contains(f.structure);
                    o.price = sameBuild ? "In the same build" : Misc.getDGSCredits(ProjectStructure.price((DtiData.Project) f.step.row, Global.getSettings().getIndustrySpec(f.structure)));
                    o.fresh = intel.news().fresh().contains(f.structure);
                    tip.add((last == 0 ? "On this planet now: " : "On this planet after the plan: ") + f.text + ".");
                    if (f.hazardChange() != 0) {
                        o.hazard = "Hazard " + percent(f.before) + " to " + percent(f.after);
                        o.hazardColor = f.hazardChange() < 0 ? Ui.GREEN : Ui.ORANGE;
                        tip.add(o.hazard + ".");
                    }
                    tip.add("Click: add it at the end. Drag: put it in its place.");
                    v.fits.add(o);
                } else {
                    tip.add("It does not fit " + (last == 0 ? "now" : "after step " + last) + ": " + f.text + ".");
                    v.not.add(o);
                }
                // Looked up when the tooltip shows: too much work for every structure on each drawing.
                List<String> now = new ArrayList<>(list);
                o.tip = structureTip(i, () -> {
                    List<String> lines = new ArrayList<>(tip);
                    if (!f.fits() && Planner.fitsEarlier(market, now, f.structure)) lines.add("Drag it to an earlier place where it fits.");
                    return lines;
                });
            }
            v.fitsTitle = (last == 0 ? "Fits here now" : "Fits after step " + last) + " (" + v.fits.size() + ")";
            v.notTitle = (last == 0 ? "Does not fit now" : "Does not fit after step " + last) + " (" + v.not.size() + ")";
        }

        /** The building's own tooltip, then the lines about this plan. */
        private static TooltipCreator structureTip(Industry i, final Supplier<List<String>> plan) {
            final TooltipCreator own = Ui.buildingTip(i);
            return new BaseTooltipCreator() {
                @Override
                public float getTooltipWidth(Object param) {
                    return own.getTooltipWidth(param);
                }

                @Override
                public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, Object param) {
                    own.createTooltip(tooltip, expanded, param);
                    float pad = 10f;
                    for (String l : plan.get()) {
                        line(tooltip, l, Misc.getHighlightColor(), pad);
                        pad = 3f;
                    }
                }
            };
        }

        /**
         * The conditions tab: a level of farmland, marine life and organics ({@link CustomGoal#click}), the planet's
         * conditions a structure the planner can use removes, and the conditions one adds from nothing. Before a click they
         * show what the plan shown reaches; a click searches the plan with the fewest steps for the choices at once.
         */
        private void conditions() {
            Set<String> now = Terraform.conditionIds(market), end = status == null ? now : status.plan.conditions;
            List<DtiData.Project> rows = customRows();
            Set<String> removable = CustomGoal.removable(rows, now, DtiData.ladder()::marker), addable = CustomGoal.addable(rows, now, DtiData.ladder()::marker);
            Set<String> have = intel.customHave(), without = intel.customWithout();
            if (intel.chosen) {
                // A choice whose icon no longer shows (the planet changed, or the structure was turned off) leaves the search.
                have.removeIf(c -> !CustomGoal.level(c) && !addable.contains(c) && !removable.contains(c));
                without.removeIf(c -> !CustomGoal.level(c) && !addable.contains(c) && !removable.contains(c));
            } else {
                have = new HashSet<>();
                without = new HashSet<>();
                CustomGoal.reached(now, end, removable, addable, have, without);
            }
            for (String family : CustomGoal.FAMILIES) {
                Family f = new Family();
                f.name = CustomGoal.FARMLAND.equals(family) ? "Farmland" : CustomGoal.MARINE.equals(family) ? "Marine life" : "Organics";
                f.now = "Now: none";
                boolean none = true;
                for (String l : CustomGoal.levels(family)) none &= !CustomGoal.has(l, end, have, without);
                for (String l : CustomGoal.levels(family)) {
                    boolean has = now.contains(l);
                    // "Rich Farmland": the family's name is over the levels.
                    String name = conditionName(l).split(" ")[0];
                    boolean on = CustomGoal.has(l, end, have, without);
                    Cond c = new Cond();
                    c.pick = new Pick(CUSTOM_LEVEL, family + ":" + l);
                    c.name = name;
                    c.sprite = sprite(l);
                    c.frame = on ? Frame.LIT : has ? Frame.NOW : Frame.NONE;
                    c.tip = stateTip(market, l, on ? has ? "The planet has it now. Click: the planet must have none." : "The plan makes it. Click: not this level."
                            : has ? "The planet has it now. Click: it stays." : "Click: the planet must have it.");
                    if (has) f.now = "Now: " + name.toLowerCase() + (none ? ", then none" : "");
                    f.levels.add(c);
                }
                v.families.add(f);
            }
            for (String c : removable) {
                boolean on = !CustomGoal.has(c, end, have, without);
                v.remove.add(toggle(CUSTOM_REMOVE, c, on, on ? "The plan removes it" : have.contains(c) ? "It must stay" : "It stays",
                        on ? "The plan removes it. Click: it stays." : "Click: the plan removes it."));
            }
            for (String c : addable) {
                boolean on = CustomGoal.has(c, end, have, without);
                v.add.add(toggle(CUSTOM_ADD, c, on, on ? "The plan adds it" : without.contains(c) ? "It must not come" : "Click to add it",
                        on ? "The plan adds it. Click: not added." : "Click: the plan adds it."));
            }
        }

        private Cond toggle(String kind, String condition, boolean on, String line, String state) {
            Cond c = new Cond();
            c.pick = new Pick(kind, condition);
            c.name = conditionName(condition);
            c.line = line;
            c.sprite = sprite(condition);
            c.frame = on ? Frame.LIT : Frame.NONE;
            c.tip = stateTip(market, condition, state);
            return c;
        }
    }

    /** A step that waits for one of the plan before it to pay. */
    private static final String EARLIER_WAITS = dti.logic.Budget.EARLIER;
    /** The reasons that end when the steps above end. */
    private static final Set<String> IN_ORDER = new HashSet<>(Arrays.asList(PlanSteps.SAME_STRUCTURE, PlanSteps.TYPE_WAITS, PlanSteps.STEPS_BEFORE, PlanSteps.ONE_AT_A_TIME,
            ProjectStructure.NEEDS_CONTROL, EARLIER_WAITS));
}
