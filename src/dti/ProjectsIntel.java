package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CoreUITabId;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.comm.IntelManagerAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.IntelUIAPI;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.MutableValue;
import com.fs.starfarer.api.util.Pair;
import dti.industry.ProjectStructure;
import dti.logic.Area;
import dti.logic.Checking;
import dti.logic.CustomGoal;
import dti.logic.DraftHistory;
import dti.logic.Items;
import dti.logic.Overview;
import dti.logic.Overview.Group;
import dti.logic.Overview.Row;
import dti.logic.Overview.Sort;
import dti.logic.Overview.StateFilter;
import dti.logic.ProjectClock;
import dti.logic.ProjectClock.State;
import dti.logic.PlanNews;
import dti.logic.PlanSteps;
import dti.logic.PlannerViews;
import dti.logic.Survey;
import dti.ui.Ui;

import java.awt.Color;
import java.util.*;
import java.util.function.BooleanSupplier;

/**
 * The "DTI Projects" Intel entry: every running project on the player's colonies,
 * and the planner. One per game, added at load. It holds the saved state, what each click does and the hooks of the
 * Intel screen; {@link PlannerFrame}, {@link ProjectsPage}, {@link ColoniesPage} and {@link KnownPage} draw it.
 */
public class ProjectsIntel extends BaseIntelPlugin {
    /** The tag TaSC uses for its projects. */
    public static final String TAG = "Terraforming";

    // Saved with the game.
    StateFilter stateFilter = StateFilter.ALL;
    Group group = Group.ALL;
    Sort sort = Sort.SYSTEM;
    /** The page; null in a save from before 0.5.0. */
    private Page page;
    /** The colony open in the planner. */
    String colonyId;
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
    String knownGoal, knownId, search;
    private Set<String> knownConditions, knownWithout;
    boolean knownByHazard;
    /** Sort by the hazard after the goal's plan, or by the fewest steps; only with a goal. */
    boolean knownByAfter, knownBySteps;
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
    transient String payShort;

    transient List<Planner.Known> known;
    /** Known planets: the rows shown, a page more with each "Show 12 more"; 0 for the first page. */
    transient int knownShown;
    /** The page has fewer rows than it shows and stopped at a planet not searched yet: the searches go on. */
    transient boolean knownWaits;
    /** With a known planets goal: the planets still to search; null with no goal. */
    transient Checking<Planner.Known> checking;
    /** The open colony's plan before Start, and its label; null when none is being made. */
    transient List<String> draft;
    transient String draftGoal;
    /** The structures the player removed from the draft: a running one stays out of it ({@link #syncDraft}). */
    transient Set<String> draftRemoved;
    /** The draft changes the colony's plan (an edit, a condition click): Change plan keeps its money and its state. */
    transient boolean draftChange;
    /** The condition rows hold the player's choices (customHave, customWithout); before a click they show what the plan reaches. */
    transient boolean chosen;
    /** The Custom goal of the open colony: the conditions the planet must have and must not have; new for each colony. */
    transient Set<String> customHave, customWithout;
    /** The changes of the draft, for Undo; made on first use. */
    private transient DraftHistory history;
    /** What the last change of the plan shown made new; made on first use. */
    private transient PlanNews news;
    /** The planets as other types ({@link #look}), by planet and type; read again when the Intel screen opens. */
    private transient Map<String, PlanetAPI> looks;
    /** The last change added a step: the next drawing scrolls to it. */
    transient boolean showAdded;
    /** The right column of Your colonies shows the conditions, not the structures. */
    transient boolean conditionsTab;
    /** The lists that scroll on the page shown, and where the next build puts them back; made on first use. */
    private transient Ui.Lists lists;

