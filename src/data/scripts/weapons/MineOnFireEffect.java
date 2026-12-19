package data.scripts.weapons;

import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.DamagingProjectileAPI;
import com.fs.starfarer.api.combat.MissileAPI;
import com.fs.starfarer.api.combat.OnFireEffectPlugin;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.util.Misc;
import org.lwjgl.util.vector.Vector2f;

import java.util.List;

public class MineOnFireEffect implements OnFireEffectPlugin {

    private static final float TARGET_SPEED = 30f;

    // Time to wait before picking speed and starting the brake
    private static final float START_DELAY = 0.1f;

    // Varied braking duration range
    private static final float MIN_BRAKE_DURATION = 4.0f;
    private static final float MAX_BRAKE_DURATION = 8.0f;

    @Override
    public void onFire(final DamagingProjectileAPI projectile, WeaponAPI weapon, final CombatEngineAPI engine) {
        if (projectile == null || !(projectile instanceof MissileAPI)) return;

        final MissileAPI missile = (MissileAPI) projectile;

        engine.addPlugin(new BaseEveryFrameCombatPlugin() {
            private float elapsed = 0f;
            private float initialSpeed = -1f;

            // Randomized duration per projectile (between 4.2 and 4.7 seconds)
            private final float brakeDuration = MIN_BRAKE_DURATION +
                    (Misc.random.nextFloat() * (MAX_BRAKE_DURATION - MIN_BRAKE_DURATION));

            @Override
            public void advance(float amount, List<InputEventAPI> events) {
                if (engine.isPaused()) return;

                if (!engine.isEntityInPlay(missile) || missile.isFading() || missile.didDamage()) {
                    engine.removePlugin(this);
                    return;
                }

                elapsed += amount;

                // 1. Wait for the delay period to pass
                if (elapsed >= START_DELAY) {

                    // 2. Pick the speed right when the delay ends
                    if (initialSpeed < 0f) {
                        initialSpeed = missile.getVelocity().length();
                    }

                    // 3. Slow down smoothly over the 4.2 - 4.7 second duration
                    float timeIntoBraking = elapsed - START_DELAY;
                    float brakeProgress = Math.min(1f, timeIntoBraking / brakeDuration);
                    float desiredSpeed = initialSpeed - ((initialSpeed - TARGET_SPEED) * brakeProgress);

                    Vector2f vel = missile.getVelocity();
                    float currentSpeed = vel.length();

                    if (currentSpeed > TARGET_SPEED && currentSpeed > 0f) {
                        vel.scale(desiredSpeed / currentSpeed);
                    }

                    if (brakeProgress >= 1f) {
                        engine.removePlugin(this);
                    }
                }
            }
        });
    }
}