package data.scripts.weapons;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.combat.ArmorGridAPI;
import com.fs.starfarer.api.combat.BeamAPI;
import com.fs.starfarer.api.combat.BeamEffectPlugin;
import com.fs.starfarer.api.combat.CollisionClass;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatEntityAPI;
import com.fs.starfarer.api.combat.MissileAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.Misc;

public class DisintegratorBeamEffect implements BeamEffectPlugin {

    // Armor-only damage of the beam itself (per second), spread like the breach missile
    public static float BEAM_ARMOR_DPS = 100f;
    // When the breach pattern cells are empty, leftover damage spills outward ring by ring, up to this many cells away
    public static int MAX_SPREAD_CELLS = 10;
    // Per-cell damage of ring r (r >= 3) is at most armorDamage * 1/30 * SPREAD_FALLOFF^(r-2): weaker with distance
    public static float SPREAD_FALLOFF = 0.6f;

    // Payload spawning
    public static float MIN_HARD_FLUX = 0.5f;
    public static float SPAWN_CHANCE_DIVISOR = 3f;
    public static float PAYLOAD_START_SPEED = 25f; // then the missile engine accelerates it (max speed in .proj)
    public static float AIM_SPREAD = 0.6f;         // aim point radius as a fraction of the ship's collision radius

    private IntervalUtil fireInterval = new IntervalUtil(0.25f, 1.75f); // same as IonBeamEffect
    private boolean wasZero = true;
    private float colorPhase = 0f;
    private float floatyDamage = 0f;
    private float floatyTimer = 0f;
    private ShipAPI floatyShip = null;
    private final Vector2f floatyPoint = new Vector2f();

    private static final Color DIRTY_ACID_BASE = new Color(161, 144, 48, 255);
    private static final Color DIRTY_ACID_BRIGHT = new Color(210, 220, 60, 255);
    private static final Color ACID_FOG_COLOR = new Color(161, 144, 48, 120);

    @Override
    public void advance(float amount, CombatEngineAPI engine, BeamAPI beam) {
        if (engine.isPaused()) return;

        // Colour pulse
        colorPhase += amount * 4f;
        float sinVal = (float) (Math.sin(colorPhase) * 0.5f + 0.5f);
        beam.setFringeColor(Misc.interpolateColor(DIRTY_ACID_BASE, DIRTY_ACID_BRIGHT, sinVal));

        CombatEntityAPI target = beam.getDamageTarget();
        if (!(target instanceof ShipAPI) || beam.getBrightness() < 1f) {
            flushFloaty(engine, beam); // beam off / no ship target: show what is pending now
            return;
        }

        ShipAPI ship = (ShipAPI) target;
        Vector2f point = beam.getRayEndPrevFrame();
        boolean hitShield = ship.getShield() != null && ship.getShield().isOn()
                && ship.getShield().isWithinArc(point);

        // target changed: show the pending number on the old target first
        if (floatyShip != null && floatyShip != ship) flushFloaty(engine, beam);

        // ---------------------------------------------------------------
        // 1. Armor-only damage, every frame, only when NOT hitting a shield
        // ---------------------------------------------------------------
        if (!hitShield && beam.getSource() != null) {
            float dealt = dealArmorDamage(ship, point, BEAM_ARMOR_DPS * amount);

            floatyDamage += dealt;
            floatyShip = ship;
            floatyPoint.set(point);
            floatyTimer += amount;
            if (floatyTimer >= 0.25f) {
                flushFloaty(engine, beam);
            }
        } else {
            // hitting a shield: show pending armor damage instead of carrying it over
            flushFloaty(engine, beam);
        }

        // ---------------------------------------------------------------
        // 2. Payload spawn, IonBeamEffect timing
        // ---------------------------------------------------------------
        float dur = beam.getDamage().getDpsDuration();
        // dpsDuration is not reset every frame in fast-time
        if (!wasZero) dur = 0;
        wasZero = beam.getDamage().getDpsDuration() <= 0;
        fireInterval.advance(dur);

        if (!fireInterval.intervalElapsed()) return;
        if (!hitShield || ship.getHardFluxLevel() < MIN_HARD_FLUX) return;

        float chance = ship.getHardFluxLevel() - 0.1f;
        chance *= ship.getMutableStats().getDynamic().getValue(Stats.SHIELD_PIERCED_MULT);
        chance /= SPAWN_CHANCE_DIVISOR;
        if ((float) Math.random() >= chance) return;

        spawnPayload(engine, beam, ship, point);
    }

    private void flushFloaty(CombatEngineAPI engine, BeamAPI beam) {
        if (floatyDamage > 0f && floatyShip != null && beam.getSource() != null
                && Misc.shouldShowDamageFloaty(beam.getSource(), floatyShip)) {
            engine.addFloatingDamageText(floatyPoint, floatyDamage,
                    Misc.FLOATY_ARMOR_DAMAGE_COLOR, floatyShip, beam.getSource());
        }
        floatyDamage = 0f;
        floatyTimer = 0f;
        floatyShip = null;
    }

