package data.scripts.shipsystems;

import java.util.List;

import org.lwjgl.util.vector.Vector2f;
import com.fs.starfarer.api.GameState;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.combat.listeners.AdvanceableListener;
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.plugins.ShipSystemStatsScript;

public class MicroBurnStats extends BaseShipSystemScript {

	public static float POST_ENGINE_BOOST_DUR = 3f;
	public static float POST_ENGINE_BOOST_SPEED = 0f;
	public static float POST_ENGINE_BOOST_TURN_RATE = 0f;
	public static float POST_ENGINE_BOOST_MANEUVERABILITY = 200f;

	public static float STRAFE_BOOST_SPEED = 600f;

	public static Object STATUS_KEY = new Object();
	public static Object STATUS_KEY2 = new Object();

	// Safe icon resolver with multi-tier fallback to prevent pre-0.98.5 crashes
	private static String resolvedIcon = null;
	private static boolean iconChecked = false;
	public static String getSafeStatusIcon() {
		if (iconChecked) return resolvedIcon;
		iconChecked = true;

		try {
			String icon = Global.getSettings().getSpriteName("ui", "icon_tactical_plasma_burn");
			if (icon != null && !icon.isEmpty()) {
				resolvedIcon = icon;
				return resolvedIcon;
			}
		} catch (Exception ignored) {}

		try {
			String fallback = Global.getSettings().getSpriteName("hullsys", "icon_system_burn_drive");
			if (fallback != null && !fallback.isEmpty()) {
				resolvedIcon = fallback;
				return resolvedIcon;
			}
		} catch (Exception ignored) {}

		resolvedIcon = null;
		return null;
	}

	public static class PBBoostPostSystemUse implements AdvanceableListener {
		public static String BONUS_ID = "PBBoostPostSystemUse_bonus";

		public ShipAPI ship;
		public float dur;
		public boolean isBackward;

		public PBBoostPostSystemUse(ShipAPI ship, float dur, boolean isBackward) {
			this.ship = ship;
			this.dur = dur;
			this.isBackward = isBackward;

			String id = BONUS_ID;
			MutableShipStatsAPI stats = ship.getMutableStats();
			float effectLevel = Math.min(1f, dur);
			float mult = isBackward ? 0.5f : 1f;

			stats.getMaxSpeed().modifyFlat(id, POST_ENGINE_BOOST_SPEED * mult);
			stats.getAcceleration().modifyPercent(id, POST_ENGINE_BOOST_MANEUVERABILITY * effectLevel * mult);
			stats.getDeceleration().modifyPercent(id, POST_ENGINE_BOOST_MANEUVERABILITY * effectLevel * mult);
			stats.getTurnAcceleration().modifyFlat(id, POST_ENGINE_BOOST_SPEED * effectLevel * mult);
			stats.getTurnAcceleration().modifyPercent(id, POST_ENGINE_BOOST_MANEUVERABILITY * effectLevel * mult);
			stats.getMaxTurnRate().modifyFlat(id, POST_ENGINE_BOOST_TURN_RATE * mult);
			stats.getMaxTurnRate().modifyPercent(id, POST_ENGINE_BOOST_MANEUVERABILITY * 0.5f * mult);
		}

		public void resetDur(float dur) {
			this.dur = Math.max(this.dur, dur);
		}

		public void advance(float amount) {
			dur -= amount;

			if (Global.getCurrentState() == GameState.COMBAT &&
					Global.getCombatEngine() != null && Global.getCombatEngine().getPlayerShip() == ship) {
				String icon = getSafeStatusIcon();
				Global.getCombatEngine().maintainStatusForPlayerShip(STATUS_KEY,
						icon,
						"RESIDUAL PLASMA", "IMPROVED MANEUVERABILITY", false);
				if (POST_ENGINE_BOOST_SPEED > 0) {
					Global.getCombatEngine().maintainStatusForPlayerShip(STATUS_KEY2,
							icon,
							"RESIDUAL PLASMA", "+" + (int)(POST_ENGINE_BOOST_SPEED * (isBackward ? 0.5f : 1f)) + " TOP SPEED", false);
				}
			}

			if (dur <= 0) {
				ship.removeListener(this);

				String id = BONUS_ID;
				MutableShipStatsAPI stats = ship.getMutableStats();
				stats.getMaxSpeed().unmodify(id);
				stats.getMaxTurnRate().unmodify(id);
				stats.getTurnAcceleration().unmodify(id);
				stats.getAcceleration().unmodify(id);
				stats.getDeceleration().unmodify(id);
			}
		}
	}

