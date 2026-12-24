package dti;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.comm.CommMessageAPI.MessageClickAction;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.api.impl.campaign.econ.impl.ConstructionQueue;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.impl.campaign.intel.MessageIntel;
import com.fs.starfarer.api.util.Misc;
import dti.industry.ProjectStructure;
import dti.logic.Area;
import dti.logic.Budget;
import dti.logic.Farmland;
import dti.logic.Light;
import dti.logic.Overview;
import dti.logic.PlanFit;
import dti.logic.PlanSteps;
import dti.logic.PlanTime;
import dti.logic.ProjectRow;
import dti.logic.Survey;
import dti.logic.TypeLadder;
import org.lwjgl.util.vector.Vector2f;

import java.util.*;

/**
 * The DTI Planner: a colony and its list of steps, one structure each, which a goal fills or the player builds. Each day
 * DTI plays the list from the planet as it is now and puts the first step that can start in the colony's build queue,
 * one structure at a time ({@link PlanSteps}), paid from the money set aside for it, then the terraforming fund. A step leaves the list when its project
 * ends. The plans and the structures the planner queued live in the DTI Projects entry.
 */
public final class Planner {
    private Planner() {}

    /** FOOD is the Farm world goal: its id from before the Aquaculture world goal, so a running plan keeps it. */
    public static final String HAZARD = "hazard", FOOD = "food", OCEAN = "ocean", TYPE = "type:", CUSTOM = "custom";

    /** A terraforming structure that only the planner puts in the queue while the build menu setting is off. */
    public static boolean planned(String structureId) {
        DtiData.Structure s = DtiData.structure(structureId);
        return s != null && s.area == Area.TERRAFORMING && DtiData.isProjectStructure(structureId);
    }

    /** The build menu shows this structure: the setting is on, or it is not a planned one. */
    public static boolean inMenu(String structureId) {
        return !planned(structureId) || DtiSettings.on("dti_buildMenuRows");
    }

    /** A planned structure the settings allow: a step of it can be played. */
    static boolean usable(DtiData.Structure s) {
        return planned(s.id) && !(s.noAotd && Unlocks.aotd()) && (s.setting.isEmpty() || DtiSettings.on(s.setting));
    }

    /**
     * A usable structure the player has unlocked (with AoTD: researched): the searches and the list of what to add offer only these.
     * A step of a list from before waits for the research.
     */
    static boolean available(DtiData.Structure s) {
        return usable(s) && Unlocks.unlocked(s.id);
    }

    /** A usable structure is still locked: research opens more ways. */
    static boolean locked() {
        for (DtiData.Structure s : DtiData.structures()) if (usable(s) && !Unlocks.unlocked(s.id)) return true;
        return false;
    }

    /**
     * The planned structures on the colony that are being built or whose project runs, in the colony's order, then the
     * ones in its build queue, in the queue's order: the planner's own and the ones the player queued in the build menu.
     */
    static List<String> running(MarketAPI market) {
        List<String> built = new ArrayList<>(), queue = new ArrayList<>();
        for (Industry i : market.getIndustries()) {
            if (planned(i.getId()) && (i.isBuilding() && !i.isUpgrading() || i instanceof ProjectStructure && ((ProjectStructure) i).running())) built.add(i.getId());
        }
        for (ConstructionQueue.ConstructionQueueItem item : market.getConstructionQueue().getItems()) if (planned(item.id)) queue.add(item.id);
        return PlanSteps.running(built, queue);
    }

    /** The row each running project plays, by its structure. */
    private static Map<String, DtiData.Project> runningRows(MarketAPI market) {
        Map<String, DtiData.Project> out = new HashMap<>();
        for (Industry i : market.getIndustries()) {
            if (i instanceof ProjectStructure && ((ProjectStructure) i).running()) out.put(i.getId(), ((ProjectStructure) i).project());
        }
        return out;
    }

    /** Puts the colony's running structures that the list lacks at its front ({@link PlanSteps#withRunning}). Returns the list. */
    static List<String> withRunning(MarketAPI market, List<String> list) {
        return PlanSteps.withRunning(running(market), list);
    }

    /** A search's steps, which start after the running structures ({@link #result}): the running ones, then the steps. */
    static List<String> afterRunning(MarketAPI market, List<String> steps) {
        List<String> out = running(market);
        out.addAll(steps);
        return out;
    }

    /** The list holds no step beyond the colony's running structures: each running one takes one entry. */
    static boolean onlyRunning(MarketAPI market, List<String> list) {
        return PlanSteps.onlyRunning(running(market), list);
    }

    /** The planet as the colony's running projects leave it: where a search starts. Null when none runs (a planet nobody owns too). */
    static Survey.Plan start(MarketAPI market) {
        List<String> run = market.isPlanetConditionMarketOnly() ? Collections.<String>emptyList() : running(market);
        return run.isEmpty() ? null : Survey.replay(market.getPlanetEntity().getTypeId(), Terraform.conditionIds(market), run, runningRows(market), world(market));
    }

    /** The planner queued this structure on this colony: the game may build it although the menu does not show it. */
    public static boolean queued(MarketAPI market, String structureId) {
        ProjectsIntel intel = ProjectsIntel.get();
        return intel != null && market != null && intel.hasQueued(market.getId(), structureId);
    }

    /** The build started: the item is out of the queue, so it is off the list too, and a structure that ends at once is not lost. */
    public static void started(MarketAPI market, String structureId) {
        ProjectsIntel intel = ProjectsIntel.get();
        if (intel != null && intel.hasQueued(market.getId(), structureId)) intel.queued(market.getId()).remove(structureId);
    }

