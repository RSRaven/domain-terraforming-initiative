package dti.broker;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import dti.ProjectsIntel;
import dti.logic.BrokerTexts;

import java.util.Set;

/**
 * The Intel note of one broker's world, in the Terraforming tab and on the map: before the unlock only the world and
 * the rumor; after it, the broker and the date of the next stock once a window has written it.
 */
public class BrokerIntel extends BaseIntelPlugin {
    private final BrokerWorld world;

    private BrokerIntel(BrokerWorld world) {
        this.world = world;
    }

    /** The world's note, made when the rumor is heard; the game writes its own "intel added" line under the talk. */
    static void ensure(BrokerWorld w, TextPanelAPI text) {
        if (w.intel != null) return;
        w.intel = new BrokerIntel(w);
        Global.getSector().getIntelManager().addIntel(w.intel, false, text);
    }

    private static BrokerTexts t() {
        return Brokers.texts();
    }

    @Override
    protected String getName() {
        return world.unlocked ? t().text("intel_unlocked_title", "world", world.name) : t().text("intel_rumor_title", "world", world.name);
    }

    @Override
    public String getIcon() {
        return world.unlocked ? world.broker.getPortraitSprite() : Global.getSettings().getSpriteName("intel", "new_planet_info");
    }

    @Override
    public Set<String> getIntelTags(SectorMapAPI map) {
        Set<String> tags = super.getIntelTags(map);
        tags.add(ProjectsIntel.TAG);
        return tags;
    }

    @Override
    public String getSortString() {
        return "3 " + world.name;
    }

    /** Hidden while the brokers or terraforming are off; it stays for when they are on again. */
    @Override
    public boolean isHidden() {
        return super.isHidden() || !Brokers.access();
    }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map) {
        MarketAPI m = world.market();
        return m == null ? null : m.getPrimaryEntity();
    }

    @Override
    protected void addBulletPoints(TooltipMakerAPI info, ListInfoMode mode) {
        info.addPara(t().text("intel_system", "system", world.system), Misc.getGrayColor(), 3f);
    }

    @Override
    public void createSmallDescription(TooltipMakerAPI info, float width, float height) {
        float opad = 10f;
        if (world.unlocked) {
            info.addPara(t().text("intel_unlocked_text", "broker", world.brokerName(), "world", world.name, "system", world.system), opad);
            if (world.newStockDate != null) info.addPara(t().text("intel_new_stock", "date", world.newStockDate), opad);
            if (world.oldWorld != null) info.addPara(t().text("intel_unlocked_moved", "broker", world.brokerName(), "oldWorld", world.oldWorld), opad);
        } else {
            String person = world.teller == null ? "man" : world.teller;
            String bar = world.barWorld == null ? world.name : world.barWorld;
            // The rumor names the world the teller named; a broker that moved since then trades elsewhere.
            String named = world.rumorWorld == null ? world.name : world.rumorWorld;
            String system = world.rumorSystem == null ? world.system : world.rumorSystem;
            info.addPara(t().text("intel_rumor_text", "barWorld", bar, "person", person, "world", named, "system", system), opad);
            if (!named.equals(world.name)) info.addPara(t().text("intel_rumor_moved", "oldWorld", named, "world", world.name), opad);
        }
    }
}
