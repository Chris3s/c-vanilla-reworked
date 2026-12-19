package data.scripts.weapons;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatEntityAPI;
import com.fs.starfarer.api.combat.DamageAPI;
import com.fs.starfarer.api.combat.DamagingProjectileAPI;
import com.fs.starfarer.api.combat.OnFireEffectPlugin;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.combat.listeners.DamageDealtModifier;

public class KineticBlasterOnHitEffect implements OnFireEffectPlugin {

    // Total damage multiplier on shield hits (2 = double)
    public static final float SHIELD_DAMAGE_MULT = 2f;

    private static final String MOD_ID = "kinetic_blaster_shield_mult";

    @Override
    public void onFire(DamagingProjectileAPI projectile, WeaponAPI weapon, CombatEngineAPI engine) {
        ShipAPI ship = weapon.getShip();
        if (ship == null) return;

        // One listener per ship, shared by every weapon that uses this class
        List<ShieldDamageListener> existing = ship.getListeners(ShieldDamageListener.class);
        ShieldDamageListener listener;
        if (existing == null || existing.isEmpty()) {
            listener = new ShieldDamageListener();
            ship.addListener(listener);
        } else {
            listener = existing.get(0);
        }
        listener.weaponIds.add(weapon.getId());
    }

    public static class ShieldDamageListener implements DamageDealtModifier {

        public final Set<String> weaponIds = new HashSet<String>();

        @Override
        public String modifyDamageDealt(Object param, CombatEntityAPI target, DamageAPI damage,
                                        Vector2f point, boolean shieldHit) {
            if (!shieldHit || !(target instanceof ShipAPI)) return null;
            if (!(param instanceof DamagingProjectileAPI)) return null;

            DamagingProjectileAPI p = (DamagingProjectileAPI) param;
            if (p.getWeapon() == null || !weaponIds.contains(p.getWeapon().getId())) return null;

            damage.getModifier().modifyMult(MOD_ID, SHIELD_DAMAGE_MULT);
            return MOD_ID;
        }
    }
}