    /**
     * The page on the screen, a new object for each drawing. The game builds the page anew in the frame of the click, and
     * the removed page still ends its frame: it asks this whether it may act.
     */
    private transient Object drawing;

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
            OPEN = "open", FUND = "fund", PAY = "pay", CUSTOM_LEVEL = "customLevel", CUSTOM_REMOVE = "customRemove", CUSTOM_ADD = "customAdd",
            UNDO = "undo", SCREEN = "screen", TAB = "tab";
    /** The TAB value of the conditions; any other shows the structures. */
    static final String CONDITIONS = "conditions";
    /** The clicks Undo takes back. */
    private static final Set<String> CHANGES = new HashSet<>(Arrays.asList(ADD, REMOVE, GOAL, SEARCH, CUSTOM_LEVEL, CUSTOM_REMOVE, CUSTOM_ADD));
    /** The clicks after which nothing is new: the plan starts, goes on as changed or as it was, ends, its whole list is made anew, or a change is taken back. */
    private static final Set<String> SETTLED = new HashSet<>(Arrays.asList(START, KEEP, UNDO, CANCEL, GOAL, SEARCH, CUSTOM_LEVEL, CUSTOM_REMOVE, CUSTOM_ADD));
    /** Known planets: the rows of a page, and the most rows the list shows. */
    static final int PAGE = 12, KNOWN_MAX = 3 * PAGE;
    /** The clicks that change which known planets the list shows. */
    private static final Set<String> KNOWN_FILTERS = new HashSet<>(Arrays.asList(KNOWN_GOAL, KNOWN_SORT, KNOWN_CONDITION, KNOWN_BACK, KNOWN_CLEAR));
    /** The FUND value that takes the whole fund back. */
    static final String ALL = "all";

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

