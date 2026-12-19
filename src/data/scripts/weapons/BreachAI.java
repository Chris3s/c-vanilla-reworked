package data.scripts.weapons;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import org.lwjgl.util.vector.Vector2f;

public class BreachAI implements MissileAIPlugin, GuidedMissileAI {

    // ---- LAUNCH / SEPARATION ----
    private static final float MAX_ACCEL_WITHHOLD_TIME = 0.25f;
    private static final float ANGLE_JITTER_DEG = 2f;
    private static final float LANE_SPACING = 250f;
    private static final float LANE_SPREAD_DISTANCE = 4000f;
    private static final float LANE_LOCK_ANGLE = 20f;
    private static final float MIN_FLIGHT_DISTANCE = 150f;

    // ---- WEAVE ----
    private static final float WEAVE_LATERAL_MIN = 400f;
    private static final float WEAVE_LATERAL_MAX = 4000f;
    private static final float WEAVE_GROWTH_RATE = 0.4f;
    private static final float WEAVE_TARGET_ANGLE_DEG = 85f;
    private static final float WEAVE_SPATIAL_FREQUENCY = 0.0020f;
    private static final float WEAVE_LOOKAHEAD_MIN = 250f;
    private static final float WEAVE_TRANSITION_BLEND_TIME = 0.4f;

    // ---- TARGET SEARCH ----
    private static final float VOLLEY_GROUPING_WINDOW = 0.6f;
    private static final float ENEMY_SEARCH_RETRY_INTERVAL = 0.2f;
    private static final float HOMING_SEARCH_RANGE = 4500f;
    private static final float SEARCH_RANGE_FALLOFF_TIME = 30f;

    // ---- ENGAGEMENT ----
    private static final float ENGAGE_RANGE = 400f;
    private static final float SCOUT_OVERSHOT_ANGLE = 89f;
    private static final float LOCKED_OVERSHOT_ANGLE = 150f;
    private static final float AIM_BLEND_TIME = 0.8f;
    private static final float LOCK_TURN_DELAY = 0.3f;
    private static final float LOCK_TURN_RAMP_PER_SECOND = 2.0f;
    private static final float LOCK_TURN_MAX_MULT = 5f;
    private static final float LOCK_TURN_GAIN = 6f;
    private static final float LOCK_TURN_ACCEL = 6f;

    // ---- INTERNAL / PHYSICS ----
    private static final float DAMPING = 0.05f;
    private static final float SPEED_SAMPLE_INTERVAL = 0.2f;
    private static final float WEAVE_REFERENCE_SPEED = 1000f; // spatial frequency is tuned at this missile speed
    private static final float TAN_TARGET_ANGLE = (float) Math.tan(Math.toRadians(WEAVE_TARGET_ANGLE_DEG));
    private final float myWithholdTime;
    private final float myAngleOffset;
    private final Vector2f spawnLocation;
    private final Salvo salvo;
    private final float lanePosition;
    private final float weaveRandomOffset;
    private final float launchFacing;

    private final CombatEngineAPI engine;
    private final MissileAPI missile;
    private final ShipAPI launchingShip;
    private CombatEntityAPI target;
    private CombatEntityAPI homingTarget;
    private float elapsed = 0f;
    private float lastSearchAttempt = -999f;
    private float acquiredElapsed = -1f;
    private Float weaveHeadingAtAcquire = null;

    private Vector2f weaveAxisOrigin = null;
    private float weaveAxisFacing;
    private final float effectiveMinFlightDistance;
    private float effectiveSpatialFrequency;
    private float lastSpeedSample = -999f;

    private float weaveStartTime = -1f;
    private float transitionStartFacing = 0f;
    private boolean lanesLocked = false;

    // ---- CACHED TRIGONOMETRY (Prevents per-frame recalculation) ----
    private float cachedForwardX;
    private float cachedForwardY;
    private float cachedPerpX;
    private float cachedPerpY;

    // Reusable allocation buffer to prevent GC thrashing
    private final Vector2f reusableWeavePoint = new Vector2f();

    // ---- Volley Tracking ----
    // One tracker per weapon instance (volleyKey), so several launchers on one ship never share a counter.
    // Weak keys: entries disappear together with the weapon, so nothing leaks between battles.
    private static final Map<Object, VolleyTracker> trackers = new WeakHashMap<>();

    private static final class VolleyTracker {
        float lastFireTime;
        int nextIndex;
        Salvo salvo;
    }

