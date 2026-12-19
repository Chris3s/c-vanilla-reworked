package data.scripts.hullmods;

import java.util.ArrayList;
import java.util.List;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.loading.FighterWingSpecAPI;

public class HangarMaintenance extends BaseHullMod {

	public static final float OP_COST_MULTIPLIER = 1.5f; // 50% increase
	public static final int OP_PER_MAINTENANCE_PENALTY = 6; // 1 monthly supply cost per 6 OP
	public static final int MIN_MAINTENANCE_PENALTY = 1; // at least 1 point if wings are fitted

	/**
	 * Helper method to fetch equipped fighter wings, skipping empty bays.
	 */
	public static List<String> getFighterWings(MutableShipStatsAPI stats) {
		if (stats.getVariant() != null) {
			int baseBays = (int) Math.round(stats.getNumFighterBays().getBaseValue());
			if (baseBays <= 0) {
				return stats.getVariant().getFittedWings();
			} else {
				List<String> result = new ArrayList<>();
				for (String wingId : stats.getVariant().getFittedWings()) {
					if (baseBays > 0) {
						baseBays--;
						continue;
					}
					if (wingId != null && !wingId.isEmpty()) {
						result.add(wingId);
					}
				}
				return result;
			}
		}
		return new ArrayList<>();
	}

	/**
	 * Calculates the total fighter OP cost with the 50% increase (rounded up).
	 */
	public static int getAdjustedFighterTotalOP(MutableShipStatsAPI stats) {
		float totalOp = 0f;
		for (String wingId : getFighterWings(stats)) {
			FighterWingSpecAPI spec = Global.getSettings().getFighterWingSpec(wingId);
			if (spec != null) {
				float baseCost = spec.getOpCost(stats);
				totalOp += Math.ceil(baseCost * OP_COST_MULTIPLIER);
			}
		}
		return (int) totalOp;
	}

	@Override
	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		stats.getDynamic().getMod(Stats.FIGHTER_COST_MOD).modifyPercent(id, 50f);
		stats.getDynamic().getMod(Stats.BOMBER_COST_MOD).modifyPercent(id, 50f);
		stats.getDynamic().getMod(Stats.INTERCEPTOR_COST_MOD).modifyPercent(id, 50f);
		stats.getDynamic().getMod(Stats.SUPPORT_COST_MOD).modifyPercent(id, 50f);

		List<String> wings = getFighterWings(stats);
		if (wings.isEmpty()) {
			return;
		}

		int adjustedTotalOP = getAdjustedFighterTotalOP(stats);

		int maintenancePenalty = adjustedTotalOP / OP_PER_MAINTENANCE_PENALTY;
		if (maintenancePenalty < MIN_MAINTENANCE_PENALTY) {
			maintenancePenalty = MIN_MAINTENANCE_PENALTY;
		}

		if (maintenancePenalty > 0) {
			stats.getSuppliesPerMonth().modifyFlat(id, maintenancePenalty);
		}
	}

	@Override
	public boolean affectsOPCosts() {
		return true;
	}

	@Override
	public boolean isApplicableToShip(ShipAPI ship) {
		return ship != null && ship.getHullSpec().getFighterBays() > 0;
	}

	@Override
	public String getUnapplicableReason(ShipAPI ship) {
		if (ship != null && ship.getHullSpec().getFighterBays() <= 0) {
			return "Ship does not have fighter bays.";
		}
		return super.getUnapplicableReason(ship);
	}

	@Override
	public String getDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) return "1";                      // Replaces the first %s (monthly supply cost increase)
		if (index == 1) return "" + OP_PER_MAINTENANCE_PENALTY; // Replaces the second %s (6 ordnance points)
		if (index == 2) return "50%";                    // Replaces the third %s (50% OP increase)
		return null;
	}
}