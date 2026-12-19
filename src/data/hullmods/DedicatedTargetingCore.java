package data.hullmods;

import java.util.HashMap;
import java.util.Map;

import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.impl.campaign.ids.HullMods;

public class DedicatedTargetingCore extends BaseHullMod {

	// Rebalanced: range curve updated to fractional tiers (7.5/15/22.5/30%).
	public static Map<HullSize, Float> mag = new HashMap<>();
	static {
		mag.put(HullSize.FIGHTER, 15f);
		mag.put(HullSize.FRIGATE, 7.5f);
		mag.put(HullSize.DESTROYER, 15f);
		mag.put(HullSize.CRUISER, 22.5f);
		mag.put(HullSize.CAPITAL_SHIP, 30f);
	}

	public static float RECOIL_REDUCTION = 20f;
	public static float TURRET_TURN_RATE_BONUS = 20f;
	public static float PROJECTILE_VELOCITY_BONUS = 15f;

	public static float SMOD_MULT = 2f;

	private static String formatNumber(float v) {
		if (v == Math.floor(v)) return "" + (int) v;
		return "" + v;
	}

	public String getDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) return formatNumber(mag.get(HullSize.FRIGATE));
		if (index == 1) return formatNumber(mag.get(HullSize.DESTROYER));
		if (index == 2) return formatNumber(mag.get(HullSize.CRUISER));
		if (index == 3) return formatNumber(mag.get(HullSize.CAPITAL_SHIP));
		if (index == 4) return "" + (int) RECOIL_REDUCTION + "%";
		if (index == 5) return "" + (int) TURRET_TURN_RATE_BONUS + "%";
		if (index == 6) return "" + (int) PROJECTILE_VELOCITY_BONUS + "%";
		return null;
	}

	public String getSModDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) return "" + (int) Math.round(RECOIL_REDUCTION * SMOD_MULT) + "%";
		if (index == 1) return "" + (int) Math.round(TURRET_TURN_RATE_BONUS * SMOD_MULT) + "%";
		if (index == 2) return "" + (int) Math.round(PROJECTILE_VELOCITY_BONUS * SMOD_MULT) + "%";
		return null;
	}

	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		boolean sMod = isSMod(stats);
		float gunneryMult = sMod ? SMOD_MULT : 1f;

		stats.getBallisticWeaponRangeBonus().modifyPercent(id, mag.get(hullSize));
		stats.getEnergyWeaponRangeBonus().modifyPercent(id, mag.get(hullSize));

		stats.getWeaponTurnRateBonus().modifyPercent(id, TURRET_TURN_RATE_BONUS * gunneryMult);

		float recoilMult = 1f - (RECOIL_REDUCTION * gunneryMult) * 0.01f;
		stats.getMaxRecoilMult().modifyMult(id, recoilMult);
		stats.getRecoilPerShotMult().modifyMult(id, recoilMult);

		stats.getBallisticProjectileSpeedMult().modifyPercent(id, PROJECTILE_VELOCITY_BONUS * gunneryMult);

		stats.getEnergyProjectileSpeedMult().modifyPercent(id, PROJECTILE_VELOCITY_BONUS * gunneryMult);
	}

	@Override
	public boolean isApplicableToShip(ShipAPI ship) {
		return !ship.getVariant().getHullMods().contains("targetingunit") &&
				!ship.getVariant().getHullMods().contains(HullMods.DISTRIBUTED_FIRE_CONTROL) &&
				!ship.getVariant().getHullMods().contains("advancedcore");
	}


	public String getUnapplicableReason(ShipAPI ship) {
		if (ship.getVariant().getHullMods().contains("targetingunit")) {
			return "Incompatible with Integrated Targeting Unit";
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