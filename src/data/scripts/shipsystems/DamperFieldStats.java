package data.scripts.shipsystems;

import java.util.HashMap;
import java.util.Map;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.combat.ShipSystemAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript;

public class DamperFieldStats extends BaseShipSystemScript {

    private static Map<HullSize, Float> mag = new HashMap<HullSize, Float>();
    static {
        mag.put(HullSize.FIGHTER, 0.25f);
        mag.put(HullSize.FRIGATE, 0.25f);
        mag.put(HullSize.DESTROYER, 0.34f);
        mag.put(HullSize.CRUISER, 0.50f);
        mag.put(HullSize.CAPITAL_SHIP, 0.67f);
    }

    private static Map<HullSize, Float> maneuverabilityMag = new HashMap<HullSize, Float>();
    static {
        maneuverabilityMag.put(HullSize.FIGHTER, 0.25f);
        maneuverabilityMag.put(HullSize.FRIGATE, 0.25f);
        maneuverabilityMag.put(HullSize.DESTROYER, 0.34f);
        maneuverabilityMag.put(HullSize.CRUISER, 0.50f);
        maneuverabilityMag.put(HullSize.CAPITAL_SHIP, 0.67f);
    }

    protected Object STATUSKEY1 = new Object();

    public void apply(MutableShipStatsAPI stats, String id, State state, float effectLevel) {
        effectLevel = 1f;

        float mult = mag.get(HullSize.CRUISER);
        float maneuverabilityMult = maneuverabilityMag.get(HullSize.CRUISER);
        if (stats.getVariant() != null) {
            HullSize hullSize = stats.getVariant().getHullSize();
            if (mag.containsKey(hullSize)) mult = mag.get(hullSize);
            if (maneuverabilityMag.containsKey(hullSize)) maneuverabilityMult = maneuverabilityMag.get(hullSize);
        }

        stats.getHullDamageTakenMult().modifyMult(id, 1f - (1f - mult) * effectLevel);
        stats.getArmorDamageTakenMult().modifyMult(id, 1f - (1f - mult) * effectLevel);
        stats.getEmpDamageTakenMult().modifyMult(id, 1f - (1f - mult) * effectLevel);

        // Rate of fire for ballistic and non-beam energy weapons
        stats.getBallisticRoFMult().modifyMult(id, mult);
        stats.getEnergyRoFMult().modifyMult(id, mult);

        // Beam weapon damage dealt modifier (since beams don't use RoF multipliers)
        stats.getBeamWeaponDamageMult().modifyMult(id, mult);

        // Maneuverability scales with hull size (0.25 to 0.67)
        stats.getMaxTurnRate().modifyMult(id, maneuverabilityMult);
        stats.getTurnAcceleration().modifyMult(id, maneuverabilityMult);

        ShipAPI ship = null;
        boolean player = false;
        if (stats.getEntity() instanceof ShipAPI) {
            ship = (ShipAPI) stats.getEntity();
            player = ship == Global.getCombatEngine().getPlayerShip();
        }
        if (player) {
            ShipSystemAPI system = getDamper(ship);
            if (system != null) {
                float percent = (1f - mult) * effectLevel * 100;
                Global.getCombatEngine().maintainStatusForPlayerShip(STATUSKEY1,
                        system.getSpecAPI().getIconSpriteName(), system.getDisplayName(),
                        (int) Math.round(percent) + "% less damage taken", false);
            }
        }
    }

    public static ShipSystemAPI getDamper(ShipAPI ship) {
        ShipSystemAPI system = ship.getPhaseCloak();
        if (system != null && system.getId().equals("damper")) return system;
        if (system != null && system.getId().equals("damper_omega")) return system;
        if (system != null && system.getSpecAPI() != null && system.getSpecAPI().hasTag(Tags.SYSTEM_USES_DAMPER_FIELD_AI)) return system;
        return ship.getSystem();
    }

    public void unapply(MutableShipStatsAPI stats, String id) {
        stats.getHullDamageTakenMult().unmodify(id);
        stats.getArmorDamageTakenMult().unmodify(id);
        stats.getEmpDamageTakenMult().unmodify(id);
        stats.getBallisticRoFMult().unmodify(id);
        stats.getEnergyRoFMult().unmodify(id);
        stats.getBeamWeaponDamageMult().unmodify(id);
        stats.getMaxTurnRate().unmodify(id);
        stats.getTurnAcceleration().unmodify(id);
    }
}