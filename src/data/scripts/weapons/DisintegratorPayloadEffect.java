package data.scripts.weapons;

import java.awt.Color;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;

import org.lwjgl.opengl.GL14;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ArmorGridAPI;
import com.fs.starfarer.api.combat.BaseCombatLayeredRenderingPlugin;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatEngineLayers;
import com.fs.starfarer.api.combat.DamagingProjectileAPI;
import com.fs.starfarer.api.combat.MissileAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipCommand;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.impl.combat.DisintegratorEffect;
import com.fs.starfarer.api.util.FaderUtil;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.Misc;

/**
 * Registered from DisintegratorBeamEffect via engine.addLayeredRenderingPlugin().
 *
 * - Keeps the (non-colliding) payload missile on its heading.
 * - Every 0.1s removes ARMOR_DPS worth of armor around the payload, with the breach 3x3 / 5x5 distribution.
 * - Draws the payload as a dark void with flickering acid/red glow layers behind it.
 * - Draws a dark overlay (plus the vanilla subtractive cloud) on every armor cell that gets eaten.
 */
public class DisintegratorPayloadEffect extends BaseCombatLayeredRenderingPlugin {

    public static float AURA_RADIUS = 30f; // ship proximity check only; damage footprint is the breach 5x5 pattern
    public static float ARMOR_DPS = 50f;
    public static float MAX_LIFETIME = 3f; // hard cap in seconds; a shorter CSV lifetime still wins

    // ---------------- Payload look: black void, bright layers behind it ----------------
    public static Color ACID_COLOR = new Color(210, 220, 60);  // beam colour
    public static Color RED_COLOR = new Color(255, 70, 40);    // vanilla armor-crackle red
    public static float CORE_SIZE = 28f;      // diameter of the black void
    public static float CORE_ALPHA = 0.95f;
    public static float GLOW_SIZE = 52f;      // diameter of the biggest glow layer
    public static float GLOW_ALPHA = 0.85f;
    public static float VISUAL_FADE_IN = 0.1f;
    public static float VISUAL_FADE_OUT = 0.3f;

    // ---------------- Eaten armor overlay ----------------
    public static Color CLOUD_COLOR = new Color(100, 150, 255, 70); // vanilla 35; subtracted from the scene
    public static float DARK_OVERLAY_ALPHA = 0.45f;                 // black overlay under the subtractive pass
    public static float CLOUD_SIZE = 26f;
    public static float CLOUD_MIN_LIFE = 2f;
    public static float CLOUD_LIFE_RANGE = 1f;
    public static float CLOUD_GROWTH_PER_SEC = 0f; // 0 = constant size
    public static float CLOUD_FADE_IN = 0.2f;
    public static float CLOUD_FADE_OUT = 0.6f;
    public static int CLOUD_PARTICLES_PER_TICK = 4; // ticks are 0.1s, particles spawn on eaten cells

    // ------------------------------------------------------------------------------------

    private static SpriteAPI makeNebulaSprite() {
        SpriteAPI sprite = Global.getSettings().getSprite("misc", "nebula_particles");
        sprite.setTexWidth(0.25f);
        sprite.setTexHeight(0.25f);
        sprite.setTexX(Misc.random.nextInt(4) * 0.25f);
        sprite.setTexY(Misc.random.nextInt(4) * 0.25f);
        return sprite;
    }

    public static class ParticleData {
        public SpriteAPI sprite = makeNebulaSprite();
        public ShipAPI ship;
        public Vector2f offset;              // in the ship's local frame
        public Vector2f vel;
        public float scale = 1f;
        public float scaleRate;
        public float turnDir;
        public float angle;
        public float maxDur;
        public float elapsed = 0f;
        public float baseSize;
        public FaderUtil fader;

