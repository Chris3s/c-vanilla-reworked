package data.scripts.weapons;

import com.fs.starfarer.api.combat.BeamAPI;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatEntityAPI;
import com.fs.starfarer.api.combat.DamageAPI;
import com.fs.starfarer.api.combat.DamagingProjectileAPI;
import com.fs.starfarer.api.combat.EveryFrameWeaponEffectPlugin;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.combat.WeaponAPI.WeaponSize;
import com.fs.starfarer.api.combat.WeaponAPI.WeaponType;
import com.fs.starfarer.api.combat.listeners.DamageDealtModifier;
import com.fs.starfarer.api.combat.listeners.WeaponBaseRangeModifier;
import org.lwjgl.util.vector.Vector2f;

public class WeaponSlotStats implements EveryFrameWeaponEffectPlugin {

    // Feature toggles
    private static final boolean ENABLE_HYBRID_RANGE = true;
    private static final boolean ENABLE_COMPOSITE_COOLDOWN = false;
    private static final boolean ENABLE_SYNERGY_DAMAGE = false;

    private static final String DAMAGE_MOD_ID = "weapon_slot_stats_damage";

    private static final float HYBRID_RANGE_PENALTY_SMALL = 100f;
    private static final float HYBRID_RANGE_PENALTY_MEDIUM = 200f;
    private static final float HYBRID_RANGE_PENALTY_LARGE = 300f;

    private static final float SYNERGY_DAMAGE_MULT = 0.5f;

    // 1.5x cooldown = add 50% of the freshly started cooldown
    private static final float COMPOSITE_COOLDOWN_EXTRA = 0.5f;

    // Each weapon gets its own plugin instance, so this is per-weapon state.
    private float prevCooldownRemaining = 0f;

    @Override
    public void advance(float amount, CombatEngineAPI engine, WeaponAPI weapon) {
        ShipAPI ship = weapon.getShip();
        if (ship == null) return;

        // Register listeners once per ship
        if (ENABLE_HYBRID_RANGE && !ship.hasListenerOfClass(RangeMod.class)) {
            ship.addListener(new RangeMod());
        }
        if (ENABLE_SYNERGY_DAMAGE && !ship.hasListenerOfClass(DamageMod.class)) {
            ship.addListener(new DamageMod());
        }

        // Composite in ballistic slot: when cooldown jumps up (weapon just fired),
        // extend it once by 50%.
        if (!ENABLE_COMPOSITE_COOLDOWN) return;

        float cd = weapon.getCooldownRemaining();
        if (isComposite(weapon) && cd > prevCooldownRemaining + 0.0001f) {
            cd *= (1f + COMPOSITE_COOLDOWN_EXTRA);
            weapon.setRemainingCooldownTo(cd);
        }
        prevCooldownRemaining = cd;
    }

    private static class RangeMod implements WeaponBaseRangeModifier {
        @Override
        public float getWeaponBaseRangePercentMod(ShipAPI ship, WeaponAPI weapon) {
            return 0f;
        }

        @Override
        public float getWeaponBaseRangeMultMod(ShipAPI ship, WeaponAPI weapon) {
            return 1f;
        }

        @Override
        public float getWeaponBaseRangeFlatMod(ShipAPI ship, WeaponAPI weapon) {
            if (!usesPlugin(weapon) || !isHybrid(weapon)) return 0f;
            WeaponSize size = weapon.getSize();
            return switch (size) {
                case SMALL -> -HYBRID_RANGE_PENALTY_SMALL;
                case MEDIUM -> -HYBRID_RANGE_PENALTY_MEDIUM;
                case LARGE -> -HYBRID_RANGE_PENALTY_LARGE;
                default -> 0f;
            };
        }
    }

    private static class DamageMod implements DamageDealtModifier {
        @Override
        public String modifyDamageDealt(Object param, CombatEntityAPI target, DamageAPI damage,
                                        Vector2f point, boolean shieldHit) {
            WeaponAPI weapon = null;
            if (param instanceof DamagingProjectileAPI proj) {
                weapon = proj.getWeapon();
            } else if (param instanceof BeamAPI beam) {
                weapon = beam.getWeapon();
            }
            if (weapon == null || !usesPlugin(weapon) || !isSynergy(weapon)) return null;

            damage.getModifier().modifyMult(DAMAGE_MOD_ID, SYNERGY_DAMAGE_MULT);
            return DAMAGE_MOD_ID;
        }
    }

    private static boolean usesPlugin(WeaponAPI weapon) {
        return weapon.getEffectPlugin() instanceof WeaponSlotStats;
    }

    private static boolean isHybrid(WeaponAPI weapon) {
        return weapon.getSpec().getMountType() == WeaponType.HYBRID
                && weapon.getSlot().getWeaponType() == WeaponType.ENERGY;
    }

    private static boolean isComposite(WeaponAPI weapon) {
        return weapon.getSpec().getMountType() == WeaponType.COMPOSITE
                && weapon.getSlot().getWeaponType() == WeaponType.BALLISTIC;
    }

    private static boolean isSynergy(WeaponAPI weapon) {
        return weapon.getSpec().getMountType() == WeaponType.SYNERGY
                && weapon.getSlot().getWeaponType() == WeaponType.ENERGY;
    }
}