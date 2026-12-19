package data.scripts.shipsystems;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript;

public class CPhaseCloakStats extends BaseShipSystemScript {

    public static final float SHIP_ALPHA_MULT = 0.25f;
    public static float BASE_SPEED_PERCENT_BOOST = 50f; // +% top speed (goes through PHASE_CLOAK_SPEED_MOD)
    public static float BASE_FLAT_SPEED_BOOST = 0f;     // +flat top speed, added on top of the percent boost
    public static float BASE_ACCEL_PERCENT_BOOST = 50f;

    public static final float MAX_TIME_MULT = 3f;
    public static boolean FLUX_LEVEL_AFFECTS_SPEED = true;
    public static float MIN_SPEED_MULT = 0.5f;
    public static float BASE_FLUX_LEVEL_FOR_MIN_SPEED = 0.65f;
    public static float PLAYER_PERCEPTION_DAMPING = 0.65f;

    protected Object STATUSKEY2 = new Object();
    protected Object STATUSKEY3 = new Object();

    public static float getMaxTimeMult(MutableShipStatsAPI stats) {
        return 1f + (MAX_TIME_MULT - 1f) * stats.getDynamic().getValue(Stats.PHASE_TIME_BONUS_MULT);
    }

    protected float getDisruptionLevel(ShipAPI ship) {
        if (FLUX_LEVEL_AFFECTS_SPEED) {
            float threshold = ship.getMutableStats().getDynamic().getMod(
                    Stats.PHASE_CLOAK_FLUX_LEVEL_FOR_MIN_SPEED_MOD).computeEffective(BASE_FLUX_LEVEL_FOR_MIN_SPEED);
            if (threshold <= 0f) return 1f;
            float level = ship.getHardFluxLevel() / threshold;
            if (level > 1f) level = 1f;
            if (level < 0f) level = 0f;
            return level;
        }
        return 0f;
    }

    public float getSpeedMult(ShipAPI ship, float effectLevel) {
        if (getDisruptionLevel(ship) <= 0f) return 1f;
        return MIN_SPEED_MULT + (1f - MIN_SPEED_MULT) * (1f - getDisruptionLevel(ship) * effectLevel);
    }

    private ShipSystemAPI resolveCloak(ShipAPI ship) {
        ShipSystemAPI cloak = ship.getPhaseCloak();
        if (cloak != null) return cloak;
        ShipSystemAPI sys = ship.getSystem();
        if (sys != null && sys.getSpecAPI() != null && sys.getSpecAPI().isPhaseCloak()) {
            return sys;
        }
        return sys;
    }

    protected void maintainStatus(ShipAPI playerShip, State state, float effectLevel) {
        ShipSystemAPI cloak = resolveCloak(playerShip);
        if (cloak == null) return;
        if (effectLevel <= 0f) return;

        Global.getCombatEngine().maintainStatusForPlayerShip(STATUSKEY2,
                cloak.getSpecAPI().getIconSpriteName(), cloak.getDisplayName(), "time flow altered", false);

        if (FLUX_LEVEL_AFFECTS_SPEED) {
            if (getDisruptionLevel(playerShip) <= 0f) {
                Global.getCombatEngine().maintainStatusForPlayerShip(STATUSKEY3,
                        cloak.getSpecAPI().getIconSpriteName(), "phase coils stable", "top speed at 100%", false);
            } else {
                String speedPercentStr = (int) Math.round(getSpeedMult(playerShip, effectLevel) * 100f) + "%";
                Global.getCombatEngine().maintainStatusForPlayerShip(STATUSKEY3,
                        cloak.getSpecAPI().getIconSpriteName(), "phase coil stress", "top speed at " + speedPercentStr, true);
            }
        }
    }

