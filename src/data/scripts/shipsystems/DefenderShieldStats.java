package data.scripts.shipsystems;

import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript;

public class DefenderShieldStats extends BaseShipSystemScript {

	// Shield incoming damage reduction (33% taken = 67% reduction)
	public static float SHIELD_DAMAGE_TAKEN_MULT = 0.33f;

	// Percent modifiers
	public static float GENERAL_DAMAGE_PENALTY_PERCENT = -67f; // -67% to ships
	public static float PD_BONUS_PERCENT = 167f;               // Net +100% total vs missiles/fighters

	public void apply(MutableShipStatsAPI stats, String id, State state, float effectLevel) {

		// 1. Shield Defense: Takes 67% less damage
		float shieldDamageTaken = 1f - ((1f - SHIELD_DAMAGE_TAKEN_MULT) * effectLevel);
		stats.getShieldDamageTakenMult().modifyMult(id, shieldDamageTaken);

		// 0 Upkeep while system is active
		stats.getShieldUpkeepMult().modifyMult(id, 0f);

		// 2. Additive Weapon Damage Penalty (-67% at max effect)
		float generalPenalty = GENERAL_DAMAGE_PENALTY_PERCENT * effectLevel;
		stats.getBallisticWeaponDamageMult().modifyPercent(id, generalPenalty);
		stats.getEnergyWeaponDamageMult().modifyPercent(id, generalPenalty);
		stats.getMissileWeaponDamageMult().modifyPercent(id, generalPenalty);

		// 3. Additive Point Defense Bonus (+167% at max effect -> net +100% final damage)
		float pdBonus = PD_BONUS_PERCENT * effectLevel;
		stats.getDamageToMissiles().modifyPercent(id, pdBonus);
		stats.getDamageToFighters().modifyPercent(id, pdBonus);
	}

	public void unapply(MutableShipStatsAPI stats, String id) {
		stats.getShieldArcBonus().unmodify(id);
		stats.getShieldDamageTakenMult().unmodify(id);
		stats.getShieldTurnRateMult().unmodify(id);
		stats.getShieldUnfoldRateMult().unmodify(id);
		stats.getShieldUpkeepMult().unmodify(id);

		// Clean up percentage modifiers
		stats.getBallisticWeaponDamageMult().unmodify(id);
		stats.getEnergyWeaponDamageMult().unmodify(id);
		stats.getMissileWeaponDamageMult().unmodify(id);
		stats.getDamageToMissiles().unmodify(id);
		stats.getDamageToFighters().unmodify(id);
	}

	public StatusData getStatusData(int index, State state, float effectLevel) {
		if (index == 0) {
			return new StatusData("shield absorbs 3x damage", false);
		} else if (index == 1) {
			return new StatusData("ship weapon damage -67%", false);
		} else if (index == 2) {
			return new StatusData("point-defense damage +100%", false);
		}
		return null;
	}
}