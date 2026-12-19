package data.hullmods;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin;
import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.util.Misc;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class IllAdvised extends BaseHullMod {

	private static final float WEAPON_MALFUNCTION_PROB = 0.05f;

	@Override
	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		float effect = stats.getDynamic().getValue(Stats.DMOD_EFFECT_MULT);

		// Standard weapon malfunction chance scaled by D-mod mitigation stats
		stats.getWeaponMalfunctionChance().modifyFlat(id, WEAPON_MALFUNCTION_PROB * effect);

		// Critical malfunction chance removed to prevent mount destruction
	}

	@Override
	public void advanceInCombat(ShipAPI ship, float amount) {
		CombatEngineAPI engine = Global.getCombatEngine();
		if (engine == null) return;

		// Attach the internal tracking plugin once per battle
		String key = "ill_advised_listener_" + engine.hashCode();
		if (!engine.getCustomData().containsKey(key)) {
			engine.getCustomData().put(key, true);
			engine.addPlugin(new IllAdvisedMalfunctionListener());
		}
	}

	@Override
	public String getDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) return "50%";
		if (index == 1) return "3-10x";
		return null;
	}

	// --- EMBEDDED COMBAT LISTENER ---
	public static class IllAdvisedMalfunctionListener extends BaseEveryFrameCombatPlugin {

		private Map<WeaponAPI, Float> penalizedWeapons = new HashMap<>();
		private Set<WeaponAPI> evaluatedWeapons = new HashSet<>();
		private Map<WeaponAPI, Float> previousWeaponHealth = new HashMap<>();

		@Override
		public void advance(float amount, List<InputEventAPI> events) {
			CombatEngineAPI engine = Global.getCombatEngine();
			if (engine == null || engine.isPaused()) return;

			if (engine.isCombatOver()) {
				penalizedWeapons.clear();
				evaluatedWeapons.clear();
				previousWeaponHealth.clear();
				return;
			}

			for (ShipAPI ship : engine.getShips()) {
				if (ship == null || !ship.isAlive()) continue;
				if (ship.getVariant() == null || !ship.getVariant().hasHullMod("ill_advised")) continue;

				for (WeaponAPI weapon : ship.getAllWeapons()) {
					float currentHealth = weapon.getCurrHealth();
					float prevHealth = previousWeaponHealth.containsKey(weapon) ? previousWeaponHealth.get(weapon) : currentHealth;

					// --- 1. DETECT NATIVE MALFUNCTION vs COMBAT DAMAGE ---
					if (weapon.isDisabled()) {
						if (!evaluatedWeapons.contains(weapon)) {
							evaluatedWeapons.add(weapon); // Evaluate once per failure cycle

							// Filter: Spontaneous malfunctions disable mounts directly from high health
							boolean isSpontaneousMalfunction = (prevHealth >= weapon.getMaxHealth() * 0.8f);

							if (isSpontaneousMalfunction) {
								// 50% chance to trigger extended repair penalty
								if (Math.random() < 0.50) {

									/*
									 * WEIGHTED RANDOM MULTIPLIER (3x to 10x):
									 * Squaring Math.random() skews results heavily toward 0.0 (making 3x most common)
									 * and 1.0 rare (making 10x least common).
									 */
									float skew = (float) Math.pow(Math.random(), 2);
									float multiplier = 3f + (skew * 7f); // Yields a float between 3.0 and 10.0

									float baseRepairTime = 10f; // Standard repair baseline duration

									// Convert multiplier to extra delay: (Mult - 1) * Base Time
									float extraDelay = (multiplier - 1f) * baseRepairTime;

									penalizedWeapons.put(weapon, extraDelay);

									// COMBAT FEEDBACK
									engine.addFloatingText(
											ship.getLocation(),
											String.format("%.1fx REPAIR LOCK: %s", multiplier, weapon.getDisplayName()),
											18f,
											Misc.getNegativeHighlightColor(),
											ship,
											1f,
											1f
									);
								}
							}
						}
					} else {
						// Reset evaluation tracker once weapon is back online
						evaluatedWeapons.remove(weapon);
					}

					previousWeaponHealth.put(weapon, currentHealth);

					// --- 2. ENFORCE EXTENDED REPAIR TIME ---
					if (penalizedWeapons.containsKey(weapon)) {
						float extraTime = penalizedWeapons.get(weapon);

						if (extraTime > 0) {
							weapon.setCurrHealth(0f); // Hold health at 0 to freeze repair
							penalizedWeapons.put(weapon, extraTime - amount);
						} else {
							penalizedWeapons.remove(weapon);
						}
					}
				}
			}
		}
	}
}