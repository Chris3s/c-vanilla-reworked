package data.scripts.hullmods;

import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.impl.campaign.ids.Stats;

public class ModularContainers extends BaseHullMod {

    public static float SHIELDED_HOLDS_CARGO_BONUS = 300f;

    // Global modifications across all modules
    public static float GLOBAL_MAINTENANCE_PENALTY_PERCENT = 50f;
    public static float GLOBAL_REPAIR_PENALTY_PERCENT = 50f;

    private static final String CONTROLLER_ID = "modular_containers_controller";

    // Player-facing visible IDs
    private static final String[] COPY_IDS = {
            "modular_containers_a",
            "modular_containers_b",
            "modular_containers_c",
            "modular_containers_d",
            "modular_containers_e"
    };

    // Uses your custom hidden marker "modular_containers_e1" at index 4
    private static final String[] REAL_MODS = {
            "repair_gantry",
            "ground_support",
            "shielded_holds",
            "missile_reload",
            "modular_containers_e1"
    };

    private static int getCurrentRealModIndex(ShipVariantAPI variant) {
        if (variant == null) return -1;
        for (int i = 0; i < REAL_MODS.length; i++) {
            if (variant.getHullMods().contains(REAL_MODS[i])) return i;
        }
        return -1;
    }

    @Override
    public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
        if (stats.getVariant() == null) return;
        ShipVariantAPI variant = stats.getVariant();

        if (CONTROLLER_ID.equals(id)) {
            int currentIndex = getCurrentRealModIndex(variant);

            // --- 1. STATE CYCLE ENGINE ---
            if (currentIndex == -1) {
                variant.addMod(COPY_IDS[0]);
                variant.addPermaMod(REAL_MODS[0]);
            } else if (!variant.getHullMods().contains(COPY_IDS[currentIndex])) {
                int nextIndex = (currentIndex + 1) % REAL_MODS.length;
                variant.removePermaMod(REAL_MODS[currentIndex]);
                variant.addMod(COPY_IDS[nextIndex]);
                variant.addPermaMod(REAL_MODS[nextIndex]);
            }

            // --- 2. GLOBAL MODIFICATIONS (Applies to all configurations) ---
            stats.getSuppliesPerMonth().modifyPercent(id, GLOBAL_MAINTENANCE_PENALTY_PERCENT);

            // Out-of-combat repair rate & CR recovery speed decreased by 50%
            stats.getBaseCRRecoveryRatePercentPerDay().modifyPercent(id, -GLOBAL_REPAIR_PENALTY_PERCENT);
            stats.getRepairRatePercentPerDay().modifyPercent(id, -GLOBAL_REPAIR_PENALTY_PERCENT);

            // In-combat component repair time increased by 50%
            stats.getCombatEngineRepairTimeMult().modifyPercent(id, GLOBAL_REPAIR_PENALTY_PERCENT);
            stats.getCombatWeaponRepairTimeMult().modifyPercent(id, GLOBAL_REPAIR_PENALTY_PERCENT);

            // --- 3. CONFIGURATION SPECIFIC MOD EFFECTS ---
            if (variant.hasHullMod("shielded_holds")) {
                stats.getCargoMod().modifyFlat(id, SHIELDED_HOLDS_CARGO_BONUS);
            }

            // --- 4. HANGAR CONFIGURATION: delegate to ConvertedHangar ---
            if (variant.hasHullMod("modular_containers_e1")) {
                stats.getDynamic().getMod(Stats.CONVERTED_HANGAR_MOD).modifyFlat(id, 1f);
                stats.getDynamic().getMod(Stats.CONVERTED_HANGAR_NO_REARM_INCREASE).modifyFlat(id, 1f);
                stats.getDynamic().getMod(Stats.CONVERTED_HANGAR_NO_REFIT_PENALTY).modifyFlat(id, 1f);

                // Force ConvertedHangar to reprocess fresh after the above
                // contributions have landed this pass.
                if (variant.hasHullMod("converted_hangar")) {
                    variant.addSuppressedMod("converted_hangar");
                    variant.removeSuppressedMod("converted_hangar");
                }
            } else {
                stats.getDynamic().getMod(Stats.CONVERTED_HANGAR_MOD).unmodify(id);
                stats.getDynamic().getMod(Stats.CONVERTED_HANGAR_NO_REARM_INCREASE).unmodify(id);
                stats.getDynamic().getMod(Stats.CONVERTED_HANGAR_NO_REFIT_PENALTY).unmodify(id);
            }

            // Always ensure CR per deployment modifier registry stays pristine across state hops
            stats.getCRPerDeploymentPercent().unmodify(id);
        }
    }

    @Override
    public String getDescriptionParam(int index, HullSize hullSize, ShipAPI ship) {
        if (index == 0) return "" + (int) GLOBAL_MAINTENANCE_PENALTY_PERCENT + "%";
        if (index == 1) return "" + (int) GLOBAL_REPAIR_PENALTY_PERCENT + "%";

        if (ship == null || ship.getVariant() == null) return null;

        if (ship.getVariant().hasHullMod("shielded_holds")) {
            if (index == 2) return "" + (int) SHIELDED_HOLDS_CARGO_BONUS;
        }

        return null;
    }

    @Override
    public boolean isApplicableToShip(ShipAPI ship) {
        return ship != null && ship.getHullSpec() != null && "gemini".equals(ship.getHullSpec().getHullId());
    }

    @Override
    public int getDisplaySortOrder() {
        return 0;
    }
}