    /**
     * A project of the structure ended, done or with nothing changed: the first step of that structure leaves the colony's list.
     * goesOn: a repeat structure starts its next step now. It counts as ended only when the build ends; with no entry left
     * for the step that runs, {@link #withRunning} gives it one.
     */
    public static void stepEnded(MarketAPI market, String structureId, boolean goesOn) {
        ProjectsIntel intel = ProjectsIntel.get();
        if (intel == null || !intel.plans().containsKey(market.getId())) return;
        List<String> steps = intel.steps(market.getId());
        int at = steps.indexOf(structureId);
        if (at < 0) return;
        steps.remove(at);
        // The card of the build has not ended: the build goes on, or its next steps are still on the list.
        if (goesOn || at < steps.size() && steps.get(at).equals(structureId) && ColoniesView.repeats(structureId)) return;
        intel.stepDone(market.getId());
    }

    /** The cards of the colony's plan: the ended ones, then those that Your colonies shows ({@link #cards(ProjectsIntel, String, int)}). */
    static int cards(ProjectsIntel intel, String marketId) {
        MarketAPI market = Global.getSector().getEconomy().getMarket(marketId);
        if (market != null) withRunning(market, intel.steps(marketId));
        return cards(intel, marketId, intel.steps(marketId).size());
    }

    /**
     * The same up to the first count steps of the list, so the number of the card with the last of these: the ended ones,
     * the Terraforming Control the plan builds first, then one for each build.
     */
    static int cards(ProjectsIntel intel, String marketId, int count) {
        MarketAPI market = Global.getSector().getEconomy().getMarket(marketId);
        List<String> list = intel.steps(marketId);
        return intel.done(marketId) + (market != null && needsControl(market, list, false) ? 1 : 0) + PlanSteps.builds(list.subList(0, count), ColoniesView::repeats).size();
    }

    /**
     * The structure left the colony before its project ended, or the Terraforming Control left. A structure shut down
     * while its project ran: its steps leave the plan, a repeat structure's later ones too, so it is never bought again
     * by itself; the plan goes on.
     * A cancelled build, or the Control: a plan with it pauses, so it is never bought again by itself. With terraforming
     * off it pauses, or ends with its last step, with no message: the planner is hidden then.
     * A plan DTI made of the running structures that the player has not touched follows the colony screen: the
     * structure's steps leave it, with no pause and no message; with none left, it ends.
     */
    public static void removed(MarketAPI market, String structureId, String name, boolean projectRan) {
        ProjectsIntel intel = ProjectsIntel.get();
        String id = market.getId();
        boolean control = DtiData.CONTROL.equals(structureId);
        if (intel == null || !market.isPlayerOwned() || !intel.plans().containsKey(id) || !control && !intel.steps(id).contains(structureId)) return;
        if (intel.untouched(id)) {
            if (control) return;
            intel.steps(id).removeIf(structureId::equals);
            if (intel.steps(id).isEmpty()) intel.endPlan(id);
            return;
        }
        if (projectRan && !control) {
            intel.steps(id).removeIf(structureId::equals);
            // Its last step: the plan ends here, not as done the next day.
            if (intel.steps(id).isEmpty()) {
                intel.endPlan(id);
                if (DtiSettings.on(Area.TERRAFORMING.setting)) Terraform.message(market, "Plan ended", name + " was shut down, so the plan has no step left.");
            }
            return;
        }
        if (intel.paused().contains(id) || intel.unstarted().contains(id)) return;
        if (!DtiSettings.on(Area.TERRAFORMING.setting)) {
            intel.paused().add(id);
            return;
        }
        pause(intel, market, name + " was shut down, so the plan stopped. "
                + (control ? "Resume the plan in DTI Projects to build it again." : "Remove the step or resume the plan in DTI Projects."));
    }

    /** The colony's plan pauses with a message whose click opens the plan in DTI Projects. */
    static void pause(ProjectsIntel intel, MarketAPI market, String why) {
        intel.paused().add(market.getId());
        intel.show(market.getId());
        Terraform.message(market, MessageClickAction.INTEL_TAB, intel, "Plan paused", "Goal: " + goalName(intel.plans().get(market.getId())), why);
    }

    /**
     * The colony's plan ends when it has no step left, with a message, but not a quiet plan ({@link ProjectsIntel#untouched})
     * or one kept before its start. So a finished plan never waits for the next day, and what the player adds then is a new
     * plan. False when the plan goes on. With terraforming off, no plan ends.
     */
    public static boolean endIfDone(MarketAPI market) {
        ProjectsIntel intel = ProjectsIntel.get();
        String id = market.getId();
        if (intel == null || !DtiSettings.on(Area.TERRAFORMING.setting) || !intel.plans().containsKey(id)) return false;
        List<String> list = withRunning(market, intel.steps(id));
        clean(list);
        if (!list.isEmpty()) return false;
        String goal = intel.plans().get(id);
        boolean quiet = intel.untouched(id) || intel.unstarted().contains(id);
        intel.endPlan(id);
        if (!quiet) Terraform.message(market, "Plan done", "Goal: " + goalName(goal));
        return true;
    }

    /** A save can hold a started plan whose last step ended before the save: it ends as the save loads, with no message. */
    static void endFinished(ProjectsIntel intel) {
        for (String id : new ArrayList<>(intel.plans().keySet())) {
            MarketAPI market = Global.getSector().getEconomy().getMarket(id);
            if (intel.steps(id).isEmpty() && (market == null || running(market).isEmpty())) intel.endPlan(id);
        }
    }

    /** Takes out the steps the game data has no project for (a later version removed the structure). */
    static void clean(List<String> list) {
        list.removeIf(st -> DtiData.projectsOf(st).isEmpty());
    }

