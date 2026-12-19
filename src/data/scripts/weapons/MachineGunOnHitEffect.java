package data.scripts.weapons;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatEntityAPI;
import com.fs.starfarer.api.combat.DamageAPI;
import com.fs.starfarer.api.combat.DamagingProjectileAPI;
import com.fs.starfarer.api.combat.MissileAPI;
import com.fs.starfarer.api.combat.OnFireEffectPlugin;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.combat.listeners.DamageDealtModifier;

/**
 * Multiplies the damage of this weapon against fighters and missiles (one real hit, so shields
 * and armor are applied once on the full amount). Works for any number of different weapons
 * that use this class on the same ship.
 *
 * Set this class as "onFireEffect" in the weapon's .wpn file.
 */
public class MachineGunOnHitEffect implements OnFireEffectPlugin {

    // Total damage multiplier against fighters and missiles (2 = double)
    public static final float DAMAGE_MULT = 2f;

    private static final String MOD_ID = "machinegun_small_craft_mult";

    @Override
    public void onFire(DamagingProjectileAPI projectile, WeaponAPI weapon, CombatEngineAPI engine) {
        ShipAPI ship = weapon.getShip();
        if (ship == null) return;

        // One listener per ship, shared by every weapon that uses this class
        List<SmallCraftDamageListener> existing = ship.getListeners(SmallCraftDamageListener.class);
        SmallCraftDamageListener listener;
        if (existing == null || existing.isEmpty()) {
            listener = new SmallCraftDamageListener();
            ship.addListener(listener);
        } else {
            listener = existing.get(0);
        }
        listener.weaponIds.add(weapon.getId());
    }

    public static class SmallCraftDamageListener implements DamageDealtModifier {

        public final Set<String> weaponIds = new HashSet<String>();

        @Override
        public String modifyDamageDealt(Object param, CombatEntityAPI target, DamageAPI damage,
                                        Vector2f point, boolean shieldHit) {
            if (!(param instanceof DamagingProjectileAPI)) return null;

            DamagingProjectileAPI p = (DamagingProjectileAPI) param;
            if (p.getWeapon() == null || !weaponIds.contains(p.getWeapon().getId())) return null;

            boolean isMissile = target instanceof MissileAPI;
            boolean isFighter = target instanceof ShipAPI && ((ShipAPI) target).isFighter();
            if (!isMissile && !isFighter) return null;

            damage.getModifier().modifyMult(MOD_ID, DAMAGE_MULT);
            return MOD_ID;
        }
    }
}