    /** The steps of the colony's plan that ended, each build of a repeat structure as one. */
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
        if (draft == null) open(marketId);
    }

    /** The colony opens in Your colonies, its draft and its messages gone; the open colony stays as it is. */
    void open(String marketId) {
        if (marketId.equals(colonyId)) return;
        colonyId = marketId;
        payShort = null;
        draft = null;
        draftChange = chosen = false;
        customHave().clear();
        customWithout().clear();
        history().clear();
    }

    /** The planet as this type, to draw: itself for its own type, null for a type the game does not know. */
    PlanetAPI look(PlanetAPI planet, String type) {
        if (type.equals(planet.getTypeId())) return planet;
        if (looks == null) looks = new HashMap<>();
        return looks.computeIfAbsent(planet.getId() + " " + type, k -> PlanetIntel.look(planet, type));
    }

    DraftHistory history() {
        if (history == null) history = new DraftHistory();
        return history;
    }

    PlanNews news() {
        if (news == null) news = new PlanNews();
        return news;
    }

    private DraftHistory.Snapshot snapshot() {
        return new DraftHistory.Snapshot(draft, draftGoal, draftRemoved, draftChange, chosen, customHave(), customWithout());
    }

    /** Puts a new step in the plan shown at this place, as one change; the plan is Custom from then on. */
    void insertStep(String structure, int at) {
        payShort = null;
        DraftHistory.Snapshot was = snapshot();
        editable().add(at, structure);
        toCustom();
        history().record(was, snapshot());
        news().adding(at);
        showAdded = true;
    }

    /** Moves count steps of the plan shown from at into the gap to ({@link PlanSteps#move}), as one change. False when they stay. */
    boolean moveSteps(int at, int count, int to) {
        // A drop on its own place changes nothing, and opens no change.
        if (to >= at && to <= at + count) return false;
        payShort = null;
        DraftHistory.Snapshot was = snapshot();
        PlanSteps.move(editable(), at, count, to);
        toCustom();
        history().record(was, snapshot());
        return true;
    }

    /** Moves the plan at from into the gap of the plan order; the saved map stays the same instance. False when it stays. */
    boolean movePlan(int from, int gap) {
        List<String> ids = new ArrayList<>(plans().keySet());
        if (!PlanSteps.move(ids, from, gap)) return false;
        Map<String, String> goals = new HashMap<>(plans());
        plans().clear();
        for (String id : ids) plans().put(id, goals.get(id));
        return true;
    }

    Set<String> customHave() {
        if (customHave == null) customHave = new LinkedHashSet<>();
        return customHave;
    }

    Set<String> customWithout() {
        if (customWithout == null) customWithout = new LinkedHashSet<>();
        return customWithout;
    }

    Set<String> knownConditions() {
        if (knownConditions == null) knownConditions = new LinkedHashSet<>();
        return knownConditions;
    }

    Set<String> knownWithout() {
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
    List<String> editable() {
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
        if (!marketId.equals(colonyId)) return;
        if (draftRemoved != null) draftRemoved.remove(structureId);
        history().queuedByHand(structureId);
    }

    /** A new draft, with the colony's running structures in it: the player has removed none. */
    private void newDraft() {
        draftRemoved = new HashSet<>();
    }

    /**
     * A draft made before: a structure that started to run or went in the build queue since goes in at its top
     * ({@link PlanSteps#withRunningExcept}), so Start never takes it out of the queue unasked. One the player removed stays out.
     */
    void syncDraft(MarketAPI market) {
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
    void toCustom() {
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

    /** New surveys and colonies since the last look: the known list is built again, its results come from the cache. Nothing in the plan is new. */
    @Override
    public void notifyPlayerAboutToOpenIntelScreen() {
        news().clear();
        looks = null;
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
        List<Row> rows = allRows();
        String plans = rows.isEmpty() ? planStates() : "";
        info.addPara(Overview.summary(rows) + (plans.isEmpty() ? "" : ". Plans: " + plans), Misc.getGrayColor(), 3f);
    }

    /** The plans by their state, for when no project runs: "1 paused, 1 not started"; "" for none and before the planner's unlock. */
    String planStates() {
        if (!plannerShown()) return "";
        int stopped = 0, kept = 0;
        for (String id : plans().keySet()) {
            if (unstarted().contains(id)) kept++;
            else if (paused().contains(id)) stopped++;
        }
        List<String> out = new ArrayList<>();
        // A started one with no row: its structure waits in the build queue.
        int started = plans().size() - stopped - kept;
        if (started > 0) out.add(started + " started");
        if (stopped > 0) out.add(stopped + " paused");
        if (kept > 0) out.add(kept + " not started");
        return String.join(", ", out);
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
                for (Pair<String, Integer> d : p.getAllDeficit()) names.add(d.two + " " + Global.getSettings().getCommoditySpec(d.one).getLowerCaseName());
                r.shortGoods = names.isEmpty() ? "" : "Short: " + String.join(", ", names);
                rows.add(r);
            }
        }
        return rows;
    }

    /** Every row of the Projects page: {@link #rows}, and with the planner a row per started plan that waits, with its reason. */
    List<Row> allRows() {
        List<Row> rows = rows();
        if (!plannerShown()) return rows;
        for (Map.Entry<String, Planner.Status> e : Planner.statuses(this).entrySet()) {
            Planner.Status st = e.getValue();
            String why = PlanSteps.waits(st.steps, st.control);
            if (why == null) continue;
            MarketAPI market = Global.getSector().getEconomy().getMarket(e.getKey());
            String id = st.control != null ? DtiData.CONTROL : ((DtiData.Project) st.steps.get(0).step.row).structure;
            DtiData.Structure s = DtiData.structure(id);
            Row r = new Row(market.getName(), market.getStarSystem() == null ? "" : market.getStarSystem().getBaseName(), Global.getSettings().getIndustrySpec(id).getName(),
                    s == null ? Area.TERRAFORMING : s.area, State.WAITING, Float.POSITIVE_INFINITY);
            r.marketId = market.getId();
            r.industryId = id;
            r.work = "Waits: " + why;
            r.shortGoods = "";
            rows.add(r);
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

    @Override
    public void createLargeDescription(CustomPanelAPI panel, float width, float height) {
        // Without the planner's views, a saved page or a message that opens a colony shows Projects, with no bar.
        boolean planner = plannerShown();
        Page p = page == null || !planner ? Page.PROJECTS : page;
        // A save from before 0.4.0 may hold Stopped or Going back, which have no button now.
        if (stateFilter == StateFilter.STOPPED || stateFilter == StateFilter.GOING_BACK) stateFilter = StateFilter.PROBLEMS;
        lists().clear();
        Object mine = drawing = new Object();
        BooleanSupplier shown = () -> drawing == mine;
        IntelUIAPI ui = panel.getIntelUI();
        CustomPanelAPI body = PlannerFrame.draw(panel, width, height,
                planner ? new PlannerFrame.View(p, fund, Global.getSector().getPlayerFleet().getCargo().getCredits().get()) : null);
        float w = body.getPosition().getWidth(), h = body.getPosition().getHeight();
        if (p == Page.PROJECTS) {
            ProjectsPage.draw(body, w, h, ProjectsPage.View.of(this), new Ui.Clicks(id -> buttonPressConfirmed(id, ui)), lists());
        } else if (p == Page.COLONIES) {
            ColoniesPage.draw(body, w, h, ColoniesView.of(this), new ColoniesPage.Acts() {
                @Override
                public boolean shown() {
                    return shown.getAsBoolean();
                }

                @Override
                public void click(Object id) {
                    buttonPressConfirmed(id, ui);
                }

                @Override
                public void drop(PlanDrag.Grip grip, int gap) {
                    if (!dropped(grip, gap)) return;
                    lists().keep();
                    ui.updateUIForItem(ProjectsIntel.this);
                }
            }, lists());
            showAdded = false;
        } else if (p == Page.KNOWN) {
            new KnownPage(this).show(body, w, h, new Ui.Clicks(id -> buttonPressConfirmed(id, ui)), shown);
        }
        lists().drawn();
    }

    /** A row or a structure of Your colonies was let go in a gap: the plan order, a step's place, or a new step. False when nothing changes. */
    private boolean dropped(PlanDrag.Grip grip, int gap) {
        if (grip.kind == PlanDrag.Kind.PLAN) return movePlan(grip.at, gap);
        if (grip.kind == PlanDrag.Kind.STEP) return moveSteps(grip.at, grip.count, gap);
        insertStep(grip.id, gap);
        return true;
    }

    /**
     * The planner's views (Your colonies, Known planets) show ({@link PlannerViews#shown}): terraforming is on, and the
     * Terraforming Control is unlocked (with AoTD: researched) or the player has a plan.
     */
    boolean plannerShown() {
        return PlannerViews.shown(DtiSettings.on(Area.TERRAFORMING.setting), Unlocks.unlocked(DtiData.CONTROL), plans != null && !plans.isEmpty());
    }

    Ui.Lists lists() {
        if (lists == null) lists = new Ui.Lists();
        return lists;
    }

    // ---- the planner ----

    private void pick(Pick p) {
        payShort = null;
        String kind = p.kind;
        DraftHistory.Snapshot was = snapshot();
        MarketAPI market = colonyId == null ? null : Global.getSector().getEconomy().getMarket(colonyId);
        List<String> list = draft != null ? draft : colonyId != null && plans().containsKey(colonyId) ? steps(colonyId) : null;
        int at = p.kind.equals(REMOVE) || p.kind.equals(PAY) ? Integer.parseInt(p.value) : -1;
        // A plan the player starts, changes, pauses, resumes or pays for is the player's from now on.
        if (p.kind.equals(START) || p.kind.equals(PAY)) touched(colonyId);
        if (p.kind.equals(PAUSE) || p.kind.equals(RESUME)) touched(p.value);
        switch (p.kind) {
            case COLONY:
                open(p.value);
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
                Set<String> now = Terraform.conditionIds(market), end = end(market, list);
                String condition = p.value.substring(p.value.indexOf(':') + 1);
                boolean wanted = !CustomGoal.has(condition, end, customHave(), customWithout());
                if (p.kind.equals(CUSTOM_LEVEL)) CustomGoal.click(p.value, now, end, customRows(), customHave(), customWithout());
                else if (p.kind.equals(CUSTOM_ADD)) CustomGoal.add(condition, end, customRows(), customHave(), customWithout());
                else CustomGoal.remove(condition, end, customHave(), customWithout());
                // Nothing is chosen any more and the colony has no plan: as before the first click.
                if (customHave().isEmpty() && customWithout().isEmpty() && !plans().containsKey(colonyId)) {
                    draft = null;
                    draftChange = chosen = false;
                    break;
                }
                // The plan for the new choices at once, with the fewest steps, as Custom; it changes the colony's plan.
                Survey.Result found = Planner.reach(market, customHave(), customWithout(), true);
                // The condition is free, but the other choices bring it to the state it had: the click asks for the other one.
                if (found != null && found.lowest != null && wanted != CustomGoal.has(condition, found.lowest.conditions, customHave(), customWithout())) {
                    if (!wanted) customWithout().add(condition);
                    else if (p.kind.equals(CUSTOM_LEVEL)) CustomGoal.click(p.value, now, found.lowest.conditions, customRows(), customHave(), customWithout());
                    else customHave().add(condition);
                    found = Planner.reach(market, customHave(), customWithout(), true);
                }
                if (draft == null && plans().containsKey(colonyId)) draftChange = true;
                draft = Planner.afterRunning(market, found == null || found.lowest == null ? new ArrayList<String>() : found.lowest.structures());
                newDraft();
                draftGoal = Planner.CUSTOM;
                break;
            case ADD:
                editable().add(p.value);
                toCustom();
                news().adding(draft.size() - 1);
                showAdded = true;
                break;
            case UNDO:
                DraftHistory.Snapshot before = history().undo();
                if (before == null) break;
                draft = before.draft();
                draftGoal = before.goal;
                draftRemoved = before.removed();
                draftChange = before.change;
                chosen = before.chosen;
                customHave = before.have();
                customWithout = before.without();
                break;
            case TAB:
                conditionsTab = p.value.equals(CONDITIONS);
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
                Set<String> running = new LinkedHashSet<>(old);
                running.addAll(Planner.running(market));
                for (String st : running) {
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
        if (draft == null) history().clear();
        else if (CHANGES.contains(kind)) history().record(was, snapshot());
        if (SETTLED.contains(kind)) news().clear();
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

    /** Sets have and without to what the steps reach on the colony ({@link CustomGoal#reached}). */
    void reached(MarketAPI market, List<String> list, Set<String> have, Set<String> without) {
        Set<String> now = Terraform.conditionIds(market);
        List<DtiData.Project> rows = customRows();
        CustomGoal.reached(now, end(market, list), CustomGoal.removable(rows, now, DtiData.ladder()::marker), CustomGoal.addable(rows, now, DtiData.ladder()::marker), have, without);
    }

    /** The colony's conditions after the steps. */
    private Set<String> end(MarketAPI market, List<String> list) {
        return list == null || list.isEmpty() ? Terraform.conditionIds(market) : Planner.status(market, list, false, Planner.budget(this)).plan.conditions;
    }

    /** The project rows of every structure the planner can use. */
    static List<DtiData.Project> customRows() {
        List<DtiData.Project> rows = new ArrayList<>();
        for (DtiData.Structure st : DtiData.structures()) if (Planner.available(st)) rows.addAll(DtiData.projectsOf(st.id));
        return rows;
    }

    /**
     * What the plan still has to pay from the top down to the step at last: the Terraforming Control while it is missing
     * and not in the queue, then each step not under way; a repeat structure's later steps are in its build.
     */
    static float toPay(MarketAPI market, Planner.Status s, int last) {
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

    // ---- known planets ----

    int knownRows() {
        return Math.max(PAGE, knownShown);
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
        if (buttonId instanceof Pick && ((Pick) buttonId).kind.equals(OPEN)) {
            String id = ((Pick) buttonId).value;
            if (plannerShown() && plans().containsKey(id)) {
                page = Page.COLONIES;
                open(id);
                ui.updateUIForItem(this);
            } else openColony(id);
            return;
        }
        if (buttonId instanceof Pick && ((Pick) buttonId).kind.equals(KNOWN_MAP)) {
            // A planet nobody owns is not in the economy: it is found in the known list.
            if (known != null) for (Planner.Known k : known) if (k.market.getId().equals(((Pick) buttonId).value)) ui.showOnMap(k.market.getPrimaryEntity());
            return;
        }
        if (buttonId instanceof Pick && ((Pick) buttonId).kind.equals(SCREEN)) {
            openColony(((Pick) buttonId).value);
            return;
        }
        // A click in a list keeps its place; a new page, or a known planets filter, sort or goal, shows the top.
        if (buttonId instanceof Pick) {
            String kind = ((Pick) buttonId).kind;
            lists().keep();
            if (KNOWN_FILTERS.contains(kind)) lists().top("known");
            if (kind.equals(KNOWN_GOAL) || kind.equals(KNOWN_PLANET)) lists().top("steps");
        }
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