    /**
     * A colony with no plan whose planned structures run, are being built or wait in the build queue ({@link #running})
     * gets a Custom plan of them, as if the player had started it: last in the plan order, with nothing to pay and no
     * message. So the planner and the colony screen show the same work, an old save too. Until the player touches it, it
     * follows the colony screen quietly ({@link ProjectsIntel#untouched}).
     * A planned structure in a build queue that the planner did not queue goes on the planner's list: on a colony with a
     * plan, so Cancel and Change plan take it out of the queue as they do the planner's own; else when the build menu
     * does not show it (a save from before 0.5.0, or the setting on, then off), as the game aborts it when its turn comes.
     * Such a structure goes in the colony's draft too, also when the player removed it from the draft before
     * ({@link ProjectsIntel#queuedByHand}).
     */
    static void adopt(ProjectsIntel intel) {
        for (MarketAPI m : Misc.getPlayerMarkets(false)) {
            String id = m.getId();
            if (!intel.plans().containsKey(id) && m.getPlanetEntity() != null) {
                List<String> run = running(m);
                if (!run.isEmpty()) {
                    intel.plans().put(id, CUSTOM);
                    intel.steps(id).clear();
                    intel.steps(id).addAll(run);
                    intel.adopted(id);
                }
            }
            for (ConstructionQueue.ConstructionQueueItem item : m.getConstructionQueue().getItems()) {
                if (planned(item.id) && (!inMenu(item.id) || intel.plans().containsKey(id)) && intel.queued(id).add(item.id)) intel.queuedByHand(id, item.id);
            }
        }
    }

    /** The player paused the colony's plan, and the structure is a planned one: its running project pauses too. */
    public static boolean projectPaused(MarketAPI market, String structureId) {
        ProjectsIntel intel = ProjectsIntel.get();
        return intel != null && market != null && market.isPlayerOwned() && planned(structureId) && intel.heldByPlayer(market.getId());
    }

    /** The colony's plan paused or went on: its running projects take the new state now, not the next day. */
    static void recheck(MarketAPI market) {
        for (Industry i : market.getIndustries()) if (i instanceof ProjectStructure) ((ProjectStructure) i).recheck();
    }

    /**
     * The project runs: it shuts down as in the colony screen, with the game's shutdown refund. Its removal
     * ({@link ProjectStructure#notifyBeingRemoved}) gives the unrest and the fallout. No message: only the player's own
     * clicks call it.
     */
    static void shutDown(MarketAPI market, String structureId) {
        Industry i = market.getIndustry(structureId);
        if (i instanceof ProjectStructure && ((ProjectStructure) i).running()) takeOff(market, i);
    }

    /**
     * The structure leaves the colony as the colony screen removes it, and the game's shutdown refund goes to the
     * credits. The remote mode sends a core or item in it to the storage, as the colony screen does from afar.
     */
    private static void takeOff(MarketAPI market, Industry i) {
        int refund = Misc.computeShutdownRefund(market, i);
        market.removeIndustry(i.getId(), MarketAPI.MarketInteractionMode.REMOTE, false);
        Global.getSector().getPlayerFleet().getCargo().getCredits().add(refund);
    }

    public static String goalName(String goal) {
        if (HAZARD.equals(goal)) return "Lowest hazard";
        if (FOOD.equals(goal)) return "Farm world";
        if (OCEAN.equals(goal)) return "Aquaculture world";
        if (CUSTOM.equals(goal)) return "Custom";
        return goal.startsWith(TYPE) ? Terraform.typeName(goal.substring(TYPE.length())) : goal;
    }

    /** The plan of the search for this goal, or null when the search reaches none. */
    public static Survey.Plan plan(Survey.Result r, String goal) {
        if (HAZARD.equals(goal)) return r.lowest;
        if (FOOD.equals(goal)) return r.farm;
        if (OCEAN.equals(goal)) return r.ocean;
        return goal.startsWith(TYPE) ? r.byType.get(goal.substring(TYPE.length())) : null;
    }

    /**
     * The planet has the goal: nothing lowers the hazard, the type is there, or no step adds farmland to a planet that
     * has some ({@link Survey#farm}), or marine life to a water world ({@link Survey#ocean}).
     */
    static boolean reached(Survey.Result r, String goal, MarketAPI market) {
        if (HAZARD.equals(goal)) return r.lowest.steps.isEmpty();
        // The planet as the running projects leave it, where the search started.
        Survey.Plan at = start(market);
        Set<String> conditions = at == null ? Terraform.conditionIds(market) : at.conditions;
        if (FOOD.equals(goal)) return r.farm == null && Survey.farm(conditions) > 0;
        if (OCEAN.equals(goal)) return r.ocean == null && Survey.ocean(conditions) > 0;
        return goal.equals(TYPE + (at == null ? market.getPlanetEntity().getTypeId() : at.type));
    }

    // ---- the search on a planet ----

    /**
     * The results by the search's input, for the colonies and the known planets alike, and the Custom searches by the
     * input and the chosen conditions. Static, so never in the save; emptied on game load and when a DTI setting changes.
     * The structures the player has unlocked are part of the input: new research gives new results.
     */
    private static final Survey.Cache RESULTS = new Survey.Cache();

    static void forget() {
        RESULTS.clear();
    }

    /** Every goal for this planet: a colony, or a planet nobody owns. A planet with the same input as one before searches no more. */
    public static Survey.Result explore(MarketAPI market) {
        return result(market, true, null, null);
    }

    /** The result in the cache, or null: no search. */
    static Survey.Result cached(MarketAPI market) {
        return result(market, false, null, null);
    }

    /**
     * The fewest steps to a planet with every condition of have and none of without ({@link Survey#reach}), cached by the
     * input and the conditions; with search false only from the cache, else null.
     */
    static Survey.Result reach(MarketAPI market, Set<String> have, Set<String> without, boolean search) {
        return result(market, search, have, without);
    }

    /**
     * With have null: every goal ({@link Survey#explore}); else the way to the conditions ({@link Survey#reach}). The
     * search starts from the planet as the colony's running projects leave it ({@link #running}): a plan goes after them.
     */
    private static Survey.Result result(MarketAPI market, boolean search, Set<String> have, Set<String> without) {
        PlanetAPI planet = market.getPlanetEntity();
        if (planet == null) return null;
        Survey.Plan at = start(market);
        String type = at == null ? planet.getTypeId() : at.type;
        Set<String> conditions = at == null ? Terraform.conditionIds(market) : at.conditions, suppressed = suppressed(market);
        boolean realStar = ProjectStructure.realStar(planet.getStarSystem());
        StringBuilder open = new StringBuilder();
        for (DtiData.Structure s : DtiData.structures()) if (available(s)) open.append(s.id).append(',');
        String key = Survey.input(type, conditions, suppressed, realStar) + open;
        if (have != null) key += "have" + new TreeSet<>(have) + "without" + new TreeSet<>(without);
        Survey.Result r = RESULTS.get(key);
        if (r == null && search) {
            World w = new World(realStar, suppressed, true);
            r = have == null ? Survey.explore(type, conditions, w) : Survey.reach(type, conditions, have, without, w);
            RESULTS.put(key, r);
        }
        return r;
    }

