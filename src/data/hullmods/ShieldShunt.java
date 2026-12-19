package data.hullmods;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ArmorGridAPI;
import com.fs.starfarer.api.combat.BeamAPI;
import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatEntityAPI;
import com.fs.starfarer.api.combat.DamageAPI;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShieldAPI.ShieldType;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.listeners.DamageTakenModifier;
import com.fs.starfarer.api.impl.campaign.ids.HullMods;
import org.lwjgl.util.vector.Vector2f;

import java.awt.Color;
import java.util.LinkedList;
import java.util.Queue;

public class ShieldShunt extends BaseHullMod {

	private static final String MOD_ID = "shield_shunt";

	// Configurable Constants (Mirrors CSV parameters)
	public static float COOLDOWN_DURATION = 12.0f; // Cooldown / repair duration in seconds
	public static float SMOD_ARMOR_BONUS = 20f;   // S-Mod armor bonus percentage

	// Timing & Balancing Constants
	private static final float ACTIVE_DURATION = 3.0f;
	private static final float FADE_DURATION = 0.5f;
	private static final float ROLLING_WINDOW = 0.35f;
	private static final float REGEN_CONVERSION = 0.25f;
	private static final float DAMAGE_MITIGATION = 0.33f;

	// Trigger tuning: instant threshold is linear in armor rating, capped.
	private static final float INSTANT_MIN = 500f;           // threshold at 600 armor or less
	private static final float INSTANT_MAX = 3000f;          // cap
	private static final float INSTANT_PER_ARMOR = 5f / 3f;  // +damage per armor point above 600 (500 -> 2000 at 1500 armor)
	private static final float BURST_FRACTION = 0.50f;       // burst threshold = this * instant threshold

	// Logs trigger events to starsector.log when true
	private static final boolean DEBUG = false;

	// Set to false or remove after testing.
	private static final boolean DEBUG_BEAMS = false;
	private static final int DEBUG_BEAM_MAX_LINES = 60;

	// Beams call modifyDamageTaken once per damage tick (measured: 0.1 s per beam), not once per frame.
	private static final float BEAM_TICK_INTERVAL = 0.1f;

	// Visual Parameters
	private static final Color JITTER_UNDER_COLOR = new Color(255, 165, 90, 230);
	private static final float JITTER_INTENSITY = 1.0f;
	private static final int JITTER_COPIES_READY = 3;
	private static final int JITTER_COPIES_ACTIVE = 8;
	private static final float JITTER_MAX_DIST_READY = 16.0f;
	private static final float JITTER_MAX_DIST_ACTIVE = 8.0f;

	public static class HitRecord {
		public float time;
		public float baseDamage;

		public HitRecord(float time, float baseDamage) {
			this.time = time;
			this.baseDamage = baseDamage;
		}
	}

	public static class ShuntState {
		public boolean isActive = false;
		public boolean isFadingOut = false;
		public boolean isOnCooldown = false;

		public float activeTimer = 0f;
		public float fadeTimer = 0f;
		public float cooldownTimer = 0f;

		public float rawDamageAccumulated = 0f;
		public float armorSnapshot = 0f;
		public float repairPool = 0f;

		public final Queue<HitRecord> rollingHits = new LinkedList<>();
		public float rollingDamageTotal = 0f;
	}

	@Override
	public void applyEffectsBeforeShipCreation(ShipAPI.HullSize hullSize, MutableShipStatsAPI stats, String id) {
		boolean sMod = isSMod(stats);
		if (sMod && SMOD_ARMOR_BONUS > 0f) {
			stats.getArmorBonus().modifyPercent(id, SMOD_ARMOR_BONUS);
		}
	}

	@Override
	public void applyEffectsAfterShipCreation(ShipAPI ship, String id) {
		// Phase ships use their shield slot for the phase cloak — don't remove it
		if (ship.getHullSpec().getShieldType() != ShieldType.PHASE) {
			ship.setShield(ShieldType.NONE, 0f, 1f, 1f);
		}
	}