    /** Data shared by all missiles of one volley. The axis facing is fixed by the first missile that locks. */
    private static final class Salvo {
        final Vector2f origin;
        boolean facingSet = false;
        float facing;
        float forwardX;
        float forwardY;

        Salvo(Vector2f origin) {
            this.origin = origin;
        }
    }

    private static float getAngle(Vector2f from, Vector2f to) {
        return (float) Math.toDegrees(Math.atan2(to.y - from.y, to.x - from.x));
    }

    private static float getShortestRotation(float from, float to) {
        float diff = (to - from) % 360f;
        if (diff < -180f) diff += 360f;
        if (diff > 180f) diff -= 360f;
        return diff;
    }

    private static float getDistanceSquared(Vector2f a, Vector2f b) {
        float dx = a.x - b.x;
        float dy = a.y - b.y;
        return dx * dx + dy * dy;
    }

    public BreachAI(MissileAPI missile, ShipAPI launchingShip, Object volleyKey, float maxForkAngleDeg, int missilesPerVolley) {
        this.missile = missile;
        this.launchingShip = launchingShip;
        this.engine = Global.getCombatEngine();

        this.homingTarget = findNearestEnemy(HOMING_SEARCH_RANGE, true);

        float initialAimFacing = (this.homingTarget != null)
                ? getAngle(missile.getLocation(), this.homingTarget.getLocation())
                : missile.getFacing();

        int burstSize = Math.max(1, missilesPerVolley);

        // A new volley starts when this weapon has no salvo yet, the previous volley is complete,
        // too much time has passed, or combat time went backwards (new battle).
        float now = engine.getTotalElapsedTime(false);
        VolleyTracker tracker = trackers.get(volleyKey);
        if (tracker == null) {
            tracker = new VolleyTracker();
            trackers.put(volleyKey, tracker);
        }
        boolean newVolley = tracker.salvo == null
                || tracker.nextIndex == 0
                || now < tracker.lastFireTime
                || (now - tracker.lastFireTime) > VOLLEY_GROUPING_WINDOW;
        if (newVolley) {
            tracker.salvo = new Salvo(new Vector2f(missile.getLocation().x, missile.getLocation().y));
            tracker.nextIndex = 0;
        }
        int myIndex = tracker.nextIndex;
        this.salvo = tracker.salvo;
        tracker.lastFireTime = now;
        tracker.nextIndex = (myIndex + 1) % burstSize;

        float baseAngleOffset;
        if (burstSize <= 1) {
            baseAngleOffset = 0f;
        } else {
            float[] symmetric = new float[burstSize];
            float step = (2f * maxForkAngleDeg) / (burstSize - 1);
            for (int i = 0; i < burstSize; i++) {
                symmetric[i] = -maxForkAngleDeg + i * step;
            }

            float[] fireOrder = new float[burstSize];
            int lo = 0, hi = burstSize - 1, pos = 0;
            while (lo < hi) {
                fireOrder[pos++] = symmetric[lo];
                if (pos < burstSize) fireOrder[pos++] = symmetric[hi];
                lo++;
                hi--;
            }
            if (lo == hi && pos < burstSize) {
                fireOrder[pos] = symmetric[lo];
            }

            baseAngleOffset = fireOrder[myIndex % burstSize];
        }

        // Lane position: signed sideways offset from the salvo axis (positive = left), evenly spaced
        float lane = 0f;
        if (burstSize > 1) {
            float step = (2f * maxForkAngleDeg) / (burstSize - 1);
            lane = (baseAngleOffset / Math.max(0.01f, step)) * LANE_SPACING;
        }
        this.lanePosition = lane;

        float jitter = (float) (Math.random() * 2.0 - 1.0) * ANGLE_JITTER_DEG;
        myAngleOffset = baseAngleOffset + jitter;

        float phaseOffset = (burstSize > 1)
                ? (myIndex / (float) burstSize) * 2f * (float) Math.PI
                : (float) (Math.random() * 2.0 * Math.PI);
        this.weaveRandomOffset = phaseOffset + (float) (Math.random() * 0.6 - 0.3);

        this.launchFacing = initialAimFacing + myAngleOffset;

        float normalized = Math.min(1f, Math.abs(myAngleOffset) / Math.max(0.01f, maxForkAngleDeg));
        this.myWithholdTime = MAX_ACCEL_WITHHOLD_TIME * (1f - normalized);

        this.spawnLocation = new Vector2f(missile.getLocation().x, missile.getLocation().y);

        float resolvedSpeed = missile.getMaxSpeed();
        if (resolvedSpeed <= 1f) resolvedSpeed = 300f; // fallback if max speed not yet set
        this.effectiveMinFlightDistance = MIN_FLIGHT_DISTANCE * (resolvedSpeed / WEAVE_REFERENCE_SPEED);
        this.effectiveSpatialFrequency = WEAVE_SPATIAL_FREQUENCY * (WEAVE_REFERENCE_SPEED / resolvedSpeed);
    }

