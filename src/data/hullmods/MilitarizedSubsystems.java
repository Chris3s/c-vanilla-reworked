package data.hullmods;

import java.util.HashMap;
import java.util.Map;

import com.fs.starfarer.api.GameState;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.characters.MutableCharacterStatsAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.HullMods;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.impl.hullmods.BaseLogisticsHullMod;

public class MilitarizedSubsystems extends BaseLogisticsHullMod {

	private static int BURN_LEVEL_BONUS = 1;
	private static float MAINTENANCE_PERCENT = 100;
	private static Map<HullSize, Float> smodNavEcmMag = new HashMap<>();
	static {
		smodNavEcmMag.put(HullSize.FRIGATE, 0.5f);
		smodNavEcmMag.put(HullSize.DESTROYER, 1.0f);
		smodNavEcmMag.put(HullSize.CRUISER, 1.5f);
		smodNavEcmMag.put(HullSize.CAPITAL_SHIP, 2.0f);
	}

	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		boolean sMod = isSMod(stats);

		stats.getSensorStrength().unmodify(HullMods.CIVGRADE);
		stats.getSensorProfile().unmodify(HullMods.CIVGRADE);

		stats.getMaxBurnLevel().modifyFlat(id, BURN_LEVEL_BONUS);

		if (!sMod) {
			stats.getMinCrewMod().modifyPercent(id, MAINTENANCE_PERCENT);
		} else {
			float navEcmBonus = smodNavEcmMag.get(hullSize);
			stats.getDynamic().getMod(Stats.COORDINATED_MANEUVERS_FLAT).modifyFlat(id, navEcmBonus);
			stats.getDynamic().getMod(Stats.ELECTRONIC_WARFARE_FLAT).modifyFlat(id, navEcmBonus);
		}
	}

	public static float getEffectMult(MutableShipStatsAPI stats) {
		float bonus = getBonusPercent(stats);
		return 1f + bonus / 100f;
	}

	public static float getBonusPercent(MutableShipStatsAPI stats) {
		if (Global.getSettings().getCurrentState() == GameState.TITLE) return 0f;
		MutableCharacterStatsAPI cStats = null;
		if (stats == null) {
			cStats = Global.getSector().getPlayerStats();
		} else {
			FleetMemberAPI member = stats.getFleetMember();
			if (member == null) return 0f;
			PersonAPI commander = member.getFleetCommanderForStats();
			if (commander == null) {
				commander = member.getFleetCommander();
			}
			if (commander == null) return 0f;
			cStats = commander.getStats();
		}
		float bonus = cStats.getDynamic().getMod(Stats.AUXILIARY_EFFECT_ADD_PERCENT).computeEffective(0f);
		return Math.round(bonus);
	}

	private static String fmt2(float v) {
		if (v == (int) v) return "" + (int) v;
		String s = String.format("%.2f", v);
		if (s.endsWith("0")) s = s.substring(0, s.length() - 1);
		return s;
	}

	// Handles parameters for the main description string from hullmods.csv
	@Override
	public String getDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) return "" + BURN_LEVEL_BONUS;
		if (index == 1) return "" + (int) Math.round(MAINTENANCE_PERCENT) + "%";
		return null;
	}

	// Handles parameters for the S-Mod text line ("... fleet by %s/%s/%s/%s depending on hull size.")
	@Override
	public String getSModDescriptionParam(int index, HullSize hullSize, ShipAPI ship) {
		if (index == 0) return fmt2(smodNavEcmMag.get(HullSize.FRIGATE));
		if (index == 1) return fmt2(smodNavEcmMag.get(HullSize.DESTROYER));
		if (index == 2) return fmt2(smodNavEcmMag.get(HullSize.CRUISER));
		if (index == 3) return fmt2(smodNavEcmMag.get(HullSize.CAPITAL_SHIP));
		return null;
	}

	@Override
	public boolean isApplicableToShip(ShipAPI ship) {
		return ship.getVariant().hasHullMod(HullMods.CIVGRADE) && super.isApplicableToShip(ship);
	}

	@Override
	public String getUnapplicableReason(ShipAPI ship) {
		if (!ship.getVariant().hasHullMod(HullMods.CIVGRADE)) {
			return "Can only be installed on civilian-grade hulls";
		}
		return super.getUnapplicableReason(ship);
	}
}