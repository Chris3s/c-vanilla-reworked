package data.scripts.shipsystems;

import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.loading.WeaponSpecAPI;
import org.lwjgl.util.vector.Vector2f;

public class CPhaseCloakAI implements ShipSystemAIScript {
    private ShipAPI ship;
    private ShipSystemAPI system;

    @Override
    public void init(ShipAPI ship, ShipSystemAPI system, ShipwideAIFlags flags, CombatEngineAPI engine) {
        this.ship = ship;
        this.system = system;
    }

    @Override
    public void advance(float amount, Vector2f missileDangerDir, Vector2f collisionDangerDir, ShipAPI target) {
        ShipSystemAPI cloak = ship.getPhaseCloak();
        if (cloak == null) cloak = system;
        if (cloak == null) return;
        if (!canUseSystemThisFrame(cloak)) return;

        boolean isCloakActive = cloak.isActive() || cloak.getState() == ShipSystemAPI.SystemState.IN;
        boolean backingOff = ship.getAIFlags().hasFlag(ShipwideAIFlags.AIFlags.BACK_OFF);
        boolean pursuing = ship.getAIFlags().hasFlag(ShipwideAIFlags.AIFlags.PURSUING);

        // 1. ALREADY PHASED: Decide when to DEPHASE
        if (isCloakActive) {
            if (pursuing && areAllWeaponsReady()) {
                ship.useSystem();
            }
            return;
        }

        // 2. CURRENTLY UNPHASED: Decide when to PHASE IN
        if (backingOff) {
            ship.useSystem();
            return;
        }

        if (pursuing) {
            float firingWeapons = 0f;
            int totalWeapons = 0;
            for (WeaponAPI weapon : ship.getAllWeapons()) {
                if (!weapon.isDecorative() && !weapon.hasAIHint(WeaponAPI.AIHints.PD) && weapon.getRefireDelay() > 2f) {
                    if (weapon.isFiring()) firingWeapons += weapon.getSize() == WeaponAPI.WeaponSize.LARGE ? 4 : 2;
                    totalWeapons += 1;
                }
            }

            boolean notHeavilyFiring = totalWeapons == 0 || (firingWeapons / totalWeapons) <= 2f;
            boolean hasSoftFluxHeadroom = (ship.getFluxLevel() - ship.getHardFluxLevel()) > 0.2f;

            if (notHeavilyFiring && hasSoftFluxHeadroom) {
                ship.useSystem();
            }
        }
    }

    /**
     * Vanilla replacement for LazyLib's AIUtils.canUseSystemThisFrame.
     * Unlike a plain "system is idle" check, this still allows the call while the
     * cloak is active, so the AI can decide to dephase.
     */
    private boolean canUseSystemThisFrame(ShipSystemAPI cloak) {
        if (ship == null || !ship.isAlive()) return false;
        if (ship.getFluxTracker().isOverloadedOrVenting()) return false;
        if (cloak.isActive() || cloak.getState() == ShipSystemAPI.SystemState.IN) return true;
        return cloak.getState() == ShipSystemAPI.SystemState.IDLE && cloak.getCooldownRemaining() <= 0f;
    }

    /**
     * Checks if all non-decorative, non-PD weapons are off cooldown and ready to fire.
     * - Weapons with no ammo left and no ammo regen are ignored.
     * - Weapons that regenerate ammo must reach their burst/clip threshold first.
     */
    private boolean areAllWeaponsReady() {
        boolean hasOffensiveWeapon = false;

        for (WeaponAPI weapon : ship.getAllWeapons()) {
            if (weapon.isDecorative() || weapon.hasAIHint(WeaponAPI.AIHints.PD)) continue;
            if (weapon.isDisabled()) continue;

            if (weapon.usesAmmo()) {
                int currentAmmo = weapon.getAmmo();
                int maxAmmo = weapon.getMaxAmmo();
                float ammoPerSec = weapon.getAmmoPerSecond();

                // Ignore weapons with no ammo left that cannot regenerate
                if (currentAmmo <= 0 && ammoPerSec <= 0f) {
                    continue;
                }

                // For regenerating ammo weapons, wait until burst/clip size is full
                if (ammoPerSec > 0f) {
                    WeaponSpecAPI spec = weapon.getSpec();
                    int burstSize = (spec != null && spec.getBurstSize() > 0) ? spec.getBurstSize() : maxAmmo;
                    int requiredAmmo = (maxAmmo > 0) ? Math.min(burstSize, maxAmmo) : burstSize;

                    if (requiredAmmo > 0 && currentAmmo < requiredAmmo) {
                        return false;
                    }
                }
            }

            hasOffensiveWeapon = true;
            if (weapon.getCooldownRemaining() > 0f) {
                return false;
            }
        }

        return hasOffensiveWeapon;
    }
}