	@Override
	public String getDescriptionParam(int index, ShipAPI.HullSize hullSize) {
		if (index == 0) return Math.round((1f - DAMAGE_MITIGATION) * 100f) + "%";  // damage reduction
		if (index == 1) return (int) ACTIVE_DURATION + " seconds";                 // active duration
		if (index == 2) return Math.round(REGEN_CONVERSION * 100f) + "%";          // armor repair
		if (index == 3) return (int) COOLDOWN_DURATION + " seconds";               // cooldown
		return null;
	}

	@Override
	public String getSModDescriptionParam(int index, ShipAPI.HullSize hullSize) {
		if (index == 0) return "" + (int) SMOD_ARMOR_BONUS + "%";
		return null;
	}

	@Override
	public boolean hasSModEffect() {
		return true;
	}

	@Override
	public boolean isApplicableToShip(ShipAPI ship) {
		ShieldType shieldType = ship.getVariant().getHullSpec().getShieldType();
		// Allow phase ships; block ships with truly no shield unless they have a frontshield hullmod
		if (shieldType == ShieldType.NONE && !ship.getVariant().hasHullMod("frontshield")) return false;
		if (ship.getVariant().hasHullMod(HullMods.SHIELD_SHUNT)) return true;
		if (ship.getVariant().hasHullMod(HullMods.MAKESHIFT_GENERATOR)) return false;
		return ship != null && (ship.getShield() != null || shieldType == ShieldType.PHASE);
	}

	@Override
	public String getUnapplicableReason(ShipAPI ship) {
		if (ship.getVariant().hasHullMod(HullMods.MAKESHIFT_GENERATOR)) {
			return "Incompatible with Makeshift Shield Generator";
		}
		return "Ship has no shields or phase cloak";
	}

	@Override
	public void advanceInCombat(ShipAPI ship, float amount) {
		if (!ship.isAlive()) return;

		ShuntState state = (ShuntState) ship.getCustomData().get(MOD_ID);
		if (state == null) {
			state = new ShuntState();
			ship.setCustomData(MOD_ID, state);

			ShuntDamageHandler handler = new ShuntDamageHandler(ship, state);
			ship.addListener(handler);
		}

		CombatEngineAPI engine = Global.getCombatEngine();
		if (engine == null) return;
		float gameTime = engine.getTotalElapsedTime(false);

		while (!state.rollingHits.isEmpty() && (gameTime - state.rollingHits.peek().time) > ROLLING_WINDOW) {
			HitRecord oldHit = state.rollingHits.poll();
			if (oldHit != null) {
				state.rollingDamageTotal -= oldHit.baseDamage;
			}
		}
		if (state.rollingDamageTotal < 0) state.rollingDamageTotal = 0f;

		float hullScale = Math.max(1.0f, ship.getCollisionRadius() / 100.0f);
		float readyDist = JITTER_MAX_DIST_READY * hullScale;
		float activeDist = JITTER_MAX_DIST_ACTIVE * hullScale;

		if (!state.isActive && !state.isFadingOut && !state.isOnCooldown) {
			ship.setJitterUnder(MOD_ID, JITTER_UNDER_COLOR, JITTER_INTENSITY * 0.5f, JITTER_COPIES_READY, readyDist);
		}

		if (state.isActive) {
			state.activeTimer -= amount;
			ship.setJitterUnder(MOD_ID, JITTER_UNDER_COLOR, JITTER_INTENSITY, JITTER_COPIES_ACTIVE, activeDist);

			if (state.activeTimer <= 0) {
				state.isActive = false;
				state.isFadingOut = true;
				state.fadeTimer = FADE_DURATION;
			}
		} else if (state.isFadingOut) {
			state.fadeTimer -= amount;
			float fadeRatio = Math.max(0f, state.fadeTimer / FADE_DURATION);
			Color fadedColor = new Color(
					JITTER_UNDER_COLOR.getRed(),
					JITTER_UNDER_COLOR.getGreen(),
					JITTER_UNDER_COLOR.getBlue(),
					(int) (JITTER_UNDER_COLOR.getAlpha() * fadeRatio)
			);
			int copies = Math.max(1, (int) (JITTER_COPIES_ACTIVE * fadeRatio));

			ship.setJitterUnder(MOD_ID, fadedColor, JITTER_INTENSITY * fadeRatio, copies, activeDist * fadeRatio);

			if (state.fadeTimer <= 0) {
				state.isFadingOut = false;
				state.isOnCooldown = true;
				state.cooldownTimer = COOLDOWN_DURATION;
				state.repairPool = state.rawDamageAccumulated * REGEN_CONVERSION;
				state.rawDamageAccumulated = 0f;
			}
		} else if (state.isOnCooldown) {
			state.cooldownTimer -= amount;

			if (state.repairPool > 0) {
				float tickRepair = (state.repairPool / COOLDOWN_DURATION) * amount;
				float actualRepaired = applyPeakHoleArmorRegen(ship.getArmorGrid(), tickRepair, state.armorSnapshot);
				state.repairPool -= actualRepaired;
			}

			if (state.cooldownTimer <= 0) {
				state.isOnCooldown = false;
				state.repairPool = 0f;
			}
		}
	}

