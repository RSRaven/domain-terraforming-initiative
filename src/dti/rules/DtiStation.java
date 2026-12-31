package dti.rules;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.OptionPanelAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.impl.campaign.rulecmd.FireAll;
import com.fs.starfarer.api.util.Misc;
import dti.Belt;
import dti.Stations;
import dti.Terraform;
import dti.logic.BeltOre;
import dti.logic.StationPrice;
import org.lwjgl.input.Keyboard;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The stations in the dialogs (the dtiStation rows of data/campaign/rules.csv). Conditions: "DtiStation canMine" at an
 * asteroid, "DtiStation canRestore" at an abandoned station. Actions: mineMenu and oldMenu after every option of the menu is
 * in place, minePrice, mine, oldPrice, oldPriceLeave (where the menu has nothing to go back to), restore and back on an option.
 * mine and restore ask for the colony's name first; the player pays when the name is confirmed.
 */
public class DtiStation extends BaseCommandPlugin {
    private static final String LEAVE = "marketLeave", LAST = "dti_last";

    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null || params.isEmpty()) return false;
        String command = params.get(0).getString(memoryMap);
        if (command.equals("back")) {
            dialog.getOptionPanel().clearOptions();
            FireAll.fire(null, dialog, memoryMap, "PopulateOptions");
            return true;
        }
        if (command.equals("canRestore") || command.equals("oldMenu") || command.startsWith("oldPrice") || command.equals("restore")) return old(dialog, command);
        Belt belt = Stations.menu(dialog.getInteractionTarget());
        if (belt == null) return false;
        switch (command) {
            case "canMine":
                return true;
            case "mineMenu":
                mineMenu(dialog, belt);
                return true;
            case "minePrice":
                price(dialog, "The parts of the station travel in the holds of your fleet. The crew puts them together at this asteroid and moves in.", StationPrice.MINING, "dtiStation_mineYes", "Build the station", true);
                return true;
            case "mine":
                if (!Stations.canFound(belt)) return false;
                NameDialog.show(dialog, Stations.newName(belt), name -> {
                    if (Stations.found(belt, dialog.getInteractionTarget(), name) != null) dialog.dismiss();
                });
                return true;
            default:
                return false;
        }
    }

    private static boolean old(InteractionDialogAPI dialog, String command) {
        SectorEntityToken station = dialog.getInteractionTarget();
        if (!Stations.old(station)) return false;
        switch (command) {
            case "canRestore":
                return true;
            case "oldMenu":
                String blocked = Stations.oldBlocked(station);
                for (String option : new String[]{"dtiStation_old", "dtiStation_oldLeave"}) {
                    if (!dialog.getOptionPanel().hasOption(option)) continue;
                    dialog.getOptionPanel().setEnabled(option, blocked == null);
                    dialog.getOptionPanel().setTooltip(option, blocked != null ? blocked
                            : "A colony of size " + Stations.SIZE + " on this station, for " + Misc.getDGSCredits(StationPrice.OLD.credits) + " and goods.");
                }
                return true;
            case "oldPrice":
            case "oldPriceLeave":
                List<String> names = new ArrayList<>();
                for (String d : Stations.deposits(station)) names.add(Terraform.conditionName(d));
                price(dialog, "The power still runs, and the hull is sound. A crew can open the docks again and move in. What is in the storage stays there."
                        + (names.isEmpty() ? "" : " The colony will have: " + String.join(", ", names) + "."), StationPrice.OLD, "dtiStation_oldYes", "Restore the station", command.equals("oldPrice"));
                return true;
            case "restore":
                if (!Stations.canRestore(station)) return false;
                NameDialog.show(dialog, Stations.oldName(station), name -> {
                    if (Stations.restore(station, name)) dialog.dismiss();
                });
                return true;
            default:
                return false;
        }
    }

    /** What the belt gives, on the option and in the text. */
    private static void mineMenu(InteractionDialogAPI dialog, Belt belt) {
        BeltOre.Step s = belt.ore();
        Color h = Misc.getHighlightColor();
        String ore = BeltOre.level(s.ore), rare = BeltOre.level(s.rareOre);
        dialog.getTextPanel().addPara("Your sensors read %s ore and %s transplutonic ore in this " + belt.kind() + ".", h, ore, rare);
        OptionPanelAPI options = dialog.getOptionPanel();
        String blocked = Stations.blocked(belt);
        if (blocked != null) {
            options.setEnabled("dtiStation_mine", false);
            options.setTooltip("dtiStation_mine", blocked);
        } else {
            String[] ores = {units(s.ore, Stations.SIZE), units(s.ore, 6)}, rares = {units(s.rareOre, Stations.SIZE), units(s.rareOre, 6)};
            options.setTooltip("dtiStation_mine", "A new colony with no planet, for " + Misc.getDGSCredits(StationPrice.MINING.credits) + " and goods.\n\nIts Mining gives:\n"
                    + "Ore: " + ores[0] + " units at size " + Stations.SIZE + ", " + ores[1] + " at size 6\n"
                    + "Transplutonic ore: " + rares[0] + " units at size " + Stations.SIZE + ", " + rares[1] + " at size 6");
            options.setTooltipHighlights("dtiStation_mine", Misc.getDGSCredits(StationPrice.MINING.credits), ores[0], ores[1], rares[0], rares[1]);
            options.setTooltipHighlightColors("dtiStation_mine", h, h, h, h, h);
        }
        oneLeave(options);
    }

    /** One way out at the end of the menu of an asteroid, whatever options are in it. Works again on a menu that it already did. */
    static void oneLeave(OptionPanelAPI options) {
        // The game places a new option below the last one that was added, also when that one is gone: then the panel is broken,
        // and the game stops when it shows the dialog. So the last one stays until the new Leave stands below it.
        options.addOption("", LAST);
        for (int i = 0; i < 10 && options.hasOption(LEAVE); i++) options.removeOption(LEAVE);
        options.addOption("Leave", LEAVE);
        options.removeOption(LAST);
        options.setShortcut(LEAVE, Keyboard.KEY_ESCAPE, false, false, false, true);
    }

    private static String units(String deposit, int size) {
        int n = Stations.units(deposit, size);
        return n == 0 ? "no" : "" + n;
    }

    /** The price page: what it takes, what the fleet has, and the option that pays. */
    private static void price(InteractionDialogAPI dialog, String story, StationPrice price, String yes, String yesText, boolean back) {
        CargoAPI cargo = Global.getSector().getPlayerFleet().getCargo();
        TextPanelAPI text = dialog.getTextPanel();
        text.addPara(story);
        float credits = cargo.getCredits().get();
        text.addPara("It costs %s. You have %s.", credits < price.credits ? Misc.getNegativeHighlightColor() : Misc.getHighlightColor(),
                Misc.getDGSCredits(price.credits), Misc.getDGSCredits(credits));
        String[] ids = price.goods.keySet().toArray(new String[0]);
        int[] amounts = new int[ids.length];
        for (int i = 0; i < ids.length; i++) amounts[i] = price.goods.get(ids[i]);
        Misc.showCost(text, null, null, ids, amounts);
        OptionPanelAPI options = dialog.getOptionPanel();
        options.clearOptions();
        options.addOption(yesText, yes);
        List<String> missing = Stations.missing(price);
        if (!missing.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (String id : missing) names.add(id.equals("credits") ? id : Global.getSettings().getCommoditySpec(id).getLowerCaseName());
            options.setEnabled(yes, false);
            options.setTooltip(yes, "Your fleet does not carry enough: " + String.join(", ", names) + ".");
        }
        String out = back ? "dtiStation_back" : "defaultLeave";
        options.addOption(back ? "Go back" : "Leave", out);
        options.setShortcut(out, Keyboard.KEY_ESCAPE, false, false, false, true);
    }
}
