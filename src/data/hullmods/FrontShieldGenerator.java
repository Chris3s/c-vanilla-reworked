package data.hullmods;

import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShieldAPI;
import com.fs.starfarer.api.combat.ShieldAPI.ShieldType;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.impl.campaign.ids.HullMods;

public class FrontShieldGenerator extends BaseHullMod {

	public static float EFFICIENCY = 1.2f;
	public static float SMOD_EFFICIENCY = 1.0f;
	public static float SHIELD_ARC = 90f;
	public static float SPEED_MULT = 1.0f;

	@Override
	public void applyEffectsAfterShipCreation(ShipAPI ship, String id) {
		ShieldAPI shield = ship.getShield();
		if (shield == null) {
			float efficiency = isSMod(ship) ? SMOD_EFFICIENCY : EFFICIENCY;
			ship.setShield(ShieldType.FRONT, 0.5f, efficiency, SHIELD_ARC);
		}
	}

	@Override
	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		stats.getMaxSpeed().modifyMult(id, SPEED_MULT);
	}

	@Override
	public String getDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) {
			return "" + (int) SHIELD_ARC;
		}
		if (index == 1) {
			return "" + (int) Math.round((1f - SPEED_MULT) * 100f) + "%";
		}
		return null;
	}

	@Override
	public String getSModDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) {
			return "" + String.format("%.1f", SMOD_EFFICIENCY);
		}
		return null;
	}

	@Override
	public boolean isApplicableToShip(ShipAPI ship) {
		if (ship != null && ship.getVariant().getHullMods().contains(HullMods.SHIELD_SHUNT)) {
			return false;
		}
		return ship != null && ship.getHullSpec().getDefenseType() == ShieldType.NONE;
	}

	@Override
	public String getUnapplicableReason(ShipAPI ship) {
		if (ship != null && ship.getVariant().getHullMods().contains(HullMods.SHIELD_SHUNT)) {
			return "Incompatible with Shield Shunt";
		}
		if (ship != null && ship.getHullSpec().getDefenseType() == ShieldType.PHASE) {
			return "Ship can not have shields";
		}
		return "Ship already has shields";
	}
}