	public static float getInstantThreshold(float maxArmor) {
		if (maxArmor <= 600f) return INSTANT_MIN;
		return Math.min(INSTANT_MAX, INSTANT_MIN + (maxArmor - 600f) * INSTANT_PER_ARMOR);
	}

	public static float getTotalArmorPoints(ArmorGridAPI grid) {
		float total = 0f;
		float[][] cells = grid.getGrid();
		for (float[] row : cells) {
			for (float cell : row) {
				total += cell;
			}
		}
		return total;
	}

	private float applyPeakHoleArmorRegen(ArmorGridAPI grid, float pool, float snapshotMax) {
		float currentTotalArmor = getTotalArmorPoints(grid);
		if (currentTotalArmor >= snapshotMax) return 0f;

		float maxAllowedHeal = snapshotMax - currentTotalArmor;
		float actualPool = Math.min(pool, maxAllowedHeal);

		float[][] cells = grid.getGrid();
		int width = cells.length;
		int height = cells[0].length;
		float maxCell = grid.getMaxArmorInCell();

		float totalWeight = 0f;

		for (float[] row : cells) {
			for (float cell : row) {
				float missing = maxCell - cell;
				if (missing > 0) {
					totalWeight += missing;
				}
			}
		}

		if (totalWeight <= 0) return 0f;

		float totalHealedThisTick = 0f;

		for (int x = 0; x < width; x++) {
			for (int y = 0; y < height; y++) {
				float missing = maxCell - cells[x][y];
				if (missing > 0) {
					float weight = missing / totalWeight;
					float cellHeal = Math.min(missing, actualPool * weight);
					grid.setArmorValue(x, y, cells[x][y] + cellHeal);
					totalHealedThisTick += cellHeal;
				}
			}
		}

		return totalHealedThisTick;
	}

	/** Debug output via stdout (no log4j dependency). Starsector writes stdout into starsector.log. */
	private static void debugLog(String message) {
		System.out.println(message);
	}

	/**
	 * Damage of this hit before armor and before damage-type multipliers.
	 * Beams report damage per second but deal it in ticks (one call per BEAM_TICK_INTERVAL),
	 * so convert to the damage of one tick.
	 */
	private static float getBaseDamage(DamageAPI damage) {
		float base = damage.getDamage();
		if (damage.isDps()) {
			base *= BEAM_TICK_INTERVAL;
		}
		return base;
	}

	/** Base damage times the damage type's armor multiplier (HE x2, kinetic x0.5, frag x0.25, energy x1). Still before armor reduction. */
	private static float getCountedDamage(DamageAPI damage) {
		return getBaseDamage(damage) * damage.getType().getArmorMult();
	}

