package data.scripts.weapons;

import java.util.List;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.combat.BeamAPI;
import com.fs.starfarer.api.combat.BeamEffectPlugin;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatEntityAPI;
import com.fs.starfarer.api.combat.DamageAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.combat.listeners.AdvanceableListener;
import com.fs.starfarer.api.combat.listeners.DamageTakenModifier;
import com.fs.starfarer.api.util.TimeoutTracker;

public class TacLaserBeamEffect implements BeamEffectPlugin {

    public static float EFFECT_DUR = 1f;

    // Configurable placeholders for individual damage percentage increments per beam hit tier
    public static float DAMAGE_PERCENT_ONE = 4f;
    public static float DAMAGE_PERCENT_TWO = 3f;
    public static float DAMAGE_PERCENT_THREE = 2f;
    public static float DAMAGE_PERCENT_FOUR = 1f;

    protected boolean wasZero = true;

    @Override
    public void advance(float amount, CombatEngineAPI engine, BeamAPI beam) {
        CombatEntityAPI target = beam.getDamageTarget();
        if (target instanceof ShipAPI && beam.getBrightness() >= 1f && beam.getWeapon() != null) {
            float dur = beam.getDamage().getDpsDuration();
            // Needed because when the ship is in fast-time, dpsDuration will not be reset every frame as it should be
            if (!wasZero) dur = 0;
            wasZero = beam.getDamage().getDpsDuration() <= 0;

            if (dur > 0) {
                // Check if it hit hull or armor (i.e., NOT shielded or shield didn't block it)
                boolean hitShield = target.getShield() != null && target.getShield().isWithinArc(beam.getTo());
                if (!hitShield) {
                    ShipAPI ship = (ShipAPI) target;
                    if (!ship.hasListenerOfClass(TacLaserDamageTakenMod.class)) {
                        ship.addListener(new TacLaserDamageTakenMod(ship));
                    }
                    List<TacLaserDamageTakenMod> listeners = ship.getListeners(TacLaserDamageTakenMod.class);
                    if (listeners.isEmpty()) return;

                    TacLaserDamageTakenMod listener = listeners.get(0);
                    listener.notifyHit(beam.getWeapon());
                }
            }
        }
    }

    public static String DAMAGE_MOD_ID = "taclaser_dam_mod";

    public static class TacLaserDamageTakenMod implements AdvanceableListener, DamageTakenModifier {
        protected ShipAPI ship;
        protected TimeoutTracker<WeaponAPI> recentHits = new TimeoutTracker<WeaponAPI>();

        public TacLaserDamageTakenMod(ShipAPI ship) {
            this.ship = ship;
            // Register this instance as a DamageTakenModifier listener to the ship
            if (!ship.hasListener(this)) {
                ship.addListener(this);
            }
        }

        public void notifyHit(WeaponAPI w) {
            recentHits.add(w, EFFECT_DUR, EFFECT_DUR);
        }

        @Override
        public void advance(float amount) {
            recentHits.advance(amount);

            if (recentHits.getItems().isEmpty()) {
                ship.removeListener(this);
                ship.getMutableStats().getHullDamageTakenMult().unmodify(DAMAGE_MOD_ID);
                ship.getMutableStats().getArmorDamageTakenMult().unmodify(DAMAGE_MOD_ID);
            }
        }

        @Override
        public String modifyDamageTaken(Object param, CombatEntityAPI target, DamageAPI damage, Vector2f point, boolean shieldHit) {
            if (shieldHit) return null;

            int beams = recentHits.getItems().size();
            float bonus = 0;

            if (beams == 1) {
                bonus = DAMAGE_PERCENT_ONE;
            } else if (beams == 2) {
                bonus = DAMAGE_PERCENT_ONE + DAMAGE_PERCENT_TWO;
            } else if (beams == 3) {
                bonus = DAMAGE_PERCENT_ONE + DAMAGE_PERCENT_TWO + DAMAGE_PERCENT_THREE;
            } else if (beams >= 4) {
                bonus = DAMAGE_PERCENT_ONE + DAMAGE_PERCENT_TWO + DAMAGE_PERCENT_THREE + DAMAGE_PERCENT_FOUR;
            }

            if (bonus > 0) {
                float mult = 1f + bonus * 0.01f;
                ship.getMutableStats().getHullDamageTakenMult().modifyMult(DAMAGE_MOD_ID, mult);
                ship.getMutableStats().getArmorDamageTakenMult().modifyMult(DAMAGE_MOD_ID, mult);
            }

            return null;
        }
    }
}