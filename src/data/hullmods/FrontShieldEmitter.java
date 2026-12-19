package data.hullmods;

import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShieldAPI;
import com.fs.starfarer.api.combat.ShieldAPI.ShieldType;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;

public class FrontShieldEmitter extends BaseHullMod {

	public static float ARC_BONUS = 60f; // Flat +60 degrees
	public static float UPKEEP_BONUS = 20f; // -20% flux upkeep
	public static float EXTRA_STAT_BONUS = 0f;

	public static float SMOD_SHIELD_BONUS = 5f; // -5% shield damage taken

	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		stats.getShieldArcBonus().modifyFlat(id, ARC_BONUS);
		stats.getShieldUpkeepMult().modifyMult(id, 1f - UPKEEP_BONUS * 0.01f);

		// Placeholder for extra stat application logic if needed in the future:
		// stats.getSomeOtherStat().modifyPercent(id, EXTRA_STAT_BONUS);

		boolean sMod = isSMod(stats);
		if (sMod) {
			stats.getShieldDamageTakenMult().modifyMult(id, 1f - SMOD_SHIELD_BONUS * 0.01f);
		}
	}

	public void applyEffectsAfterShipCreation(ShipAPI ship, String id) {
		ShieldAPI shield = ship.getShield();
		if (shield != null) {
			shield.setType(ShieldType.FRONT);
		}
	}

	public String getDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) return "" + (int) ARC_BONUS; // Displays flat arc boost
		if (index == 1) return "" + (int) UPKEEP_BONUS + "%"; // Displays upkeep reduction %
		return null;
	}

	public String getSModDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) return "" + (int) SMOD_SHIELD_BONUS + "%";
		return null;
	}

	public boolean isApplicableToShip(ShipAPI ship) {
		if (ship.getVariant().hasHullMod("frontemitter") && ship.getShield() != null) return true;
		return ship != null && ship.getShield() != null && ship.getShield().getType() == ShieldType.OMNI &&
				!ship.getVariant().getHullMods().contains("adaptiveshields");

	}

	public String getUnapplicableReason(ShipAPI ship) {
		if (ship == null || ship.getShield() == null) {
			return "Ship has no shields";
		}

		if (ship.getShield().getType() == ShieldType.FRONT) {
			return "Ship already has front shields";
		}

		if (ship.getVariant().getHullMods().contains("adaptiveshields")) {
			return "Incompatible with Shield Conversion - Omni";
		}

		return null;
	}
}