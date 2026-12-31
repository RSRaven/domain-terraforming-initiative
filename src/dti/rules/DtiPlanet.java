package dti.rules;

import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.OptionPanelAPI;
import com.fs.starfarer.api.campaign.RepLevel;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.util.Misc;
import dti.Belt;
import dti.Demiurge;
import dti.logic.BeltOre;
import org.lwjgl.input.Keyboard;

import java.awt.Color;
import java.util.List;
import java.util.Map;

/**
 * The Demiurge in the menu of an asteroid (the dtiPlanet rows of data/campaign/rules.csv). Condition: canMake. Actions: menu
 * after every option of the menu is in place, page, and make, which asks for the planet's name first; nothing happens before
 * the name is confirmed. The page goes back with the option of the mining station's page.
 */
public class DtiPlanet extends BaseCommandPlugin {
    private static final String MAKE = "dtiPlanet_make", YES = "dtiPlanet_makeYes", BACK = "dtiStation_back";

    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null || params.isEmpty()) return false;
        Belt belt = Demiurge.menu(dialog.getInteractionTarget());
        if (belt == null) return false;
        switch (params.get(0).getString(memoryMap)) {
            case "canMake":
                return true;
            case "menu":
                String blocked = Demiurge.blocked(belt);
                dialog.getOptionPanel().setEnabled(MAKE, blocked == null);
                dialog.getOptionPanel().setTooltip(MAKE, blocked != null ? blocked : "The Demiurge turns this " + belt.kind() + " into a planet. The next page shows the ore it gets.");
                DtiStation.oneLeave(dialog.getOptionPanel());
                return true;
            case "page":
                page(dialog, belt);
                return true;
            case "make":
                if (Demiurge.blocked(belt) != null) return false;
                NameDialog.show(dialog, "Planet name:", "You can change it when you found a colony there.", Demiurge.newName(belt), name -> {
                    if (Demiurge.create(belt, dialog.getInteractionTarget(), name) != null) dialog.dismiss();
                });
                return true;
            default:
                return false;
        }
    }

    /** The ore the planet gets, and what it means for the mining stations of the belt. */
    private static void page(InteractionDialogAPI dialog, Belt belt) {
        TextPanelAPI text = dialog.getTextPanel();
        Color h = Misc.getHighlightColor(), bad = Misc.getNegativeHighlightColor();
        Demiurge.World w = Demiurge.world(belt);
        text.addPara("The Demiurge takes its place among the rocks and opens its ring. It pulls in the whole " + belt.kind() + " and presses it into one world.");
        String rare = w.ore.rareOre == null ? "none" : BeltOre.level(w.ore.rareOre);
        if (w.parent == null) text.addPara("Ore of the new planet: %s. Transplutonic ore: %s.", h, BeltOre.level(w.ore.ore), rare);
        else text.addPara("Ore of the new moon of %s: %s. Transplutonic ore: %s.", h, w.parent.getName(), BeltOre.level(w.ore.ore), rare);
        for (SectorEntityToken s : belt.stations()) {
            text.addPara((Demiurge.own(s) ? "Your station " + s.getName() : s.getName() + ", a station of " + s.getMarket().getFaction().getDisplayNameWithArticle() + ",")
                    + " mines this " + belt.kind() + ". It stays, but it loses all its ore for good.", bad);
        }
        if (Demiurge.loss() < 0) for (FactionAPI f : Demiurge.enemies(belt)) {
            boolean war = RepLevel.getLevelFor(Demiurge.standingAfter(f)).isAtBest(RepLevel.HOSTILE);
            text.addPara(war ? "This is an act of war against " + f.getDisplayNameWithArticle() + "." : Misc.ucFirst(f.getDisplayNameWithArticle()) + " will call this theft.", bad);
        }
        OptionPanelAPI options = dialog.getOptionPanel();
        options.clearOptions();
        options.addOption("Make the planet", YES);
        options.addOption("Go back", BACK);
        options.setShortcut(BACK, Keyboard.KEY_ESCAPE, false, false, false, true);
    }
}
