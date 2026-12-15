package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.CoreUITabId;
import com.fs.starfarer.api.campaign.CustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.comm.IntelManagerAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.api.characters.MarketConditionSpecAPI;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.BaseTooltipCreator;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.Fonts;
import com.fs.starfarer.api.ui.IntelUIAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.ScrollPanelAPI;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TextFieldAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.MutableValue;
import com.fs.starfarer.api.util.Pair;
import dti.industry.ProjectStructure;
import dti.logic.Area;
import dti.logic.Checking;
import dti.logic.CustomGoal;
import dti.logic.Items;
import dti.logic.Overview;
import dti.logic.Overview.Group;
import dti.logic.Overview.Row;
import dti.logic.Overview.Sort;
import dti.logic.Overview.StateFilter;
import dti.logic.ProjectClock;
import dti.logic.ProjectClock.State;
import dti.logic.PlanSteps;
import dti.logic.PlanTime;
import dti.logic.PlannerViews;
import dti.logic.Survey;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import java.awt.Color;
import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * The "DTI Projects" Intel entry: every running project on the player's colonies,
 * with filters and sorts, and a click on a row opens the colony. One per game, added at load. It saves only the chosen
 * filters and sort: the rows are rebuilt from the player's markets each time it draws.
 */
public class ProjectsIntel extends BaseIntelPlugin {
    /** The tag TaSC uses for its projects. */
    public static final String TAG = "Terraforming";

    // Saved with the game.
    private StateFilter stateFilter = StateFilter.ALL;
    private Group group = Group.ALL;
    private Sort sort = Sort.SYSTEM;
    /** The page; null in a save from before 0.5.0. */
    private Page page;
    /** The colony open in the planner. */
    private String colonyId;
    /** Colony id -> its plan's label: a goal or Planner.CUSTOM, in the plan order the player sets, the top plan first. Null in a save from before 0.5.0. */
    private Map<String, String> plans;
    /** The colonies whose plan is paused. */
    private Set<String> paused;
    /** The colonies whose plan the player paused with Pause plan: their running DTI projects pause too. Null in a save from before 0.5.0. */
    private Set<String> playerPaused;
    /** Colony id -> its plan's steps, one structure id each, in order; a repeat structure may be there more than once. */
    private Map<String, List<String>> steps;
    /** Colony id -> the steps of its plan that ended; none for a plan with none ended. */
    private Map<String, Integer> done;
    /** Colony id -> the structures the planner put in its build queue. */
    private Map<String, Set<String>> queued;
    /** Known planets: the goal (null for any), the planet open, the search words, the conditions a planet must have and must not have. */
    private String knownGoal, knownId, search;
    private Set<String> knownConditions, knownWithout;
    private boolean knownByHazard;
    /** Sort by the hazard after the goal's plan, or by the fewest steps; only with a goal. */
    private boolean knownByAfter, knownBySteps;
    /** The terraforming fund: the credits the player put in for the plans; a plan pays from it what it has not paid ahead. */
    private int fund;
    /** The colony whose plan the fund stopped on the last day, or null: its message goes once per wait. */
    private String fundShort;
    /** Per colony with a plan: the credits Pay up to here moved from the fund to the plan; its steps pay from them first. */
    private Map<String, Integer> paid;
    /** The colonies whose plan is kept before its start: Pay up to here on a draft keeps it, with its money. */
    private Set<String> unstarted;
    /**
     * The colonies whose plan DTI made of their running structures and the player has not edited, started, paused or
     * paid since: it follows the colony screen with no pause and no message. Null in a save from before 0.5.0.
     */
    private Set<String> untouched;
    /** Pay up to here could not pay: why, for the open plan; null for none. */
    private transient String payShort;

    private transient List<Planner.Known> known;
    /** Known planets: the rows shown, a page more with each "Show 12 more"; 0 for the first page. */
    private transient int knownShown;
    /** The page has fewer rows than it shows and stopped at a planet not searched yet: the searches go on. */
    private transient boolean knownWaits;
    /** With a known planets goal: the planets still to search; null with no goal. */
    private transient Checking<Planner.Known> checking;
    /** The open colony's plan before Start, and its label; null when none is being made. */
    private transient List<String> draft;
    private transient String draftGoal;
    /** The structures the player removed from the draft: a running one stays out of it ({@link #syncDraft}). */
    private transient Set<String> draftRemoved;
    /** The draft changes the colony's plan (an edit, a condition click): Change plan keeps its money and its state. */
    private transient boolean draftChange;
    /** The condition rows hold the player's choices (customHave, customWithout); before a click they show what the plan reaches. */
    private transient boolean chosen;
    /** The Custom goal of the open colony: the conditions the planet must have and must not have; new for each colony. */
    private transient Set<String> customHave, customWithout;
    /** The scroll offset the next build of the page's list goes back to; null for none (the top). */
    private transient Float scroll;
    /** The list that scrolls on the page shown; null for none. */
    private transient TooltipMakerAPI scrolled;
    /** A right click on a known planets filter icon, for the page to take on its next frame; null for none. */
    private transient Pick rightClick;

    /** The pages of the entry. */
    enum Page { PROJECTS, COLONIES, KNOWN }

    /** A button of the planner: what it does and on what. */
    static final class Pick {
        final String kind, value;

        Pick(String kind, String value) {
            this.kind = kind;
            this.value = value;
        }
    }

    static final String COLONY = "colony", GOAL = "goal", START = "start", PAUSE = "pause", RESUME = "resume", CANCEL = "cancel",
            ADD = "add", REMOVE = "remove", KEEP = "keep", SEARCH = "search", KNOWN_GOAL = "knownGoal", KNOWN_PLANET = "knownPlanet", KNOWN_SORT = "knownSort",
            KNOWN_CONDITION = "knownCondition", KNOWN_CLEAR = "knownClear", KNOWN_MAP = "knownMap", KNOWN_MORE = "knownMore", KNOWN_BACK = "knownBack",
            FUND = "fund", PAY = "pay", CUSTOM_LEVEL = "customLevel", CUSTOM_REMOVE = "customRemove", CUSTOM_ADD = "customAdd";
    /** The clicks that change which known planets the list shows. */
    private static final Set<String> KNOWN_FILTERS = new HashSet<>(Arrays.asList(KNOWN_GOAL, KNOWN_SORT, KNOWN_CONDITION, KNOWN_BACK, KNOWN_CLEAR));
    /** The FUND value that takes the whole fund back. */
    private static final String ALL = "all";

    /** A goal with no plan: the search stopped early ({@link Survey.Result#capped}), or it found no way. */
    private static String noWay(Survey.Result r, String goal) {
        return r.capped ? "The search stopped early: this planet has too many ways to check, so a way to this goal may still exist."
                : "DTI finds no way to " + (Planner.CUSTOM.equals(goal) ? "these conditions" : Planner.goalName(goal)) + " here in " + Survey.MAX_STEPS + " steps or fewer."
                + (Planner.locked() ? " More DTI research opens more ways." : "");
    }

    /** A goal with no step: the planet (what: "colony" or "planet") has it, or no way was found. */
    private static String noPlan(Survey.Result r, String goal, MarketAPI market, String what) {
        if (!Planner.reached(r, goal, market)) return noWay(r, goal);
        // With techs still to research, no step may only mean no researched structure.
        if (Planner.locked()) return "None of the structures you have researched takes this " + what + " closer to this goal.";
        boolean food = Planner.FOOD.equals(goal) || Planner.OCEAN.equals(goal);
        return "This " + what + (food ? " already has its best food." : " already has this goal.");
    }

    /** The game's one entry, or null before the first load. */
    static ProjectsIntel get() {
        // The Codex can ask a building before a game is loaded.
        if (Global.getSector() == null) return null;
        return (ProjectsIntel) Global.getSector().getIntelManager().getFirstIntel(ProjectsIntel.class);
    }

    Map<String, String> plans() {
        if (plans == null) plans = new LinkedHashMap<>();
        return plans;
    }

    Set<String> queued(String marketId) {
        Set<String> out = queuedMap().get(marketId);
        if (out == null) queuedMap().put(marketId, out = new LinkedHashSet<>());
        return out;
    }

    /** Read-only, so asking for a market adds no entry to the save. */
    boolean hasQueued(String marketId, String structureId) {
        Set<String> s = queued == null ? null : queued.get(marketId);
        return s != null && s.contains(structureId);
    }

    Set<String> queuedColonies() {
        return queuedMap().keySet();
    }

    Set<String> paused() {
        if (paused == null) paused = new HashSet<>();
        return paused;
    }

    /** Read-only: the player paused the colony's plan, so its running projects pause ({@link Planner#projectPaused}). */
    boolean heldByPlayer(String marketId) {
        return playerPaused != null && playerPaused.contains(marketId);
    }

    /** The colony's plan goes on: neither paused by itself nor by the player. */
    private void unpause(String marketId) {
        paused().remove(marketId);
        if (playerPaused != null) playerPaused.remove(marketId);
    }

    /** Read-only: DTI made the colony's plan of its running structures, and the player has not touched it since. */
    boolean untouched(String marketId) {
        return untouched != null && untouched.contains(marketId);
    }

    /** DTI made the colony's plan of its running structures ({@link Planner#adopt}). */
    void adopted(String marketId) {
        if (untouched == null) untouched = new HashSet<>();
        untouched.add(marketId);
    }

    /** The player acted on the colony's plan, or it ended: from now on it pauses and sends messages as any plan. */
    private void touched(String marketId) {
        if (untouched != null) untouched.remove(marketId);
    }

    /** The colony's plan steps; an empty list for a colony with no plan. */
    List<String> steps(String marketId) {
        if (steps == null) steps = new HashMap<>();
        List<String> out = steps.get(marketId);
        if (out == null) steps.put(marketId, out = new ArrayList<>());
        return out;
    }

    /** The plan ends, done or cancelled: its pause and its steps go with it, the money set aside for it back to the fund. */
    void endPlan(String marketId) {
        fund(paid(marketId));
        if (paid != null) paid.remove(marketId);
        plans().remove(marketId);
        unpause(marketId);
        if (unstarted != null) unstarted.remove(marketId);
        touched(marketId);
        if (steps != null) steps.remove(marketId);
        if (done != null) done.remove(marketId);
    }

    /** The steps of the colony's plan that ended. */
    int done(String marketId) {
        Integer n = done == null ? null : done.get(marketId);
        return n == null ? 0 : n;
    }

    /** A step of the colony's plan ended. */
    void stepDone(String marketId) {
        if (done == null) done = new HashMap<>();
        done.put(marketId, done(marketId) + 1);
    }

    /** The entry opens on this colony's plan in Your colonies; a draft being made keeps its colony open instead. */
    void show(String marketId) {
        page = Page.COLONIES;
        if (draft != null || marketId.equals(colonyId)) return;
        colonyId = marketId;
        draftChange = chosen = false;
        customHave().clear();
        customWithout().clear();
    }

    private Set<String> customHave() {
        if (customHave == null) customHave = new LinkedHashSet<>();
        return customHave;
    }

    private Set<String> customWithout() {
        if (customWithout == null) customWithout = new LinkedHashSet<>();
        return customWithout;
    }

    private Set<String> knownConditions() {
        if (knownConditions == null) knownConditions = new LinkedHashSet<>();
        return knownConditions;
    }

    private Set<String> knownWithout() {
        if (knownWithout == null) knownWithout = new LinkedHashSet<>();
        return knownWithout;
    }

    int fund() {
        return fund;
    }

    /** Changes the fund by the amount; it never goes below 0. */
    void fund(int change) {
        fund = Math.max(0, fund + change);
    }

    Set<String> unstarted() {
        if (unstarted == null) unstarted = new HashSet<>();
        return unstarted;
    }

    /**
     * The list a step button or a drag changes: the draft; on a saved plan, a draft of it first, which Change plan
     * applies; with neither, a new Custom draft. A new list holds the colony's running structures first, as shown.
     */
    private List<String> editable() {
        if (draft != null) return draft;
        MarketAPI market = colonyId == null ? null : Global.getSector().getEconomy().getMarket(colonyId);
        if (colonyId == null || !plans().containsKey(colonyId)) {
            draft = market == null ? new ArrayList<String>() : Planner.withRunning(market, new ArrayList<String>());
            draftGoal = Planner.CUSTOM;
            newDraft();
            return draft;
        }
        draft = new ArrayList<>(steps(colonyId));
        if (market != null) Planner.withRunning(market, draft);
        draftGoal = plans().get(colonyId);
        draftChange = true;
        newDraft();
        return draft;
    }

    /**
     * The player queued the structure in the build menu: in the colony's draft it counts as newly running, also when the
     * player removed it from the draft before ({@link #syncDraft}), so Start does not take it out of the queue unasked.
     */
    void queuedByHand(String marketId, String structureId) {
        if (draftRemoved != null && marketId.equals(colonyId)) draftRemoved.remove(structureId);
    }

    /** A new draft, with the colony's running structures in it: the player has removed none. */
    private void newDraft() {
        draftRemoved = new HashSet<>();
    }

    /**
     * A draft made before: a structure that started to run or went in the build queue since goes in at its top
     * ({@link PlanSteps#withRunningExcept}), so Start never takes it out of the queue unasked. One the player removed stays out.
     */
    private void syncDraft(MarketAPI market) {
        if (draft != null && market != null) PlanSteps.withRunningExcept(Planner.running(market), draftRemoved == null ? Collections.<String>emptySet() : draftRemoved, draft);
    }

    /**
     * The plan ends now: the queue empties with a refund, a build under way stops with a full refund, a running project
     * shuts down as in the colony screen, the money paid ahead goes back to the fund.
     */
    private void cancel(MarketAPI market, String id) {
        List<String> was = new ArrayList<>(steps(id));
        if (market != null) {
            was.addAll(Planner.running(market));
            dequeueAll(market, null);
        }
        // The plan ends first, so a stopped build or project does not pause it or end it with a message.
        endPlan(id);
        if (market == null) return;
        for (String st : new LinkedHashSet<>(was)) {
            Planner.abort(market, st);
            Planner.shutDown(market, st);
        }
    }

    /** The plan shown was changed by hand: its goal is Custom from now on. */
    private void toCustom() {
        chosen = false;
        if (draft != null) draftGoal = Planner.CUSTOM;
        else if (colonyId != null && plans().containsKey(colonyId)) plans().put(colonyId, Planner.CUSTOM);
    }

    /** The credits set aside for the colony's plan. */
    int paid(String marketId) {
        Integer n = paid == null ? null : paid.get(marketId);
        return n == null ? 0 : n;
    }

    /** Changes the credits set aside for the colony's plan by the amount. */
    void paid(String marketId, int change) {
        if (paid == null) paid = new HashMap<>();
        int n = paid(marketId) + change;
        if (n > 0) paid.put(marketId, n);
        else paid.remove(marketId);
    }

    String fundShort() {
        return fundShort;
    }

    void fundShort(String marketId) {
        fundShort = marketId;
    }

