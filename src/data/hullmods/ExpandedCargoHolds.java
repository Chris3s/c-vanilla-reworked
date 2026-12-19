package data.hullmods;

import java.util.HashMap;
import java.util.Map;

import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.impl.hullmods.BaseLogisticsHullMod;

public class ExpandedCargoHolds extends BaseLogisticsHullMod {

	public static float SMOD_MULT = 2f;

	private static final Map<HullSize, Float> capacity = new HashMap<>();
	static {
		capacity.put(HullSize.FRIGATE, 40f);
		capacity.put(HullSize.DESTROYER, 80f);
		capacity.put(HullSize.CRUISER, 160f);
		capacity.put(HullSize.CAPITAL_SHIP, 320f);
	}

	private static final Map<HullSize, Float> supplies = new HashMap<>();
	static {
		supplies.put(HullSize.FRIGATE, 1f);
		supplies.put(HullSize.DESTROYER, 2f);
		supplies.put(HullSize.CRUISER, 4f);
		supplies.put(HullSize.CAPITAL_SHIP, 8f);
	}

	@Override
	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		boolean sMod = isSMod(stats);
		float bonus = capacity.get(hullSize);
		if (sMod) bonus *= SMOD_MULT;
		stats.getCargoMod().modifyFlat(id, bonus);

		// S-mod removes the penalties
		if (!sMod) {
			stats.getSuppliesPerMonth().modifyFlat(id, supplies.get(hullSize));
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
		if (index == 4) return fmt(supplies.get(HullSize.FRIGATE));
		if (index == 5) return fmt(supplies.get(HullSize.DESTROYER));
		if (index == 6) return fmt(supplies.get(HullSize.CRUISER));
		if (index == 7) return fmt(supplies.get(HullSize.CAPITAL_SHIP));
		return null;
	}
}