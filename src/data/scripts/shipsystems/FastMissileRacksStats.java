package data.scripts.shipsystems;

import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.combat.WeaponAPI.WeaponType;
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript;

public class FastMissileRacksStats extends BaseShipSystemScript {

    private boolean ammoGranted = false;

    @Override
    public void apply(MutableShipStatsAPI stats, String id, State state, float effectLevel) {
        if (!(stats.getEntity() instanceof ShipAPI)) return;
        ShipAPI ship = (ShipAPI) stats.getEntity();

        if (state != State.IN && state != State.ACTIVE) return;

        boolean firstFrame = !ammoGranted;
        ammoGranted = true;

        if (firstFrame) {
            System.out.println("FastMissileRacksStats triggered on " + ship.getName());
        }

        for (WeaponAPI w : ship.getAllWeapons()) {
            if (w.getType() != WeaponType.MISSILE) continue;

            // One-time burst of ammo, only for regenerating missiles (ammoPerSecond > 0)
            if (firstFrame && w.usesAmmo() && w.getAmmoPerSecond() > 0f) {
                int burstSize = Math.max(1, w.getSpec().getBurstSize());
                int before = w.getAmmo();
                int after = Math.min(w.getMaxAmmo(), before + burstSize);
                w.setAmmo(after);
                System.out.println("  " + w.getId() + ": ammo " + before + " -> " + after);
            }

            // Cooldown reset for all missile weapons; repeated while charging up so nothing re-applies it
            if (state == State.IN || firstFrame) {
                w.setRemainingCooldownTo(0f);
            }
        }
    }

    @Override
    public void unapply(MutableShipStatsAPI stats, String id) {
        ammoGranted = false;
    }
}