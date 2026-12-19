package data.scripts.weapons;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.util.Misc;
import org.lwjgl.util.vector.Vector2f;

import java.util.List;

/**
 * Steers a phase_charge (PHASE_MINE) toward the nearest enemy WITHOUT replacing the mine's own AI,
 * so the proximity fuse, animations and sounds from the .proj keep working.
 * Decouples braking from targeting so it always slows down properly from launch.
 * Attach via "onFireEffect" in phase_charge.proj.
 */
public class PhaseChargeOnFireEffect implements OnFireEffectPlugin {

    // --- Tunables ---
    private static final float ACQUIRE_RANGE = 2500f;     // max distance to pick a target
    private static final float GUIDANCE_DELAY = 0.01f;    // seconds after launch before steering starts
    private static final float RETARGET_INTERVAL = 0.2f;  // seconds between nearest-enemy checks
    private static final float LEAD_FACTOR = 0f;          // 0 = pure pursuit, 1 = full lead
    private static final float TURN_RATE = 175f;          // deg/s the flight direction can bend toward the target
    private static final float GUIDED_END_SPEED = 25f;   // speed the guided phase slows down to
    private static final float SLOWDOWN_TIME_MIN = 1.75f;  // shortest time (s) from launch speed down to GUIDED_END_SPEED
    private static final float SLOWDOWN_TIME_MAX = 4.25f;  // longest time (s); each charge picks a random value in between.

    // --- Toggles / Conditions ---
    private static final boolean REQUIRE_FACING_TO_SLOWDOWN = true; // true = hold full speed until facing target; false = slow down immediately based on time
    private static final float BRAKE_FACING_THRESHOLD = 15f;        // max angle difference (degrees) from target before braking is allowed
    private static final float NO_TARGET_SLOWDOWN_DELAY = 0.25f;    // time (s) to wait without a target before forcing slowdown anyway

    private static final boolean STAY_GUIDED_AFTER_SLOWDOWN = true; // true = continuously track targets at GUIDED_END_SPEED; false = fly straight along last heading
    private static final boolean REMOVE_WHEN_DESTROYED = true;     // remove the charge without an explosion when shot down to 0 HP
    private static final boolean ALIGN_FACING = true;         // point the mine along its travel direction and stop it spinning
    private static final boolean TARGET_MISSILES = false;     // also consider enemy missiles as targets

    @Override
    public void onFire(DamagingProjectileAPI projectile, WeaponAPI weapon, CombatEngineAPI engine) {
        if (!(projectile instanceof MissileAPI)) return;
        engine.addPlugin(new PhaseChargeTracker((MissileAPI) projectile));
    }

    /** Signed shortest rotation from 'from' to 'to' in degrees, range (-180, 180]. Positive = turn left. */
    private static float shortestRotation(float from, float to) {
        float diff = (to - from) % 360f;
        if (diff > 180f) diff -= 360f;
        if (diff <= -180f) diff += 360f;
        return diff;
    }

    /** Per-missile helper that runs every frame next to the mine's own (untouched) AI. */
    public static class PhaseChargeTracker extends BaseEveryFrameCombatPlugin {

        private final MissileAPI missile;
        private CombatEntityAPI target;
        private float elapsed = 0f;
        private float retargetTimer = 0f;
        private float launchSpeed = -1f;
        private boolean hadTarget = false;
        private float lockedHeading = 0f;
        private final float slowdownTime;

        public PhaseChargeTracker(MissileAPI missile) {
            this.missile = missile;
            this.slowdownTime = SLOWDOWN_TIME_MIN + (float) Math.random() * (SLOWDOWN_TIME_MAX - SLOWDOWN_TIME_MIN);
        }