    private static Set<String> suppressed(MarketAPI market) {
        return market.isPlanetConditionMarketOnly() ? Collections.<String>emptySet() : Terraform.suppressed(market);
    }

    /** The world a colony's list plays in: every usable structure, so a step of a list from before keeps its place. */
    private static World world(MarketAPI market) {
        return new World(ProjectStructure.realStar(market.getPlanetEntity().getStarSystem()), suppressed(market), false);
    }

    /**
     * The planets of the future steps: a Terraforming Control assumed, the settings and the star rule as now. A search
     * offers only the structures the player has unlocked; a list plays every usable one, and a step that needs a tech the
     * player has not researched waits with that reason.
     */
    static final class World implements Survey.World {
        private final boolean realStar;
        private final Set<String> suppressed;
        private final TypeLadder.Env env = Terraform.ladderEnv();
        private final Map<String, List<DtiData.Project>> rows = new LinkedHashMap<>();
        private final Map<String, Float> hazards = new HashMap<>();
        private final Map<String, Boolean> habitable = new HashMap<>();
        private final Set<String> habitableBlockers = Terraform.habitableBlockers();

        /** search: only the structures the player has unlocked. */
        World(boolean realStar, Set<String> suppressed, boolean search) {
            this.realStar = realStar;
            this.suppressed = suppressed;
            if (!DtiSettings.on(Area.TERRAFORMING.setting)) return;
            for (DtiData.Structure s : DtiData.structures()) {
                if (search ? available(s) : usable(s)) rows.put(s.id, DtiData.projectsOf(s.id));
            }
        }

        @Override
        public List<? extends ProjectRow> offered(String type, Set<String> conditions) {
            TypeLadder.TypeRow t = DtiData.ladder().row(type, env);
            List<ProjectRow> out = new ArrayList<>();
            for (List<DtiData.Project> own : rows.values()) {
                DtiData.Project p = ProjectRow.first(own, conditions, suppressed, t == null ? null : t.archetype, t == null ? Farmland.NONE : t.farmlandBest);
                if (p != null && Light.offers(p.star, realStar)) out.add(p);
            }
            return out;
        }

        @Override
        public TypeLadder ladder() {
            return DtiData.ladder();
        }

        @Override
        public TypeLadder.Env env() {
            return env;
        }

        @Override
        public boolean habitable(String type) {
            Boolean h = habitable.get(type);
            if (h == null) habitable.put(type, h = Terraform.habitableType(type));
            return h;
        }

        @Override
        public Set<String> habitableBlockers() {
            return habitableBlockers;
        }

        @Override
        public float hazard(String condition) {
            Float h = hazards.get(condition);
            if (h == null) hazards.put(condition, h = Terraform.hazard(condition));
            return h;
        }

        @Override
        public Farmland farmlandBest(String type) {
            TypeLadder.TypeRow t = DtiData.ladder().row(type, env);
            return t == null ? Farmland.NONE : t.farmlandBest;
        }

        @Override
        public Set<String> suppressed() {
            return suppressed;
        }

        @Override
        public List<? extends ProjectRow> rows(String structure) {
            List<DtiData.Project> own = rows.get(structure);
            return own != null ? own : DtiData.projectsOf(structure);
        }
    }

    // ---- a colony's plan ----

    /** What the planner shows and does for a colony: the steps, or why the plan cannot go on. */
    public static final class Status {
        public final Survey.Plan plan;
        public final List<PlanSteps.View> steps;
        /** The Terraforming Control is missing: why it is not queued yet, "" when it goes in the queue, or null when it is there or the plan needs none. */
        public final String control;
        /** The Terraforming Control waits only for money. */
        public final boolean controlMoney;
        /** What the plan takes from the budget now: the step that can start, or the Terraforming Control. */
        public final float pays;

        Status(Survey.Plan plan, List<PlanSteps.View> steps, String control, boolean controlMoney, float pays) {
            this.plan = plan;
            this.steps = steps;
            this.control = control;
            this.controlMoney = controlMoney;
            this.pays = pays;
        }
    }

    /**
     * The colony's list of steps played from the planet as it is now ({@link Survey#replay}); with apply, the
     * Terraforming Control when the colony has none, else the first step that can start, goes in the queue and is paid
     * ({@link #queue}): one structure at a time. What can start takes its price from the budget, with apply or not. What
     * went in the queue gets one message. The untouched plan DTI made of only the running structures needs no Control
     * ({@link PlanSteps#needsNoControl}): it buys none and waits for no money.
     */
    public static Status status(MarketAPI market, List<String> list, boolean apply, Budget budget) {
        return status(market, list, apply, budget, false);
    }

    /**
     * As above; draft: the list is a draft or a new plan, which Start or Change plan makes a plan the player touched, so
     * it is never the untouched plan and needs the Terraforming Control.
     */
    public static Status status(MarketAPI market, List<String> list, boolean apply, Budget budget, boolean draft) {
        float before = budget.left();
        Colony colony = new Colony(market, list);
        String type = market.getPlanetEntity().getTypeId();
        Survey.Plan plan = Survey.replay(type, Terraform.conditionIds(market), list, runningRows(market), world(market));
        String control = null;
        boolean controlMoney = false, first = needsControl(market, list, draft);
        if (first && !market.getConstructionQueue().hasItem(DtiData.CONTROL)) {
            control = controlBlock(market);
            if (control == null) {
                control = budget.take(price(market, DtiData.CONTROL));
                controlMoney = control != null;
            }
            if (control == null && apply) colony.paid += queue(market, DtiData.CONTROL, colony.names);
        }
        if (first && control == null) control = "";
        List<PlanSteps.View> steps = PlanSteps.walk(type, plan, colony, apply, budget);
        if (!colony.names.isEmpty()) note(market, "DTI Planner", PlanSteps.names(colony.names) + " queued", Misc.getDGSCredits(colony.paid) + " paid from the terraforming fund");
        return new Status(plan, steps, control, controlMoney, before - budget.left());
    }