    private void spawnPayload(CombatEngineAPI engine, BeamAPI beam, ShipAPI ship, Vector2f point) {
        // Aim at a random point on the ship, so payloads scatter across the hull
        Vector2f aimPoint = Misc.getPointWithinRadius(ship.getLocation(),
                ship.getCollisionRadius() * AIM_SPREAD);
        float heading = Misc.getAngleInDegrees(point, aimPoint);

        Vector2f vel = Misc.getUnitVectorAtDegreeAngle(heading);
        vel.scale(PAYLOAD_START_SPEED);
        if (ship.getVelocity() != null) Vector2f.add(vel, ship.getVelocity(), vel);

        CombatEntityAPI spawned = engine.spawnProjectile(
                beam.getSource(), beam.getWeapon(), "disintegrator_payload",
                new Vector2f(point), heading, new Vector2f(vel));

        if (spawned instanceof MissileAPI) {
            MissileAPI missile = (MissileAPI) spawned;
            missile.setCollisionClass(CollisionClass.NONE);
            // Speed and lifetime come from weapon_data.csv / the .proj engineSpec
            engine.addLayeredRenderingPlugin(new DisintegratorPayloadEffect(missile, heading));
        }

        engine.addNegativeNebulaParticle(point, vel, 25f, 1f, 0.2f, 0.1f, 0.6f, new Color(30, 25, 5, 200));
        engine.addSwirlyNebulaParticle(point, vel, 20f, 1f, 0.1f, 0f, 0.5f, ACID_FOG_COLOR, false);
    }

    /**
     * Breach-style spread: 1/15 on the inner 3x3, 1/30 on the outer ring of the 5x5 (corners skipped).
     * Damage that cells can't absorb (already empty, or off the grid) is not lost: it spills onto the
     * rings at distance 3, 4, ... cells, with a per-cell cap that shrinks by SPREAD_FALLOFF every ring,
     * up to MAX_SPREAD_CELLS. The total never exceeds the damage of the tick. Returns armor removed.
     */
    public static float dealArmorDamage(ShipAPI target, Vector2f point, float armorDamage) {
        ArmorGridAPI grid = target.getArmorGrid();
        int[] cell = grid.getCellAtLocation(point);
        if (cell == null) return 0f;

        int gridWidth = grid.getGrid().length;
        int gridHeight = grid.getGrid()[0].length;

        float dealt = 0f;
        float leftover = 0f;

        for (int i = -2; i <= 2; i++) {
            for (int j = -2; j <= 2; j++) {
                if ((i == 2 || i == -2) && (j == 2 || j == -2)) continue;

                float share = armorDamage * ((Math.abs(i) <= 1 && Math.abs(j) <= 1) ? 1f / 15f : 1f / 30f);

                int cx = cell[0] + i;
                int cy = cell[1] + j;
                if (cx < 0 || cx >= gridWidth || cy < 0 || cy >= gridHeight) {
                    leftover += share;
                    continue;
                }

                float armorInCell = grid.getArmorValue(cx, cy);
                float d = Math.min(share, armorInCell);
                if (d > 0f) {
                    grid.setArmorValue(cx, cy, armorInCell - d);
                    dealt += d;
                }
                leftover += share - d;
            }
        }

        // Spillover: once the inner pattern is used up, leftover damage moves outward ring by ring.
        // The per-cell cap shrinks with every ring, so the expanding area gets weaker the further it is.
        float cap = armorDamage * (1f / 30f);
        for (int r = 3; r <= MAX_SPREAD_CELLS && leftover > 0.001f; r++) {
            cap *= SPREAD_FALLOFF;

            List<int[]> ring = new ArrayList<int[]>();
            List<Float> amounts = new ArrayList<Float>();
            float potential = 0f;
            for (int i = -r; i <= r; i++) {
                for (int j = -r; j <= r; j++) {
                    if (Math.max(Math.abs(i), Math.abs(j)) != r) continue;
                    int cx = cell[0] + i;
                    int cy = cell[1] + j;
                    if (cx < 0 || cx >= gridWidth || cy < 0 || cy >= gridHeight) continue;
                    float armorInCell = grid.getArmorValue(cx, cy);
                    if (armorInCell <= 0f) continue;
                    float d = Math.min(cap, armorInCell);
                    ring.add(new int[] { cx, cy });
                    amounts.add(d);
                    potential += d;
                }
            }
            if (ring.isEmpty()) continue;

            // Never spend more than the leftover budget; scale the ring down if needed
            float scale = Math.min(1f, leftover / potential);
            for (int k = 0; k < ring.size(); k++) {
                int[] c = ring.get(k);
                float d = amounts.get(k) * scale;
                grid.setArmorValue(c[0], c[1], grid.getArmorValue(c[0], c[1]) - d);
                dealt += d;
                leftover -= d;
            }
        }

        if (dealt > 0f) target.syncWithArmorGridState();
        return dealt;
    }
}