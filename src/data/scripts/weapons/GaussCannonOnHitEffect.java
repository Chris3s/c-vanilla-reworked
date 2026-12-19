package data.scripts.weapons;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatEntityAPI;
import com.fs.starfarer.api.combat.DamagingProjectileAPI;
import com.fs.starfarer.api.combat.OnHitEffectPlugin;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.listeners.ApplyDamageResultAPI;

public class GaussCannonOnHitEffect implements OnHitEffectPlugin {

    public void onHit(DamagingProjectileAPI projectile, CombatEntityAPI target,
                      Vector2f point, boolean shieldHit, ApplyDamageResultAPI damageResult,
                      CombatEngineAPI engine) {

        if (shieldHit || !(target instanceof ShipAPI)) return;

        float postArmorDamage = damageResult.getDamageToHull() + damageResult.getTotalDamageToArmor();
        if (postArmorDamage <= 0f) return;

        // Sets EMP directly on this hit's result, same as a normal static "emp" stat would -
        // no arc entity, no visual jump, just a regular EMP-carrying hit resolved by the
        // engine's own built-in proximity-based weapon/engine targeting.
        damageResult.setEmpDamage(postArmorDamage);
    }
}