        public ParticleData(ShipAPI ship, Vector2f offset, float baseSize, float maxDur, float growthPerSec) {
            this.ship = ship;
            this.offset = offset;
            this.baseSize = baseSize;
            this.maxDur = maxDur;
            this.scaleRate = growthPerSec;

            angle = (float) Math.random() * 360f;
            turnDir = Math.signum((float) Math.random() - 0.5f) * 20f * (float) Math.random();

            vel = Misc.getUnitVectorAtDegreeAngle((float) Math.random() * 360f);
            vel.scale(0.15f * baseSize / maxDur * (1f + (float) Math.random()));

            fader = new FaderUtil(0f, CLOUD_FADE_IN, CLOUD_FADE_OUT);
            fader.forceOut();
            fader.fadeIn();
        }

        public void advance(float amount) {
            scale += scaleRate * amount;
            offset.x += vel.x * amount;
            offset.y += vel.y * amount;
            angle += turnDir * amount;

            elapsed += amount;
            if (maxDur - elapsed <= fader.getDurationOut() + 0.1f) {
                fader.fadeOut();
            }
            fader.advance(amount);
        }
    }

    /** One bright layer behind the void; flickers between acid and red, spins, pulses and orbits a little. */
    private static class GlowLayer {
        SpriteAPI sprite = makeNebulaSprite();
        float sizeMult, spin, phase, colorSpeed, flickerSpeed, orbitSpeed, orbitRadius;
        float angle = (float) Math.random() * 360f;

        GlowLayer(float sizeMult, float spin, float phase, float colorSpeed, float flickerSpeed,
                  float orbitSpeed, float orbitRadius) {
            this.sizeMult = sizeMult;
            this.spin = spin;
            this.phase = phase;
            this.colorSpeed = colorSpeed;
            this.flickerSpeed = flickerSpeed;
            this.orbitSpeed = orbitSpeed;
            this.orbitRadius = orbitRadius;
            sprite.setAdditiveBlend();
        }
    }

    private final List<ParticleData> particles = new ArrayList<ParticleData>();
    private final List<GlowLayer> glow = new ArrayList<GlowLayer>();
    private final SpriteAPI coreOuter = makeNebulaSprite();
    private final SpriteAPI coreInner = makeNebulaSprite();
    private final FaderUtil visualFader = new FaderUtil(0f, VISUAL_FADE_IN, VISUAL_FADE_OUT);

    private final DamagingProjectileAPI proj;
    private final float heading;
    private final IntervalUtil auraInterval = new IntervalUtil(0.1f, 0.1f);
    private final Random random = new Random();
    private final Vector2f lastLoc = new Vector2f();
    private float elapsed = 0f;
    private float time = 0f;
    private boolean done = false;

    // filled by auraDamage, read by addCloud
    private ArmorGridAPI lastGrid = null;
    private List<int[]> lastCells = null;

    private final EnumSet<CombatEngineLayers> layers = EnumSet.of(CombatEngineLayers.BELOW_INDICATORS_LAYER);

    public DisintegratorPayloadEffect(DamagingProjectileAPI proj, float heading) {
        this.proj = proj;
        this.heading = heading;
        if (proj != null) lastLoc.set(proj.getLocation());

        //                     size  spin   phase  colSpd flick orbit radius
        glow.add(new GlowLayer(1.00f,  12f, 0.0f, 3.0f,  9f,  2.0f, 3.0f));
        glow.add(new GlowLayer(0.90f, -20f, 1.3f, 4.5f, 13f, -2.6f, 2.5f));
        glow.add(new GlowLayer(0.80f,  30f, 2.6f, 2.2f, 17f,  3.1f, 2.0f));
        glow.add(new GlowLayer(0.70f, -26f, 3.9f, 3.6f, 11f,  2.4f, 2.0f));
        glow.add(new GlowLayer(0.60f,  40f, 5.2f, 5.0f, 19f, -3.4f, 1.5f));

        coreOuter.setNormalBlend();
        coreInner.setNormalBlend();

        visualFader.forceOut();
        visualFader.fadeIn();
    }

    @Override
    public EnumSet<CombatEngineLayers> getActiveLayers() {
        return layers;
    }

    @Override
    public float getRenderRadius() {
        return 500f;
    }