    @Override
    public void advance(float amount) {
        if (engine.isPaused()) return;
        if (missile.isFizzling() || missile.isFading()) return;
        ShipEngineControllerAPI engineController = missile.getEngineController();
        if (engineController != null && engineController.isFlamedOut()) return;

        elapsed += amount;

        if (weaveAxisOrigin != null && (elapsed - lastSpeedSample) >= SPEED_SAMPLE_INTERVAL) {
            lastSpeedSample = elapsed;
            Vector2f v = missile.getVelocity();
            float currentSpeedSq = v.x * v.x + v.y * v.y;
            float resolvedSpeed = (currentSpeedSq > 1f) ? (float) Math.sqrt(currentSpeedSq) : 300f;
            effectiveSpatialFrequency = WEAVE_SPATIAL_FREQUENCY * (WEAVE_REFERENCE_SPEED / resolvedSpeed);
        }

        if ((elapsed - lastSearchAttempt) >= ENEMY_SEARCH_RETRY_INTERVAL || lastSearchAttempt < 0f) {
            lastSearchAttempt = elapsed;
            // Initial phase: full 6000. Solo preliminary weave: shrinks with elapsed time.
            // Post-lock: re-acquire at 6000 if target lost, watch at 400 if held.
            float searchRange;
            if (lanesLocked) {
                searchRange = (homingTarget == null) ? HOMING_SEARCH_RANGE : ENGAGE_RANGE;
            } else if (weaveAxisOrigin != null) {
                searchRange = Math.max(ENGAGE_RANGE,
                        HOMING_SEARCH_RANGE * (1f - elapsed / SEARCH_RANGE_FALLOFF_TIME));
            } else {
                searchRange = HOMING_SEARCH_RANGE;
            }
            homingTarget = findNearestEnemy(searchRange, true);
        }

        // After min distance: start a preliminary weave along the missile's current heading.
        // This gives baseline spread immediately, before a target is even found.
        if (weaveAxisOrigin == null && hasTraveledMinDistance()) {
            weaveAxisOrigin = new Vector2f(missile.getLocation().x, missile.getLocation().y);
            weaveAxisFacing = missile.getFacing();
            double rad = Math.toRadians(weaveAxisFacing);
            cachedForwardX = (float) Math.cos(rad);
            cachedForwardY = (float) Math.sin(rad);
            cachedPerpX = -cachedForwardY;
            cachedPerpY = cachedForwardX;
            weaveStartTime = elapsed;
            transitionStartFacing = missile.getFacing();
        }

        // Lock lanes once aligned with a target.
        // Group mode (target found before preliminary weave): all missiles share one salvo axis.
        // Solo mode (no early target, preliminary weave running): each missile sets its own axis.
        if (!lanesLocked && shouldLockLane()) {
            boolean soloMode = (weaveAxisOrigin != null);
            if (soloMode) {
                // Independent lock: axis points from current position toward the found target.
                weaveAxisFacing = getAngle(missile.getLocation(), homingTarget.getLocation());
                weaveAxisOrigin = new Vector2f(missile.getLocation().x, missile.getLocation().y);
            } else {
                // Group lock: first missile fixes the shared axis, others inherit it.
                if (!salvo.facingSet) {
                    salvo.facing = provisionalAxisFacing();
                    double rad = Math.toRadians(salvo.facing);
                    salvo.forwardX = (float) Math.cos(rad);
                    salvo.forwardY = (float) Math.sin(rad);
                    salvo.facingSet = true;
                }
                weaveAxisOrigin = salvo.origin;
                weaveAxisFacing = salvo.facing;
                cachedForwardX = salvo.forwardX;
                cachedForwardY = salvo.forwardY;
            }
            if (soloMode) {
                double rad = Math.toRadians(weaveAxisFacing);
                cachedForwardX = (float) Math.cos(rad);
                cachedForwardY = (float) Math.sin(rad);
            }
            cachedPerpX = -cachedForwardY;
            cachedPerpY = cachedForwardX;
            weaveStartTime = elapsed;
            transitionStartFacing = missile.getFacing();
            lanesLocked = true;
            homingTarget = null;
        }

        boolean targetValid = isValidEntity(target);

        if (!targetValid) {
            target = null;
            boolean withinEngageRange = homingTarget != null
                    && getDistanceSquared(missile.getLocation(), homingTarget.getLocation()) <= (ENGAGE_RANGE * ENGAGE_RANGE);
            if (weaveAxisOrigin != null && withinEngageRange && isValidEntity(homingTarget)) {
                target = homingTarget;
                acquiredElapsed = elapsed;
                Vector2f weavePointNow = computeWeaveAimPoint(missile.getLocation());
                weaveHeadingAtAcquire = (weavePointNow != null)
                        ? getAngle(missile.getLocation(), weavePointNow)
                        : weaveAxisFacing;
            }
        }

        // ---- Steering Execution ----
        float steerHeading;
        if (target == null) {
            if (weaveAxisOrigin != null) {
                Vector2f weavePoint = computeWeaveAimPoint(missile.getLocation());
                float rawWeaveHeading = (weavePoint != null)
                        ? getAngle(missile.getLocation(), weavePoint)
                        : weaveAxisFacing;

                float blendProgress = Math.min(1f, (elapsed - weaveStartTime) / WEAVE_TRANSITION_BLEND_TIME);
                if (blendProgress < 1f) {
                    float blendDelta = getShortestRotation(transitionStartFacing, rawWeaveHeading) * blendProgress;
                    steerHeading = transitionStartFacing + blendDelta;
                } else {
                    steerHeading = rawWeaveHeading;
                }
            } else if (homingTarget != null) {
                // Steer directly toward the target while un-locked instead of locking to launchFacing
                steerHeading = getAngle(missile.getLocation(), homingTarget.getLocation());
            } else {
                steerHeading = launchFacing;
            }
        } else {
            float targetHeading = getAngle(missile.getLocation(), target.getLocation());
            float blendProgress = Math.min(1f, (elapsed - acquiredElapsed) / AIM_BLEND_TIME);
            if (blendProgress >= 1f) {
                steerHeading = targetHeading;
            } else {
                float frozenWeaveHeading = (weaveHeadingAtAcquire != null)
                        ? weaveHeadingAtAcquire
                        : targetHeading;
                float blendDelta = getShortestRotation(frozenWeaveHeading, targetHeading) * blendProgress;
                steerHeading = frozenWeaveHeading + blendDelta;
            }
        }

        float aimAngle = getShortestRotation(missile.getFacing(), steerHeading);

        // Last stage: the longer we are locked on without hitting, the harder we are allowed to turn
        float turnMult = 1f;
        if (target != null) {
            float lockTime = elapsed - acquiredElapsed - LOCK_TURN_DELAY;
            if (lockTime > 0f) {
                turnMult = Math.min(LOCK_TURN_MAX_MULT, 1f + LOCK_TURN_RAMP_PER_SECOND * lockTime);
            }
        }

        if (turnMult > 1f) {
            // Drive the angular velocity directly so the ramped rate is not capped by the missile's base turn rate
            float maxTurn = missile.getMaxTurnRate() * turnMult;
            float desiredAngVel = Math.max(-maxTurn, Math.min(maxTurn, aimAngle * LOCK_TURN_GAIN));
            float maxStep = maxTurn * LOCK_TURN_ACCEL * amount;
            float angVel = missile.getAngularVelocity();
            angVel += Math.max(-maxStep, Math.min(maxStep, desiredAngVel - angVel));
            missile.setAngularVelocity(angVel);
        } else if (aimAngle < 0) {
            missile.giveCommand(ShipCommand.TURN_RIGHT);
        } else {
            missile.giveCommand(ShipCommand.TURN_LEFT);
        }
        if (Math.abs(aimAngle) < Math.abs(missile.getAngularVelocity()) * DAMPING) {
            missile.setAngularVelocity(aimAngle / DAMPING);
        }

        boolean withholdAccel = elapsed < myWithholdTime;
        float overshotAngle = (target != null) ? LOCKED_OVERSHOT_ANGLE : SCOUT_OVERSHOT_ANGLE;
        boolean underOvershoot = Math.abs(aimAngle) < overshotAngle;

        if (!withholdAccel && underOvershoot) {
            missile.giveCommand(ShipCommand.ACCELERATE);
        }
    }