	private static class ShuntDamageHandler implements DamageTakenModifier {
		private final ShipAPI ship;
		private final ShuntState state;

		// debug only
		private float lastBeamCallTime = -1f;
		private int beamLogLines = 0;

		ShuntDamageHandler(ShipAPI ship, ShuntState state) {
			this.ship = ship;
			this.state = state;
		}

		@Override
		public String modifyDamageTaken(Object param, CombatEntityAPI target, DamageAPI damage, Vector2f point, boolean outerCB) {
			if (target != ship) return null;

			float maxArmor = ship.getArmorGrid().getArmorRating();
			float instantThreshold = getInstantThreshold(maxArmor);
			float burstThreshold = instantThreshold * BURST_FRACTION;
			float incomingBaseDamage = getBaseDamage(damage);
			float incomingCounted = getCountedDamage(damage);

			if (DEBUG_BEAMS && damage.isDps() && beamLogLines < DEBUG_BEAM_MAX_LINES) {
				CombatEngineAPI dbgEngine = Global.getCombatEngine();
				if (dbgEngine != null) {
					float now = dbgEngine.getTotalElapsedTime(false);
					float sinceLast = lastBeamCallTime < 0f ? -1f : now - lastBeamCallTime;
					lastBeamCallTime = now;
					String weaponId = (param instanceof BeamAPI && ((BeamAPI) param).getWeapon() != null)
							? ((BeamAPI) param).getWeapon().getId() : "?";
					debugLog("ShieldShunt BEAM weapon=" + weaponId
							+ " sinceLastCall=" + sinceLast + " frameTime=" + dbgEngine.getElapsedInLastFrame()
							+ " rawDps=" + damage.getDamage() + " base=" + incomingBaseDamage
							+ " counted=" + incomingCounted + " window=" + state.rollingDamageTotal);
					beamLogLines++;
				}
			}

			if (!state.isActive && !state.isFadingOut && !state.isOnCooldown) {
				// Instant: one hit is big enough. Burst: recent hits (not this one) add up to the burst threshold.
				boolean instantTrigger = incomingCounted >= instantThreshold;
				boolean burstTrigger = state.rollingDamageTotal >= burstThreshold;

				if (instantTrigger || burstTrigger) {
					state.isActive = true;
					state.activeTimer = ACTIVE_DURATION;
					state.rawDamageAccumulated = 0f;
					state.armorSnapshot = getTotalArmorPoints(ship.getArmorGrid());

					state.rollingHits.clear();
					state.rollingDamageTotal = 0f;

					if (DEBUG) {
						debugLog("ShieldShunt triggered on " + ship.getName()
								+ " by " + (param == null ? "null" : param.getClass().getSimpleName())
								+ " type=" + damage.getType() + " dps=" + damage.isDps()
								+ " raw=" + damage.getDamage() + " counted=" + incomingCounted
								+ " instantThr=" + instantThreshold + " burstThr=" + burstThreshold
								+ " (" + (instantTrigger ? "instant" : "burst") + ")");
					}
				} else if (incomingCounted > 0f) {
					CombatEngineAPI engine = Global.getCombatEngine();
					if (engine != null) {
						state.rollingHits.add(new HitRecord(engine.getTotalElapsedTime(false), incomingCounted));
						state.rollingDamageTotal += incomingCounted;
					}
				}
			}

			if (state.isActive) {
				damage.getModifier().modifyMult(MOD_ID, DAMAGE_MITIGATION);
				state.rawDamageAccumulated += incomingBaseDamage;
				return MOD_ID; // tells the engine to remove the modifier after this hit
			} else if (state.isFadingOut) {
				float fadeRatio = Math.max(0f, state.fadeTimer / FADE_DURATION);
				float currentMult = 1.0f - ((1.0f - DAMAGE_MITIGATION) * fadeRatio);
				damage.getModifier().modifyMult(MOD_ID, currentMult);
				state.rawDamageAccumulated += incomingBaseDamage * fadeRatio;
				return MOD_ID;
			}

			return null;
		}
	}
}