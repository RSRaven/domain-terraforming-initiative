package dti.console;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import dti.Belt;
import dti.Stations;
import dti.logic.BeltOre;
import org.lazywizard.console.BaseCommand;
import org.lazywizard.console.CommonStrings;
import org.lazywizard.console.Console;

import java.util.List;

/** DTI_Belts: the asteroid belts and fields of this system, and what a mining station gets in each. */
public class DtiBelts implements BaseCommand {
    @Override
    public CommandResult runCommand(String args, CommandContext context) {
        if (!context.isInCampaign()) {
            Console.showMessage(CommonStrings.ERROR_CAMPAIGN_ONLY);
            return CommandResult.WRONG_CONTEXT;
        }
        List<Belt> belts = Belt.in(Global.getSector().getPlayerFleet().getContainingLocation());
        if (belts.isEmpty()) Console.showMessage("No asteroid belt or field here.");
        for (Belt b : belts) Console.showMessage(line(b));
        return CommandResult.SUCCESS;
    }

    static String line(Belt b) {
        BeltOre.Step s = b.ore();
        SectorEntityToken station = b.station();
        return (b.field() ? "Field " : "Belt ") + b.entity().getId() + ": " + b.rocks() + " rocks | "
                + (s == null ? "no row in belt_ore.csv" : s.ore + ", " + s.rareOre + " | size 3: " + Stations.units(s.ore, 3) + " / " + Stations.units(s.rareOre, 3)
                + ", size 6: " + Stations.units(s.ore, 6) + " / " + Stations.units(s.rareOre, 6))
                + " | " + (station == null ? "free" : "has " + station.getName());
    }
}
