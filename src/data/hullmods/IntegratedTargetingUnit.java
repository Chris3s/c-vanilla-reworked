package data.hullmods;

import java.util.HashMap;
import java.util.Map;

import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.impl.campaign.ids.HullMods;

public class IntegratedTargetingUnit extends BaseHullMod {

	// Range bonus - single tier now, same whether S-modded or not.
	public static Map<HullSize, Float> mag = new HashMap<>();
	static {
		mag.put(HullSize.FIGHTER, 30f);
		mag.put(HullSize.FRIGATE, 15f);
		mag.put(HullSize.DESTROYER, 30f);
		mag.put(HullSize.CRUISER, 45f);
		mag.put(HullSize.CAPITAL_SHIP, 60f);
	}

	// New base downside: top speed penalty, negated by S-mod.
	public static Map<HullSize, Float> topSpeedPenalty = new HashMap<>();
	static {
		topSpeedPenalty.put(HullSize.FIGHTER, 10f);
		topSpeedPenalty.put(HullSize.FRIGATE, 5f);
		topSpeedPenalty.put(HullSize.DESTROYER, 10f);
		topSpeedPenalty.put(HullSize.CRUISER, 15f);
		topSpeedPenalty.put(HullSize.CAPITAL_SHIP, 20f);
	}

	// S-mod: replaces the negated top speed penalty with a flux generation increase.
	public static Map<HullSize, Float> smodFluxGenBonus = new HashMap<>();
	static {
		smodFluxGenBonus.put(HullSize.FIGHTER, 5f);
		smodFluxGenBonus.put(HullSize.FRIGATE, 0f);
		smodFluxGenBonus.put(HullSize.DESTROYER, 5f);
		smodFluxGenBonus.put(HullSize.CRUISER, 10f);
		smodFluxGenBonus.put(HullSize.CAPITAL_SHIP, 15f);
	}

	public static float MANEUVERABILITY_PENALTY = 25f; // now base, not S-mod-only

	public String getDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) return "" + mag.get(HullSize.FRIGATE).intValue();
		if (index == 1) return "" + mag.get(HullSize.DESTROYER).intValue();
		if (index == 2) return "" + mag.get(HullSize.CRUISER).intValue();
		if (index == 3) return "" + mag.get(HullSize.CAPITAL_SHIP).intValue();
		if (index == 4) return "" + topSpeedPenalty.get(HullSize.FRIGATE).intValue();
		if (index == 5) return "" + topSpeedPenalty.get(HullSize.DESTROYER).intValue();
		if (index == 6) return "" + topSpeedPenalty.get(HullSize.CRUISER).intValue();
		if (index == 7) return "" + topSpeedPenalty.get(HullSize.CAPITAL_SHIP).intValue();
		if (index == 8) return "" + (int) MANEUVERABILITY_PENALTY + "%";
		return null;
	}

	public String getSModDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) return "" + smodFluxGenBonus.get(HullSize.FRIGATE).intValue();
		if (index == 1) return "" + smodFluxGenBonus.get(HullSize.DESTROYER).intValue();
		if (index == 2) return "" + smodFluxGenBonus.get(HullSize.CRUISER).intValue();
		if (index == 3) return "" + smodFluxGenBonus.get(HullSize.CAPITAL_SHIP).intValue();
		return null;
	}

	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		boolean sMod = isSMod(stats);

		stats.getBallisticWeaponRangeBonus().modifyPercent(id, mag.get(hullSize));
		stats.getEnergyWeaponRangeBonus().modifyPercent(id, mag.get(hullSize));

		// Maneuverability penalty now applies unconditionally.
		float maneuverMult = 1f - MANEUVERABILITY_PENALTY * 0.01f;
		stats.getMaxTurnRate().modifyMult(id, maneuverMult);
		stats.getTurnAcceleration().modifyMult(id, maneuverMult);
		stats.getAcceleration().modifyMult(id, maneuverMult);
		stats.getDeceleration().modifyMult(id, maneuverMult);

		if (sMod) {
			float fluxGen = smodFluxGenBonus.get(hullSize);
			stats.getBallisticWeaponFluxCostMod().modifyPercent(id, fluxGen);
			stats.getEnergyWeaponFluxCostMod().modifyPercent(id, fluxGen);
		} else {
			stats.getMaxSpeed().modifyPercent(id, -topSpeedPenalty.get(hullSize));
		}
	}


	@Override
	public boolean isApplicableToShip(ShipAPI ship) {
		return !ship.getVariant().getHullMods().contains("dedicated_targeting_core") &&
				!ship.getVariant().getHullMods().contains(HullMods.DISTRIBUTED_FIRE_CONTROL) &&
				!ship.getVariant().getHullMods().contains("advancedcore");
	}

	public String getUnapplicableReason(ShipAPI ship) {
		if (ship.getVariant().getHullMods().contains("dedicated_targeting_core")) {
			return "Incompatible with Dedicated Targeting Core";
		}
		if (ship.getVariant().getHullMods().contains("advancedcore")) {
			return "Incompatible with Advanced Targeting Core";
		}
		if (ship.getVariant().getHullMods().contains(HullMods.DISTRIBUTED_FIRE_CONTROL)) {
			return "Incompatible with Distributed Fire Control";
		}
		return null;
	}

}