package data.hullmods;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.combat.listeners.DamageTakenModifier;
import com.fs.starfarer.api.util.Misc;
import org.lwjgl.util.vector.Vector2f;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AcceleratedShieldEmitter extends BaseHullMod {

	public static float SHIELD_BONUS_TURN = 100f;
	public static float SHIELD_BONUS_UNFOLD = 100f;
	public static float SMOD_BONUS_TURN_RAISE = 100f; // Additional turn/raise bonus for S-Mod

	public static final float BASE_WINDOW_SEC = 0.75f;
	public static final float SMOD_WINDOW_BONUS_SEC = 0.75f; // S-Mod adds +1.0s total window
	public static final float COOLDOWN_SEC = 6f;
	public static final float DAMAGE_MULT = 0.5f; // -50% damage taken during parry window
	public static final int BONUS_ARCS = 2; // Extra arcs on top of the flux-scaled amount
	public static final int SCALED_ARCS = 9; // Arcs added on top at full flux ratio (3 + 9 = 12 max)

	// Hull-size damage maps (Base energy damage; EMP is 5x)
	public static final Map<ShipAPI.HullSize, Float> LIGHTNING_DAMAGE = new HashMap<>();
	static {
		LIGHTNING_DAMAGE.put(ShipAPI.HullSize.FIGHTER, 50f);
		LIGHTNING_DAMAGE.put(ShipAPI.HullSize.FRIGATE, 100f);
		LIGHTNING_DAMAGE.put(ShipAPI.HullSize.DESTROYER, 200f);
		LIGHTNING_DAMAGE.put(ShipAPI.HullSize.CRUISER, 400f);
		LIGHTNING_DAMAGE.put(ShipAPI.HullSize.CAPITAL_SHIP, 800f);
	}

	// Hull-size flat range additions (base range is 400 to 800)
	public static final Map<ShipAPI.HullSize, Float> RANGE_FLAT_BONUS = new HashMap<>();
	static {
		RANGE_FLAT_BONUS.put(ShipAPI.HullSize.FIGHTER, 0f);
		RANGE_FLAT_BONUS.put(ShipAPI.HullSize.FRIGATE, 0f);
		RANGE_FLAT_BONUS.put(ShipAPI.HullSize.DESTROYER, 100f);
		RANGE_FLAT_BONUS.put(ShipAPI.HullSize.CRUISER, 200f);
		RANGE_FLAT_BONUS.put(ShipAPI.HullSize.CAPITAL_SHIP, 400f);
	}

	public static Color LIGHTNING_CORE_COLOR = new Color(100, 200, 255, 220);
	public static Color LIGHTNING_FRINGE_COLOR = new Color(0, 100, 255, 180);

	// Per-ship state is stored in the ship's own custom data (BaseHullMod is shared across ships),
	// so it is garbage collected together with the ship and never leaks between battles.
	private static final String STATE_KEY = "accelerated_shield_parry_state";

	private static class ShieldParryState {
		boolean wasShieldOn = false;
		float windowTimer = 0f;
		float cooldownTimer = 0f;
		boolean windowActive = false;
		float accumulatedDamageAbsorbed = 0f;
	}

	private static ShieldParryState getState(ShipAPI ship, boolean create) {
		Object o = ship.getCustomData().get(STATE_KEY);
		if (o instanceof ShieldParryState) return (ShieldParryState) o;
		if (!create) return null;
		ShieldParryState state = new ShieldParryState();
		ship.setCustomData(STATE_KEY, state);
		return state;
	}

	private static Color getShipThrusterColor(ShipAPI ship) {
		try {
			if (ship.getEngineController() != null && !ship.getEngineController().getShipEngines().isEmpty()) {
				for (ShipEngineControllerAPI.ShipEngineAPI engine : ship.getEngineController().getShipEngines()) {
					if (engine.getEngineColor() != null) {
						Color c = engine.getEngineColor();
						// ~50% transparency (128 alpha) to blend nicely with shields and hull
						return new Color(c.getRed(), c.getGreen(), c.getBlue(), 128);
					}
				}
			}
		} catch (Exception e) {
			// Fallback if anything goes wrong
		}
		return new Color(100, 180, 255, 128); // 50% transparent light blue fallback
	}

	@Override
	public void applyEffectsBeforeShipCreation(ShipAPI.HullSize hullSize, MutableShipStatsAPI stats, String id) {
		boolean sMod = isSMod(stats);
		float bonusTurn = SHIELD_BONUS_TURN + (sMod ? SMOD_BONUS_TURN_RAISE : 0f);
		float bonusUnfold = SHIELD_BONUS_UNFOLD + (sMod ? SMOD_BONUS_TURN_RAISE : 0f);

		stats.getShieldTurnRateMult().modifyPercent(id, bonusTurn);
		stats.getShieldUnfoldRateMult().modifyPercent(id, bonusUnfold);
	}

	@Override
	public void applyEffectsAfterShipCreation(ShipAPI ship, String id) {
		if (!ship.hasListenerOfClass(AcceleratedShieldDamageListener.class)) {
			ship.addListener(new AcceleratedShieldDamageListener(ship));
		}
	}

	@Override
	public void advanceInCombat(ShipAPI ship, float amount) {
		if (Global.getCombatEngine().isPaused() || ship.isHulk()) return;

		ShieldAPI shield = ship.getShield();
		if (shield == null) return;

		ShieldParryState state = getState(ship, true);

		boolean isShieldOn = shield.isOn();

		// Cooldown tracker
		if (state.cooldownTimer > 0f) {
			state.cooldownTimer -= amount;
		}

		// Detect fresh shield activation (toggled from off to on)
		if (isShieldOn && !state.wasShieldOn) {
			if (state.cooldownTimer <= 0f) {
				state.windowActive = true;
				state.accumulatedDamageAbsorbed = 0f; // Reset damage pool for new window

				boolean sMod = ship.getVariant().getSMods() != null && ship.getVariant().getSMods().contains("acceleratedshields");
				if (sMod) {
					state.windowTimer = BASE_WINDOW_SEC + SMOD_WINDOW_BONUS_SEC;
				} else {
					state.windowTimer = BASE_WINDOW_SEC;
				}
				state.cooldownTimer = COOLDOWN_SEC + state.windowTimer;
			}
		}

		// Handle active parry window countdown & blended 50% transparent jitter
		if (state.windowActive) {
			state.windowTimer -= amount;

			float hullScale = Math.max(1.0f, ship.getCollisionRadius() / 100.0f);
			Color jitterColor = getShipThrusterColor(ship);

			ship.setJitterUnder(
					STATE_KEY,
					jitterColor,
					1.0f,
					4,
					2f * hullScale,
					4f * hullScale
			);

			if (state.windowTimer <= 0f) {
				state.windowActive = false;
				triggerRetaliationArcs(ship, state.accumulatedDamageAbsorbed);
			}
		}

		state.wasShieldOn = isShieldOn;
	}

	private void triggerRetaliationArcs(ShipAPI ship, float damageAbsorbed) {
		if (ship.isHulk() || ship.getLocation() == null) return;

		CombatEngineAPI engine = Global.getCombatEngine();
		Vector2f sourcePoint = ship.getLocation();
		ShipAPI.HullSize size = ship.getHullSize();

		// Scale ratio based on damage absorbed relative to max flux (capped at 50% max flux)
		float maxFlux = ship.getFluxTracker().getMaxFlux();
		float fluxRatio = maxFlux > 0f ? Math.min(1f, damageAbsorbed / (maxFlux * 0.5f)) : 0f;

		// Scale arc count based on flux ratio, plus bonus arcs
		int numArcs = 1 + BONUS_ARCS + Math.round(fluxRatio * SCALED_ARCS);

		// Scale range: Base 400 to 800 scaling with damage, plus flat hull-size bonus
		float baseRange = 400f + (fluxRatio * 400f);
		float flatBonus = RANGE_FLAT_BONUS.getOrDefault(size, 0f);
		float range = baseRange + flatBonus;

		// Get hull-size dependent damage values (EMP is 5x energy damage)
		float arcDamage = LIGHTNING_DAMAGE.getOrDefault(size, 20f);
		float arcEmp = arcDamage * 5f;

		CombatEntityAPI lastTarget = null;

		for (int i = 0; i < numArcs; i++) {
			List<CombatEntityAPI> validTargets = new ArrayList<>();

			List<ShipAPI> nearbyShips = engine.getShips();
			for (ShipAPI other : nearbyShips) {
				if (other == ship || other.isHulk() || other.getOwner() == ship.getOwner()) continue;
				if (other.isPhased() || other.getCollisionClass() == CollisionClass.NONE) continue;

				if (Misc.getDistanceSq(sourcePoint, other.getLocation()) <= range * range) {
					validTargets.add(other);
				}
			}

			for (MissileAPI missile : engine.getMissiles()) {
				if (missile.getOwner() == ship.getOwner()) continue;

				if (Misc.getDistanceSq(sourcePoint, missile.getLocation()) <= range * range) {
					validTargets.add(missile);
				}
			}

			if (validTargets.isEmpty()) {
				break;
			}

			// Prevent consecutive hits on the exact same target if alternatives exist
			if (validTargets.size() > 1 && lastTarget != null) {
				List<CombatEntityAPI> filteredTargets = new ArrayList<>();
				for (CombatEntityAPI target : validTargets) {
					if (target != lastTarget) {
						filteredTargets.add(target);
					}
				}
				if (!filteredTargets.isEmpty()) {
					validTargets = filteredTargets;
				}
			}

			CombatEntityAPI chosenTarget = validTargets.get(Misc.random.nextInt(validTargets.size()));
			lastTarget = chosenTarget;

			engine.spawnEmpArc(
					ship,
					sourcePoint,
					ship,
					chosenTarget,
					DamageType.ENERGY,
					arcDamage,
					arcEmp,
					100000f,
					"tachyon_lance_emp_impact",
					8f,
					LIGHTNING_CORE_COLOR,
					LIGHTNING_FRINGE_COLOR
			);
		}
	}

	public static class AcceleratedShieldDamageListener implements DamageTakenModifier {
		private final ShipAPI ship;

		public AcceleratedShieldDamageListener(ShipAPI ship) {
			this.ship = ship;
		}

		@Override
		public String modifyDamageTaken(Object param, CombatEntityAPI target, DamageAPI damage, Vector2f point, boolean shieldHit) {
			ShieldParryState state = getState(ship, false);
			if (shieldHit && state != null && state.windowActive && state.windowTimer > 0f) {
				float rawDamage = damage.getDamage();
				float reducedDamage = rawDamage * DAMAGE_MULT;
				damage.setDamage(reducedDamage);
				state.accumulatedDamageAbsorbed += (rawDamage - reducedDamage);
			}
			return null;
		}
	}

	private static String formatSeconds(float sec) {
		if (sec == Math.round(sec)) {
			int n = Math.round(sec);
			return n + (n == 1 ? " second" : " seconds");
		}
		return sec + " seconds";
	}

	@Override
	public String getDescriptionParam(int index, ShipAPI.HullSize hullSize) {
		if (index == 0) return "" + (int) SHIELD_BONUS_TURN + "%";
		if (index == 1) return "" + (int) SHIELD_BONUS_UNFOLD + "%";
		if (index == 2) return formatSeconds(BASE_WINDOW_SEC);
		if (index == 3) return "" + (int) ((1f - DAMAGE_MULT) * 100f) + "%";
		if (index == 4) return "" + (1 + BONUS_ARCS);                // minimum arcs
		if (index == 5) return "" + (1 + BONUS_ARCS + SCALED_ARCS);  // maximum arcs
		if (index == 6) return formatSeconds(COOLDOWN_SEC);
		return null;
	}

	@Override
	public String getSModDescriptionParam(int index, ShipAPI.HullSize hullSize) {
		if (index == 0) return "" + (int) SMOD_BONUS_TURN_RAISE + "%";
		if (index == 1) return formatSeconds(BASE_WINDOW_SEC + SMOD_WINDOW_BONUS_SEC);
		return null;
	}
}