    /** The colony has no Terraforming Control, and the list builds one first ({@link PlanSteps#needsNoControl}); draft: as for {@link #status}. */
    private static boolean needsControl(MarketAPI market, List<String> list, boolean draft) {
        ProjectsIntel intel = ProjectsIntel.get();
        return market.getIndustry(DtiData.CONTROL) == null && !PlanSteps.needsNoControl(!draft && intel != null && intel.untouched(market.getId()), running(market), list);
    }

    /**
     * The budget for the colony's plan: the terraforming fund, less what the plans above it in the plan order can pay
     * now. A draft for a plan pays at that plan's place; a colony with no plan pays after every plan.
     */
    static Budget budget(ProjectsIntel intel, String marketId) {
        return budget(intel, marketId, false);
    }

    /** replacing: for a draft that replaces the colony's plan, whose money Start moves back to the fund. */
    static Budget budget(ProjectsIntel intel, String marketId, boolean replacing) {
        Budget b = new Budget(intel.fund() + (replacing ? intel.paid(marketId) : 0), Misc::getDGSCredits);
        for (String id : intel.plans().keySet()) {
            if (id.equals(marketId)) break;
            MarketAPI m = Global.getSector().getEconomy().getMarket(id);
            if (intel.paused().contains(id) || intel.unstarted().contains(id) || m == null || !m.isPlayerOwned() || m.getPlanetEntity() == null) continue;
            b.plan(m.getName(), intel.paid(id));
            status(m, withRunning(m, intel.steps(id)), false, b);
        }
        MarketAPI own = Global.getSector().getEconomy().getMarket(marketId);
        b.plan(own == null ? "" : own.getName(), replacing ? 0 : intel.paid(marketId));
        return b;
    }

    /** The colony's upkeep a month now, while the plan runs and after it, and the days to its end ({@link PlanTime}). */
    public static final class Cost {
        public final float now, days;
        public final PlanTime.Upkeep upkeep;
        /** The plan has a step that counts for the time; a step of it waits for research. */
        public final boolean steps, research;

        Cost(float now, float days, PlanTime.Upkeep upkeep, boolean steps, boolean research) {
            this.now = now;
            this.days = days;
            this.upkeep = upkeep;
            this.steps = steps;
            this.research = research;
        }
    }

    /**
     * The plan's time and upkeep from its steps as {@link #status} shows them. A step that is not possible at its place
     * counts for nothing. The hazard: the colony's now, then each step's end changes it by its conditions' hazard, less
     * what a running project already took away; the suppressed conditions add none. Every upkeep scales with the hazard
     * multiplier, as vanilla's market upkeep multiplier does. A step that waits for anything but money, the Terraforming
     * Control or the structure being built waits for every step before it.
     */
    public static Cost cost(MarketAPI market, Status s) {
        float min = Global.getSettings().getFloat("minUpkeepMult");
        float multNow = PlanTime.mult(market.getHazardValue(), min);
        // The market's upkeep multiplier without its hazard part.
        float marketMult = market.getUpkeepMult().getModifiedValue() / multNow;
        Set<String> suppressed = new HashSet<>();
        for (MarketConditionAPI c : market.getConditions()) if (market.isConditionSuppressed(c.getId())) suppressed.add(c.getId());
        List<String> queue = new ArrayList<>();
        for (ConstructionQueue.ConstructionQueueItem q : market.getConstructionQueue().getItems()) queue.add(q.id);
        List<PlanTime.Item> items = new ArrayList<>();
        Set<String> modeled = new HashSet<>();
        Industry control = market.getIndustry(DtiData.CONTROL);
        // A missing Control counts only when the plan needs one ({@link Status#control}).
        if (control != null ? control.isBuilding() : s.control != null) {
            modeled.add(DtiData.CONTROL);
            items.add(new PlanTime.Item(DtiData.CONTROL, buildLeft(control, DtiData.CONTROL), 0f, false, true, upkeepAtOne(market, DtiData.CONTROL, marketMult), 0f,
                    place(control, queue, DtiData.CONTROL)));
        }
        Set<String> before = Terraform.conditionIds(market);
        String type = market.getPlanetEntity().getTypeId();
        boolean steps = false, research = false;
        for (PlanSteps.View v : s.steps) {
            Survey.Step st = v.step;
            if (!st.fits) continue;
            steps = true;
            String id = st.row.structure;
            DtiData.Project p = (DtiData.Project) st.row;
            DtiData.Structure ds = DtiData.structure(id);
            boolean first = modeled.add(id), sameBuild = !first && ds != null && ds.repeat;
            Industry built = first ? market.getIndustry(id) : null;
            float build = buildLeft(built, id), work = ProjectStructure.totalDays(p);
            float hazard = PlanTime.hazard(st.conditions, suppressed, Terraform::hazard) - PlanTime.hazard(before, suppressed, Terraform::hazard);
            // A structure in repeat mode does its next step in the same build; a running project counts what is left.
            if (sameBuild) build = 0f;
            else if (built instanceof ProjectStructure && ((ProjectStructure) built).running()) {
                ProjectStructure ps = (ProjectStructure) built;
                build = 0f;
                work = Math.max(0f, ps.totalDays() - ps.progress());
                hazard += ps.hazardCut();
            }
            String why = v.kind == PlanSteps.Kind.WAITING && !v.money ? v.why : null;
            boolean blocked = why != null && !PlanSteps.SAME_STRUCTURE.equals(why) && !ProjectStructure.NEEDS_CONTROL.equals(why) && !PlanSteps.ONE_AT_A_TIME.equals(why);
            if (blocked && (why.startsWith(PlanSteps.NEEDS_RESEARCH) || ProjectStructure.LOCKED.equals(why))) research = true;
            // A later step of a structure already waits for that structure's step before it.
            DtiData.Project offered = first ? DtiData.target(id, market) : p;
            boolean waits = !sameBuild && v.kind != PlanSteps.Kind.UNDER_WAY && (blocked || !st.type.equals(type) || offered == null || !offered.id.equals(p.id));
            items.add(new PlanTime.Item(id, build, work, waits, false, upkeepAtOne(market, id, marketMult), hazard, first ? place(built, queue, id) : PlanTime.NEW));
            before = st.conditions;
            type = st.type;
        }
        float others = 0f, now = 0f;
        for (Industry i : market.getIndustries()) {
            now += i.getUpkeep().getModifiedInt();
            if (!modeled.contains(i.getId())) others += i.getUpkeep().getModifiedValue() / multNow;
        }
        float days = PlanTime.schedule(items);
        return new Cost(now, days, PlanTime.upkeep(items, others, market.getHazardValue(), min), steps, research);
    }

