package data.scripts.weapons;

import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.DamagingProjectileAPI;
import com.fs.starfarer.api.combat.MissileAPI;
import com.fs.starfarer.api.combat.OnFireEffectPlugin;
import com.fs.starfarer.api.combat.WeaponAPI;

import java.util.HashMap;
import java.util.Map;

/**
 * Attaches BreachAI to every missile of the breach weapons (set as "onFireEffect" in breach_srm.proj).
 * Missiles per volley come straight from the weapon's burst size, so weapon_data.csv is the single source for it.
 */
public class BreachOnFireEffect implements OnFireEffectPlugin {

    /** Widest fork angle (degrees from the centre line to the outermost missile) per weapon id. */
    private static final Map<String, Float> FORK_ANGLE_BY_WEAPON = new HashMap<>();
    private static final float DEFAULT_FORK_ANGLE = 60f;

    static {
        FORK_ANGLE_BY_WEAPON.put("breach", 60f);
        FORK_ANGLE_BY_WEAPON.put("breachpod", 75f);
    }

    @Override
    public void onFire(DamagingProjectileAPI projectile, WeaponAPI weapon, CombatEngineAPI engine) {
        if (!(projectile instanceof MissileAPI)) return;
        MissileAPI missile = (MissileAPI) projectile;

        Float fork = FORK_ANGLE_BY_WEAPON.get(weapon.getId());
        float forkAngle = (fork != null) ? fork : DEFAULT_FORK_ANGLE;
        int missilesPerVolley = weapon.getSpec().getBurstSize();

        missile.setMissileAI(new BreachAI(missile, weapon.getShip(), weapon, forkAngle, missilesPerVolley));
    }
}