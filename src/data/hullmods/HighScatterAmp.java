package data.hullmods;

import java.awt.Color;
import java.util.HashMap;
import java.util.Map;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.BeamAPI;
import com.fs.starfarer.api.combat.CombatEntityAPI;
import com.fs.starfarer.api.combat.DamageAPI;
import com.fs.starfarer.api.combat.DamagingProjectileAPI;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.combat.listeners.DamageDealtModifier;
import com.fs.starfarer.api.combat.listeners.WeaponBaseRangeModifier;
import com.fs.starfarer.api.impl.campaign.ids.HullMods;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

public class HighScatterAmp extends BaseHullMod {

	private static final Map<HullSize, Float> RANGE_THRESHOLDS = new HashMap<>();
	static {
		RANGE_THRESHOLDS.put(HullSize.FRIGATE, 450f);
		RANGE_THRESHOLDS.put(HullSize.DESTROYER, 400f);
		RANGE_THRESHOLDS.put(HullSize.CRUISER, 300f);
		RANGE_THRESHOLDS.put(HullSize.CAPITAL_SHIP, 200f);
	}

	public static float getRangeThresholdForHullSize(HullSize hullSize) {
		if (hullSize == null) return 300f;
		return RANGE_THRESHOLDS.getOrDefault(hullSize, 300f);
	}

	public static float RANGE_MULT = 0.5f;

	public static float DAMAGE_BONUS_PERCENT = 10f;
	public static float SMOD_MODIFIER = 5f;

	@Override
	public boolean isApplicableToShip(ShipAPI ship) {
		return !ship.getVariant().getHullMods().contains(HullMods.ADVANCEDOPTICS);
	}

	public String getUnapplicableReason(ShipAPI ship) {
		if (ship.getVariant().getHullMods().contains(HullMods.ADVANCEDOPTICS)) {
			return "Incompatible with Advanced Optics";
		}
		return null;
	}

	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		boolean sMod = isSMod(stats);
		stats.getBeamWeaponDamageMult().modifyPercent(id, DAMAGE_BONUS_PERCENT + (sMod ? SMOD_MODIFIER : 0));
	}

	@Override
	public void applyEffectsAfterShipCreation(ShipAPI ship, String id) {
		ship.addListener(new HighScatterAmpDamageDealtMod(ship));
		ship.addListener(new HighScatterAmpRangeMod(ship.getHullSize()));
	}

	public static class HighScatterAmpDamageDealtMod implements DamageDealtModifier {
		protected ShipAPI ship;
		public HighScatterAmpDamageDealtMod(ShipAPI ship) {
			this.ship = ship;
		}

		public String modifyDamageDealt(Object param,
										CombatEntityAPI target, DamageAPI damage,
										Vector2f point, boolean shieldHit) {

			if (!(param instanceof DamagingProjectileAPI) && param instanceof BeamAPI) {
				damage.setForceHardFlux(true);
			}
			return null;
		}
	}

	public static class HighScatterAmpRangeMod implements WeaponBaseRangeModifier {
		private final HullSize hullSize;

		public HighScatterAmpRangeMod(HullSize hullSize) {
			this.hullSize = hullSize;
		}

		public float getWeaponBaseRangePercentMod(ShipAPI ship, WeaponAPI weapon) {
			return 0;
		}
		public float getWeaponBaseRangeMultMod(ShipAPI ship, WeaponAPI weapon) {
			return 1f;
		}
		public float getWeaponBaseRangeFlatMod(ShipAPI ship, WeaponAPI weapon) {
			if (weapon.isBeam()) {
				float range = weapon.getSpec().getMaxRange();
				float threshold = getRangeThresholdForHullSize(hullSize);
				if (range < threshold) return 0;

				float past = range - threshold;
				float penalty = past * (1f - RANGE_MULT);
				return -penalty;
			}
			return 0f;
		}
	}

	@Override
	public boolean shouldAddDescriptionToTooltip(HullSize hullSize, ShipAPI ship, boolean isForModSpec) {
		return false;
	}

	public String getSModDescriptionParam(int index, HullSize hullSize, ShipAPI ship) {
		if (index == 0) return "" + (int) Math.round(SMOD_MODIFIER) + "%";
		return null;
	}

	@Override
	public void addPostDescriptionSection(TooltipMakerAPI tooltip, HullSize hullSize, ShipAPI ship, float width, boolean isForModSpec) {
		float opad = 10f;
		Color h = Misc.getHighlightColor();

		// If viewing from the refit screen, we can pull the exact ship's hull size; otherwise, default to cruiser/spec view
		HullSize targetSize = (ship != null) ? ship.getHullSize() : (hullSize != null ? hullSize : HullSize.CRUISER);
		float currentThreshold = getRangeThresholdForHullSize(targetSize);

		tooltip.addPara("Beam weapons deal %s more damage and deal hard flux damage to shields.", opad, h,
				"" + (int)DAMAGE_BONUS_PERCENT + "%"
		);

		tooltip.addPara("Reduces the portion of the range of beam weapons that is above %s units (scaled by hull size) by %s. The base range is affected.", opad, h,
				"" + (int)currentThreshold,
				"" + (int)Math.round((1f - RANGE_MULT) * 100f) + "%"
		);

		tooltip.addSectionHeading("Interactions with other modifiers", Alignment.MID, opad);
		tooltip.addPara("The base range is reduced, thus percentage and multiplicative modifiers - such as from Integrated Targeting Unit, "
				+ "skills, or similar sources - apply to the reduced base value.", opad);
	}
}