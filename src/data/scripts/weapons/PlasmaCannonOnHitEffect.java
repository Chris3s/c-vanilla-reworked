package data.scripts.weapons;

import java.awt.Color;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatEntityAPI;
import com.fs.starfarer.api.combat.DamageAPI;
import com.fs.starfarer.api.combat.DamagingProjectileAPI;
import com.fs.starfarer.api.combat.EveryFrameWeaponEffectPlugin;
import com.fs.starfarer.api.combat.OnFireEffectPlugin;
import com.fs.starfarer.api.combat.OnHitEffectPlugin;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.combat.listeners.ApplyDamageResultAPI;
import com.fs.starfarer.api.combat.listeners.DamageDealtModifier;

public class PlasmaCannonOnHitEffect implements OnHitEffectPlugin, OnFireEffectPlugin,
        EveryFrameWeaponEffectPlugin, DamageDealtModifier {

    protected String weaponId;

    @Override
    public void advance(float amount, CombatEngineAPI engine, WeaponAPI weapon) {
        // Required by EveryFrameWeaponEffectPlugin
    }

    @Override
    public void onFire(DamagingProjectileAPI projectile, WeaponAPI weapon, CombatEngineAPI engine) {
        ShipAPI ship = weapon.getShip();
        if (ship != null && !ship.hasListenerOfClass(PlasmaCannonOnHitEffect.class)) {
            ship.addListener(this);
            weaponId = weapon.getId();
        }
    }

    @Override
    public void onHit(DamagingProjectileAPI projectile, CombatEntityAPI target,
                      Vector2f point, boolean shieldHit, ApplyDamageResultAPI damageResult, CombatEngineAPI engine) {
        // Optional visual effects when hitting a high-flux shield
        if (shieldHit && target instanceof ShipAPI) {
            ShipAPI ship = (ShipAPI) target;
            if (ship.getHardFluxLevel() >= 0.5f) {
                Vector2f vel = target.getVelocity();
                engine.addNegativeParticle(point, vel, 40f, 0f, 0.4f, new Color(255, 100, 50, 255));
                engine.addNegativeNebulaParticle(point, vel, 25f, 2f, 0f, 0f, 0.4f, new Color(255, 150, 50, 200));
            }
        }
    }

    @Override
    public String modifyDamageDealt(Object param, CombatEntityAPI target, DamageAPI damage, Vector2f point, boolean shieldHit) {
        if (param instanceof DamagingProjectileAPI) {
            DamagingProjectileAPI p = (DamagingProjectileAPI) param;

            // Ensure this projectile came from our plasma cannon
            if (p.getWeapon() != null && p.getWeapon().getId().equals(weaponId)) {

                if (shieldHit && target instanceof ShipAPI) {
                    ShipAPI ship = (ShipAPI) target;
                    float hardFluxLevel = ship.getHardFluxLevel(); // Range: 0.0 to 1.0

                    if (hardFluxLevel < 0.5f) {
                        // Below 50% hard flux: deal standard soft flux damage
                        damage.setSoftFlux(true);
                    } else {
                        // At or above 50% hard flux: convert to hard flux
                        damage.setForceHardFlux(true);

                        // Linear scaling factor:
                        // 50% hard flux  -> factor = 0.0 (+0% bonus damage)
                        // 100% hard flux -> factor = 1.0 (+100% bonus damage / 2x total damage)
                        float factor = (hardFluxLevel - 0.5f) / 0.5f;
                        factor = Math.min(Math.max(factor, 0f), 1f); // Clamp between 0.0 and 1.0

                        // Multiply damage by (1.0 + factor) -> 1.0x at 50% flux up to 2.0x at 100% flux
                        damage.getModifier().modifyMult("plasma_flux_scaling", 1.0f + factor);
                    }
                }
                return "plasma_cannon_modifier";
            }
        }
        return null;
    }
}