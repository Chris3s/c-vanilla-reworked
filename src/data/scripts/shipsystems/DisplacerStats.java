package data.scripts.shipsystems;

import java.awt.Color;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript;

public class DisplacerStats extends BaseShipSystemScript {

	// MAIN SHIP SETTINGS
	private static final Color JITTER_COLOR = new Color(100, 165, 255, 90);
	private static final int JITTER_COPIES = 8;
	private static final float JITTER_MIN_RANGE = 0f;
	private static final float JITTER_RANGE = 0f;
	private static final float ARRIVAL_JITTER_INTENSITY_MULT = 0.05f;

	// Scale to match ship_systems.csv "active" column
	private static final float ACTIVE_DURATION = 0.2f;
	private static final float TARGET_RANGE = 350f;

	private static final float COPY_FADE_DURATION = 0.60f;
	private static final float COPY_START_ALPHA = 1.0f;

	private Vector2f copyLoc = null;
	private float copyFadeTimer = 0f;
	private float jitterSpawnTimer = 0f;
	private boolean copySnapshotTaken = false;

	// Direction evaluation window
	private static final float DIRECTION_CHECK_WINDOW = 0.05f;
	private float directionCheckTimer = 0f;
	private Vector2f impulseDir = new Vector2f();
	private boolean directionLocked = false;

