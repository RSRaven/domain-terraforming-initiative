package dti;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import dti.broker.Brokers;
import dti.logic.Area;
import lunalib.lunaSettings.LunaSettings;
import lunalib.lunaSettings.LunaSettingsListener;

public class DtiModPlugin extends BaseModPlugin {
    @Override
    public void onApplicationLoad() throws Exception {
        DtiData.load();
        ItemEffect.register();
    }

    @Override
    public void onGameLoad(boolean newGame) {
        ProjectsIntel.ensure();
        // Before the first build of this load can abort an old queued structure.
        Planner.adopt(ProjectsIntel.get());
        Planner.endFinished(ProjectsIntel.get());
        PlanetIntel.ensureAll();
        Global.getSector().addTransientScript(new CaptiveSun());
        Global.getSector().registerPlugin(new AsteroidDialog());
        Global.getSector().addTransientScript(new Planner.Daily());
        RangesTerrain.ensure();
        Global.getSector().addTransientScript(new RangesButton());
        // A save from before 0.5.5 picks its broker worlds here.
        Brokers.get();
        Global.getSector().addTransientScript(new Brokers.Daily());
        Planner.forget();
        Demiurge.teach();
        if (!LunaSettings.hasSettingsListenerOfClass(Forget.class)) LunaSettings.addSettingsListener(new Forget());
        if (!Unlocks.aotd()) return;
        if (!LunaSettings.hasSettingsListenerOfClass(TabSync.class)) LunaSettings.addSettingsListener(new TabSync());
        // AoTD rebuilds its tab list in its own onGameLoad, so sync on the first frame, after every mod has loaded.
        Global.getSector().addTransientScript(new TabSync());
    }

    /** A DTI setting changes what the planner's search can use: the kept results go. It also can offer the Demiurge or take it back. */
    static final class Forget implements LunaSettingsListener {
        @Override
        public void settingsChanged(String modId) {
            if (!DtiData.MOD_ID.equals(modId)) return;
            Planner.forget();
            Demiurge.teach();
        }
    }

    /**
     * The DTI tab of the AoTD research screen shows while at least one area is on. Each area's memory flag
     * (the otherReq of its techs) is set while its switch is on; the techs of the stations and of the hypershunt have a flag of their own.
     */
    static final class TabSync implements LunaSettingsListener, EveryFrameScript {
        private boolean done;

        static void sync() {
            if (Global.getSector() == null) return;
            MemoryAPI memory = Global.getSector().getMemoryWithoutUpdate();
            boolean any = false;
            for (Area a : Area.values()) {
                boolean on = DtiSettings.on(a.setting);
                memory.set(a.flag, on);
                any |= on;
            }
            memory.set(Stations.TECH_FLAG, Stations.researchable());
            memory.set(Hypershunts.TECH_FLAG, Hypershunts.researchable());
            memory.set(OrbitalHabitat.TECH_FLAG, OrbitalHabitat.researchable());
            AotdResearch.showTab(any);
            AotdResearch.relock();
            AotdResearch.teachItems();
        }

        @Override
        public void settingsChanged(String modId) {
            if (DtiData.MOD_ID.equals(modId)) sync();
        }

        @Override
        public void advance(float amount) {
            sync();
            done = true;
        }

        @Override
        public boolean isDone() {
            return done;
        }

        @Override
        public boolean runWhilePaused() {
            return true;
        }
    }
}
