package data.hullmods;

import java.util.HashMap;
import java.util.Map;

import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.impl.hullmods.BaseLogisticsHullMod;

public class AuxiliaryFuelTanks extends BaseLogisticsHullMod {

	public static float SMOD_MULT = 2f;

	private static final Map<HullSize, Float> capacity = new HashMap<>();
	static {
		capacity.put(HullSize.FRIGATE, 30f);
		capacity.put(HullSize.DESTROYER, 70f);
		capacity.put(HullSize.CRUISER, 110f);
		capacity.put(HullSize.CAPITAL_SHIP, 300f);
	}

	private static final Map<HullSize, Float> fuelUse = new HashMap<>();
	static {
		fuelUse.put(HullSize.FRIGATE, 0.25f);
		fuelUse.put(HullSize.DESTROYER, 0.5f);
		fuelUse.put(HullSize.CRUISER, 1.25f);
		fuelUse.put(HullSize.CAPITAL_SHIP, 2.0f);
	}

	@Override
	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		boolean sMod = isSMod(stats);
		float bonus = capacity.get(hullSize);
		if (sMod) bonus *= SMOD_MULT;
		stats.getFuelMod().modifyFlat(id, bonus);

		// S-mod removes the penalties
		if (!sMod) {
			stats.getFuelUseMod().modifyFlat(id, fuelUse.get(hullSize));
		}
	}

	private static String fmt(float v) {
		if (v == (int) v) return "" + (int) v;
		return "" + v;
	}

	@Override
	public String getDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) return fmt(capacity.get(HullSize.FRIGATE));
		if (index == 1) return fmt(capacity.get(HullSize.DESTROYER));
		if (index == 2) return fmt(capacity.get(HullSize.CRUISER));
		if (index == 3) return fmt(capacity.get(HullSize.CAPITAL_SHIP));
		if (index == 4) return fmt(fuelUse.get(HullSize.FRIGATE));
		if (index == 5) return fmt(fuelUse.get(HullSize.DESTROYER));
		if (index == 6) return fmt(fuelUse.get(HullSize.CRUISER));
		if (index == 7) return fmt(fuelUse.get(HullSize.CAPITAL_SHIP));
		return null;
	}
}