    // ---- what fits at the end of a plan ----

    private static final PlanFit.Names NAMES = new PlanFit.Names() {
        @Override
        public String condition(String id) {
            return Terraform.conditionName(id);
        }

        @Override
        public String type(String id) {
            return Terraform.typeName(id);
        }
    };

    /**
     * Every structure to add, tried at the end of the list ({@link PlanFit#list}). s: the list's status, which
     * played it already, or null for an empty list. hazard: the hazard the page shows after the plan
     * ({@code cost(market, s).upkeep.hazard}, or the colony's own with no step); a step's change counts from it.
     */
    static List<PlanFit> fits(MarketAPI market, Status s, float hazard) {
        World world = world(market);
        Map<String, DtiData.Project> running = runningRows(market);
        Survey.Plan end = s != null ? s.plan
                : Survey.replay(market.getPlanetEntity().getTypeId(), Terraform.conditionIds(market), Collections.<String>emptyList(), running, world);
        List<String> offered = new ArrayList<>();
        for (DtiData.Structure st : DtiData.structures()) if (available(st)) offered.add(st.id);
        // As the plan's own hazard (cost): what any building suppresses adds none.
        Set<String> noHazard = new HashSet<>();
        for (MarketConditionAPI c : market.getConditions()) if (market.isConditionSuppressed(c.getId())) noHazard.add(c.getId());
        return PlanFit.list(end, offered, running, world, NAMES, hazard, noHazard);
    }

    /** The structure fits at an earlier place of the colony's list ({@link PlanFit#earlier}). */
    static boolean fitsEarlier(MarketAPI market, List<String> list, String structure) {
        return PlanFit.earlier(market.getPlanetEntity().getTypeId(), Terraform.conditionIds(market), list, runningRows(market), structure, world(market));
    }

    /** What the steps of one build do to a planet of this type, for their card ({@link PlanFit#effect}). */
    static String effect(String type, List<Survey.Step> steps) {
        return PlanFit.effect(type, steps, DtiData.ladder(), NAMES);
    }

    /** Why a step whose {@link Survey.Step#fits} is false is not possible at its place ({@link PlanFit#reason}). */
    static String reason(MarketAPI market, Survey.Step st) {
        return PlanFit.reason(st.type, st.conditions, st.row.structure, world(market), NAMES);
    }

    /** The build days left: all of them before the build starts (industries.csv), none once its project runs. */
    private static float buildLeft(Industry built, String structureId) {
        float days = Global.getSettings().getIndustrySpec(structureId).getBuildTime();
        if (built instanceof ProjectStructure && ((ProjectStructure) built).running()) return 0f;
        return built != null && built.isBuilding() ? days * (1f - built.getBuildOrUpgradeProgress()) : days;
    }

    /** Its place in the build queue now ({@link PlanTime.Item#queued}): 0 while it builds, then its place in the queue. */
    private static int place(Industry built, List<String> queue, String structureId) {
        if (built != null) return built.isBuilding() ? 0 : PlanTime.NEW;
        int i = queue.indexOf(structureId);
        return i < 0 ? PlanTime.NEW : 1 + i;
    }

    /** A structure's upkeep a month on this colony at a hazard multiplier of 1: vanilla's base upkeep, the market's other multipliers, DTI's cuts. */
    private static float upkeepAtOne(MarketAPI market, String structureId, float marketMult) {
        float spec = Global.getSettings().getIndustrySpec(structureId).getUpkeep();
        return PlanTime.baseUpkeep(spec, market.getSize()) * marketMult * ProjectStructure.upkeepCut(market, structureId);
    }

    /** The status of every plan that is not paused or kept before its start, with one budget in the order the plans pay: no search. */
    static Map<String, Status> statuses(ProjectsIntel intel) {
        Map<String, Status> out = new HashMap<>();
        Budget b = budget(intel);
        for (String id : intel.plans().keySet()) {
            MarketAPI m = Global.getSector().getEconomy().getMarket(id);
            if (intel.paused().contains(id) || intel.unstarted().contains(id) || m == null || !m.isPlayerOwned() || m.getPlanetEntity() == null) continue;
            b.plan(m.getName(), intel.paid(id));
            out.put(id, status(m, withRunning(m, intel.steps(id)), false, b));
        }
        return out;
    }

    /** The terraforming fund, before any plan takes. */
    static Budget budget(ProjectsIntel intel) {
        return new Budget(intel.fund(), Misc::getDGSCredits);
    }

