package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.impl.campaign.BaseCustomEntityPlugin;

/**
 * One of the three stations of an Orbital Habitat (custom_entities.json). It is only there to be seen, and it takes itself
 * away when its planet is gone or has no Orbital Habitat any more. On a planet with no colony the condition stays, and so do the stations.
 */
public class HabitatStation extends BaseCustomEntityPlugin {
    private transient float days;

    @Override
    public void advance(float amount) {
        days += Global.getSector().getClock().convertToDays(amount);
        if (days < 1f) return;
        days = 0f;
        LocationAPI location = entity.getContainingLocation();
        if (location == null) return;
        SectorEntityToken planet = entity.getOrbitFocus();
        // A planet that another mod took away is still the focus and keeps its market; it is only not in the location any more.
        if (planet == null || !location.getPlanets().contains(planet) || planet.getMarket() == null || !planet.getMarket().hasCondition(OrbitalHabitat.ID)) location.removeEntity(entity);
    }
}
