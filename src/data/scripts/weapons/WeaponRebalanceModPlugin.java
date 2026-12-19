package data.scripts.weapons;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.PluginPick;
import com.fs.starfarer.api.campaign.CampaignPlugin.PickPriority;
import com.fs.starfarer.api.combat.MissileAIPlugin;
import com.fs.starfarer.api.combat.MissileAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.loading.WeaponSpecAPI;

import java.util.HashMap;
import java.util.Map;

public class WeaponRebalanceModPlugin extends BaseModPlugin {

    /** Widest fork angle (degrees from the centre line to the outermost missile) per weapon id. */
    private static final Map<String, Float> FORK_ANGLE_BY_WEAPON = new HashMap<>();

    static {
        FORK_ANGLE_BY_WEAPON.put("breach", 60f);
        FORK_ANGLE_BY_WEAPON.put("breachpod", 75f);
    }

    @Override
    public PluginPick<MissileAIPlugin> pickMissileAI(MissileAPI missile, ShipAPI launchingShip) {
        WeaponSpecAPI spec = missile.getWeaponSpec();
        if (spec == null) return null;

        Float forkAngle = FORK_ANGLE_BY_WEAPON.get(spec.getWeaponId());
        if (forkAngle == null) return null;

        // Missiles per volley comes from the weapon's burst size (weapon_data.csv).
        // Volleys are tracked per weapon instance; fall back to the ship if the weapon isn't set yet.
        WeaponAPI weapon = missile.getWeapon();
        Object volleyKey = (weapon != null) ? weapon : launchingShip;

        MissileAIPlugin ai = new BreachAI(missile, launchingShip, volleyKey, forkAngle, spec.getBurstSize());
        return new PluginPick<MissileAIPlugin>(ai, PickPriority.MOD_SPECIFIC);
    }
}