	public void apply(MutableShipStatsAPI stats, String id, State state, float effectLevel) {
		ShipAPI ship;
		if (stats.getEntity() instanceof ShipAPI) {
			ship = (ShipAPI) stats.getEntity();
		} else {
			return;
		}

		CombatEngineAPI engine = Global.getCombatEngine();
		float elapsed = engine.getElapsedInLastFrame();

		if (state == State.ACTIVE) {
			if (!copySnapshotTaken) {
				copySnapshotTaken = true;
				copyLoc = new Vector2f(ship.getLocation());
				copyFadeTimer = COPY_FADE_DURATION;
				jitterSpawnTimer = 0f;
				directionCheckTimer = DIRECTION_CHECK_WINDOW;
				directionLocked = false;
			}

			// Direction Resolution Logic
			if (!directionLocked) {
				directionCheckTimer -= elapsed;

				boolean hasEngineInput = ship.getEngineController().isAccelerating() ||
						ship.getEngineController().isAcceleratingBackwards() ||
						ship.getEngineController().isStrafingLeft() ||
						ship.getEngineController().isStrafingRight();

				// If directional keys are pressed, lock direction immediately to key input thrust
				if (hasEngineInput) {
					Vector2f accelVec = new Vector2f();
					if (ship.getEngineController().isAccelerating()) {
						float rad = (float) Math.toRadians(ship.getFacing());
						accelVec.x += Math.cos(rad);
						accelVec.y += Math.sin(rad);
					}
					if (ship.getEngineController().isAcceleratingBackwards()) {
						float rad = (float) Math.toRadians(ship.getFacing() + 180f);
						accelVec.x += Math.cos(rad);
						accelVec.y += Math.sin(rad);
					}
					if (ship.getEngineController().isStrafingLeft()) {
						float rad = (float) Math.toRadians(ship.getFacing() + 90f);
						accelVec.x += Math.cos(rad);
						accelVec.y += Math.sin(rad);
					}
					if (ship.getEngineController().isStrafingRight()) {
						float rad = (float) Math.toRadians(ship.getFacing() - 90f);
						accelVec.x += Math.cos(rad);
						accelVec.y += Math.sin(rad);
					}

					if (accelVec.lengthSquared() > 0.01f) {
						impulseDir.set(accelVec);
						impulseDir.normalise();
						directionLocked = true;
					}
				}
				// If grace window expires without key press, fall back to current velocity or ship facing
				else if (directionCheckTimer <= 0f) {
					Vector2f vel = ship.getVelocity();
					if (vel.lengthSquared() > 100f) { // Coasting with existing momentum
						impulseDir.set(vel);
						impulseDir.normalise();
					} else { // Stationary
						float rad = (float) Math.toRadians(ship.getFacing());
						impulseDir.set((float) Math.cos(rad), (float) Math.sin(rad));
					}
					directionLocked = true;
				}
			}

			ship.setPhased(true);

			// Direct velocity application using locked/evaluated direction
			if (directionLocked && impulseDir.lengthSquared() > 0.01f) {
				float requiredSpeed = TARGET_RANGE / ACTIVE_DURATION;
				Vector2f targetVel = new Vector2f(impulseDir.x * requiredSpeed, impulseDir.y * requiredSpeed);

				Vector2f currentVel = ship.getVelocity();
				float blend = Math.min(1.0f, elapsed * 25f);
				currentVel.x = currentVel.x + (targetVel.x - currentVel.x) * blend;
				currentVel.y = currentVel.y + (targetVel.y - currentVel.y) * blend;

				stats.getMaxSpeed().modifyFlat(id, requiredSpeed);
			}

		} else {
			copySnapshotTaken = false;
			directionLocked = false;

			// Soft arrival jitter
			ship.setJitter(this, JITTER_COLOR, effectLevel * ARRIVAL_JITTER_INTENSITY_MULT, JITTER_COPIES, JITTER_MIN_RANGE, JITTER_RANGE);

			stats.getAcceleration().unmodify(id);
			stats.getMaxSpeed().unmodify(id);

			float maxSpeed = stats.getMaxSpeed().getModifiedValue();
			Vector2f vel = ship.getVelocity();
			float speed = vel.length();
			if (speed > maxSpeed) {
				vel.normalise(vel);
				float decelRate = (2f * TARGET_RANGE / (ACTIVE_DURATION * ACTIVE_DURATION)) * ACTIVE_DURATION / 0.1f;
				vel.scale(Math.max(speed - decelRate * elapsed, maxSpeed));
			}
		}

		// Render afterimages frame-by-frame at starting position
		if (copyFadeTimer > 0f && copyLoc != null) {
			copyFadeTimer -= elapsed;
			jitterSpawnTimer -= elapsed;

			float linearProgress = Math.max(0f, copyFadeTimer / COPY_FADE_DURATION);
			float globalAlpha = COPY_START_ALPHA * (linearProgress * linearProgress * linearProgress);

			float baseXOffset = copyLoc.x - ship.getLocation().x;
			float baseYOffset = copyLoc.y - ship.getLocation().y;

			// 1. MAIN AFTERIMAGE
			Color mainCopyColor = new Color(255, 255, 255, (int) (globalAlpha * 255f));
			Color blurGlowColor = new Color(120, 180, 255, (int) (globalAlpha * 110f));

			ship.addAfterimage(
					mainCopyColor,
					baseXOffset, baseYOffset,
					0f, 0f, 0f, 0f, 0.02f, 0.03f,
					false, true, false
			);

			float blurOffset = 2.0f;
			ship.addAfterimage(blurGlowColor, baseXOffset + blurOffset, baseYOffset + blurOffset, 0f, 0f, 0f, 0f, 0.02f, 0.03f, true, true, false);
			ship.addAfterimage(blurGlowColor, baseXOffset - blurOffset, baseYOffset - blurOffset, 0f, 0f, 0f, 0f, 0.02f, 0.03f, true, true, false);

			// 2. SECONDARY COPIES
			if (jitterSpawnTimer <= 0f) {
				jitterSpawnTimer = 0.08f;

				int numJitterCopies = 3;
				float maxJitterDistance = 27f;

				Color secondaryCopyColor = new Color(
						160, 210, 255,
						(int) (globalAlpha * 230f)
				);

				for (int i = 0; i < numJitterCopies; i++) {
					float angle = (float) (Math.random() * Math.PI * 2.0);
					float dist = 12f + (float) Math.random() * (maxJitterDistance - 12f);

					float offsetX = baseXOffset + (float) Math.cos(angle) * dist;
					float offsetY = baseYOffset + (float) Math.sin(angle) * dist;

					ship.addAfterimage(
							secondaryCopyColor,
							offsetX, offsetY,
							0f, 0f, 0f,
							0.01f, 0.03f, 0.06f,
							false,
							true,
							false
					);
				}
			}
		} else if (copyFadeTimer <= 0f) {
			copyLoc = null;
		}
	}

	public void unapply(MutableShipStatsAPI stats, String id) {
		ShipAPI ship;
		if (stats.getEntity() instanceof ShipAPI) {
			ship = (ShipAPI) stats.getEntity();
			ship.setPhased(false);
		}
		stats.getAcceleration().unmodify(id);
		stats.getMaxSpeed().unmodify(id);
		copySnapshotTaken = false;
		copyLoc = null;
		copyFadeTimer = 0f;
		jitterSpawnTimer = 0f;
		directionLocked = false;
	}

	public StatusData getStatusData(int index, State state, float effectLevel) {
		if (index == 0) {
			return new StatusData("out of phase", false);
		}
		return null;
	}
}