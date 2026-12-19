package data.hullmods;

import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.impl.hullmods.BaseLogisticsHullMod;

public class AugmentedEngines extends BaseLogisticsHullMod {
	private static int BURN_LEVEL_BONUS = 2;
	private static int SMOD_BURN_LEVEL_BONUS = 1;

	private static float VENT_RATE_PENALTY = 25f;      // -25% vent speed
	private static float OVERLOAD_TIME_BONUS = 20f;    // +20% overload duration

	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		boolean sMod = isSMod(stats);
		stats.getMaxBurnLevel().modifyFlat(id, BURN_LEVEL_BONUS + (sMod ? SMOD_BURN_LEVEL_BONUS : 0));
		stats.getVentRateMult().modifyMult(id, 1f - VENT_RATE_PENALTY * 0.01f);
		stats.getOverloadTimeMod().modifyMult(id, 1f + OVERLOAD_TIME_BONUS * 0.01f);
	}

	public String getSModDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) return "+" + SMOD_BURN_LEVEL_BONUS;
		return null;
	}

	public String getDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) return "" + BURN_LEVEL_BONUS;
		if (index == 1) return "" + (int) OVERLOAD_TIME_BONUS + "%";
		if (index == 2) return "" + (int) VENT_RATE_PENALTY + "%";
		return null;
	}

}