    private boolean isValidEntity(CombatEntityAPI e) {
        return e != null
                && !(e instanceof ShipAPI && ((ShipAPI) e).isHulk())
                && engine.isEntityInPlay(e)
                && e.getCollisionClass() != CollisionClass.NONE;
    }

    private float provisionalAxisFacing() {
        if (salvo.facingSet) return salvo.facing;
        if (homingTarget != null) return getAngle(salvo.origin, homingTarget.getLocation());
        return launchFacing - myAngleOffset;
    }

    private boolean shouldLockLane() {
        if (!hasTraveledMinDistance()) return false;
        if (homingTarget == null) return false;

        // Allow locking as soon as minimum flight distance is met if a target is found
        return true;
    }

    private boolean hasTraveledMinDistance() {
        float distSq = getDistanceSquared(missile.getLocation(), spawnLocation);
        return distSq >= (effectiveMinFlightDistance * effectiveMinFlightDistance);
    }

    /**
     * Highly optimized weave calculation using pre-computed direction vectors and zero object allocations.
     */
    private Vector2f computeWeaveAimPoint(Vector2f fromPosition) {
        if (weaveAxisOrigin == null) return null;

        float relX = fromPosition.x - weaveAxisOrigin.x;
        float relY = fromPosition.y - weaveAxisOrigin.y;
        float axisForwardDist = Math.max(0f, relX * cachedForwardX + relY * cachedForwardY);

        float lateralAmplitude = Math.min(WEAVE_LATERAL_MAX, WEAVE_LATERAL_MIN + axisForwardDist * WEAVE_GROWTH_RATE);
        float laneScale = lanesLocked ? Math.min(1f, axisForwardDist / Math.max(1f, LANE_SPREAD_DISTANCE)) : 0f;
        float lateralOffset = (lanePosition * laneScale)
                + lateralAmplitude * (float) Math.sin(weaveRandomOffset + axisForwardDist * effectiveSpatialFrequency);

        float proportionalLookahead = lateralAmplitude / TAN_TARGET_ANGLE;
        float lookahead = Math.max(WEAVE_LOOKAHEAD_MIN, proportionalLookahead);

        float aimForwardDist = axisForwardDist + lookahead;

        reusableWeavePoint.x = weaveAxisOrigin.x + cachedForwardX * aimForwardDist + cachedPerpX * lateralOffset;
        reusableWeavePoint.y = weaveAxisOrigin.y + cachedForwardY * aimForwardDist + cachedPerpY * lateralOffset;

        return reusableWeavePoint;
    }

