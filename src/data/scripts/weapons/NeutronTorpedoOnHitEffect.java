package data.scripts.weapons;

import java.awt.Color;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatEntityAPI;
import com.fs.starfarer.api.combat.DamageType;
import com.fs.starfarer.api.combat.DamagingProjectileAPI;
import com.fs.starfarer.api.combat.EmpArcEntityAPI;
import com.fs.starfarer.api.combat.EmpArcEntityAPI.EmpArcParams;
import com.fs.starfarer.api.combat.OnHitEffectPlugin;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.listeners.ApplyDamageResultAPI;
import com.fs.starfarer.api.util.Misc;

public class NeutronTorpedoOnHitEffect implements OnHitEffectPlugin {

    // Default arc range for direct hull hits
    public int MIN_HULL_ARCS = 10;
    public int MAX_HULL_ARCS = 15;

    // Fallback color for missile entity compatibility
    public static final Color DEFAULT_ARC_COLOR = new Color(100, 165, 255, 255);

    @Override
    public void onHit(DamagingProjectileAPI projectile, CombatEntityAPI target,
                      Vector2f point, boolean shieldHit, ApplyDamageResultAPI damageResult, CombatEngineAPI engine) {

        int numArcs = 0;

        if (shieldHit) {
            float hardFlux = 0f;
            if (target instanceof ShipAPI) {
                hardFlux = ((ShipAPI) target).getHardFluxLevel(); // Returns 0.0f to 1.0f
            }
            // Scales linearly from 1 to 11 based on flux, then adds the guaranteed +4 bonus (5 to 15 total)
            int scaledArcs = 1 + Math.round(hardFlux * 10f);
            numArcs = scaledArcs + 4;
        } else {
            // Unchanged hull hit behavior
            numArcs = MIN_HULL_ARCS + Misc.random.nextInt(MAX_HULL_ARCS - MIN_HULL_ARCS + 1);
        }

        float emp = projectile.getEmpAmount();
        float dam = 0f;

        // Null-safe color check for missiles
        Color arcFringeColor = DEFAULT_ARC_COLOR;
        if (projectile.getProjectileSpec() != null) {
            arcFringeColor = projectile.getProjectileSpec().getFringeColor();
        }

        EmpArcParams params = new EmpArcParams();
        params.segmentLengthMult = 8f;
        params.zigZagReductionFactor = 0.5f;
        params.flickerRateMult = 1f;
        params.fadeOutDist = 1000f;
        params.minFadeOutMult = 1f;
        params.glowSizeMult = 0.5f;
        params.glowAlphaMult = 0.75f;

        // Spawns 100% of the calculated arcs through shields or into hull
        for (int i = 0; i < numArcs; i++) {
            EmpArcEntityAPI arc = engine.spawnEmpArcPierceShields(
                    projectile.getSource(), point, target, target,
                    DamageType.ENERGY,
                    dam,
                    emp,
                    100000f,
                    "voltaic_discharge_emp_impact",
                    20f,
                    arcFringeColor,
                    Color.white,
                    params);
            arc.setRenderGlowAtStart(false);
        }
    }
}