    /**
     * The planner queued the structure and it has not started: it leaves the queue and its price comes back, as vanilla
     * refunds a build that has not started. No message: only the player's own clicks call it.
     */
    static void dequeue(ProjectsIntel intel, MarketAPI market, String structureId) {
        ConstructionQueue q = market.getConstructionQueue();
        if (!intel.queued(market.getId()).remove(structureId) || !q.hasItem(structureId)) return;
        int cost = q.getItem(structureId).cost;
        q.removeItem(structureId);
        Global.getSector().getPlayerFleet().getCargo().getCredits().add(cost);
    }

    /**
     * The structure is being built: the build stops and its price comes back in full ({@link #takeOff}). No message:
     * only the player's own clicks call it.
     */
    static void abort(MarketAPI market, String structureId) {
        Industry i = market.getIndustry(structureId);
        if (i != null && i.isBuilding() && !i.isUpgrading()) takeOff(market, i);
    }

    private static String controlBlock(MarketAPI market) {
        Industry control = market.instantiateIndustry(DtiData.CONTROL);
        return control.isAvailableToBuild() ? null : "The Terraforming Control cannot be built here now";
    }

    /** The real colony for {@link PlanSteps#walk}. */
    private static final class Colony implements PlanSteps.Colony {
        private final MarketAPI market;
        /** The plan's structures. */
        private final List<String> list;
        /** What it queued and paid in this walk, for one message. */
        final List<String> names = new ArrayList<>();
        int paid;

        Colony(MarketAPI market, List<String> list) {
            this.market = market;
            this.list = list;
        }

        /**
         * A step's structure always waits while the colony has no Terraforming Control ({@link ProjectStructure#queueBlock}),
         * so the Control counts here only once it is being built.
         */
        @Override
        public boolean busy() {
            if (building(DtiData.CONTROL)) return true;
            for (String structure : list) if (building(structure)) return true;
            return false;
        }

        /**
         * In the build queue or being built; a built structure whose project runs is not. A running project is
         * isBuilding() and isUpgrading() both ({@link ProjectStructure}), so the test is vanilla's own for a build
         * ({@code Misc.getCurrentlyBeingConstructed}).
         */
        private boolean building(String structure) {
            Industry i = market.getIndustry(structure);
            return market.getConstructionQueue().hasItem(structure) || i != null && i.isBuilding() && !i.isUpgrading();
        }

        @Override
        public boolean underWay(String structure) {
            return market.hasIndustry(structure) || market.getConstructionQueue().hasItem(structure);
        }

        @Override
        public String block(ProjectRow row) {
            Industry i = market.instantiateIndustry(row.structure);
            return i instanceof ProjectStructure ? ((ProjectStructure) i).queueBlock(row.id) : PlanSteps.NOT_NOW;
        }

        @Override
        public float price(ProjectRow row) {
            return Planner.price(market, row.structure);
        }

        @Override
        public boolean changesTypeNow(ProjectRow row) {
            Set<String> now = Terraform.conditionIds(market);
            TypeLadder.Result r = Terraform.typeChange(market, now, row.after(now));
            return r != null && !r.rules.isEmpty();
        }

        @Override
        public void queue(ProjectRow row) {
            paid += Planner.queue(market, row.structure, names);
        }
    }

    /** The structure's price in the build menu now, in whole credits, as the queue pays it. */
    private static int price(MarketAPI market, String structureId) {
        return (int) market.instantiateIndustry(structureId).getBuildCost();
    }

    /**
     * Puts the structure in the colony's build queue and pays its price: from what Pay up to here set aside for the
     * plan first, then from the terraforming fund. Only after the plan's budget took the price ({@link Budget#take}), so
     * the money is there. Adds its name to names; returns the price. A refund (vanilla's, or {@link #dequeue}) goes to
     * the credits.
     */
    private static int queue(MarketAPI market, String structureId, List<String> names) {
        int cost = price(market, structureId);
        ProjectsIntel intel = ProjectsIntel.get();
        int own = Math.min(cost, intel.paid(market.getId()));
        intel.paid(market.getId(), -own);
        intel.fund(own - cost);
        market.getConstructionQueue().addToEnd(structureId, cost);
        intel.queued(market.getId()).add(structureId);
        names.add(market.instantiateIndustry(structureId).getCurrentName());
        return cost;
    }

    /** A message like vanilla's construction messages; a click opens the colony. */
    static void note(MarketAPI market, String title, String... lines) {
        MessageIntel intel = new MessageIntel(title + " at " + market.getName(), Misc.getBasePlayerColor());
        for (String line : lines) intel.addLine(BaseIntelPlugin.BULLET + line);
        intel.setIcon(Global.getSector().getPlayerFaction().getCrest());
        intel.setSound(BaseIntelPlugin.getSoundStandardUpdate());
        Global.getSector().getCampaignUI().addMessage(intel, MessageClickAction.COLONY_INFO, market);
    }

    // ---- each day ----

    /**
     * Runs the plans once a day, then fills empty core slots from storage ({@link AutoFit#cores}); with AoTD, clears the
     * broker mark in the AoTD research storage ({@link AotdResearch#clearBrokerMarks}).
     */
    public static final class Daily implements EveryFrameScript {
        private float days;

        @Override
        public boolean isDone() {
            return false;
        }

        @Override
        public boolean runWhilePaused() {
            return false;
        }

        @Override
        public void advance(float amount) {
            days += Global.getSector().getClock().convertToDays(amount);
            if (days < 1f) return;
            days = 0f;
            ProjectsIntel intel = ProjectsIntel.get();
            if (intel != null) run(intel);
            // Apart from run: the cores come with terraforming off too.
            AutoFit.cores();
            if (Unlocks.aotd()) AotdResearch.clearBrokerMarks();
        }
    }

