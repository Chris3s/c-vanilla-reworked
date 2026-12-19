package data.hullmods;

import java.util.HashMap;
import java.util.Map;

import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.impl.hullmods.BaseLogisticsHullMod;

public class AdditionalBerthing extends BaseLogisticsHullMod {

	public static float SMOD_MULT = 2f;

	private static final Map<HullSize, Float> capacity = new HashMap<>();
	static {
		capacity.put(HullSize.FRIGATE, 50f);
		capacity.put(HullSize.DESTROYER, 100f);
		capacity.put(HullSize.CRUISER, 200f);
		capacity.put(HullSize.CAPITAL_SHIP, 400f);
	}

	private static final Map<HullSize, Float> minCrew = new HashMap<>();
	static {
		minCrew.put(HullSize.FRIGATE, 10f);
		minCrew.put(HullSize.DESTROYER, 20f);
		minCrew.put(HullSize.CRUISER, 40f);
		minCrew.put(HullSize.CAPITAL_SHIP, 80f);
	}

	private static final Map<HullSize, Float> supplies = new HashMap<>();
	static {
		supplies.put(HullSize.FRIGATE, 0.5f);
		supplies.put(HullSize.DESTROYER, 1f);
		supplies.put(HullSize.CRUISER, 2f);
		supplies.put(HullSize.CAPITAL_SHIP, 4f);
	}

	@Override
	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		boolean sMod = isSMod(stats);
		float bonus = capacity.get(hullSize);
		if (sMod) bonus *= SMOD_MULT;
		stats.getMaxCrewMod().modifyFlat(id, bonus);

		// S-mod removes the penalties
		if (!sMod) {
			stats.getMinCrewMod().modifyFlat(id, minCrew.get(hullSize));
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
		if (index == 4) return fmt(minCrew.get(HullSize.FRIGATE));
		if (index == 5) return fmt(minCrew.get(HullSize.DESTROYER));
		if (index == 6) return fmt(minCrew.get(HullSize.CRUISER));
		if (index == 7) return fmt(minCrew.get(HullSize.CAPITAL_SHIP));
		if (index == 8) return fmt(supplies.get(HullSize.FRIGATE));
		if (index == 9) return fmt(supplies.get(HullSize.DESTROYER));
		if (index == 10) return fmt(supplies.get(HullSize.CRUISER));
		if (index == 11) return fmt(supplies.get(HullSize.CAPITAL_SHIP));
		return null;
	}
}