package data.scripts.hullmods;

import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;

public class CustomCompStorage extends BaseHullMod {

    public static final float LOGISTICS_MULT = 0.50f;

    @Override
    public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
        stats.getCargoMod().modifyMult(id, LOGISTICS_MULT);
        stats.getMaxCrewMod().modifyMult(id, LOGISTICS_MULT);
        stats.getFuelMod().modifyMult(id, LOGISTICS_MULT);
    }

    @Override
    public String getDescriptionParam(int index, HullSize hullSize) {
        if (index == 0) return "50%";
        return null;
    }
}
