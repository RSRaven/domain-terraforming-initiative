package dti;

import com.fs.starfarer.api.campaign.CargoTransferHandlerAPI;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.campaign.impl.items.GenericSpecialItemPlugin;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import dti.logic.BrokerRules;

/**
 * The cargo plugin of the 24 DTI items (data/campaign/special_items.csv): the game's own, plus one grey line on an item
 * bought from a broker. The game's tooltip hands the item effect an item without its data, so the effect cannot see the
 * mark here; the line goes just before the value line that ends the tooltip. The install menu and the building tooltip
 * hand the effect the real data, and {@link ItemEffect} adds the line there.
 */
public class DtiItemPlugin extends GenericSpecialItemPlugin {
    @Override
    protected void addCostLabel(TooltipMakerAPI tooltip, float pad, CargoTransferHandlerAPI transferHandler, Object stackSource) {
        SpecialItemData data = stack == null ? null : stack.getSpecialDataIfSpecial();
        if (data != null && BrokerRules.marked(data.getData())) tooltip.addPara(ItemEffect.markLine(), Misc.getGrayColor(), pad);
        super.addCostLabel(tooltip, pad, transferHandler, stackSource);
    }
}