    private CombatEntityAPI findNearestEnemy(float searchRange, boolean allowFlares) {
        CombatEntityAPI best = null;
        float bestDistSq = searchRange * searchRange;

        ShipAPI sourceShip = (missile.getSource() != null) ? missile.getSource() : launchingShip;
        int myOwner = (sourceShip != null) ? sourceShip.getOwner() : -1;

        // Check if launching ship has ECCM
        boolean hasECCM = sourceShip != null && sourceShip.getVariant() != null && sourceShip.getVariant().hasHullMod("eccm");

        if (allowFlares) {
            // ECCM reduces the effective flare lure radius (e.g. 50% lure range = 0.25x distance sq penalty)
            float flareLureFactor = hasECCM ? 2.0f : 1.0f;

            List<MissileAPI> missiles = engine.getMissiles();
            int mSize = missiles.size();
            for (int i = 0; i < mSize; i++) {
                MissileAPI m = missiles.get(i);
                if (m == null || !m.isFlare() || m.getOwner() == myOwner) continue;

                float distSq = getDistanceSquared(missile.getLocation(), m.getLocation());
                // Multiply by flareLureFactor so flares appear FARTHER away if ECCM is present
                float effectiveDistSq = distSq * (flareLureFactor * flareLureFactor);

                if (effectiveDistSq < bestDistSq) {
                    bestDistSq = effectiveDistSq;
                    best = m;
                }
            }
        }

        List<ShipAPI> ships = engine.getShips();
        int sSize = ships.size();
        for (int i = 0; i < sSize; i++) {
            ShipAPI s = ships.get(i);
            if (s == null || !s.isAlive() || s.isHulk()) continue;
            if (s.getOwner() == myOwner || s.getHullSize() == ShipAPI.HullSize.FIGHTER) continue;

            float distSq = getDistanceSquared(missile.getLocation(), s.getLocation());
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                best = s;
            }
        }

        return best;
    }

    @Override
    public CombatEntityAPI getTarget() { return target; }

    @Override
    public void setTarget(CombatEntityAPI target) { this.target = target; }
}