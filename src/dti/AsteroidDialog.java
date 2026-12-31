package dti;

import com.fs.starfarer.api.PluginPick;
import com.fs.starfarer.api.campaign.AsteroidAPI;
import com.fs.starfarer.api.campaign.BaseCampaignPlugin;
import com.fs.starfarer.api.campaign.InteractionDialogPlugin;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.RuleBasedInteractionDialogPluginImpl;

/**
 * Opens the rules dialog at an asteroid where a mining station can be founded, or which a Demiurge in the fleet can use. Nexerelin and DIY Planets open the same dialog
 * with the same $isAsteroid, so it does not matter whose pick the game takes: all the options show in it.
 */
public class AsteroidDialog extends BaseCampaignPlugin {
    @Override
    public String getId() {
        return "dti_asteroid_dialog";
    }

    @Override
    public boolean isTransient() {
        return true;
    }

    @Override
    public void updateEntityFacts(SectorEntityToken entity, MemoryAPI memory) {
        if (entity instanceof AsteroidAPI) memory.set("$isAsteroid", true, 0f);
    }

    @Override
    public PluginPick<InteractionDialogPlugin> pickInteractionDialogPlugin(SectorEntityToken target) {
        if (!(target instanceof AsteroidAPI) || Stations.menu(target) == null && Demiurge.menu(target) == null) return null;
        return new PluginPick<InteractionDialogPlugin>(new RuleBasedInteractionDialogPluginImpl(), PickPriority.MOD_GENERAL);
    }
}
