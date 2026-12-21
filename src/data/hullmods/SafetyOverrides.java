package data.hullmods;

import java.awt.Color;
import java.util.HashMap;
import java.util.Map;

import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.impl.campaign.ids.HullMods;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

public class SafetyOverrides extends BaseHullMod {

	private static Map<HullSize, Float> speed = new HashMap<>();
	static {
		speed.put(HullSize.FRIGATE, 50f);
		speed.put(HullSize.DESTROYER, 35f);
		speed.put(HullSize.CRUISER, 20f);
		speed.put(HullSize.CAPITAL_SHIP, 10f);
	}

	private static Map<HullSize, Float> fluxDissipation = new HashMap<>();
	static {
		fluxDissipation.put(HullSize.FRIGATE, 2f);
		fluxDissipation.put(HullSize.DESTROYER, 1.9f);
		fluxDissipation.put(HullSize.CRUISER, 1.75f);
		fluxDissipation.put(HullSize.CAPITAL_SHIP, 1.5f);
	}

	private static Map<HullSize, Float> minCrew = new HashMap<>();
	static {
		minCrew.put(HullSize.FRIGATE,       2.0f);
		minCrew.put(HullSize.DESTROYER,     1.9f);
		minCrew.put(HullSize.CRUISER,       1.75f);
		minCrew.put(HullSize.CAPITAL_SHIP,  1.5f);
	}

	private static Map<HullSize, Float> rangeThreshold = new HashMap<>();
	static {
		rangeThreshold.put(HullSize.FRIGATE, 450f);
		rangeThreshold.put(HullSize.DESTROYER, 500f);
		rangeThreshold.put(HullSize.CRUISER, 600f);
		rangeThreshold.put(HullSize.CAPITAL_SHIP, 750f);
	}

	private static final float PEAK_MULT = 0.33f;
	private static final float RANGE_MULT = 0.25f;

	//private static final float FUEL_USE_PERCENT = 15f;
	private static final float BURN_LEVEL_BONUS = 1f;

	@Override
	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		float spd = speed.containsKey(hullSize) ? speed.get(hullSize) : 0f;
		float flux = fluxDissipation.containsKey(hullSize) ? fluxDissipation.get(hullSize) : 1f;
		float range = rangeThreshold.containsKey(hullSize) ? rangeThreshold.get(hullSize) : 0f;
		float crew = minCrew.containsKey(hullSize) ? minCrew.get(hullSize) : 1f;

		stats.getMaxSpeed().modifyFlat(id, spd);
		stats.getAcceleration().modifyFlat(id, spd * 2f);
		stats.getDeceleration().modifyFlat(id, spd * 2f);
		stats.getZeroFluxMinimumFluxLevel().modifyFlat(id, 2f);

		stats.getFluxDissipation().modifyMult(id, flux);
		stats.getPeakCRDuration().modifyMult(id, PEAK_MULT);
		stats.getVentRateMult().modifyMult(id, 0f);

		stats.getWeaponRangeThreshold().modifyFlat(id, range);
		stats.getWeaponRangeMultPastThreshold().modifyMult(id, RANGE_MULT);

		//stats.getFuelUseMod().modifyPercent(id, FUEL_USE_PERCENT);
		stats.getMaxBurnLevel().modifyFlat(id, BURN_LEVEL_BONUS);
		stats.getMinCrewMod().modifyMult(id, crew);
	}

	// 1. Tell Starsector NOT to print the automatic description from hull_mods.csv
	@Override
	public boolean shouldAddDescriptionToTooltip(HullSize hullSize, ShipAPI ship, boolean isForModSpec) {
		return false;
	}

	// 2. Build our own dynamic tooltip
	@Override
	public void addPostDescriptionSection(TooltipMakerAPI tooltip, HullSize hullSize, ShipAPI ship, float width, boolean isForModSpec) {
		float opad = 10f;
		Color h = Misc.getHighlightColor();

		// If hovering over the mod item in the codex or general hullmod list (no specific ship context)
		if (ship == null) {
			tooltip.addPara(
					"Disabling safety protocols increases the ship's top speed in combat by %s/%s/%s/%s "
							+ "(depending on ship size) and allows zero-flux engine boost at any flux level. "
							+ "The flux dissipation rate is increased by %s/%s/%s/%s.",
					opad, h,
					"50", "35", "20", "10",
					"2x", "1.9x", "1.75x", "1.5x"
			);

			tooltip.addPara("Maximum burn level is increased by %s.", opad, h, "" + (int) BURN_LEVEL_BONUS);

			tooltip.addPara(
					"Reduces peak performance time by a factor of %s, prevents active venting, and drastically reduces weapon ranges past %s/%s/%s/%s units.",
					opad, h,
					"3",
					"450", "500", "600", "750"
			);

			tooltip.addPara("Minimum crew required is increased by up to %s/%s/%s/%s, depending on ship size.", opad, h,
					"2x", "1.9x", "1.75x", "1.5x");
			return;
		}

		// --- SPECIFIC SHIP REFIT VIEW ---
		// Dynamically fetch values for the specific ship's hull size
		float shipSpeed = speed.containsKey(hullSize) ? speed.get(hullSize) : 0f;
		float shipFlux = fluxDissipation.containsKey(hullSize) ? fluxDissipation.get(hullSize) : 1f;
		float shipRange = rangeThreshold.containsKey(hullSize) ? rangeThreshold.get(hullSize) : 0f;

		// Render dynamic text showing ONLY this ship's exact modifiers!
		tooltip.addPara(
				"Disabling safety protocols increases this ship's top speed by %s and allows zero-flux engine boost at any flux level. "
						+ "Flux dissipation rate is increased by a factor of %s.",
				opad, h,
				"+" + (int) shipSpeed,
				shipFlux + "x"
		);

		tooltip.addPara("Maximum burn level is increased by %s.", opad, h, "+" + (int) BURN_LEVEL_BONUS);

		tooltip.addPara(
				"Reduces peak performance time by a factor of %s, prevents active venting, and drastically reduces weapon ranges past %s units.",
				opad, h,
				"3",
				"" + (int) shipRange
		);

		tooltip.addPara("Minimum crew required is increased by a factor of %s.", opad, h, minCrew.get(hullSize) + "x");
	}

	@Override
	public boolean isApplicableToShip(ShipAPI ship) {
		if (ship.getVariant().hasHullMod(HullMods.CIVGRADE) && !ship.getVariant().hasHullMod(HullMods.MILITARIZED_SUBSYSTEMS)) return false;
		if (ship.getVariant().hasHullMod(HullMods.FLUX_SHUNT)) return false;
		return true;
	}

	@Override
	public String getUnapplicableReason(ShipAPI ship) {
		if (ship.getVariant().hasHullMod(HullMods.CIVGRADE) && !ship.getVariant().hasHullMod(HullMods.MILITARIZED_SUBSYSTEMS)) {
			return "Can not be installed on civilian ships";
		}
		if (ship.getVariant().hasHullMod(HullMods.FLUX_SHUNT)) {
			return "Incompatible with Flux Shunt";
		}
		return null;
	}

	private Color color = new Color(255, 100, 255, 255);

	@Override
	public void advanceInCombat(ShipAPI ship, float amount) {
		ship.getEngineController().fadeToOtherColor(this, color, null, 1f, 0.4f);
		ship.getEngineController().extendFlame(this, 0.25f, 0.25f, 0.25f);
	}
}