    /**
     * Each plan that is not paused or kept before its start puts what can start in the build queue, paid from its own money, then the terraforming
     * fund, in the plan order, the top plan first ({@link #status}). A plan that cannot go on by itself pauses. A step the fund cannot pay waits;
     * its colony gets one message when it starts to wait.
     */
    static void run(ProjectsIntel intel) {
        // With terraforming off, the plans wait: none ends as done or cancelled.
        if (!DtiSettings.on(Area.TERRAFORMING.setting)) return;
        adopt(intel);
        // The plans pay in the plan order, the top plan first.
        Budget budget = budget(intel);
        // The plan the fund stopped today, and the step that waits for the money.
        MarketAPI shortAt = null;
        String waiting = null;
        for (String id : new ArrayList<>(intel.plans().keySet())) {
            MarketAPI market = Global.getSector().getEconomy().getMarket(id);
            if (market == null || !market.isPlayerOwned() || market.getPlanetEntity() == null) {
                intel.endPlan(id);
                continue;
            }
            List<String> lost = cleanQueue(intel, market);
            // A plan DTI made of the running structures, untouched by the player, follows the colony screen: what left the queue leaves the plan.
            boolean quiet = intel.untouched(id);
            if (quiet) for (String st : lost) intel.steps(id).removeIf(st::equals);
            if (endIfDone(market)) continue;
            List<String> list = intel.steps(id);
            if (intel.paused().contains(id) || intel.unstarted().contains(id)) continue;
            if (!lost.isEmpty() && !quiet) {
                pause(intel, market, market.instantiateIndustry(lost.get(0)).getCurrentName() + " left the build queue, so the plan stopped. Resume or change it in DTI Projects.");
                continue;
            }
            budget.plan(market.getName(), intel.paid(id));
            Status s = status(market, list, true, budget);
            if (shortAt == null && budget.stoppedHere()) {
                shortAt = market;
                waiting = s.controlMoney ? "Terraforming Control" : null;
                for (PlanSteps.View v : s.steps) {
                    if (waiting == null && v.money) waiting = Global.getSettings().getIndustrySpec(v.step.row.structure).getName();
                }
            }
            String stuck = PlanSteps.stuck(s.steps);
            // A Terraforming Control on its way, or one that waits for money: the steps wait for it. One that cannot be built is the reason.
            if (stuck != null && !"".equals(s.control) && !s.controlMoney && !quiet) {
                pause(intel, market, "No step can start: " + (s.control != null ? s.control : stuck)
                        + ". Resume or change the plan in DTI Projects.");
            }
        }
        String stopper = shortAt == null ? null : shortAt.getId();
        if (stopper != null && !stopper.equals(intel.fundShort())) {
            intel.show(stopper);
            Terraform.message(shortAt, MessageClickAction.INTEL_TAB, intel, "Fund short", waiting + " needs " + Misc.getDGSCredits(budget.needs())
                    + " more in the terraforming fund. Add money in DTI Projects.");
        }
        intel.fundShort(stopper);
        // A colony without a plan: its queued structures stay on the list until they are built or leave the queue.
        for (String id : new ArrayList<>(intel.queuedColonies())) {
            if (intel.plans().containsKey(id)) continue;
            MarketAPI market = Global.getSector().getEconomy().getMarket(id);
            boolean mine = market != null && market.isPlayerOwned();
            if (mine) cleanQueue(intel, market);
            if (!mine || intel.queued(id).isEmpty()) intel.queuedColonies().remove(id);
        }
    }

    /**
     * A queued structure that is now built leaves the list. One that left the queue without being built (the player
     * took it out, or vanilla aborted it) leaves too; returns those, in the list's order.
     */
    private static List<String> cleanQueue(ProjectsIntel intel, MarketAPI market) {
        List<String> lost = new ArrayList<>();
        Set<String> mine = intel.queued(market.getId());
        for (String structureId : new ArrayList<>(mine)) {
            if (market.getConstructionQueue().hasItem(structureId)) continue;
            mine.remove(structureId);
            if (!market.hasIndustry(structureId)) lost.add(structureId);
        }
        return lost;
    }

    // ---- known planets ----

    /** A fully surveyed planet nobody owns. */
    public static final class Known extends Overview.Place {
        public final MarketAPI market;
        /** The faction that claims the planet's star system, with its article ("the Hegemony"), or null. */
        public final String claimed;
        /** The planet's name, star system, type and condition names, for the search. */
        public final List<String> words = new ArrayList<>();
        /** The search for every goal, from the cache or made when a goal first asks for it. */
        public Survey.Result result;

        /** distance: to the nearest player colony; with no colony, to the fleet. */
        Known(MarketAPI market, float distance, float hazard, String claimed) {
            super(distance, hazard);
            this.market = market;
            this.claimed = claimed;
        }
    }

    /** Every fully surveyed planet that nobody owns, nearest first. */
    public static List<Known> known() {
        List<MarketAPI> colonies = Misc.getPlayerMarkets(false);
        Vector2f fleet = Global.getSector().getPlayerFleet().getLocationInHyperspace();
        List<Known> out = new ArrayList<>();
        for (StarSystemAPI system : Global.getSector().getStarSystems()) {
            for (PlanetAPI planet : system.getPlanets()) {
                MarketAPI m = planet.getMarket();
                if (planet.isStar() || m == null || !m.isPlanetConditionMarketOnly() || m.getSurveyLevel() != MarketAPI.SurveyLevel.FULL) continue;
                float d = colonies.isEmpty() ? Misc.getDistanceLY(planet.getLocationInHyperspace(), fleet) : Float.MAX_VALUE;
                for (MarketAPI c : colonies) d = Math.min(d, Misc.getDistanceLY(planet.getLocationInHyperspace(), c.getLocationInHyperspace()));
                float hazard = 1f;
                for (String c : Terraform.conditionIds(m)) hazard += Terraform.hazard(c);
                FactionAPI claim = Misc.getClaimingFaction(planet);
                Known k = new Known(m, d, hazard, claim == null ? null : claim.getDisplayNameWithArticle());
                k.words.add(m.getName());
                k.words.add(system.getNameWithLowercaseType());
                k.words.add(Terraform.typeName(planet.getTypeId()));
                for (MarketConditionAPI c : m.getConditions()) k.words.add(c.getName());
                out.add(k);
            }
        }
        Collections.sort(out, (a, b) -> Float.compare(a.distance, b.distance));
        return out;
    }
}