	public void addEngineBoostIfNeeded(MutableShipStatsAPI stats, boolean isBackward) {
		if (stats.getEntity() instanceof ShipAPI) {
			ShipAPI s = (ShipAPI) stats.getEntity();
			List<PBBoostPostSystemUse> listeners = s.getListeners(PBBoostPostSystemUse.class);
			if (listeners.isEmpty()) {
				s.addListener(new PBBoostPostSystemUse(s, POST_ENGINE_BOOST_DUR, isBackward));
			} else {
				((PBBoostPostSystemUse)listeners.get(0)).resetDur(POST_ENGINE_BOOST_DUR);
			}
		}
	}

	public void apply(MutableShipStatsAPI stats, String id, State state, float effectLevel) {
		boolean isBackward = false;
		if (stats.getEntity() instanceof ShipAPI) {
			ShipAPI ship = (ShipAPI) stats.getEntity();
			if (ship.getEngineController() != null) {
				isBackward = ship.getEngineController().isAcceleratingBackwards();
			}
		}

		if (state == ShipSystemStatsScript.State.OUT) {
			addEngineBoostIfNeeded(stats, isBackward);
			stats.getMaxSpeed().unmodify(id);
			stats.getDeceleration().unmodify(id);
		} else if (isBackward) {
			// Backward burn: half top speed, full acceleration/deceleration
			stats.getMaxSpeed().modifyFlat(id, 600f * effectLevel * 0.5f);
			stats.getAcceleration().modifyFlat(id, 1200f * effectLevel);
			stats.getDeceleration().modifyFlat(id, 1200f * effectLevel);
		} else {
			stats.getDeceleration().unmodify(id);
			stats.getMaxSpeed().modifyFlat(id, 600f * effectLevel);
			stats.getAcceleration().modifyFlat(id, 1200f * effectLevel);
		}
		applyStrafeBoost(stats, effectLevel);
	}

	private void applyStrafeBoost(MutableShipStatsAPI stats, float effectLevel) {
		if (!(stats.getEntity() instanceof ShipAPI)) return;
		ShipAPI ship = (ShipAPI) stats.getEntity();
		if (ship.getEngineController() == null) return;

		boolean left = ship.getEngineController().isStrafingLeft();
		boolean right = ship.getEngineController().isStrafingRight();
		if (!left && !right) return;

		// Lateral direction vector (perpendicular to ship facing)
		float facing = ship.getFacing();
		Vector2f lateral = Misc.getUnitVectorAtDegreeAngle(facing + (left ? 90f : -90f));

		// Check current lateral speed; only boost if below cap
		Vector2f vel = ship.getVelocity();
		float lateralSpeed = vel.x * lateral.x + vel.y * lateral.y;
		if (lateralSpeed < STRAFE_BOOST_SPEED * effectLevel) {
			float boost = Math.min(
					STRAFE_BOOST_SPEED * effectLevel - lateralSpeed,
					STRAFE_BOOST_SPEED * effectLevel * Global.getCombatEngine().getElapsedInLastFrame());
			vel.x += lateral.x * boost;
			vel.y += lateral.y * boost;
		}
	}

	public void unapply(MutableShipStatsAPI stats, String id) {
		stats.getMaxSpeed().unmodify(id);
		stats.getAcceleration().unmodify(id);
		stats.getDeceleration().unmodify(id);
	}

	public StatusData getStatusData(int index, State state, float effectLevel) {
		if (index == 0) {
			return new StatusData("increased engine power", false);
		}
		return null;
	}

	public float getActiveOverride(ShipAPI ship) {
		return -1;
	}
	public float getInOverride(ShipAPI ship) {
		return -1;
	}
	public float getOutOverride(ShipAPI ship) {
		return -1;
	}
	public float getRegenOverride(ShipAPI ship) {
		return -1;
	}

	public int getUsesOverride(ShipAPI ship) {
		if (ship.getHullSize() == HullSize.FRIGATE) {
			return 2;
		}
		if (ship.getHullSize() == HullSize.DESTROYER) {
			return 2;
		}
		if (ship.getHullSize() == HullSize.CRUISER) {
			return 2;
		}
		return -1;
	}
}