    @Override
    public void apply(MutableShipStatsAPI stats, String id, State state, float effectLevel) {
        if (!(stats.getEntity() instanceof ShipAPI)) return;

        ShipAPI ship = (ShipAPI) stats.getEntity();
        String scopedId = id + "_" + ship.getId();
        boolean player = ship == Global.getCombatEngine().getPlayerShip();

        if (player) {
            maintainStatus(ship, state, effectLevel);
        }

        if (Global.getCombatEngine().isPaused()) {
            return;
        }

        ShipSystemAPI cloak = resolveCloak(ship);

        if (FLUX_LEVEL_AFFECTS_SPEED) {
            if (state == State.ACTIVE || state == State.OUT || state == State.IN) {
                float mult = getSpeedMult(ship, effectLevel);
                if (mult < 1f) {
                    stats.getMaxSpeed().modifyMult(scopedId + "_2", mult);
                } else {
                    stats.getMaxSpeed().unmodifyMult(scopedId + "_2");
                }
                if (cloak instanceof PhaseCloakSystemAPI) {
                    ((PhaseCloakSystemAPI) cloak).setMinCoilJitterLevel(getDisruptionLevel(ship));
                }
            }
        }

        if (state == State.COOLDOWN || state == State.IDLE) {
            unapply(stats, scopedId);
            return;
        }

        float speedPercentMod = stats.getDynamic().getMod(Stats.PHASE_CLOAK_SPEED_MOD).computeEffective(BASE_SPEED_PERCENT_BOOST);
        float accelPercentMod = stats.getDynamic().getMod(Stats.PHASE_CLOAK_ACCEL_MOD).computeEffective(BASE_ACCEL_PERCENT_BOOST);
        stats.getMaxSpeed().modifyPercent(scopedId, speedPercentMod * effectLevel);
        stats.getMaxSpeed().modifyFlat(scopedId, BASE_FLAT_SPEED_BOOST * effectLevel);
        stats.getMaxTurnRate().modifyPercent(scopedId, accelPercentMod * effectLevel);
        stats.getTurnAcceleration().modifyPercent(scopedId, accelPercentMod * effectLevel);
        stats.getAcceleration().modifyPercent(scopedId, accelPercentMod * effectLevel);
        stats.getDeceleration().modifyPercent(scopedId, accelPercentMod * effectLevel);

        float speedMultMod = stats.getDynamic().getMod(Stats.PHASE_CLOAK_SPEED_MOD).getMult();
        float accelMultMod = stats.getDynamic().getMod(Stats.PHASE_CLOAK_ACCEL_MOD).getMult();
        stats.getMaxSpeed().modifyMult(scopedId, 1f + (speedMultMod - 1f) * effectLevel);
        stats.getMaxTurnRate().modifyMult(scopedId, 1f + (accelMultMod - 1f) * effectLevel);
        stats.getTurnAcceleration().modifyMult(scopedId, 1f + (accelMultMod - 1f) * effectLevel);
        stats.getAcceleration().modifyMult(scopedId, 1f + (accelMultMod - 1f) * effectLevel);
        stats.getDeceleration().modifyMult(scopedId, 1f + (accelMultMod - 1f) * effectLevel);

        float levelForAlpha = effectLevel;

        if (state == State.IN || state == State.ACTIVE) {
            ship.setPhased(true);
        } else if (state == State.OUT) {
            ship.setPhased(effectLevel > 0.5f);
        }

        ship.setExtraAlphaMult(1f - (1f - SHIP_ALPHA_MULT) * levelForAlpha);
        ship.setApplyExtraAlphaToEngines(true);

        float shipTimeMult = 1f + (getMaxTimeMult(stats) - 1f) * levelForAlpha;
        stats.getTimeMult().modifyMult(scopedId, shipTimeMult);

        if (player) {
            float perceptionMult = 1f + ((getMaxTimeMult(stats) - 1f) * PLAYER_PERCEPTION_DAMPING) * levelForAlpha;
            Global.getCombatEngine().getTimeMult().modifyMult(scopedId, 1f / perceptionMult);
        } else {
            Global.getCombatEngine().getTimeMult().unmodify(scopedId);
        }
    }

    @Override
    public void unapply(MutableShipStatsAPI stats, String id) {
        if (!(stats.getEntity() instanceof ShipAPI)) return;

        ShipAPI ship = (ShipAPI) stats.getEntity();
        String scopedId = id.endsWith("_" + ship.getId()) ? id : id + "_" + ship.getId();

        if (Global.getCombatEngine() != null) {
            Global.getCombatEngine().getTimeMult().unmodify(scopedId);
        }
        stats.getTimeMult().unmodify(scopedId);

        ship.setPhased(false);
        ship.setExtraAlphaMult(1f);
        ship.setApplyExtraAlphaToEngines(false);

        stats.getMaxSpeed().unmodify(scopedId);
        stats.getMaxSpeed().unmodifyMult(scopedId + "_2");
        stats.getMaxTurnRate().unmodify(scopedId);
        stats.getTurnAcceleration().unmodify(scopedId);
        stats.getAcceleration().unmodify(scopedId);
        stats.getDeceleration().unmodify(scopedId);

        ShipSystemAPI cloak = resolveCloak(ship);
        if (cloak instanceof PhaseCloakSystemAPI) {
            ((PhaseCloakSystemAPI) cloak).setMinCoilJitterLevel(0f);
        }
    }

    @Override
    public StatusData getStatusData(int index, State state, float effectLevel) {
        return null;
    }
}