    /** Moves credits into the fund, or with a negative amount back out: no more than the credits or the fund have. */
    private void toFund(int amount) {
        MutableValue credits = Global.getSector().getPlayerFleet().getCargo().getCredits();
        int move = amount > 0 ? (int) Math.min(amount, Math.max(0f, credits.get())) : -Math.min(-amount, fund);
        credits.subtract(move);
        fund(move);
    }

    private Map<String, Set<String>> queuedMap() {
        if (queued == null) queued = new LinkedHashMap<>();
        return queued;
    }

    /** Adds the entry when the game has none. */
    public static void ensure() {
        IntelManagerAPI intel = Global.getSector().getIntelManager();
        if (!intel.hasIntelOfClass(ProjectsIntel.class)) intel.addIntel(new ProjectsIntel(), true);
    }

    @Override
    protected String getName() {
        return "DTI Projects";
    }

    /** First in the tab, then the Terraforming Survey, then the planet files. */
    @Override
    public String getSortString() {
        return "0";
    }

    /** A line of text that may hold a "%": the game reads a plain line as a format, so it goes in as the one value. */
    static void line(TooltipMakerAPI info, String text, Color color, float pad) {
        info.addPara("%s", pad, color, text);
    }

    /** New surveys and colonies since the last look: the known list is built again, its results come from the cache. */
    @Override
    public void notifyPlayerAboutToOpenIntelScreen() {
        known = null;
        checking = null;
    }

    @Override
    public String getIcon() {
        return Global.getSettings().getSpriteName("intel", "new_planet_info");
    }

    @Override
    public Set<String> getIntelTags(SectorMapAPI map) {
        Set<String> tags = super.getIntelTags(map);
        tags.add(TAG);
        return tags;
    }

    /** Hidden while both content areas are off. */
    @Override
    public boolean isHidden() {
        return super.isHidden() || !DtiSettings.on(Area.TERRAFORMING.setting) && !DtiSettings.on(Area.COLONY.setting);
    }

    @Override
    protected void addBulletPoints(TooltipMakerAPI info, ListInfoMode mode) {
        info.addPara(Overview.summary(rows()), Misc.getGrayColor(), 3f);
    }

    @Override
    public boolean hasSmallDescription() {
        return false;
    }

    @Override
    public boolean hasLargeDescription() {
        return true;
    }