    @Override
    public void advance(float amount) {
        CombatEngineAPI engine = Global.getCombatEngine();
        if (engine == null || engine.isPaused()) return;

        time += amount;

        // Eaten-armor clouds keep fading out after the payload itself is gone
        List<ParticleData> remove = new ArrayList<ParticleData>();
        for (ParticleData p : particles) {
            p.advance(amount);
            if (p.elapsed >= p.maxDur || !p.ship.isAlive() || !engine.isEntityInPlay(p.ship)) {
                remove.add(p);
            }
        }
        particles.removeAll(remove);

        if (!done && elapsed >= MAX_LIFETIME - VISUAL_FADE_OUT) visualFader.fadeOut();
        if (done) visualFader.fadeOut();
        visualFader.advance(amount);

        if (done) return;

        if (proj == null || proj.isExpired() || !engine.isEntityInPlay(proj)) {
            done = true;
            return;
        }

        elapsed += amount;
        if (elapsed >= MAX_LIFETIME) {
            engine.removeEntity(proj);
            done = true;
            return;
        }

        // No AI on this missile: hold the heading and keep the engine burning
        if (proj instanceof MissileAPI) {
            MissileAPI missile = (MissileAPI) proj;
            missile.setFacing(heading);
            missile.giveCommand(ShipCommand.ACCELERATE);
        }
        lastLoc.set(proj.getLocation());
        if (entity != null) entity.getLocation().set(lastLoc);

        auraInterval.advance(amount);
        if (!auraInterval.intervalElapsed()) return;

        Vector2f point = proj.getLocation();
        float tickDamage = ARMOR_DPS * auraInterval.getIntervalDuration();

        for (ShipAPI ship : engine.getShips()) {
            if (!ship.isAlive() || ship.isPhased()) continue;
            if (Misc.getDistance(point, ship.getLocation()) > ship.getCollisionRadius() + AURA_RADIUS) continue;

            float mult = DisintegratorEffect.getDamageTypeMult(proj.getSource(), ship);
            float dealt = auraDamage(ship, point, tickDamage * mult);

            if (dealt > 0f) {
                addCloud(ship);
                if (Misc.shouldShowDamageFloaty(proj.getSource(), ship)) {
                    engine.addFloatingDamageText(point, dealt, Misc.FLOATY_ARMOR_DAMAGE_COLOR, ship, proj.getSource());
                }
            }
        }
    }

    /** Clouds on cells that were just eaten, stored in the ship's local frame so they stay on the hull. */
    private void addCloud(ShipAPI ship) {
        if (lastGrid == null || lastCells == null || lastCells.isEmpty()) return;
        for (int i = 0; i < CLOUD_PARTICLES_PER_TICK; i++) {
            int[] c = lastCells.get(random.nextInt(lastCells.size()));
            Vector2f world = new Vector2f(lastGrid.getLocation(c[0], c[1]));
            Vector2f local = Vector2f.sub(world, ship.getLocation(), new Vector2f());
            local = Misc.rotateAroundOrigin(local, -ship.getFacing());
            Vector2f off = Misc.getPointWithinRadius(local, 4f);
            float life = CLOUD_MIN_LIFE + (float) Math.random() * CLOUD_LIFE_RANGE;
            particles.add(new ParticleData(ship, off, CLOUD_SIZE, life, CLOUD_GROWTH_PER_SEC));
        }
    }

