package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.util.Misc;
import dti.industry.ProjectStructure;
import dti.logic.FromStorage;

import java.util.ArrayList;
import java.util.List;

/**
 * Cores and items from a player colony's storage ({@link FromStorage}), each with its own setting, for a slot that is
 * empty; a core or item already in a slot stays. Cores: once a day, the Terraforming Control and each DTI project
 * structure that is not under construction. Items: a project structure, when its project or a repeat-mode step starts,
 * so an item never goes into a project that has done part of its work.
 */
public final class AutoFit {
    private AutoFit() {}

    static void cores() {
        if (!DtiSettings.on("dti_autoFitCores")) return;
        for (MarketAPI market : Misc.getPlayerMarkets(false)) {
            CargoAPI storage = Misc.getStorageCargo(market);
            if (storage == null) continue;
            List<String> lines = new ArrayList<>();
            Industry control = market.getIndustry(DtiData.CONTROL);
            if (control != null) core(control, storage, lines);
            for (Industry i : market.getIndustries()) if (i instanceof ProjectStructure) core(i, storage, lines);
            if (lines.isEmpty()) continue;
            // The Control's upkeep cut shows at once, not on the next daily update.
            market.reapplyIndustries();
            Planner.note(market, "From storage", lines.toArray(new String[0]));
        }
    }

    private static void core(Industry i, final CargoAPI storage, List<String> lines) {
        // A running project is isBuilding() too: only a structure still being built has no slots yet.
        if (i.isBuilding() && !i.isUpgrading() || i.getAICoreId() != null) return;
        String core = FromStorage.core(id -> storage.getCommodityQuantity(id) >= 1f);
        if (core == null) return;
        storage.removeCommodity(core, 1f);
        i.setAICoreId(core);
        lines.add(Global.getSettings().getCommoditySpec(core).getName() + " went into " + i.getCurrentName());
    }

    /**
     * The project or a repeat-mode step of this structure starts: the best item of its family goes into its empty slot,
     * a copy bought from a broker before an unmarked one ({@link FromStorage#itemCopy}).
     */
    public static void item(ProjectStructure ps) {
        MarketAPI market = ps.getMarket();
        if (!DtiSettings.on("dti_autoFitItems") || ps.getSpecialItem() != null || market == null || !market.isPlayerOwned()) return;
        DtiData.Structure s = DtiData.structure(ps.getId());
        final CargoAPI storage = Misc.getStorageCargo(market);
        if (s == null || storage == null) return;
        FromStorage.Pick item = FromStorage.itemCopy(s.item, (id, data) -> storage.getQuantity(CargoAPI.CargoItemType.SPECIAL, new SpecialItemData(id, data)) >= 1f);
        if (item == null) return;
        SpecialItemData data = new SpecialItemData(item.id, item.data);
        storage.removeItems(CargoAPI.CargoItemType.SPECIAL, data, 1f);
        ps.setSpecialItem(data);
        ps.reapply();
        Planner.note(market, "From storage", Global.getSettings().getSpecialItemSpec(item.id).getName() + " went into " + ps.getCurrentName());
    }
}