    /** Every running DTI project on the player's colonies, and every DTI structure being built. */
    static List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        ProjectClock.Rules rules = DtiSettings.rules();
        for (MarketAPI market : Misc.getPlayerMarkets(true)) {
            StarSystemAPI system = market.getStarSystem();
            for (Industry i : market.getIndustries()) {
                if (!(i instanceof ProjectStructure)) continue;
                ProjectStructure p = (ProjectStructure) i;
                if (p.isBuilding() && !p.isUpgrading()) {
                    // Being built: its project starts when the build ends.
                    Row r = new Row(market.getName(), system == null ? "" : system.getBaseName(), p.getCurrentName(), p.area(), State.RUNNING,
                            (1f - p.getBuildOrUpgradeProgress()) * p.getBuildTime());
                    r.marketId = market.getId();
                    r.industryId = p.getId();
                    r.building = true;
                    DtiData.Project next = DtiData.target(p.getId(), market);
                    r.work = next == null ? "" : ProjectStructure.does(next);
                    if (!r.work.isEmpty()) r.work = Character.toUpperCase(r.work.charAt(0)) + r.work.substring(1);
                    r.percent = (int) (100f * p.getBuildOrUpgradeProgress());
                    r.shortGoods = "";
                    rows.add(r);
                    continue;
                }
                if (!p.running()) continue;
                DtiData.Project project = p.project();
                if (project == null) continue;
                float days = Overview.daysLeft(p.progress(), p.totalDays(), p.state(), p.getAICoreId(), Items.bonus(p.itemId()), rules);
                Row r = new Row(market.getName(), system == null ? "" : system.getBaseName(), p.getCurrentName(), p.area(), p.state(), days);
                r.marketId = market.getId();
                r.industryId = p.getId();
                if (p.repeat()) r.work = "Step " + p.step() + " of " + p.lastStep();
                else if (DtiData.ladder().marker(project.subject())) {
                    // A ladder marker (the Comet Shepherd, the Hydrosphere Extractor) has no name for the player: the type after, as in the tooltip.
                    String type = p.typeAfter(project);
                    r.work = type == null ? "No type change" : "To " + Terraform.typeName(type);
                } else r.work = Terraform.conditionName(project.subject());
                r.percent = (int) (100f * p.progress() / p.totalDays());
                List<String> names = new ArrayList<>();
                for (Pair<String, Integer> d : p.getAllDeficit()) names.add(Global.getSettings().getCommoditySpec(d.one).getName());
                r.shortGoods = String.join(", ", names);
                rows.add(r);
            }
        }
        return rows;
    }

    static String stateName(State s) {
        switch (s) {
            case STOPPED:
                return "Stopped";
            case GOING_BACK:
                return "Going back";
            case WAITING:
                return "Waiting";
            case PAUSED:
                return "Paused";
            default:
                return "Running";
        }
    }

    private static Color stateColor(State s) {
        if (s == State.RUNNING) return Misc.getTextColor();
        return s == State.GOING_BACK ? Misc.getNegativeHighlightColor() : Misc.getHighlightColor();
    }

    @Override
    public void createLargeDescription(CustomPanelAPI panel, float width, float height) {
        // Without the planner's views, a saved page or a message that opens a colony shows Projects, with no View row.
        boolean planner = plannerShown();
        Page p = page == null || !planner ? Page.PROJECTS : page;
        scrolled = null;
        float top = planner ? buttons(panel, 0f, "View:", Page.values(), new String[]{"Projects", "Your colonies", "Known planets"}, p) + 5f : 0f;
        if (p == Page.COLONIES) coloniesPage(panel, width, height, top);
        else if (p == Page.KNOWN) knownPage(panel, width, height, top);
        else projectsPage(panel, width, height, top);
        scroll = null;
    }

    /**
     * The planner's views (Your colonies, Known planets) show ({@link PlannerViews#shown}): terraforming is on, and the
     * Terraforming Control is unlocked (with AoTD: researched) or the player has a plan.
     */
    private boolean plannerShown() {
        return PlannerViews.shown(DtiSettings.on(Area.TERRAFORMING.setting), Unlocks.unlocked(DtiData.CONTROL), plans != null && !plans.isEmpty());
    }

    /**
     * info is the page's list that scrolls, just added: it goes back to the kept place, if any, but not past its end
     * (the game's scroller does not stop there), so a list that got shorter shows no blank space under it.
     */
    private void scrolls(TooltipMakerAPI info) {
        scrolled = info;
        ScrollPanelAPI s = info.getExternalScroller();
        if (scroll != null && s != null) s.setYOffset(Math.max(0f, Math.min(scroll, info.getHeightSoFar() - s.getPosition().getHeight())));
        scroll = null;
    }

    /** The next build of the page's list goes back to where it is scrolled now. */
    private void keepScroll() {
        scroll = scrolled == null || scrolled.getExternalScroller() == null ? null : scrolled.getExternalScroller().getYOffset();
    }

    private void projectsPage(CustomPanelAPI panel, float width, float height, float top) {
        float opad = 10f;
        List<Row> all = rows();
        if (all.isEmpty()) {
            TooltipMakerAPI info = panel.createUIElement(width, height - top, false);
            info.addPara("None of your colonies has a project now." + (plannerShown() ? " Plan one in Your colonies." : ""), 0f);
            panel.addUIElement(info).inTL(0, top);
            return;
        }
        TooltipMakerAPI head = panel.createUIElement(width, 20f, false);
        head.addPara(Overview.summary(all) + ". Click a line to open the colony.", Misc.getGrayColor(), 0f);
        panel.addUIElement(head).inTL(0, top);
        top += 25f;
        // A save from before 0.4.0 may hold Stopped or Going back, which have no button now.
        if (stateFilter == StateFilter.STOPPED || stateFilter == StateFilter.GOING_BACK) stateFilter = StateFilter.PROBLEMS;
        top = buttons(panel, top, "State:", new Object[]{StateFilter.ALL, StateFilter.RUNNING, StateFilter.PROBLEMS},
                new String[]{"All", "Running", "Problems"}, stateFilter);
        top = buttons(panel, top, "Group:", new Object[]{Group.ALL, Group.TERRAFORMING, Group.COLONY},
                new String[]{"All", "Terraforming", "Colony Development"}, group);
        top = buttons(panel, top, "Sort:", new Object[]{Sort.SYSTEM, Sort.END, Sort.COLONY},
                new String[]{"Star system", "Closest to its end", "Colony"}, sort);

        TooltipMakerAPI info = panel.createUIElement(width, height - top - opad, true);
        float w = width - 20f;
        List<Row> shown = Overview.view(all, stateFilter, group, sort);
        if (shown.isEmpty()) info.addPara("No project fits these filters.", 5f);
        String system = null;
        for (List<Row> box : Overview.byColony(shown).values()) {
            MarketAPI market = Global.getSector().getEconomy().getMarket(box.get(0).marketId);
            if (market == null) continue;
            // Sorted by star system: a heading per system, as the colony list has.
            if (sort == Sort.SYSTEM && !box.get(0).system.equals(system)) {
                system = box.get(0).system;
                info.addSectionHeading(system.isEmpty() ? "Hyperspace" : system, Alignment.MID, 15f);
            }
            info.addCustom(colonyLine(panel, market, w, market.getId(), null), 10f);
            for (Row r : box) info.addCustom(projectLine(panel, market, r, w), 2f);
        }
        panel.addUIElement(info).inTL(0, top + opad);
        scrolls(info);
    }

    /**
     * The head of a colony's box: the planet, its name and size, its type and star system, and the icons of the
     * conditions a DTI building can work on, each with the condition's own tooltip. With chips (a known planet), every
     * condition, each a filter chip of its own outside the row's button, the chosen filters first.
     */
    private static CustomPanelAPI colonyLine(CustomPanelAPI parent, MarketAPI market, float w, Object click, final Function<String, Chip> chips) {
        return colonyLine(parent, market, w, click, chips, null, null);
    }

    /** As above, with a third line of text under the type and star system (a colony's plan), when third is not null. */
    private static CustomPanelAPI colonyLine(CustomPanelAPI parent, MarketAPI market, float w, Object click, final Function<String, Chip> chips,
                                             String third, Color thirdColor) {
        float h = 56f, x = 5f, iconsX = x + h + 10f + 310f;
        CustomPanelAPI line = parent.createCustomPanel(w, h, null);
        hover(line, click, chips == null ? w : iconsX - 5f, h, null);
        PlanetAPI planet = market.getPlanetEntity();
        if (planet != null) {
            TooltipMakerAPI pic = line.createUIElement(h, h, false);
            pic.showPlanetInfo(planet, h - 6f, h - 6f, false, 3f);
            line.addUIElement(pic).inTL(x, 0f);
        }
        x += h + 10f;
        TooltipMakerAPI name = line.createUIElement(300f, h, false);
        // Three lines fit the row with smaller gaps.
        float pad = third == null ? 3f : 1f;
        name.addPara(market.isPlanetConditionMarketOnly() ? market.getName() : market.getName() + ", size " + market.getSize(), Misc.getHighlightColor(), third == null ? 9f : 3f);
        String where = market.getStarSystem() == null ? "hyperspace" : market.getStarSystem().getNameWithLowercaseType();
        name.addPara((planet == null ? "Station" : Terraform.typeName(planet.getTypeId())) + ", " + where, Misc.getGrayColor(), pad);
        if (third != null) line(name, third, thirdColor, pad);
        line.addUIElement(name).inTL(x, 0f);
        x += 310f;
        float size = 28f, gap = 6f, y = (h - size) / 2f;
        List<MarketConditionAPI> shown = new ArrayList<>();
        for (MarketConditionAPI c : market.getConditions()) {
            // Only what a DTI building can work on, planetary or not (Decivilized Subpopulation): no population, no pirate activity.
            if (chips == null && !DtiData.changeable(c.getId()) || c.getPlugin() == null || !c.getPlugin().showIcon()) continue;
            shown.add(c);
        }
        final Map<String, Chip> chip = new HashMap<>();
        if (chips != null) {
            for (MarketConditionAPI c : shown) chip.put(c.getId(), chips.apply(c.getId()));
            Collections.sort(shown, (a, b) -> Boolean.compare(chip.get(a.getId()).frame == Frame.NONE, chip.get(b.getId()).frame == Frame.NONE));
        }
        for (MarketConditionAPI c : shown.subList(0, Math.min(shown.size(), (int) ((w - x) / (size + gap))))) {
            if (chips != null) {
                line.addComponent(chip(line, chip.get(c.getId()), size + 6f, size + 6f, 3f)).inTL(x - 3f, y - 3f);
            } else {
                TooltipMakerAPI icon = line.createUIElement(size, size, false);
                icon.addImage(c.getPlugin().getIconName(), size, size, 0f);
                icon.addTooltipToPrevious(conditionTooltip(c), TooltipMakerAPI.TooltipLocation.BELOW);
                line.addUIElement(icon).inTL(x, y);
            }
            x += size + gap;
        }
        return line;
    }

    /** The condition's own tooltip, as in the colony screen. */
    private static TooltipMakerAPI.TooltipCreator conditionTooltip(final MarketConditionAPI c) {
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
                    Global.getLogger(ProjectsIntel.class).warn("DTI: no condition tooltip in DTI Projects", e);
                    tooltip.addPara(c.getName(), 0f);
                }
            }
        };
    }

    /**
     * One project in a colony's box: the building's picture, its name, what it works on, a progress bar, the state and
     * the short goods. Under the mouse it shows the building's own tooltip. A long list of short goods makes it taller.
     */
    private static CustomPanelAPI projectLine(CustomPanelAPI parent, MarketAPI market, Row r, float w) {
        Industry industry = market.getIndustry(r.industryId);
        float h = 30f, indent = 20f, picW = 48f, barW = w * 0.14f;
        float[] cols = {w * 0.22f, w * 0.2f, barW, w * 0.1f};
        float goodsX = indent + picW + 10f + cols[0] + cols[1] + cols[2] + cols[3];
        CustomPanelAPI line = parent.createCustomPanel(w, h, null);
        String[] texts = {r.structure, r.work, r.percent + "%", r.building ? "Building" : stateName(r.state)};
        Color[] colors = {Misc.getTextColor(), Misc.getTextColor(), Misc.getHighlightColor(), stateColor(r.state)};
        List<TooltipMakerAPI> cells = new ArrayList<>();
        for (int i = 0; i < texts.length; i++) {
            // The percent sits right of the bar.
            TooltipMakerAPI cell = line.createUIElement(i == 2 ? 40f : cols[i] - 10f, h, false);
            cell.addPara(texts[i], colors[i], 8f);
            cells.add(cell);
        }
        TooltipMakerAPI goods = line.createUIElement(w - goodsX - 5f, h, false);
        goods.addPara(r.shortGoods, Misc.getNegativeHighlightColor(), 8f);
        h = Math.max(h, goods.getHeightSoFar() + 8f);
        line.getPosition().setSize(w, h);
        hover(line, market.getId(), w, h, industry == null ? null : buildingTooltip(industry));
        if (industry != null) {
            TooltipMakerAPI pic = line.createUIElement(picW, h, false);
            pic.addImage(industry.getCurrentImage(), picW, picW / 2f, (h - picW / 2f) / 2f);
            line.addUIElement(pic).inTL(indent, 0f);
        }
        float x = indent + picW + 10f;
        for (int i = 0; i < cells.size(); i++) {
            if (i == 2) {
                Color bar = r.state == State.RUNNING ? Misc.getBasePlayerColor() : stateColor(r.state);
                line.addComponent(line.createCustomPanel(barW - 50f, 8f, new Bar(r.percent / 100f, bar))).inTL(x, (h - 8f) / 2f);
                line.addUIElement(cells.get(i)).inTL(x + barW - 45f, 0f);
            } else {
                line.addUIElement(cells.get(i)).inTL(x, 0f);
            }
            x += cols[i];
        }
        line.addUIElement(goods).inTL(goodsX, 0f);
        return line;
    }

    /**
     * A wide button under a line: it lights up under the mouse, as the rows of the colony list do, and a click opens the
     * colony ({@link #buttonPressConfirmed}). Added first, so the texts lie on top of it.
     */
    static void hover(CustomPanelAPI line, Object click, float w, float h, TooltipMakerAPI.TooltipCreator tip) {
        TooltipMakerAPI back = line.createUIElement(w, h, false);
        back.addAreaCheckbox("", click, Misc.getBasePlayerColor(), Misc.getDarkPlayerColor(), Misc.getBrightPlayerColor(), w, h, 0f);
        if (tip != null) back.addTooltipToPrevious(tip, TooltipMakerAPI.TooltipLocation.RIGHT);
        line.addUIElement(back).inTL(0f, 0f);
    }

    /** The building's own tooltip, as in the colony screen. */
    private static TooltipMakerAPI.TooltipCreator buildingTooltip(final Industry industry) {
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
                    Global.getLogger(ProjectsIntel.class).warn("DTI: no building tooltip in DTI Projects", e);
                    tooltip.addPara(industry.getCurrentName(), 0f);
                }
            }
        };
    }

    /**
     * A picture at its panel's size less pad on each side, in a tint (null: none); with a frame color, a 2 px frame at the
     * panel's edge. One panel draws both, so the frame always sits around the picture. A planet's map icon takes its
     * type's color as the tint, as the map draws it: vanilla planets share one icon that the map tints.
     */
    private static final class Pic extends BaseCustomUIPanelPlugin {
        private final SpriteAPI sprite;
        private final Color tint, frame;
        private final float pad;
        private PositionAPI p;

        Pic(String icon, Color tint, Color frame, float pad) {
            sprite = icon == null ? null : Global.getSettings().getSprite(icon);
            this.tint = tint == null ? Color.WHITE : tint;
            this.frame = frame;
            this.pad = pad;
        }

        @Override
        public void positionChanged(PositionAPI position) {
            p = position;
        }

        @Override
        public void render(float alphaMult) {
            if (p == null) return;
            float x = p.getX(), y = p.getY(), w = p.getWidth(), h = p.getHeight();
            if (sprite != null) {
                sprite.setColor(tint);
                sprite.setAlphaMult(alphaMult);
                sprite.setSize(w - 2f * pad, h - 2f * pad);
                sprite.renderAtCenter(x + w / 2f, y + h / 2f);
            }
            if (frame == null) return;
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            Misc.renderQuad(x, y, w, 2f, frame, alphaMult);
            Misc.renderQuad(x, y + h - 2f, w, 2f, frame, alphaMult);
            Misc.renderQuad(x, y, 2f, h, frame, alphaMult);
            Misc.renderQuad(x + w - 2f, y, 2f, h, frame, alphaMult);
        }
    }

    /** A right click on its panel: the known planets page takes it on its next frame as a press of pick. */
    private final class RightClick extends BaseCustomUIPanelPlugin {
        private final Pick pick;
        private PositionAPI p;

        RightClick(Pick pick) {
            this.pick = pick;
        }

        @Override
        public void positionChanged(PositionAPI position) {
            p = position;
        }

        @Override
        public void processInput(List<InputEventAPI> events) {
            for (InputEventAPI e : events) {
                if (e.isConsumed() || !e.isRMBDownEvent() || p == null || !p.containsEvent(e)) continue;
                e.consume();
                rightClick = pick;
                return;
            }
        }
    }

    /** A thin progress bar: the dark track, then the done part in the given color. */
    private static final class Bar extends BaseCustomUIPanelPlugin {
        private final float done;
        private final Color color;
        private PositionAPI p;

        Bar(float done, Color color) {
            this.done = Math.max(0f, Math.min(1f, done));
            this.color = color;
        }

        @Override
        public void positionChanged(PositionAPI position) {
            p = position;
        }

        @Override
        public void renderBelow(float alphaMult) {
            if (p == null) return;
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            Misc.renderQuad(p.getX(), p.getY(), p.getWidth(), p.getHeight(), Misc.getDarkPlayerColor(), alphaMult);
            Misc.renderQuad(p.getX(), p.getY(), p.getWidth() * done, p.getHeight(), color, alphaMult);
        }
    }

    /** One row of filter buttons with its label; the chosen one is checked. Returns the y below the row. */
    static float buttons(CustomPanelAPI panel, float y, String label, Object[] ids, String[] names, Object chosen) {
        float x = 0f, labelW = 60f, bh = 20f;
        TooltipMakerAPI l = panel.createUIElement(labelW, bh, false);
        l.addPara(label, 3f);
        panel.addUIElement(l).inTL(x, y);
        x += labelW;
        for (int i = 0; i < ids.length; i++) {
            TooltipMakerAPI b = panel.createUIElement(200f, bh, false);
            float bw = b.computeStringWidth(names[i]) + 30f;
            ButtonAPI button = b.addAreaCheckbox(names[i], ids[i], Misc.getBasePlayerColor(), Misc.getDarkPlayerColor(),
                    Misc.getBrightPlayerColor(), bw, bh, 0f);
            button.setChecked(ids[i] == chosen);
            panel.addUIElement(b).inTL(x, y);
            x += bw + 5f;
        }
        return y + bh + 5f;
    }

    // ---- the planner ----

    private void pick(Pick p) {
        payShort = null;
        MarketAPI market = colonyId == null ? null : Global.getSector().getEconomy().getMarket(colonyId);
        List<String> list = draft != null ? draft : colonyId != null && plans().containsKey(colonyId) ? steps(colonyId) : null;
        int at = p.kind.equals(REMOVE) || p.kind.equals(PAY) ? Integer.parseInt(p.value) : -1;
        // A plan the player starts, changes, pauses, resumes or pays for is the player's from now on.
        if (p.kind.equals(START) || p.kind.equals(PAY)) touched(colonyId);
        if (p.kind.equals(PAUSE) || p.kind.equals(RESUME)) touched(p.value);
        switch (p.kind) {
            case COLONY:
                colonyId = p.value.equals(colonyId) ? null : p.value;
                draft = null;
                draftChange = chosen = false;
                customHave().clear();
                customWithout().clear();
                break;
            case GOAL:
            case SEARCH:
                // Search again fills a draft from the plan's goal: Start replaces the plan.
                if (p.kind.equals(SEARCH)) {
                    if (!plans().containsKey(colonyId)) break;
                    p = new Pick(GOAL, plans().get(colonyId));
                }
                if (market == null) break;
                if (Planner.CUSTOM.equals(p.value)) {
                    // Custom starts from the steps shown.
                    draft = list == null ? new ArrayList<String>() : new ArrayList<>(list);
                    Planner.withRunning(market, draft);
                } else {
                    // The search starts after the running structures: they come first.
                    Survey.Plan plan = Planner.plan(Planner.explore(market), p.value);
                    draft = Planner.afterRunning(market, plan == null ? new ArrayList<String>() : plan.structures());
                }
                newDraft();
                draftGoal = p.value;
                draftChange = chosen = false;
                break;
            case CUSTOM_LEVEL:
            case CUSTOM_REMOVE:
            case CUSTOM_ADD:
                if (market == null) break;
                // The first click starts from what the plan shown reaches.
                if (!chosen) reached(market, list, customHave(), customWithout());
                chosen = true;
                if (p.kind.equals(CUSTOM_LEVEL)) CustomGoal.click(p.value, customHave(), customWithout());
                else {
                    Set<String> s = p.kind.equals(CUSTOM_ADD) ? customHave() : customWithout();
                    if (!s.remove(p.value)) s.add(p.value);
                }
                // The plan for the new choices at once, with the fewest steps, as Custom; it changes the colony's plan.
                Survey.Result found = Planner.reach(market, customHave(), customWithout(), true);
                if (draft == null && plans().containsKey(colonyId)) draftChange = true;
                draft = Planner.afterRunning(market, found == null || found.lowest == null ? new ArrayList<String>() : found.lowest.structures());
                newDraft();
                draftGoal = Planner.CUSTOM;
                break;
            case ADD:
                editable().add(p.value);
                toCustom();
                break;
            case REMOVE:
                List<String> edit = editable();
                String gone = edit.remove(at);
                // A repeat structure's steps right after it are its same build: they go with it.
                DtiData.Structure rs = DtiData.structure(gone);
                while (rs != null && rs.repeat && at < edit.size() && edit.get(at).equals(gone)) edit.remove(at);
                if (draftRemoved == null) newDraft();
                draftRemoved.add(gone);
                toCustom();
                break;
            case START:
                if (market == null) break;
                if (draft == null) {
                    // A plan kept before its start starts now; one with no step left ends.
                    if (!unstarted().remove(colonyId)) break;
                    if (steps(colonyId).isEmpty()) endPlan(colonyId);
                    else Planner.status(market, steps(colonyId), true, Planner.budget(this, colonyId));
                    break;
                }
                boolean change = draftChange && plans().containsKey(colonyId);
                chosen = false;
                syncDraft(market);
                if (draft.isEmpty()) {
                    // A change that leaves no step ends the plan, as Cancel does.
                    if (!change) break;
                    cancel(market, colonyId);
                    draft = null;
                    draftChange = false;
                    break;
                }
                List<String> old = plans().containsKey(colonyId) ? new ArrayList<>(steps(colonyId)) : Collections.<String>emptyList();
                // A change keeps the plan's money, its pause and whether it has started; a new plan does not.
                boolean waits = change && (unstarted().contains(colonyId) || paused().contains(colonyId));
                if (plans().containsKey(colonyId)) {
                    // The queue keeps what the new list also has and the Terraforming Control; the rest leaves with a refund.
                    dequeueAll(market, draft);
                    if (!change) {
                        fund(paid(colonyId));
                        paid(colonyId, -paid(colonyId));
                        unstarted().remove(colonyId);
                    }
                }
                // A new plan goes last in the plan order; a plan that replaces one keeps its place.
                plans().put(colonyId, draftGoal);
                steps(colonyId).clear();
                steps(colonyId).addAll(draft);
                if (!change) {
                    if (done != null) done.remove(colonyId);
                    unpause(colonyId);
                }
                draft = null;
                draftChange = false;
                // A build of the old list that the new one does not have stops, with its price back, and a project it does
                // not have shuts down as in the colony screen; after the list changed, so neither pauses the plan. A
                // structure whose project ended stays.
                Set<String> before = new LinkedHashSet<>(old);
                before.addAll(Planner.running(market));
                for (String st : before) {
                    if (steps(colonyId).contains(st)) continue;
                    Planner.abort(market, st);
                    Planner.shutDown(market, st);
                }
                // What can start goes in the queue at once, not the next day.
                if (!waits) Planner.status(market, steps(colonyId), true, Planner.budget(this, colonyId));
                break;
            case FUND:
                toFund(p.value.equals(ALL) ? -fund : Integer.parseInt(p.value));
                break;
            case PAY:
                // Not on a draft over a plan: the money stays with the plan it was paid to.
                if (market == null || list == null || draft != null && plans().containsKey(colonyId)) break;
                // What is still to pay does not hang on the budget: any budget gives the same steps under way.
                int need = (int) toPay(market, Planner.status(market, list, false, Planner.budget(this)), at) - paid(colonyId);
                if (need > fund) {
                    payShort = "Add money to the terraforming fund first: this needs " + Misc.getDGSCredits(need) + ", the fund has " + Misc.getDGSCredits(fund) + ".";
                } else if (need > 0) {
                    if (draft != null) {
                        // A paid draft is kept with the game: a plan that has not started.
                        plans().put(colonyId, draftGoal);
                        steps(colonyId).clear();
                        steps(colonyId).addAll(draft);
                        unstarted().add(colonyId);
                        unpause(colonyId);
                        if (done != null) done.remove(colonyId);
                        draft = null;
                    }
                    fund(-need);
                    paid(colonyId, need);
                }
                break;
            case KEEP:
                draft = null;
                draftChange = chosen = false;
                break;
            case PAUSE:
                paused().add(p.value);
                if (playerPaused == null) playerPaused = new HashSet<>();
                playerPaused.add(p.value);
                break;
            case RESUME:
                unpause(p.value);
                if (market != null && plans().containsKey(colonyId)) Planner.status(market, steps(colonyId), true, Planner.budget(this, colonyId));
                break;
            case CANCEL:
                cancel(market, p.value);
                draft = null;
                draftChange = chosen = false;
                break;
            default:
                break;
        }
        // A pause or its end reaches the running projects at once.
        if (market != null && (p.kind.equals(PAUSE) || p.kind.equals(RESUME) || p.kind.equals(START) || p.kind.equals(PAY))) Planner.recheck(market);
        // Money set aside beyond what the plan still has to pay goes back to the fund.
        MarketAPI here = colonyId == null ? null : Global.getSector().getEconomy().getMarket(colonyId);
        if (here != null && plans().containsKey(colonyId) && paid(colonyId) > 0) {
            int over = paid(colonyId) - (int) toPay(here, Planner.status(here, steps(colonyId), false, Planner.budget(this)), steps(colonyId).size() - 1);
            if (over > 0) {
                paid(colonyId, -over);
                fund(over);
            }
        }
        switch (p.kind) {
            case KNOWN_GOAL:
                knownGoal = p.value.isEmpty() ? null : p.value;
                knownId = null;
                // The hazard after and the steps need a goal: with Any, the nearest first.
                knownByAfter &= knownGoal != null;
                knownBySteps &= knownGoal != null;
                break;
            case KNOWN_PLANET:
                knownId = p.value.equals(knownId) ? null : p.value;
                break;
            case KNOWN_SORT:
                knownByHazard = p.value.equals("hazard");
                knownByAfter = p.value.equals("after");
                knownBySteps = p.value.equals("steps");
                break;
            case KNOWN_CONDITION:
                Overview.cycle(p.value, knownConditions(), knownWithout());
                break;
            case KNOWN_BACK:
                // The other way round: off, then must not have, then must have.
                Overview.cycle(p.value, knownWithout(), knownConditions());
                break;
            case KNOWN_CLEAR:
                knownConditions().clear();
                knownWithout().clear();
                break;
            case KNOWN_MORE:
                knownShown = Math.min(knownRows() + PAGE, KNOWN_MAX);
                break;
        }
    }

    /** Every item the planner queued on the colony that has not started leaves the queue, the Terraforming Control too, with a full refund. */
    private void dequeueAll(MarketAPI market, List<String> keep) {
        for (String st : new ArrayList<>(queued(market.getId()))) {
            if (keep == null || !keep.contains(st) && !DtiData.CONTROL.equals(st)) Planner.dequeue(this, market, st);
        }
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

    private void coloniesPage(CustomPanelAPI panel, float width, float height, float top) {
        TooltipMakerAPI info = panel.createUIElement(width, height - top, true);
        float w = width - 20f;
        List<MarketAPI> colonies = planetColonies();
        if (colonies.isEmpty()) info.addPara("You have no colony on a planet.", 5f);
        else info.addPara("Click a colony to plan its changes. A plan puts one structure at a time in the colony's build queue and pays for it from the terraforming fund.", Misc.getGrayColor(), 0f);
        // With no colony left, the money in the fund can still be taken back.
        if (!colonies.isEmpty() || fund > 0) fund(info, panel, w);
        // A colony whose DTI structures run or wait in the queue gets its Custom plan before the rows and the plan order show.
        Planner.adopt(this);
        Map<String, Planner.Status> glance = Planner.statuses(this);
        if (plans().size() > 1) planOrder(info, panel, w, glance);
        for (MarketAPI m : colonies) {
            boolean planned = plans().containsKey(m.getId());
            Planner.Status st = glance.get(m.getId());
            info.addCustom(colonyLine(panel, m, w, new Pick(COLONY, m.getId()), null, planned ? glance(m.getId(), st) : "No plan",
                    planned ? Misc.getHighlightColor() : Misc.getGrayColor()), 10f);
            if (m.getId().equals(colonyId)) planner(info, panel, m, w, st);
        }
        panel.addUIElement(info).inTL(0, top);
        scrolls(info);
    }

    /** The money every plan shares: the terraforming fund, with buttons to add credits to it and take them back. */
    private void fund(TooltipMakerAPI info, CustomPanelAPI panel, float w) {
        info.addPara("Terraforming fund: %s.", 8f, Misc.getTextColor(), Misc.getHighlightColor(), Misc.getDGSCredits(fund));
        List<Object> ids = new ArrayList<Object>(Arrays.asList(new Pick(FUND, "100000"), new Pick(FUND, "1000000"), new Pick(FUND, "-100000"),
                new Pick(FUND, "-1000000"), new Pick(FUND, ALL)));
        info.addCustom(buttonLine(panel, w, "", ids, Arrays.asList("Add 100k", "Add 1M", "Take 100k", "Take 1M", "Take all"), Collections.<String>emptySet()), 5f);
        line(info, "Plans pay from this fund, one structure at a time, the top plan of the plan order first. Pay up to here moves money from the fund to one plan, for its steps. A step the fund cannot pay stops the steps after it, in its plan and in the plans below it.",
                Misc.getGrayColor(), 3f);
    }

    /** The line under a colony with a plan ({@link PlanSteps#glance}); st: its status, null while it is paused or has none. */
    private String glance(String id, Planner.Status st) {
        if (unstarted().contains(id)) return "Plan: " + Planner.goalName(plans().get(id)) + " (not started)";
        return PlanSteps.glance(Planner.goalName(plans().get(id)), done(id), steps(id).size(), paused().contains(id),
                st == null ? null : PlanSteps.waits(st.steps, st.control));
    }

    /**
     * The plan order: the plans as they pay, the top one first, a row each that drags; each with its planet's flat map
     * icon, never the turning globe, which costs too much many times over.
     */
    private void planOrder(TooltipMakerAPI info, CustomPanelAPI panel, float w, Map<String, Planner.Status> glance) {
        line(info, "Plan order:", Misc.getTextColor(), 8f);
        List<String> ids = new ArrayList<>(plans().keySet());
        Drag drag = new Drag(ids.size());
        CustomPanelAPI rows = panel.createCustomPanel(w, 1f, drag);
        float y = 0f, icon = 24f;
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            MarketAPI m = Global.getSector().getEconomy().getMarket(id);
            String text = (i + 1) + ". " + (m == null ? "A lost colony" : m.getName()) + ": " + glance(id, glance.get(id));
            CustomPanelAPI row = rows.createCustomPanel(w, icon, null);
            CustomPanelAPI body = buttonsAndText(row, w - icon - 6f, Collections.<Pick>emptyList(), Collections.<String>emptyList(), null, "%s", Misc.getTextColor(), text);
            float h = Math.max(icon, body.getPosition().getHeight());
            row.getPosition().setSize(w, h);
            PlanetAPI planet = m == null ? null : m.getPlanetEntity();
            if (planet != null && planet.getSpec() != null && planet.getSpec().getIconTexture() != null) {
                row.addComponent(row.createCustomPanel(icon, icon, new Pic(planet.getSpec().getIconTexture(), planet.getSpec().getIconColor(), null, 0f))).inTL(0f, (h - icon) / 2f);
            }
            row.addComponent(body).inTL(icon + 6f, (h - body.getPosition().getHeight()) / 2f);
            y = drag.add(rows, i, y, row);
        }
        drag.end(info, rows, w, y);
        line(info, "Drag a plan to change the order: the top plan pays first.", Misc.getGrayColor(), 3f);
        dropped(panel, drag, this::movePlan);
    }

    /** Moves the plan at from into the gap of the plan order; the saved map stays the same instance. False when it stays. */
    private boolean movePlan(int from, int gap) {
        List<String> ids = new ArrayList<>(plans().keySet());
        if (!PlanSteps.move(ids, from, gap)) return false;
        Map<String, String> goals = new HashMap<>(plans());
        plans().clear();
        for (String id : ids) plans().put(id, goals.get(id));
        return true;
    }

    /**
     * The drag's move is made and the page built again from a sibling of the rows, not while the game walks the rows'
     * input; the list stays where it was scrolled. move: false when nothing moved.
     */
    private void dropped(CustomPanelAPI panel, final Drag drag, final BiPredicate<Integer, Integer> move) {
        final IntelUIAPI ui = panel.getIntelUI();
        panel.addComponent(panel.createCustomPanel(1f, 1f, new BaseCustomUIPanelPlugin() {
            @Override
            public void advance(float amount) {
                if (drag.clicked != null) {
                    // A click on an Add a step tile, taken on the release: it adds the structure at the end of the plan.
                    Pick add = new Pick(ADD, drag.clicked);
                    drag.clicked = null;
                    buttonPressConfirmed(add, ui);
                    return;
                }
                if (drag.pending == null) return;
                int from = drag.pending[0], gap = drag.pending[1];
                drag.pending = null;
                if (!move.test(from, gap)) return;
                keepScroll();
                ui.updateUIForItem(ProjectsIntel.this);
            }
        })).inTL(0f, 0f);
    }

    /**
     * The open colony: the goals it can reach, a goal's plan before Start or the running plan, each step with its buttons,
     * and a button per structure to add a step.
     */
    private void planner(TooltipMakerAPI info, CustomPanelAPI panel, MarketAPI market, float w, Planner.Status glance) {
        Survey.Result r = Planner.explore(market);
        if (r == null) return;
        String id = market.getId(), plan = plans().get(id), goal = draft != null ? draftGoal : plan;
        List<Object> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<TooltipMakerAPI.TooltipCreator> tips = new ArrayList<>();
        for (String g : goals(r)) {
            ids.add(new Pick(GOAL, g));
            names.add(Planner.goalName(g));
            tips.add(goalTip(market, r, g));
        }
        info.addCustom(buttonLine(panel, w, "Goal:", ids, names, goal == null ? Collections.<String>emptySet() : Collections.singleton(goal), tips), 8f);
        // A saved plan, and a colony with no plan, show the structures running there first; a draft holds them from its
        // start, and takes in the ones that started since.
        syncDraft(market);
        List<String> list = draft != null ? draft : Planner.withRunning(market, plan != null ? steps(id) : new ArrayList<String>());
        // The step buttons act on the list by place: the list holds only what the replay shows.
        Planner.clean(list);
        boolean paused = draft == null && paused().contains(id), kept = draft == null && unstarted().contains(id), change = draftChange && plan != null;
        // The running plan's status from the colony list, with the same budget; a draft walks its own.
        Planner.Status status = list.isEmpty() ? null : draft == null && glance != null ? glance
                : Planner.status(market, list, false, Planner.budget(this, id, draft != null && plan != null && !change), draft != null);
        conditions(info, panel, market, w, status);
        if (draft != null || !list.isEmpty()) divider(info, panel, w);
        // A condition click whose search found no plan, or found the planet as it is: no plan to start or change to.
        boolean changeable = true;
        Drag drag = null;
        // The list holds no step beyond the structures running on the colony.
        boolean bare = Planner.onlyRunning(market, list);
        if (!list.isEmpty()) {
            // A change keeps the plan's state: its steps go in the queue as the plan's would.
            boolean waits = plan != null && unstarted().contains(id), stops = plan != null && paused().contains(id);
            final Drag d = drag = steps(info, panel, market, status,
                    draft != null && !change || waits ? "Can start at once." : stops ? "Goes in the queue when you resume the plan." : "Goes in the queue.", w,
                    draft == null || plan == null || change ? paid(id) : 0f, draft == null || plan == null);
            if (payShort != null) line(info, payShort, Misc.getNegativeHighlightColor(), 5f);
            // A row may be several steps of one build: they move together. A structure from Add a step goes in at its gap.
            // On a started plan the change goes to a draft first.
            dropped(panel, d, (from, gap) -> {
                // A drop on its own place changes nothing, and opens no change.
                if (from >= 0 && d.starts[gap] >= d.starts[from] && d.starts[gap] <= d.starts[from + 1]) return false;
                List<String> edit = editable();
                if (from < 0) edit.add(d.starts[gap], d.added);
                else PlanSteps.move(edit, d.starts[from], d.starts[from + 1] - d.starts[from], d.starts[gap]);
                toCustom();
                return true;
            });
        }
        if (bare && draft != null) {
            String empty = !list.isEmpty() ? (change ? "No step after the running structures: Change plan keeps only them." : "No step after the running structures. Add a step or pick a goal.")
                    : change ? "The changed plan has no steps: Change plan ends it." : "The plan has no steps. Add a step or pick a goal.";
            if (chosen && Planner.CUSTOM.equals(goal)) {
                // The last search on these conditions, from the cache; null before one.
                Survey.Result result = Planner.reach(market, customHave(), customWithout(), false);
                changeable = result == null;
                if (result != null && result.lowest == null) empty = noWay(result, goal);
                else if (result != null && result.lowest.steps.isEmpty()) empty = "The planet already fits.";
            } else if (!change && !Planner.CUSTOM.equals(goal)) {
                Survey.Plan found = Planner.plan(r, goal);
                if (found == null || found.steps.isEmpty()) empty = noPlan(r, goal, market, "colony");
            }
            line(info, empty, Misc.getGrayColor(), 5f);
        }
        if (list.isEmpty()) {
            // No rows: a picture from Add a step dropped here, or clicked, is the first step.
            final Drag d = drag = new Drag(0);
            d.starts = new int[]{0};
            d.end(info, panel.createCustomPanel(w, 0f, d), w, Drag.GAP);
            dropped(panel, d, (from, gap) -> {
                editable().add(d.added);
                toCustom();
                return true;
            });
        }
        List<Object> picks = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        List<Color> colors = new ArrayList<>();
        List<TooltipMakerAPI.TooltipCreator> btips = new ArrayList<>();
        if (draft != null) {
            if (!bare || change && changeable) {
                startPick(picks, labels, colors, btips, id, change ? "Change plan" : plan == null ? "Start plan" : "Start plan (it replaces " + Planner.goalName(plan) + ")", status);
            }
            if (plan != null) picks(picks, labels, colors, btips, new Pick(KEEP, id), change ? "Keep the plan as it was" : "Keep the current plan");
        } else if (kept) {
            startPick(picks, labels, colors, btips, id, "Start plan", status);
            picks(picks, labels, colors, btips, new Pick(CANCEL, id), "Cancel plan");
            if (!Planner.CUSTOM.equals(plan)) picks(picks, labels, colors, btips, new Pick(SEARCH, id), "Search again");
        } else if (plan != null) {
            picks(picks, labels, colors, btips, paused ? new Pick(RESUME, id) : new Pick(PAUSE, id), paused ? "Resume plan" : "Pause plan");
            picks(picks, labels, colors, btips, new Pick(CANCEL, id), "Cancel plan");
            if (!Planner.CUSTOM.equals(plan)) picks(picks, labels, colors, btips, new Pick(SEARCH, id), "Search again");
        }
        if (!picks.isEmpty()) {
            divider(info, panel, w);
            info.addCustom(buttonLine(panel, w, "", picks, labels, Collections.<String>emptySet(), btips, colors), 5f);
        }
        divider(info, panel, w);
        addButtons(info, panel, market, w, drag);
    }

    /** Adds a plain button to the buttons of the plan. */
    private static void picks(List<Object> picks, List<String> labels, List<Color> colors, List<TooltipMakerAPI.TooltipCreator> tips, Pick pick, String label) {
        picks.add(pick);
        labels.add(label);
        colors.add(null);
        tips.add(null);
    }

    /**
     * Start plan or Change plan, first: yellow; red, and off, while a step is not possible where it is. What the fund
     * pays now in its tooltip.
     */
    private static void startPick(List<Object> picks, List<String> labels, List<Color> colors, List<TooltipMakerAPI.TooltipCreator> tips, String id, String label,
                                  Planner.Status status) {
        boolean issue = status != null && PlanSteps.issue(status.steps);
        picks.add(new Pick(START, id));
        labels.add(label);
        colors.add(issue ? Misc.getNegativeHighlightColor() : Misc.getHighlightColor());
        tips.add(issue ? textTip("A step in a %s is not possible at its place: move it or remove it.", "red frame")
                : status != null && status.pays > 0f ? textTip("The fund pays %s now, for the first structure.", Misc.getDGSCredits(status.pays)) : null);
    }

    /** A thin line between the parts of the planner. */
    private static void divider(TooltipMakerAPI info, CustomPanelAPI panel, float w) {
        info.addCustom(panel.createCustomPanel(w, 1f, new Bar(1f, Misc.scaleAlpha(Misc.getBasePlayerColor(), 0.35f))), 8f);
    }

    /** Sets have and without to what the steps reach on the colony ({@link CustomGoal#reached}). */
    private void reached(MarketAPI market, List<String> list, Set<String> have, Set<String> without) {
        Set<String> now = Terraform.conditionIds(market);
        Set<String> end = list == null || list.isEmpty() ? now : Planner.status(market, list, false, Planner.budget(this)).plan.conditions;
        List<DtiData.Project> rows = customRows();
        CustomGoal.reached(end, CustomGoal.removable(rows, now, DtiData.ladder()::marker), CustomGoal.addable(rows, now, DtiData.ladder()::marker), have, without);
    }

    /** The project rows of every structure the planner can use. */
    private static List<DtiData.Project> customRows() {
        List<DtiData.Project> rows = new ArrayList<>();
        for (DtiData.Structure st : DtiData.structures()) if (Planner.available(st)) rows.addAll(DtiData.projectsOf(st.id));
        return rows;
    }

    /**
     * The condition rows: an exact level of farmland, marine life and organics ({@link CustomGoal#click}), the planet's
     * conditions a structure the planner can use removes, and the conditions one adds from nothing. Before a click they
     * show what the plan shown reaches; a click searches the plan with the fewest steps for the choices at once.
     */
    private void conditions(TooltipMakerAPI info, CustomPanelAPI panel, MarketAPI market, float w, Planner.Status status) {
        line(info, "After the plan. Click a condition to change it: DTI finds the plan with the fewest steps for it, as Custom.", Misc.getGrayColor(), 8f);
        Set<String> now = Terraform.conditionIds(market);
        List<DtiData.Project> rows = customRows();
        Set<String> removable = CustomGoal.removable(rows, now, DtiData.ladder()::marker), addable = CustomGoal.addable(rows, now, DtiData.ladder()::marker);
        Set<String> have = customHave(), without = customWithout();
        if (chosen) {
            // A choice whose icon no longer shows (the planet changed, or the structure was turned off) leaves the search.
            have.removeIf(c -> !CustomGoal.level(c) && !addable.contains(c));
            without.removeIf(c -> !CustomGoal.level(c) && !removable.contains(c));
        } else {
            have = new HashSet<>();
            without = new HashSet<>();
            CustomGoal.reached(status == null ? now : status.plan.conditions, removable, addable, have, without);
        }
        for (String family : CustomGoal.FAMILIES) {
            String choice = CustomGoal.chosen(family, have, without);
            List<Chip> chips = new ArrayList<>();
            chips.add(new Chip(new Pick(CUSTOM_LEVEL, family + ":" + CustomGoal.ANY), "Any", null, CustomGoal.ANY.equals(choice) ? Frame.LIT : Frame.NONE, null));
            chips.add(new Chip(new Pick(CUSTOM_LEVEL, family + ":" + CustomGoal.NONE), "None", null, CustomGoal.NONE.equals(choice) ? Frame.LIT : Frame.NONE, null));
            for (String l : CustomGoal.levels(family)) {
                boolean has = now.contains(l);
                chips.add(icon(new Pick(CUSTOM_LEVEL, family + ":" + l), market, l, l.equals(choice) ? Frame.LIT : has ? Frame.NOW : Frame.NONE,
                        has ? "The planet has it now." : null));
            }
            info.addCustom(iconLine(panel, w, CustomGoal.FARMLAND.equals(family) ? "Farmland:" : CustomGoal.MARINE.equals(family) ? "Marine life:" : "Organics:", 90f, chips), 5f);
        }
        List<Chip> remove = new ArrayList<>(), add = new ArrayList<>();
        for (String c : removable) {
            boolean on = without.contains(c);
            remove.add(icon(new Pick(CUSTOM_REMOVE, c), market, c, on ? Frame.NO : Frame.NONE, on ? "The plan removes it. Click: it stays." : "Click: the plan removes it."));
        }
        for (String c : addable) {
            boolean on = have.contains(c);
            add.add(icon(new Pick(CUSTOM_ADD, c), market, c, on ? Frame.LIT : Frame.NONE, on ? "The plan adds it. Click: not added." : "Click: the plan adds it."));
        }
        if (!remove.isEmpty()) info.addCustom(iconLine(panel, w, "Remove:", 90f, remove), 5f);
        if (!add.isEmpty()) info.addCustom(iconLine(panel, w, "Add:", 90f, add), 5f);
    }

    /** The frame around an icon: none, chosen (must have), must not have, or the planet has it now. */
    private enum Frame { NONE, LIT, NO, NOW }

    /** A button of an icon line: a condition's icon in its frame, or, with no icon, a small text button checked when lit. */
    private static final class Chip {
        final Pick pick;
        final String text, icon;
        final Frame frame;
        final TooltipMakerAPI.TooltipCreator tip;
        /** The icon panel's plugin, null for none: a right click. */
        CustomUIPanelPlugin plugin;

        Chip(Pick pick, String text, String icon, Frame frame, TooltipMakerAPI.TooltipCreator tip) {
            this.pick = pick;
            this.text = text;
            this.icon = icon;
            this.frame = frame;
            this.tip = tip;
        }
    }

    /** The side of a condition icon in an icon line. */
    private static final float ICON = 30f;

    /**
     * The condition's icon button: its tooltip is the planet's own for a condition it has (market may be null), else the
     * name, then the state text when not null. A condition with no picture is a text button.
     */
    private static Chip icon(Pick pick, MarketAPI market, String id, Frame frame, String state) {
        MarketConditionSpecAPI spec = Global.getSettings().getMarketConditionSpec(id);
        String icon = spec == null ? null : spec.getIcon();
        return new Chip(pick, conditionName(id), icon == null || icon.isEmpty() ? null : icon, frame, stateTip(market, id, state));
    }

    private static TooltipMakerAPI.TooltipCreator stateTip(MarketAPI market, final String id, final String state) {
        MarketConditionAPI c = market == null ? null : market.getCondition(id);
        final TooltipMakerAPI.TooltipCreator own = c != null && c.getPlugin() != null ? conditionTooltip(c) : null;
        return new BaseTooltipCreator() {
            @Override
            public float getTooltipWidth(Object param) {
                return own != null ? own.getTooltipWidth(param) : 300f;
            }

            @Override
            public boolean isTooltipExpandable(Object param) {
                return own != null && own.isTooltipExpandable(param);
            }

            @Override
            public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, Object param) {
                if (own != null) own.createTooltip(tooltip, expanded, param);
                else tooltip.addPara(conditionName(id), Misc.getHighlightColor(), 0f);
                if (state != null) tooltip.addPara(state, Misc.getGrayColor(), 10f);
            }
        };
    }

    /** Null for no frame. */
    private static Color frameColor(Frame f) {
        if (f == Frame.NONE) return null;
        if (f == Frame.NO) return Misc.getNegativeHighlightColor();
        return f == Frame.NOW ? Misc.getGrayColor() : Misc.getHighlightColor();
    }

    /**
     * A label and a row of chips inside a list, wrapped to the width: each icon on a button with its tooltip and its
     * frame ({@link #chip}). The label is at least labelMin wide, so rows line up.
     */
    private static CustomPanelAPI iconLine(CustomPanelAPI parent, float w, String label, float labelMin, List<Chip> chips) {
        return iconLine(parent, w, label, labelMin, chips, ICON + 8f, ICON + 8f);
    }

    /** With chips of this size, the picture 4 pixels inside. */
    private static CustomPanelAPI iconLine(CustomPanelAPI parent, float w, String label, float labelMin, List<Chip> chips, float cellW, float cell) {
        TooltipMakerAPI measure = parent.createUIElement(10f, 10f, false);
        float bh = 20f, labelW = label.isEmpty() ? 0f : Math.max(labelMin, measure.computeStringWidth(label) + 10f), x = labelW, y = 0f;
        List<float[]> at = new ArrayList<>();
        for (Chip c : chips) {
            float cw = c.icon != null ? cellW : measure.computeStringWidth(c.text) + 30f;
            if (x + cw > w && x > labelW) {
                x = labelW;
                y += cell + 4f;
            }
            at.add(new float[]{x, y, cw});
            x += cw + 4f;
        }
        CustomPanelAPI line = parent.createCustomPanel(w, y + cell, null);
        if (!label.isEmpty()) {
            TooltipMakerAPI l = line.createUIElement(labelW, cell, false);
            l.addPara(label, (cell - bh) / 2f + 3f);
            line.addUIElement(l).inTL(0f, 0f);
        }
        for (int i = 0; i < chips.size(); i++) {
            Chip c = chips.get(i);
            float[] a = at.get(i);
            if (c.icon == null) {
                TooltipMakerAPI b = line.createUIElement(a[2], bh, false);
                ButtonAPI button = b.addAreaCheckbox(c.text, c.pick, Misc.getBasePlayerColor(), Misc.getDarkPlayerColor(), Misc.getBrightPlayerColor(), a[2], bh, 0f);
                button.setChecked(c.frame == Frame.LIT);
                if (c.tip != null) b.addTooltipToPrevious(c.tip, TooltipMakerAPI.TooltipLocation.BELOW);
                line.addUIElement(b).inTL(a[0], a[1] + (cell - bh) / 2f);
                continue;
            }
            line.addComponent(chip(line, c, cellW, cell, 4f)).inTL(a[0], a[1]);
        }
        return line;
    }

    /**
     * An icon chip, w by h: a button with the icon and its frame ({@link Pic}, pad inside the chip) drawn over it in
     * the button's own element, so the two line up: an element's content sits a few pixels right of a panel put at the
     * same place.
     */
    private static CustomPanelAPI chip(CustomPanelAPI parent, Chip c, float w, float h, float pad) {
        CustomPanelAPI box = parent.createCustomPanel(w, h, c.plugin);
        TooltipMakerAPI b = box.createUIElement(w, h, false);
        // A tile that drags: the button only lights and shows the tooltip, its source takes the click.
        b.addAreaCheckbox("", c.plugin instanceof AddSource ? c.plugin : c.pick, Misc.getBasePlayerColor(), Misc.getDarkPlayerColor(), Misc.getBrightPlayerColor(), w, h, 0f);
        b.addCustom(box.createCustomPanel(w, h, new Pic(c.icon, null, frameColor(c.frame), pad)), -h);
        b.addTooltipToPrevious(c.tip, TooltipMakerAPI.TooltipLocation.BELOW);
        box.addUIElement(b).inTL(0f, 0f);
        return box;
    }

    /** The groups of Add a step, by what the structures change; a structure in none goes under Other. */
    private static final String[][] ZONES = {
            {"Atmosphere", "dti_atmo_scrubber", "dti_atmo_vent", "dti_atmo_accretor", "dti_atmo_forge", "dti_atmo_siphon"},
            {"Temperature", "dti_stellar_shade", "dti_stellar_shade_array", "dti_stellar_mirror", "dti_stellar_mirror_array", "dti_climate_harmonizer"},
            {"Hazards", "dti_crustal_stabilizer", "dti_crustal_anchor_array", "dti_storm_dampener_grid", "dti_reclamation_plant", "dti_biome_regulator",
                    "dti_magnetosphere_generator", "dti_solar_concentrator", "dti_captive_sun"},
            {"Water", "dti_comet_shepherd", "dti_hydro_extractor"},
            {"Food", "dti_soil_conditioner", "dti_gaian_soil_engine", "dti_reef_seeder", "dti_ocean_seeding_fleet", "dti_lobster_hatchery"},
            {"Resources", "dti_kerogen_culture", "dti_plankton_bloom", "dti_deep_core_extractor", "dti_volatiles_extractor"},
    };

    /** A building tile of Add a step: the picture in vanilla's 2:1 shape, 4 pixels inside. */
    private static final float ADD_W = 72f, ADD_H = 40f;

    /** The structures the planner can use, by group, each its building's picture with its tooltip: a click adds it at the end of the plan. */
    private static void addButtons(TooltipMakerAPI info, CustomPanelAPI panel, MarketAPI market, float w, Drag drag) {
        Map<String, List<Chip>> zones = new LinkedHashMap<>();
        for (String[] z : ZONES) zones.put(z[0], new ArrayList<Chip>());
        zones.put("Other", new ArrayList<Chip>());
        for (DtiData.Structure st : DtiData.structures()) {
            if (!Planner.available(st)) continue;
            String zone = "Other";
            for (String[] z : ZONES) if (Arrays.asList(z).subList(1, z.length).contains(st.id)) zone = z[0];
            Industry i = market.instantiateIndustry(st.id);
            Chip chip = new Chip(new Pick(ADD, st.id), i.getCurrentName(), i.getCurrentImage(), Frame.NONE, buildingTooltip(i));
            if (drag != null) chip.plugin = new AddSource(drag, st.id, i.getCurrentImage());
            zones.get(zone).add(chip);
        }
        boolean first = true;
        for (Map.Entry<String, List<Chip>> z : zones.entrySet()) {
            if (z.getValue().isEmpty()) continue;
            if (first) line(info, drag == null ? "Add a step: click a structure to add it at the end of the plan."
                    : "Add a step: click a structure to add it at the end of the plan, or drag it into the plan.", Misc.getTextColor(), 8f);
            first = false;
            info.addCustom(iconLine(panel, w, z.getKey() + ":", 100f, z.getValue(), ADD_W, ADD_H), 3f);
        }
    }

    /** A terran world: the one planet type that is a goal of its own. */
    private static final String TERRAN = Planner.TYPE + "terran";

    /**
     * The goals: the lowest hazard, a farm world, an aquaculture world, a terran world when the search reaches one, then Custom.
     * Other planet types give nothing a goal above does not.
     */
    private static List<String> goals(Survey.Result r) {
        List<String> out = new ArrayList<>(Arrays.asList(Planner.HAZARD, Planner.FOOD, Planner.OCEAN));
        if (r.byType.containsKey("terran")) out.add(TERRAN);
        out.add(Planner.CUSTOM);
        return out;
    }

    /**
     * The steps of a plan, after the Terraforming Control when it is missing: each a tile with its building's picture, its
     * buttons, price and state, a row that drags ({@link Drag}); then the planet after it
     * and what is still to pay. own: the money set aside for the plan; a step it pays shows as one that can start, with
     * no Pay up to here. pay: Pay up to here shows (not on a draft over a plan). Returns the rows' drag.
     */
    private static Drag steps(TooltipMakerAPI info, CustomPanelAPI panel, MarketAPI market, Planner.Status s, String ready, float w, float own, boolean pay) {
        Color gray = Misc.getGrayColor(), h = Misc.getHighlightColor();
        float total = toPay(market, s, s.steps.size() - 1), full = fullPrice(market, s);
        // The price of the first step still to pay; null when none is.
        Float next = null;
        if (s.control != null) {
            float cost = market.instantiateIndustry(DtiData.CONTROL).getBuildCost();
            boolean inQueue = market.getConstructionQueue().hasItem(DtiData.CONTROL);
            String state = !s.control.isEmpty() ? s.control + "." : inQueue ? "In the queue." : own >= cost ? "Paid." : "";
            CustomPanelAPI tile = panel.createCustomPanel(w, PIC_H, null);
            info.addCustom(tile(tile, w, DtiData.CONTROL, false, buttonsAndText(tile, w - PIC_W - 8f, Collections.<Pick>emptyList(), Collections.<String>emptyList(), null,
                    "First: Terraforming Control, %s. " + state, s.control.isEmpty() ? Misc.getTextColor() : gray, Misc.getDGSCredits(cost))), 5f);
        }
        // A repeat structure's steps one after another are one build: one tile.
        List<int[]> runs = new ArrayList<>();
        for (int i = 0; i < s.steps.size(); i++) {
            String id = ((DtiData.Project) s.steps.get(i).step.row).structure;
            DtiData.Structure st = DtiData.structure(id);
            if (i > 0 && st != null && st.repeat && id.equals(((DtiData.Project) s.steps.get(i - 1).step.row).structure)) runs.get(runs.size() - 1)[1] = i;
            else runs.add(new int[]{i, i});
        }
        Set<String> built = new HashSet<>();
        String type = market.getPlanetEntity().getTypeId();
        int n = 1;
        Drag drag = new Drag(runs.size());
        drag.starts = new int[runs.size() + 1];
        drag.starts[runs.size()] = s.steps.size();
        CustomPanelAPI rows = panel.createCustomPanel(w, 1f, drag);
        float y = 0f;
        for (int r = 0; r < runs.size(); r++) {
            int index = runs.get(r)[0];
            drag.starts[r] = index;
            String at = String.valueOf(index);
            PlanSteps.View v = s.steps.get(index);
            DtiData.Project p = (DtiData.Project) v.step.row;
            DtiData.Structure st = DtiData.structure(p.structure);
            // A structure in repeat mode does its next step in the same build.
            boolean sameBuild = !built.add(p.structure) && st != null && st.repeat;
            float cost = sameBuild ? 0f : ProjectStructure.price(p, Global.getSettings().getIndustrySpec(p.structure));
            if (v.kind != PlanSteps.Kind.UNDER_WAY && !sameBuild && next == null) next = cost;
            StringBuilder what = new StringBuilder(Global.getSettings().getIndustrySpec(p.structure).getName()).append(": ");
            for (int i = index; i <= runs.get(r)[1]; i++) {
                Survey.Step step = s.steps.get(i).step;
                if (i > index) what.append(", then ");
                what.append(ProjectStructure.does((DtiData.Project) step.row)).append(step.type.equals(type) ? "" : ", to " + Terraform.typeName(step.type));
                type = step.type;
            }
            // A structure still being built can go, with its price back; one whose project runs shuts down at Start or
            // Change plan. A repeat structure's later steps away from its tile run in its build.
            Industry there = market.getIndustry(p.structure);
            boolean building = there != null && there.isBuilding() && !there.isUpgrading();
            boolean removable = there == null || building || !sameBuild;
            String state = v.kind == PlanSteps.Kind.UNDER_WAY ? progress(there) + (removable ? "" : " To stop it, shut it down in the colony screen.")
                    : v.kind == PlanSteps.Kind.READY ? ready : sameBuild && PlanSteps.SAME_STRUCTURE.equals(v.why) ? "" : v.why + ".";
            // Paid: what was set aside for the plan covers this step and every one above it.
            float upTo = toPay(market, s, index);
            boolean paidAhead = own > 0f && v.kind != PlanSteps.Kind.UNDER_WAY && upTo <= own;
            if (paidAhead) state = "Paid. " + state;
            List<Pick> picks = new ArrayList<>();
            List<String> labels = new ArrayList<>();
            if (removable) {
                picks.add(new Pick(REMOVE, at));
                labels.add("Remove");
            }
            TooltipMakerAPI.TooltipCreator payTip = null;
            if (pay && !paidAhead && v.kind != PlanSteps.Kind.UNDER_WAY) {
                picks.add(new Pick(PAY, at));
                labels.add("Pay up to here");
                payTip = textTip("Moves %s from the terraforming fund to this plan: what it still has to pay up to this step. Its steps pay from it first.",
                        Misc.getDGSCredits(Math.max(0f, upTo - own)));
            }
            CustomPanelAPI tile = rows.createCustomPanel(w, PIC_H, null);
            CustomPanelAPI body = buttonsAndText(tile, w - PIC_W - 8f, picks, labels, payTip, n++ + ". " + what + ", %s. " + state,
                    v.kind == PlanSteps.Kind.WAITING && !paidAhead ? gray : Misc.getTextColor(), sameBuild ? "in the same build" : Misc.getDGSCredits(cost));
            tile(tile, w, p.structure, sameBuild, body);
            // A step the plan cannot do where it is: a red frame.
            if (PlanSteps.issue(v)) tile.addComponent(tile.createCustomPanel(w, tile.getPosition().getHeight(), new Pic(null, null, Misc.getNegativeHighlightColor(), 0f))).inTL(0f, 0f);
            y = drag.add(rows, r, y, tile);
        }
        drag.end(info, rows, w, y);
        line(info, "Drag a step to move it.", gray, 3f);
        Planner.Cost c = Planner.cost(market, s);
        String type0 = Terraform.typeName(s.plan.type), hazard = Math.round(c.upkeep.hazard * 100f) + "%";
        if (next == null) info.addPara("After: %s, hazard %s. Full price: %s. Still to pay: %s.", 5f, Misc.getTextColor(), h, type0, hazard,
                Misc.getDGSCredits(full), Misc.getDGSCredits(total));
        else info.addPara("After: %s, hazard %s. Full price: %s. Still to pay: %s, the first step %s.", 5f, Misc.getTextColor(), h, type0, hazard,
                Misc.getDGSCredits(full), Misc.getDGSCredits(total), Misc.getDGSCredits(next));
        if (own > 0f) info.addPara("Paid ahead: %s, from the terraforming fund.", 3f, Misc.getTextColor(), h, Misc.getDGSCredits(own));
        costLines(info, c, total);
        return drag;
    }

    /** A step under way: the time its build or its project has left, as the colony screen shows it; or in the queue. */
    private static String progress(Industry there) {
        if (there == null) return "In the build queue.";
        return there.isBuilding() ? there.getBuildOrUpgradeProgressText() + "." : "Under way.";
    }

    /** A step tile's building picture, in vanilla's 2:1 industry image shape. */
    private static final float PIC_W = 96f, PIC_H = 48f;

    /**
     * A step tile: the structure's picture from the build menu on the left, the body right of it, both centered in a tile
     * as tall as the taller one. A step in the same build as the one above it shows a smaller picture. Returns the tile.
     */
    private static CustomPanelAPI tile(CustomPanelAPI tile, float w, String structureId, boolean small, CustomPanelAPI body) {
        float bodyH = body.getPosition().getHeight(), h = Math.max(PIC_H, bodyH), pw = small ? PIC_W * 2f / 3f : PIC_W, ph = pw / 2f;
        tile.getPosition().setSize(w, h);
        TooltipMakerAPI pic = tile.createUIElement(pw, ph, false);
        pic.addImage(Global.getSettings().getIndustrySpec(structureId).getImageName(), pw, ph, 0f);
        tile.addUIElement(pic).inTL((PIC_W - pw) / 2f, (h - ph) / 2f);
        tile.addComponent(body).inTL(PIC_W + 8f, (h - bodyH) / 2f);
        return tile;
    }

    /**
     * What the plan still has to pay from the top down to the step at last: the Terraforming Control while it is missing
     * and not in the queue, then each step not under way; a repeat structure's later steps are in its build.
     */
    private static float toPay(MarketAPI market, Planner.Status s, int last) {
        float sum = s.control != null && !market.getConstructionQueue().hasItem(DtiData.CONTROL) ? market.instantiateIndustry(DtiData.CONTROL).getBuildCost() : 0f;
        Set<String> built = new HashSet<>();
        for (int i = 0; i <= last; i++) {
            PlanSteps.View v = s.steps.get(i);
            DtiData.Project p = (DtiData.Project) v.step.row;
            DtiData.Structure st = DtiData.structure(p.structure);
            boolean sameBuild = !built.add(p.structure) && st != null && st.repeat;
            if (v.kind != PlanSteps.Kind.UNDER_WAY && !sameBuild) sum += ProjectStructure.price(p, Global.getSettings().getIndustrySpec(p.structure));
        }
        return sum;
    }

    /** A tooltip of one line with one highlighted value. */
    private static TooltipMakerAPI.TooltipCreator textTip(final String text, final String value) {
        return new BaseTooltipCreator() {
            @Override
            public float getTooltipWidth(Object param) {
                return 360f;
            }

            @Override
            public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, Object param) {
                tooltip.addPara(text, 0f, Misc.getTextColor(), Misc.getHighlightColor(), value);
            }
        };
    }

    /** The colony's upkeep a month now, while the plan runs and after it, when it pays back, and the time to the goal. */
    private static void costLines(TooltipMakerAPI info, Planner.Cost c, float toPay) {
        if (c.days <= 0f) return;
        PlanTime.Upkeep u = c.upkeep;
        float saved = c.now - u.after;
        String change = saved >= 1f ? " (%s less)" : saved <= -1f ? " (%s more)" : "";
        String pays = saved >= 1f && toPay > 0f ? " It pays back in " + PlanTime.duration(toPay / saved * PlanTime.MONTH) + "." : "";
        List<String> values = new ArrayList<>(Arrays.asList(Misc.getDGSCredits(c.now), Misc.getDGSCredits(u.middle), Misc.getDGSCredits(u.high), Misc.getDGSCredits(u.after)));
        if (!change.isEmpty()) values.add(Misc.getDGSCredits(Math.abs(saved)));
        info.addPara("Upkeep a month: now %s; while the plan runs about %s, at most %s; after %s" + change + "." + pays + " Farm income is not counted.",
                3f, Misc.getTextColor(), Misc.getHighlightColor(), values.toArray(new String[0]));
        if (c.steps) line(info, "Time to goal: " + PlanTime.duration(c.days) + (c.research ? ", after the research." : "."), Misc.getTextColor(), 3f);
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
            DtiData.Structure st = DtiData.structure(p.structure);
            // Seen first: a repeat structure's next step after a running one is in the same build, for nothing.
            boolean newBuild = built.add(p.structure) || st == null || !st.repeat;
            if (fresh && v.kind == PlanSteps.Kind.UNDER_WAY) continue;
            if (newBuild) full += ProjectStructure.price(p, Global.getSettings().getIndustrySpec(p.structure));
        }
        return full;
    }

    /** A goal button's tooltip, worked out when it shows: the steps, the type and hazard after, the full price and the time to the goal. */
    private TooltipMakerAPI.TooltipCreator goalTip(final MarketAPI market, final Survey.Result r, final String goal) {
        return new BaseTooltipCreator() {
            @Override
            public float getTooltipWidth(Object param) {
                return 360f;
            }

            @Override
            public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, Object param) {
                if (Planner.CUSTOM.equals(goal)) {
                    line(tooltip, "Choose the conditions the planet must have and must not have: DTI finds the plan with the fewest steps.", Misc.getTextColor(), 0f);
                    return;
                }
                Survey.Plan plan = Planner.plan(r, goal);
                if (plan == null || plan.steps.isEmpty()) {
                    line(tooltip, noPlan(r, goal, market, "colony"), Misc.getGrayColor(), 0f);
                    return;
                }
                Planner.Status s = Planner.status(market, Planner.afterRunning(market, plan.structures()), false, Planner.budget(ProjectsIntel.this), true);
                Planner.Cost c = Planner.cost(market, s);
                int n = plan.steps.size();
                tooltip.addPara("%s to " + Terraform.typeName(plan.type) + ", hazard %s. Full price: %s.", 0f, Misc.getTextColor(), Misc.getHighlightColor(),
                        n + (n == 1 ? " step" : " steps"), Math.round(c.upkeep.hazard * 100f) + "%", Misc.getDGSCredits(fullPrice(market, s, true)));
                if (c.steps) line(tooltip, "Time to goal: " + PlanTime.duration(c.days) + (c.research ? ", after the research." : "."), Misc.getTextColor(), 3f);
            }
        };
    }

    /**
     * Drags a row (a step, or a plan in the plan order) over its rows: a left press on a row that no button took, then a
     * move past {@link PlanSteps#DRAG_START} with the button held. The row follows the mouse, lit; a line shows where it
     * goes ({@link PlanSteps#dropGap}), none over its own place. A release in the list sets the pending move; the list's
     * scroller passes no release from outside it, so then, or with a right click, the row goes back with no move. A
     * press and release with no move is no drag: the press and the release go on to the row's buttons.
     */
    private static final class Drag extends BaseCustomUIPanelPlugin {
        static final float GAP = 3f;
        /** The rows' edges down from the top of the rows ({@link PlanSteps#rowAt}). */
        final float[] edges;
        /** With rows of several entries: each row's first entry in the list, then the list's size; null when a row is one entry. */
        int[] starts;
        /** The row dragged and its gap, set on the release; null when no move waits. */
        int[] pending;
        private final List<CustomPanelAPI> panels = new ArrayList<>();
        private PositionAPI p;
        /** The row dragged, or -1. */
        private int from = -1;
        /** The row pressed that may become a drag, or -1; where the press was. */
        private int pressed = -1;
        /** Where the press was; how far below the dragged row's top the mouse holds it. */
        private float pressX, pressY, mouseX, mouseY, grab;
        /** A structure dragged in from Add a step, while the button is held, and its picture; null while none. */
        private String adding;
        private SpriteAPI addingPicture;
        /** The structure the pending move adds (its from is -1). */
        String added;
        /** A structure clicked in Add a step, for the end of the plan; null for none. */
        String clicked;

        Drag(int rows) {
            edges = new float[rows + 1];
        }

        /** Puts row number index at y in rows; returns the y of the next row. */
        float add(CustomPanelAPI rows, int index, float y, CustomPanelAPI row) {
            float rowH = row.getPosition().getHeight();
            rows.addComponent(row).inTL(0f, y);
            panels.add(row);
            edges[index] = y;
            return y + rowH + GAP;
        }

        /** The rows end at y, the y {@link #add} returned last: they go in the list. */
        void end(TooltipMakerAPI info, CustomPanelAPI rows, float w, float y) {
            edges[edges.length - 1] = y - GAP;
            rows.getPosition().setSize(w, y - GAP);
            info.addCustom(rows, GAP);
        }

        @Override
        public void positionChanged(PositionAPI position) {
            p = position;
        }

        /** Down from the top of the rows. */
        private float down(float y) {
            return p.getY() + p.getHeight() - y;
        }

        /** The dragged row's top where the mouse holds it, down from the top of the rows, kept inside them. */
        private float held() {
            float h = panels.get(from).getPosition().getHeight();
            return Math.max(0f, Math.min(edges[edges.length - 1] - h, down(mouseY) - grab));
        }

        /** A drag from Add a step starts at the mouse: the structure's picture follows it until the release. */
        void startAdd(String structure, String picture) {
            stop();
            adding = structure;
            addingPicture = Global.getSettings().getSprite(picture);
            mouseX = Global.getSettings().getMouseX();
            mouseY = Global.getSettings().getMouseY();
        }

        /**
         * A drag from Add a step follows the mouse itself, not the input events, which the tile's button may take. On the
         * release over the rows, or just above or below them, the structure goes in at that gap; elsewhere, or with the
         * right button, nothing.
         */
        @Override
        public void advance(float amount) {
            if (adding == null || p == null) return;
            mouseX = Global.getSettings().getMouseX();
            mouseY = Global.getSettings().getMouseY();
            if (Mouse.isButtonDown(1)) adding = null;
            if (adding == null || Mouse.isButtonDown(0)) return;
            float y = down(mouseY);
            if (mouseX >= p.getX() && mouseX <= p.getX() + p.getWidth() && y > -PIC_H && y < edges[edges.length - 1] + PIC_H) {
                added = adding;
                pending = new int[]{-1, PlanSteps.insertGap(y, edges)};
            }
            adding = null;
        }

        /** The drag ends: the row goes back to its place (a move builds the page again). */
        private void stop() {
            if (from >= 0) panels.get(from).getPosition().inTL(0f, edges[from]);
            from = pressed = -1;
        }

        @Override
        public void processInput(List<InputEventAPI> events) {
            // A drag from Add a step ends in advance, which reads the release: here it may come first in the frame.
            if (p == null || adding != null) return;
            // By index: no iterator each frame.
            for (int i = 0; i < events.size(); i++) {
                InputEventAPI e = events.get(i);
                // A press or a release a button took is the button's.
                if (e.isConsumed()) continue;
                if (from < 0 && pressed < 0) {
                    if (!e.isLMBDownEvent() || !p.containsEvent(e)) continue;
                    pressed = PlanSteps.rowAt(down(e.getY()), edges);
                    pressX = e.getX();
                    pressY = e.getY();
                    // Not consumed: with no move it is a click.
                } else if (from < 0) {
                    if (e.isLMBUpEvent()) pressed = -1;
                    else if (e.isMouseMoveEvent() && PlanSteps.dragStarts(e.getX() - pressX, e.getY() - pressY)) {
                        from = pressed;
                        pressed = -1;
                        mouseY = e.getY();
                        grab = down(pressY) - edges[from];
                        panels.get(from).getPosition().inTL(0f, held());
                    }
                } else if (e.isMouseMoveEvent()) {
                    mouseY = e.getY();
                    panels.get(from).getPosition().inTL(0f, held());
                } else if (e.isRMBDownEvent()) {
                    stop();
                    e.consume();
                } else if (e.isLMBUpEvent()) {
                    pending = new int[]{from, PlanSteps.dropGap(down(e.getY()), edges, from)};
                    stop();
                    e.consume();
                }
            }
            // The release went to another part of the screen, or a button took it: no drag, or one that ends with no move.
            if (!Mouse.isButtonDown(0)) stop();
        }

        @Override
        public void render(float alphaMult) {
            if (adding != null && p != null) {
                // The line where it goes in, and its picture at the mouse.
                float top = p.getY() + p.getHeight();
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                GL11.glEnable(GL11.GL_BLEND);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                Misc.renderQuad(p.getX(), top - edges[PlanSteps.insertGap(down(mouseY), edges)] - 1f, p.getWidth(), 2f, Misc.getHighlightColor(), alphaMult);
                if (addingPicture != null) {
                    addingPicture.setColor(Color.WHITE);
                    addingPicture.setAlphaMult(alphaMult * 0.8f);
                    addingPicture.setSize(64f, 32f);
                    addingPicture.renderAtCenter(mouseX, mouseY);
                }
                return;
            }
            if (from < 0 || p == null) return;
            float top = p.getY() + p.getHeight(), h = panels.get(from).getPosition().getHeight();
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            // The row dragged, lit faintly where the mouse holds it.
            Misc.renderQuad(p.getX(), top - held() - h, p.getWidth(), h, Misc.getHighlightColor(), alphaMult * 0.15f);
            int gap = PlanSteps.dropGap(down(mouseY), edges, from);
            if (gap == from) return;
            Misc.renderQuad(p.getX(), top - edges[gap] - 1f, p.getWidth(), 2f, Misc.getHighlightColor(), alphaMult);
        }
    }

    /**
     * On an Add a step tile: a press that moves past {@link PlanSteps#DRAG_START} with the button held starts a drag of
     * the structure into the plan's rows ({@link Drag#startAdd}); a press and release with no move is a click, which adds
     * it at the end ({@link Drag#clicked}). It reads the mouse itself, as the tile's button takes the press.
     */
    private static final class AddSource extends BaseCustomUIPanelPlugin {
        private final Drag drag;
        private final String structure, picture;
        private PositionAPI p;
        private boolean was, pressed;
        private float pressX, pressY;

        AddSource(Drag drag, String structure, String picture) {
            this.drag = drag;
            this.structure = structure;
            this.picture = picture;
        }

        @Override
        public void positionChanged(PositionAPI position) {
            p = position;
        }

        @Override
        public void advance(float amount) {
            boolean down = Mouse.isButtonDown(0);
            float x = Global.getSettings().getMouseX(), y = Global.getSettings().getMouseY();
            if (down && !was) {
                pressed = p != null && x >= p.getX() && x <= p.getX() + p.getWidth() && y >= p.getY() && y <= p.getY() + p.getHeight();
                pressX = x;
                pressY = y;
            } else if (!down) {
                if (pressed && was && !PlanSteps.dragStarts(x - pressX, y - pressY)) drag.clicked = structure;
                pressed = false;
            } else if (pressed && PlanSteps.dragStarts(x - pressX, y - pressY)) {
                pressed = false;
                drag.startAdd(structure, picture);
            }
            was = down;
        }
    }

    /** Small buttons on the left, then a text that may wrap; the line grows with the text. A tooltip goes on the last button. */
    private static CustomPanelAPI buttonsAndText(CustomPanelAPI parent, float w, List<Pick> picks, List<String> names, TooltipMakerAPI.TooltipCreator tip,
                                                 String text, Color color, String... highlights) {
        float bh = 20f, x = 0f;
        CustomPanelAPI line = parent.createCustomPanel(w, bh + 4f, null);
        List<Float> widths = new ArrayList<>();
        TooltipMakerAPI measure = line.createUIElement(10f, 10f, false);
        for (String n : names) {
            widths.add(Math.max(50f, measure.computeStringWidth(n) + 20f));
            x += widths.get(widths.size() - 1) + 5f;
        }
        TooltipMakerAPI t = line.createUIElement(w - x, bh, false);
        t.addPara(text, 3f, color, Misc.getHighlightColor(), highlights);
        line.getPosition().setSize(w, Math.max(bh + 4f, t.getHeightSoFar() + 3f));
        float bx = 0f;
        for (int i = 0; i < picks.size(); i++) {
            TooltipMakerAPI b = line.createUIElement(widths.get(i), bh, false);
            b.addAreaCheckbox(names.get(i), picks.get(i), Misc.getBasePlayerColor(), Misc.getDarkPlayerColor(), Misc.getBrightPlayerColor(), widths.get(i), bh, 0f);
            if (i == picks.size() - 1 && tip != null) b.addTooltipToPrevious(tip, TooltipMakerAPI.TooltipLocation.RIGHT);
            line.addUIElement(b).inTL(bx, 2f);
            bx += widths.get(i) + 5f;
        }
        line.addUIElement(t).inTL(x, 0f);
        return line;
    }

    // ---- known planets ----


    /**
     * A search field and the filters stay on top; the list under them. Typing filters the list at once: only the list
     * is built again, so the field keeps the keyboard.
     */
    private void knownPage(CustomPanelAPI panel, final float width, float height, float top) {
        // A goal no longer offered (another planet type) falls back to Any, with the sorts that need a goal.
        if (knownGoal != null && !knownGoals().contains(knownGoal)) {
            knownGoal = null;
            knownByAfter = knownBySteps = false;
        }
        check();
        float w = width - 20f;
        TooltipMakerAPI head = panel.createUIElement(width, 300f, false);
        head.addPara("Every fully surveyed planet that nobody owns. Type words to search the names, star systems, types and conditions. Click a condition icon to filter: a planet must have it, then must not have it, then the filter is off. A right click goes the other way. Click a planet for its steps.", Misc.getGrayColor(), 0f);
        CustomPanelAPI row = panel.createCustomPanel(w, 25f, null);
        TooltipMakerAPI label = row.createUIElement(70f, 25f, false);
        label.addPara("Search:", 5f);
        row.addUIElement(label).inTL(0f, 0f);
        TooltipMakerAPI f = row.createUIElement(320f, 25f, false);
        final TextFieldAPI field = f.addTextField(320f, 25f, Fonts.DEFAULT_SMALL, 0f);
        field.setText(search == null ? "" : search);
        row.addUIElement(f).inTL(70f, 0f);
        head.addCustom(row, 8f);

        List<Object> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        ids.add(new Pick(KNOWN_GOAL, ""));
        names.add("Any");
        for (String g : knownGoals()) {
            ids.add(new Pick(KNOWN_GOAL, g));
            names.add(Planner.goalName(g));
        }
        head.addCustom(buttonLine(panel, w, "Goal:", ids, names, Collections.singleton(knownGoal == null ? "" : knownGoal)), 5f);
        List<Object> sorts = new ArrayList<>(Arrays.<Object>asList(new Pick(KNOWN_SORT, "near"), new Pick(KNOWN_SORT, "hazard")));
        List<String> sortNames = new ArrayList<>(Arrays.asList("Nearest", "Lowest hazard"));
        if (knownGoal != null) {
            sorts.add(new Pick(KNOWN_SORT, "steps"));
            sortNames.add("Fewest steps");
            sorts.add(new Pick(KNOWN_SORT, "after"));
            sortNames.add("Lowest hazard after");
        }
        String lit = knownByAfter ? "after" : knownBySteps ? "steps" : knownByHazard ? "hazard" : "near";
        head.addCustom(buttonLine(panel, w, "Sort:", sorts, sortNames, Collections.singleton(lit)), 5f);
        if (!knownConditions().isEmpty() || !knownWithout().isEmpty()) {
            // A click moves a condition on, as on the planet: must have, then must not have, then off.
            Set<String> chosen = new LinkedHashSet<>(knownConditions());
            chosen.addAll(knownWithout());
            List<Chip> chips = new ArrayList<>();
            for (String c : chosen) chips.add(knownChip(null, c));
            chips.add(new Chip(new Pick(KNOWN_CLEAR, ""), "Clear", null, Frame.NONE, null));
            head.addCustom(iconLine(panel, w, "Filter:", 60f, chips), 5f);
        }
        float headH = head.getHeightSoFar() + 5f;
        head.getPosition().setSize(width, headH);
        panel.addUIElement(head).inTL(0f, top);

        final float listH = height - top - headH;
        final CustomPanelAPI box = panel.createCustomPanel(width, listH, null);
        panel.addComponent(box).inTL(0f, top + headH);
        final CustomPanelAPI[] list = {knownList(box, width, listH)};
        final IntelUIAPI ui = panel.getIntelUI();
        // The list is built again from a sibling of its box, so no panel changes its own children while the game walks them.
        panel.addComponent(panel.createCustomPanel(1f, 1f, new BaseCustomUIPanelPlugin() {
            @Override
            public void advance(float amount) {
                if (rightClick != null) {
                    // Not in the icon's own input: the page is built again, as after a click.
                    Pick right = rightClick;
                    rightClick = null;
                    buttonPressConfirmed(right, ui);
                    return;
                }
                String text = field.getText();
                if (!text.equals(search == null ? "" : search)) {
                    search = text;
                    knownId = null;
                    check();
                } else {
                    if (checking == null || checking.done()) return;
                    // Sorted by the planet now, the searches stop once the page has its rows.
                    if (byNow() && !knownWaits) return;
                    int was = checking.percent();
                    // A few whole searches a frame, so the screen does not freeze.
                    checking.run(k -> k.result = Planner.explore(k.market), FRAME_NANOS, System::nanoTime);
                    // The text follows the percent; the full list is built once, when every planet is searched.
                    if (!byNow() && !checking.done() && checking.percent() == was) return;
                    keepScroll();
                }
                box.removeComponent(list[0]);
                list[0] = knownList(box, width, listH);
            }
        })).inTL(0f, 0f);
    }

    /**
     * The planets that fit the search, the goal and the conditions, in a panel of their own in box: a list that scrolls
     * sits in a scroller, so this panel is what leaves box when the list is built again.
     */
    private CustomPanelAPI knownList(CustomPanelAPI box, float width, float h) {
        CustomPanelAPI holder = box.createCustomPanel(width, h, null);
        box.addComponent(holder).inTL(0f, 0f);
        TooltipMakerAPI info = holder.createUIElement(width, h, true);
        if (checking != null && !checking.done() && !byNow()) {
            line(info, "Checking: " + checking.percent() + "%", Misc.getGrayColor(), 0f);
            holder.addUIElement(info).inTL(0f, 0f);
            scrolls(info);
            return holder;
        }
        float w = width - 20f;
        List<Planner.Known> shown;
        boolean more;
        if (byNow()) {
            // The first rows in the order of the planet now; with a goal, searched only as far as they need.
            List<Planner.Known> pass = passing();
            Overview.sortKnown(pass, sort(), false);
            Overview.Rows<Planner.Known> r = Overview.firstRows(pass, knownRows(), k -> knownGoal == null || k.result != null, k -> knownGoal == null || reaches(k));
            // A full page stops the searches; "Show 12 more" goes on with them.
            knownWaits = r.waits && r.rows.size() < knownRows();
            more = r.rows.size() > knownRows() || r.waits;
            shown = r.rows;
            if (knownGoal == null) line(info, pass.size() + (pass.size() == 1 ? " planet." : " planets."), Misc.getGrayColor(), 0f);
        } else {
            knownWaits = false;
            shown = filtered();
            more = shown.size() > knownRows();
            line(info, shown.size() + (shown.size() == 1 ? " planet." : " planets."), Misc.getGrayColor(), 0f);
        }
        String from = Misc.getPlayerMarkets(false).isEmpty() ? " light years from your fleet." : " light years from your nearest colony.";
        // A page of rows: each row's planet is drawn every frame.
        for (Planner.Known k : shown.subList(0, Math.min(shown.size(), knownRows()))) {
            info.addCustom(colonyLine(box, k.market, w, new Pick(KNOWN_PLANET, k.market.getId()), id -> knownChip(k.market, id)), 10f);
            String text = "Hazard " + Math.round(k.hazard * 100f) + "%, " + Misc.getRoundedValueMaxOneAfterDecimal(k.distance) + from;
            if (k.claimed != null) text += " Claimed by " + k.claimed + ".";
            Survey.Plan plan = knownGoal == null ? null : Planner.plan(k.result, knownGoal);
            if (plan != null) {
                int steps = plan.steps.size();
                text += " " + steps + (steps == 1 ? " step" : " steps") + " to " + Planner.goalName(knownGoal) + ": " + Terraform.typeName(plan.type) + ", hazard " + Math.round(plan.hazard * 100f) + "%.";
            } else if (knownGoal != null) text += " Already " + Planner.goalName(knownGoal) + ".";
            line(info, text, Misc.getGrayColor(), 2f);
            if (k.market.getId().equals(knownId)) knownSteps(info, box, w, k);
        }
        if (knownWaits) line(info, "Checking more planets...", Misc.getGrayColor(), 10f);
        else if (shown.isEmpty() && knownGoal != null) line(info, "No known planet here can reach " + Planner.goalName(knownGoal) + ".", Misc.getGrayColor(), 10f);
        if (more && knownRows() < KNOWN_MAX) info.addCustom(buttonLine(box, w, "", Collections.<Object>singletonList(new Pick(KNOWN_MORE, "")), Collections.singletonList("Show " + PAGE + " more"),
                Collections.<String>emptySet()), 10f);
        else if (more && !knownWaits) line(info, "The list shows " + KNOWN_MAX + " planets at most. Add a filter or a search word to see the others.", Misc.getGrayColor(), 10f);
        holder.addUIElement(info).inTL(0f, 0f);
        scrolls(info);
        return holder;
    }

    /** The rows on a known planets page and the rows "Show 12 more" adds; the most rows the list shows: past them, the player filters. */
    private static final int PAGE = 12, KNOWN_MAX = 3 * PAGE;

    private int knownRows() {
        return Math.max(PAGE, knownShown);
    }

    private Overview.KnownSort sort() {
        return knownByAfter ? Overview.KnownSort.AFTER : knownBySteps ? Overview.KnownSort.STEPS : knownByHazard ? Overview.KnownSort.HAZARD : Overview.KnownSort.NEAR;
    }

    /** Sorted by the planet now (the nearest, the hazard now): the order needs no search. */
    private boolean byNow() {
        return sort() == Overview.KnownSort.NEAR || sort() == Overview.KnownSort.HAZARD;
    }

    /** With a goal: the searched planet's plan reaches it, or it is of the goal's type already; sets its steps and hazard after. */
    private boolean reaches(Planner.Known k) {
        // A planet of the goal's type already is the best fit, with no steps.
        boolean already = knownGoal.equals(Planner.TYPE + k.market.getPlanetEntity().getTypeId());
        Survey.Plan plan = Planner.plan(k.result, knownGoal);
        if (!already && (plan == null || plan.steps.isEmpty())) return false;
        // A planet that has the goal: no steps, its hazard now.
        k.steps = plan == null ? 0 : plan.steps.size();
        k.after = plan == null ? k.hazard : plan.hazard;
        return true;
    }

    /**
     * The open planet: a button to the map, then its steps to the goal; with no
     * goal, to the lowest hazard.
     */
    private void knownSteps(TooltipMakerAPI info, CustomPanelAPI box, float w, Planner.Known k) {
        info.addCustom(buttonLine(box, w, "", Collections.<Object>singletonList(new Pick(KNOWN_MAP, k.market.getId())), Collections.singletonList("Show on map"),
                Collections.<String>emptySet()), 5f);
        if (k.result == null) k.result = Planner.explore(k.market);
        if (k.result == null) return;
        String goal = knownGoal == null ? Planner.HAZARD : knownGoal;
        Survey.Plan plan = Planner.plan(k.result, goal);
        String type = k.market.getPlanetEntity().getTypeId();
        if (plan == null || plan.steps.isEmpty()) {
            line(info, noPlan(k.result, goal, k.market, "planet"), Misc.getGrayColor(), 3f);
            return;
        }
        int i = 1;
        for (Survey.Step st : plan.steps) {
            DtiData.Project p = (DtiData.Project) st.row;
            line(info, i++ + ". " + Global.getSettings().getIndustrySpec(p.structure).getName() + ": " + ProjectStructure.does(p)
                    + (st.type.equals(type) ? "" : ", to " + Terraform.typeName(st.type)), Misc.getTextColor(), 3f);
            type = st.type;
        }
    }

    /** The time the searches of one frame may take: 5 ms. */
    private static final long FRAME_NANOS = 5_000_000L;

    /** With a goal: the planets that pass the words and the conditions and have no result in the cache are to be searched. */
    private void check() {
        checking = null;
        if (knownGoal == null) return;
        List<Planner.Known> pass = passing();
        // The searches go in the order of the rows, so the first page fills first.
        Overview.sortKnown(pass, sort(), false);
        for (Planner.Known k : pass) if (k.result == null) k.result = Planner.cached(k.market);
        checking = new Checking<>(pass, k -> k.result == null);
    }

    /** The known planets that fit the search words and the conditions. */
    private List<Planner.Known> passing() {
        List<Planner.Known> out = new ArrayList<>();
        if (known == null) known = Planner.known();
        String q = search == null ? "" : search;
        for (Planner.Known k : known) {
            if (Overview.matches(q, k.words) && Overview.fits(Terraform.conditionIds(k.market), knownConditions(), knownWithout())) out.add(k);
        }
        return out;
    }

    /** The known planets that fit the search words, the conditions and the goal, in the chosen order; with a goal, the searched ones. */
    private List<Planner.Known> filtered() {
        List<Planner.Known> out = new ArrayList<>();
        for (Planner.Known k : passing()) {
            if (knownGoal != null && (k.result == null || !reaches(k))) continue;
            out.add(k);
        }
        Overview.sortKnown(out, sort(), knownGoal != null);
        return out;
    }

    private static String conditionName(String id) {
        MarketConditionSpecAPI spec = Global.getSettings().getMarketConditionSpec(id);
        return spec == null ? id : spec.getName();
    }

    /**
     * A known planets filter icon: a click moves it on ({@link Overview#cycle}), a right click moves it back; lit when a
     * planet must have it, red when it must not.
     */
    private Chip knownChip(MarketAPI market, String id) {
        boolean must = knownConditions().contains(id), not = knownWithout().contains(id);
        String state = must ? "A planet must have it. Click: it must not have it. Right-click: off."
                : not ? "A planet must not have it. Click: off. Right-click: it must have it."
                : "Click: a planet must have it. Right-click: it must not have it.";
        Chip c = icon(new Pick(KNOWN_CONDITION, id), market, id, must ? Frame.LIT : not ? Frame.NO : Frame.NONE, state);
        c.plugin = new RightClick(new Pick(KNOWN_BACK, id));
        return c;
    }

    /** The lowest hazard, a farm world, an aquaculture world and a terran world. */
    private static List<String> knownGoals() {
        return Arrays.asList(Planner.HAZARD, Planner.FOOD, Planner.OCEAN, TERRAN);
    }

    /** A label and a row of buttons inside a list, wrapped to the width; a button whose value is chosen is checked. */
    private static CustomPanelAPI buttonLine(CustomPanelAPI parent, float w, String label, List<Object> ids, List<String> names, Collection<String> chosen) {
        return buttonLine(parent, w, label, ids, names, chosen, null);
    }

    /** With a tooltip on each button. */
    private static CustomPanelAPI buttonLine(CustomPanelAPI parent, float w, String label, List<Object> ids, List<String> names, Collection<String> chosen,
                                             List<TooltipMakerAPI.TooltipCreator> tips) {
        return buttonLine(parent, w, label, ids, names, chosen, tips, null);
    }

    /** With a color for each button, null for the usual one: a yellow button stands out; a red one is off. */
    private static CustomPanelAPI buttonLine(CustomPanelAPI parent, float w, String label, List<Object> ids, List<String> names, Collection<String> chosen,
                                             List<TooltipMakerAPI.TooltipCreator> tips, List<Color> colors) {
        TooltipMakerAPI measure = parent.createUIElement(10f, 10f, false);
        float bh = 20f, labelW = label.isEmpty() ? 0f : Math.max(60f, measure.computeStringWidth(label) + 10f), x = labelW, y = 0f;
        List<float[]> at = new ArrayList<>();
        for (String n : names) {
            float bw = measure.computeStringWidth(n) + 30f;
            if (x + bw > w && x > labelW) {
                x = labelW;
                y += bh + 5f;
            }
            at.add(new float[]{x, y, bw});
            x += bw + 5f;
        }
        CustomPanelAPI line = parent.createCustomPanel(w, y + bh, null);
        if (!label.isEmpty()) {
            TooltipMakerAPI l = line.createUIElement(labelW, bh, false);
            l.addPara(label, 3f);
            line.addUIElement(l).inTL(0f, 0f);
        }
        for (int i = 0; i < ids.size(); i++) {
            float[] a = at.get(i);
            TooltipMakerAPI b = line.createUIElement(a[2], bh, false);
            Color color = colors == null ? null : colors.get(i);
            ButtonAPI button = color == null ? b.addAreaCheckbox(names.get(i), ids.get(i), Misc.getBasePlayerColor(), Misc.getDarkPlayerColor(), Misc.getBrightPlayerColor(), a[2], bh, 0f)
                    : b.addAreaCheckbox(names.get(i), ids.get(i), color, Misc.scaleColorOnly(color, 0.3f), color, a[2], bh, 0f);
            button.setChecked(ids.get(i) instanceof Pick && chosen.contains(((Pick) ids.get(i)).value));
            if (Misc.getNegativeHighlightColor().equals(color)) button.setEnabled(false);
            if (tips != null && tips.get(i) != null) b.addTooltipToPrevious(tips.get(i), TooltipMakerAPI.TooltipLocation.RIGHT);
            line.addUIElement(b).inTL(a[0], a[1]);
        }
        return line;
    }

    @Override
    public boolean doesButtonHaveConfirmDialog(Object buttonId) {
        return confirm(buttonId) != null;
    }

    @Override
    public void createConfirmationPrompt(Object buttonId, TooltipMakerAPI prompt) {
        prompt.addPara(confirm(buttonId), 0f);
    }

    @Override
    public String getConfirmText(Object buttonId) {
        String kind = ((Pick) buttonId).kind;
        return kind.equals(CANCEL) ? "Cancel plan" : kind.equals(START) ? (draftChange ? "Change plan" : "Start plan") : "Go on";
    }

    @Override
    public String getCancelText(Object buttonId) {
        return "Go back";
    }

    /**
     * The question before a click that ends a plan or stops a build: Cancel plan; another goal while the plan has money
     * paid ahead; Start or Change plan of a draft that drops the plan's money, a build under way or a running project.
     * Else null.
     */
    private String confirm(Object buttonId) {
        if (!(buttonId instanceof Pick)) return null;
        Pick p = (Pick) buttonId;
        String ahead = colonyId != null && paid(colonyId) > 0 ? Misc.getDGSCredits(paid(colonyId)) : null;
        String money = ahead == null ? "" : " The " + ahead + " paid ahead goes back to the terraforming fund.";
        MarketAPI m = colonyId == null ? null : Global.getSector().getEconomy().getMarket(colonyId);
        if (p.kind.equals(CANCEL)) {
            return "Cancel this plan? Its structures leave the build queue, and a structure being built stops: their price comes back to your credits."
                    + (m == null ? "" : shutDowns(m, null)) + money;
        }
        if ((p.kind.equals(GOAL) || p.kind.equals(SEARCH)) && ahead != null && draft == null)
            return "Make a new plan? The current plan stays until you start the new one. Then it ends, and the " + ahead + " paid ahead goes back to the terraforming fund.";
        boolean change = draftChange && colonyId != null && plans().containsKey(colonyId);
        if (p.kind.equals(START) && draft != null && draft.isEmpty() && change)
            return "End this plan? The changed plan has no steps: its structures leave the build queue, and a structure being built stops: their price comes back to your credits."
                    + (m == null ? "" : shutDowns(m, null)) + money;
        if (p.kind.equals(START) && draft != null && m != null) {
            boolean replaces = plans().containsKey(colonyId);
            // The builds of the old list and the ones running on the colony that the new list does not have.
            Set<String> before = new LinkedHashSet<>(replaces ? steps(colonyId) : Collections.<String>emptyList());
            before.addAll(Planner.running(m));
            List<String> stops = new ArrayList<>();
            for (String st : before) {
                Industry i = draft.contains(st) ? null : m.getIndustry(st);
                if (i != null && i.isBuilding() && !i.isUpgrading()) stops.add(i.getCurrentName());
            }
            String shuts = shutDowns(m, draft);
            String builds = stops.isEmpty() ? "" : " The " + (change ? "changed" : "new") + " plan does not use " + PlanSteps.names(stops)
                    + (stops.size() == 1 ? ": its build stops, and its price comes back" : ": their builds stop, and their prices come back") + " to your credits.";
            if (change) return builds.isEmpty() && shuts.isEmpty() ? null : "Change the plan?" + builds + shuts;
            if (builds.isEmpty() && shuts.isEmpty() && money.isEmpty()) return null;
            return "Start this plan?" + (replaces ? " The current plan ends." : "") + builds + shuts + money;
        }
        return null;
    }

    /**
     * What a click does to the colony's running projects that keep (a new list) does not have, for its question: they
     * shut down as in the colony screen; "" for none. keep null: every one shuts down.
     */
    private static String shutDowns(MarketAPI market, List<String> keep) {
        List<String> names = new ArrayList<>(), poisons = new ArrayList<>();
        boolean unrest = false;
        for (String st : Planner.running(market)) {
            if (keep != null && keep.contains(st)) continue;
            Industry i = market.getIndustry(st);
            if (!(i instanceof ProjectStructure) || !((ProjectStructure) i).running()) continue;
            ProjectStructure ps = (ProjectStructure) i;
            names.add(ps.getCurrentName());
            unrest |= ps.removalUnrest() > 0;
            if (ps.poisonsWhenRemoved()) poisons.add(ps.getCurrentName());
        }
        if (names.isEmpty()) return "";
        boolean one = names.size() == 1;
        return " " + PlanSteps.names(names) + (one ? " shuts down, as in the colony screen: its project ends unfinished" : " shut down, as in the colony screen: their projects end unfinished")
                + (unrest ? ", and the colony gets unrest." : ".")
                + (poisons.isEmpty() ? "" : " Removing " + PlanSteps.names(poisons) + " before " + (poisons.size() == 1 ? "its deposit is" : "their deposits are") + " gone poisons the colony.");
    }

    @Override
    public void buttonPressConfirmed(Object buttonId, IntelUIAPI ui) {
        if (buttonId instanceof String) {
            openColony(buttonId);
            return;
        }
        if (buttonId instanceof Pick && ((Pick) buttonId).kind.equals(KNOWN_MAP)) {
            // A planet nobody owns is not in the economy: it is found in the known list.
            if (known != null) for (Planner.Known k : known) if (k.market.getId().equals(((Pick) buttonId).value)) ui.showOnMap(k.market.getPrimaryEntity());
            return;
        }
        // An Add a step tile that drags: its source takes the click on the release, as the press may start a drag.
        if (buttonId instanceof AddSource) return;
        // A click in a list keeps its place; a new page, or a known planets filter, sort or goal, shows the top.
        if (buttonId instanceof Pick && !KNOWN_FILTERS.contains(((Pick) buttonId).kind)) keepScroll();
        if (buttonId instanceof Pick) pick((Pick) buttonId);
        else if (buttonId instanceof Page) page = (Page) buttonId;
        else if (buttonId instanceof StateFilter) stateFilter = (StateFilter) buttonId;
        else if (buttonId instanceof Group) group = (Group) buttonId;
        else if (buttonId instanceof Sort) sort = (Sort) buttonId;
        ui.updateUIForItem(this);
    }

    /** Opens the colony's screen, as a vanilla COLONY_INFO message does. */
    static void openColony(Object marketId) {
        MarketAPI market = Global.getSector().getEconomy().getMarket((String) marketId);
        if (market != null) Global.getSector().getCampaignUI().showCoreUITab(CoreUITabId.OUTPOSTS, market);
    }
}