    @Override
    public void render(CombatEngineLayers layer, ViewportAPI viewport) {
        float b = viewport.getAlphaMult();

        // ---- eaten armor: dark overlay, then the vanilla subtractive pass on top ----
        if (!particles.isEmpty()) {
            GL14.glBlendEquation(GL14.GL_FUNC_ADD);
            for (ParticleData p : particles) {
                p.sprite.setNormalBlend();
                renderParticle(p, Color.BLACK, b * DARK_OVERLAY_ALPHA * p.fader.getBrightness());
            }

            GL14.glBlendEquation(GL14.GL_FUNC_REVERSE_SUBTRACT);
            for (ParticleData p : particles) {
                p.sprite.setAdditiveBlend();
                renderParticle(p, CLOUD_COLOR, b * p.fader.getBrightness());
            }
            GL14.glBlendEquation(GL14.GL_FUNC_ADD);
        }

        // ---- payload: bright flickering layers, then the black void on top ----
        float vis = visualFader.getBrightness();
        if (vis <= 0f) return;

        for (GlowLayer g : glow) {
            float t = 0.5f + 0.5f * (float) Math.sin(time * g.colorSpeed + g.phase);
            Color c = Misc.interpolateColor(ACID_COLOR, RED_COLOR, t);
            float flicker = 0.6f + 0.4f * (float) Math.sin(time * g.flickerSpeed + g.phase * 2f);
            float pulse = 1f + 0.07f * (float) Math.sin(time * 3f + g.phase);
            float size = GLOW_SIZE * g.sizeMult * pulse;

            float ox = (float) Math.cos(time * g.orbitSpeed + g.phase) * g.orbitRadius;
            float oy = (float) Math.sin(time * g.orbitSpeed + g.phase) * g.orbitRadius;

            g.sprite.setAngle(g.angle + g.spin * time);
            g.sprite.setSize(size, size);
            g.sprite.setColor(c);
            g.sprite.setAlphaMult(b * vis * GLOW_ALPHA * flicker);
            g.sprite.renderAtCenter(lastLoc.x + ox, lastLoc.y + oy);
        }

        coreOuter.setAngle(time * 8f);
        coreOuter.setSize(CORE_SIZE, CORE_SIZE);
        coreOuter.setColor(Color.BLACK);
        coreOuter.setAlphaMult(b * vis * CORE_ALPHA);
        coreOuter.renderAtCenter(lastLoc.x, lastLoc.y);

        coreInner.setAngle(-time * 13f);
        coreInner.setSize(CORE_SIZE * 0.65f, CORE_SIZE * 0.65f);
        coreInner.setColor(Color.BLACK);
        coreInner.setAlphaMult(b * vis);
        coreInner.renderAtCenter(lastLoc.x, lastLoc.y);
    }

    private void renderParticle(ParticleData p, Color color, float alphaMult) {
        Vector2f loc = Misc.rotateAroundOrigin(new Vector2f(p.offset), p.ship.getFacing());
        Vector2f.add(p.ship.getLocation(), loc, loc);

        float size = p.baseSize * p.scale;
        p.sprite.setAngle(p.angle);
        p.sprite.setSize(size, size);
        p.sprite.setColor(color);
        p.sprite.setAlphaMult(alphaMult);
        p.sprite.renderAtCenter(loc.x, loc.y);
    }

    /**
     * Same distribution as BreachOnHitEffect / vanilla Disintegrator: the cell under the payload and its
     * 8 neighbours (3x3) take 1/15 of the tick damage each, the outer ring of the 5x5 (corners skipped)
     * takes 1/30 each. Damage a cell can't absorb is lost. Returns armor removed.
     */
    private float auraDamage(ShipAPI ship, Vector2f point, float damage) {
        lastGrid = null;
        lastCells = null;

        ArmorGridAPI grid = ship.getArmorGrid();
        int[] center = grid.getCellAtLocation(point);
        if (center == null) return 0f;

        int w = grid.getGrid().length;
        int h = grid.getGrid()[0].length;

        List<int[]> eaten = new ArrayList<int[]>();
        float dealt = 0f;
        for (int i = -2; i <= 2; i++) {
            for (int j = -2; j <= 2; j++) {
                if ((i == 2 || i == -2) && (j == 2 || j == -2)) continue; // skip corners

                int cx = center[0] + i;
                int cy = center[1] + j;
                if (cx < 0 || cx >= w || cy < 0 || cy >= h) continue;

                float damMult = (Math.abs(i) <= 1 && Math.abs(j) <= 1) ? 1f / 15f : 1f / 30f;
                float armor = grid.getArmorValue(cx, cy);
                float d = Math.min(damage * damMult, armor);
                if (d <= 0f) continue;

                grid.setArmorValue(cx, cy, armor - d);
                dealt += d;
                eaten.add(new int[] { cx, cy });
            }
        }

        if (dealt > 0f) {
            ship.syncWithArmorGridState();
            lastGrid = grid;
            lastCells = eaten;
        }
        return dealt;
    }

    @Override
    public boolean isExpired() {
        return done && particles.isEmpty() && visualFader.isFadedOut();
    }
}