        @Override
        public void advance(float amount, List<InputEventAPI> events) {
            CombatEngineAPI engine = Global.getCombatEngine();
            if (engine == null || engine.isPaused()) return;

            // Clean up once the mine has exploded or otherwise left the battle
            if (!engine.isEntityInPlay(missile)) {
                engine.removePlugin(this);
                return;
            }

            // Shot down to 0 HP: remove it silently instead of letting it keep flying and explode later
            if (REMOVE_WHEN_DESTROYED && missile.getHitpoints() <= 0f) {
                engine.removeEntity(missile);
                engine.removePlugin(this);
                return;
            }

            // Fading or expired (normal end of life / detonation): stop touching it
            if (missile.isFading() || missile.isExpired()) {
                engine.removePlugin(this);
                return;
            }

            elapsed += amount;
            if (elapsed < GUIDANCE_DELAY) return;

            if (launchSpeed < 0f) {
                launchSpeed = missile.getVelocity().length();
            }

            Vector2f vel = missile.getVelocity();
            float observedSpeed = vel.length();
            float guidedTime = elapsed - GUIDANCE_DELAY;

            // Periodically check for targets
            retargetTimer -= amount;
            if (retargetTimer <= 0f || (target != null && !isValidTarget(target))) {
                retargetTimer = RETARGET_INTERVAL;
                target = findTarget();
            }

            // Calculate current heading
            float heading = observedSpeed > 1f ? Misc.getAngleInDegrees(vel) : missile.getFacing();

            // Check if we are facing the target (if a target exists)
            boolean isFacingTarget = true;
            if (target != null && REQUIRE_FACING_TO_SLOWDOWN) {
                float desired = Misc.getAngleInDegrees(missile.getLocation(), target.getLocation());
                float diff = Math.abs(shortestRotation(heading, desired));
                isFacingTarget = (diff <= BRAKE_FACING_THRESHOLD);
            }

            // Determine if full speed should be maintained (holds full momentum for side/rear launches until aligned or fallback timer triggers)
            boolean shouldHoldFullSpeed = (target != null)
                    && !isFacingTarget
                    && (guidedTime < NO_TARGET_SLOWDOWN_DELAY || REQUIRE_FACING_TO_SLOWDOWN);

            // 1. Calculate the target speed based on steering and alignment state
            float targetSpeed;
            if (shouldHoldFullSpeed) {
                targetSpeed = launchSpeed;
            } else {
                float timeIntoBraking = Math.max(0f, guidedTime - (target == null ? NO_TARGET_SLOWDOWN_DELAY : 0f));
                float t = Math.min(1f, timeIntoBraking / slowdownTime);
                float scheduled = launchSpeed + (GUIDED_END_SPEED - launchSpeed) * t;
                targetSpeed = Math.max(GUIDED_END_SPEED, Math.min(observedSpeed, scheduled));
            }

            // 2. Handle Heading (Steer if target exists, otherwise maintain heading while braking)
            if (target != null) {
                hadTarget = true;

                // Lead the target
                float dist = Misc.getDistance(missile.getLocation(), target.getLocation());
                float time = dist / Math.max(observedSpeed, 1f);
                Vector2f aim = new Vector2f(target.getLocation());
                aim.x += target.getVelocity().x * time * LEAD_FACTOR;
                aim.y += target.getVelocity().y * time * LEAD_FACTOR;

                // Bend the flight direction toward the target
                float desired = Misc.getAngleInDegrees(missile.getLocation(), aim);
                float diff = shortestRotation(heading, desired);
                float maxTurn = TURN_RATE * amount;
                heading += Math.max(-maxTurn, Math.min(maxTurn, diff));
                lockedHeading = heading;
            } else {
                // No target yet: if post-slowdown and unguided mode is active, handle exit
                if (guidedTime >= slowdownTime && !STAY_GUIDED_AFTER_SLOWDOWN) {
                    if (!hadTarget) {
                        engine.removePlugin(this);
                        return;
                    }
                    heading = lockedHeading;
                }
            }

            // Apply calculated speed and heading
            fly(vel, heading, targetSpeed);
        }

        /** Sets velocity along 'heading' and aligns facing. */
        private void fly(Vector2f vel, float heading, float speed) {
            float rad = (float) Math.toRadians(heading);
            vel.x = (float) Math.cos(rad) * speed;
            vel.y = (float) Math.sin(rad) * speed;

            // Stop the mine from spinning: face the way it travels
            if (ALIGN_FACING) {
                missile.setFacing(heading);
                missile.setAngularVelocity(0f);
            }
        }

        private CombatEntityAPI findTarget() {
            CombatEntityAPI best = null;
            float bestDist = ACQUIRE_RANGE;
            CombatEngineAPI engine = Global.getCombatEngine();

            for (ShipAPI ship : engine.getShips()) {
                if (!isValidTarget(ship)) continue;
                float d = Misc.getDistance(missile.getLocation(), ship.getLocation());
                if (d >= bestDist) continue;
                bestDist = d;
                best = ship;
            }

            if (TARGET_MISSILES && best == null) {
                for (MissileAPI m : engine.getMissiles()) {
                    if (!isValidTarget(m)) continue;
                    float d = Misc.getDistance(missile.getLocation(), m.getLocation());
                    if (d >= bestDist) continue;
                    bestDist = d;
                    best = m;
                }
            }
            return best;
        }

        private boolean isValidTarget(CombatEntityAPI e) {
            if (e == null || e.getOwner() == missile.getOwner()) return false;
            if (!Global.getCombatEngine().isEntityInPlay(e)) return false;
            if (e instanceof ShipAPI) {
                ShipAPI s = (ShipAPI) e;
                return s.isAlive() && !s.isHulk() && !s.isPhased();
            }
            if (e instanceof MissileAPI) {
                return !((MissileAPI) e).isFading();
            }
            return false;
        }
    }
}