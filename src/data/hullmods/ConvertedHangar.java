package data.hullmods;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import java.awt.Color;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.impl.campaign.ids.HullMods;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.impl.campaign.ids.Strings;
import com.fs.starfarer.api.loading.FighterWingSpecAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

public class ConvertedHangar extends BaseHullMod {

	public static float FIGHTER_OP_PER_DP = 6;
	public static int MIN_DP = 1;
	public static float REPLACEMENT_TIME_MULT = 1.5f;
	public static int CREW_REQ = 20;

	public static float REARM_TIME_FRACTION = 0.4f;

	public static float SMOD_CRUISER = 10f;
	public static float SMOD_CAPITAL = 25f;

	public static float CR_THRESHOLD_UNINSTALLABLE = 70;

	public static int computeDPModifier(float fighterOPCost) {
		int mod = (int) Math.ceil(fighterOPCost / FIGHTER_OP_PER_DP);
		if (mod < MIN_DP) mod = MIN_DP;
		return mod;
	}

	public static float getFighterOPCost(MutableShipStatsAPI stats) {
		float cost = 0;
		for (String wingId : getFighterWings(stats)) {
			FighterWingSpecAPI spec = Global.getSettings().getFighterWingSpec(wingId);
			if (spec == null) continue;
			cost += spec.getOpCost(stats);
		}
		return cost;
	}

	public static List<String> getFighterWings(MutableShipStatsAPI stats) {
		if (stats.getVariant() != null) {
			int baseBays = (int) Math.round(stats.getNumFighterBays().getBaseValue());
			if (baseBays <= 0) {
				return stats.getVariant().getFittedWings();
			} else {
				List<String> result = new ArrayList<>();
				for (String wingId : stats.getVariant().getFittedWings()) {
					if (baseBays > 0) {
						baseBays--;
						continue;
					}
					result.add(wingId);
				}
				return result;
			}
		}
		return new ArrayList<String>();
	}

	public float computeCRMult(float suppliesPerDep, float dpMod) {
		return 1f + dpMod / suppliesPerDep;
	}

	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		float numBays = 1f;
		numBays += stats.getDynamic().getMod(Stats.CONVERTED_HANGAR_MOD).computeEffective(0f);
		stats.getNumFighterBays().modifyFlat(id, numBays);

		boolean sMod = isSMod(stats);
		if (sMod) {
			float bonus = 0f;
			if (hullSize == HullSize.CRUISER) bonus = SMOD_CRUISER;
			else if (hullSize == HullSize.CAPITAL_SHIP) bonus = SMOD_CAPITAL;
			if (bonus != 0) {
				stats.getDynamic().getStat(Stats.REPLACEMENT_RATE_INCREASE_MULT).modifyPercent(id, bonus);
			}
		}

		// Check if a wing is actually equipped in the converted bay
		boolean hasWing = !getFighterWings(stats).isEmpty();

		// If no wing is fitted, bypass all negative effects and DP/crew costs
		if (!hasWing) {
			return;
		}

		boolean crewIncrease = stats.getDynamic().getMod(Stats.CONVERTED_HANGAR_NO_CREW_INCREASE).computeEffective(0f) <= 0;
		boolean rearmIncrease = stats.getDynamic().getMod(Stats.CONVERTED_HANGAR_NO_REARM_INCREASE).computeEffective(0f) <= 0;
		boolean dpIncrease = stats.getDynamic().getMod(Stats.CONVERTED_HANGAR_NO_DP_INCREASE).computeEffective(0f) <= 0;
		boolean refitPenalty = stats.getDynamic().getMod(Stats.CONVERTED_HANGAR_NO_REFIT_PENALTY).computeEffective(0f) <= 0;

		if (refitPenalty) {
			stats.getFighterRefitTimeMult().modifyMult(id, REPLACEMENT_TIME_MULT);
			stats.getDynamic().getStat(Stats.REPLACEMENT_RATE_DECREASE_MULT).modifyMult(id, 1f / REPLACEMENT_TIME_MULT);
			stats.getDynamic().getStat(Stats.REPLACEMENT_RATE_INCREASE_MULT).modifyMult(id, 1f / REPLACEMENT_TIME_MULT);
		}

		if (rearmIncrease) {
			stats.getDynamic().getMod(Stats.FIGHTER_REARM_TIME_EXTRA_FRACTION_OF_BASE_REFIT_TIME_MOD).modifyFlat(id, REARM_TIME_FRACTION);
		}

		if (dpIncrease) {
			int dpMod = computeDPModifier(getFighterOPCost(stats));
			if (dpMod > 0) {
				stats.getDynamic().getMod(Stats.DEPLOYMENT_POINTS_MOD).modifyFlat(id, dpMod);

				if (stats.getFleetMember() != null) {
					float perDep = stats.getSuppliesToRecover().getModifiedValue();

					// Dynamic fallback guard if other mods completely break the value
					if (perDep <= 0) perDep = stats.getFleetMember().getHullSpec().getSuppliesToRecover();

					float mult = computeCRMult(perDep, dpMod);
					stats.getCRPerDeploymentPercent().modifyMult(id, mult);
				}

				stats.getSuppliesToRecover().modifyFlat(id, dpMod);
			}
		}

		if (crewIncrease) {
			stats.getMinCrewMod().modifyFlat(id, CREW_REQ);
		}
	}

	public boolean isApplicableToShip(ShipAPI ship) {
		if (ship != null && ship.getMutableStats().getDynamic().getValue(Stats.FORCE_ALLOW_CONVERTED_HANGAR, 0f) > 0f) {
			return true;
		}
		if (ship != null && ship.getHullSpec().getCRToDeploy() > CR_THRESHOLD_UNINSTALLABLE) {
			return false;
		}
		return ship != null && !ship.isFrigate() && ship.getHullSpec().getFighterBays() <= 0 &&
				!ship.getVariant().hasHullMod(HullMods.CONVERTED_BAY) &&
				!ship.getHullSpec().isPhase();
	}

	public String getUnapplicableReason(ShipAPI ship) {
		if (ship != null && ship.getHullSpec().getCRToDeploy() > CR_THRESHOLD_UNINSTALLABLE) {
			return "Ship's combat readiness lost per deployment is too high";
		}
		if (ship != null && ship.isFrigate()) return "Can not be installed on a frigate";
		if (ship != null && ship.getHullSpec().getFighterBays() > 0) return "Ship has standard fighter bays";
		if (ship != null && ship.getVariant().hasHullMod(HullMods.CONVERTED_BAY)) return "Ship has fighter bays";
		return "Can not be installed on a phase ship";
	}

	public void applyEffectsToFighterSpawnedByShip(ShipAPI fighter, ShipAPI ship, String id) {

	}

	public static void setFighterSkin(ShipAPI fighter, ShipAPI carrier) {
		SpriteAPI sprite = getFighterSkin(fighter, carrier);
		if (sprite != null) {
			fighter.setSprite(sprite);
		}
	}

	public static SpriteAPI getFighterSkin(ShipAPI fighter, ShipAPI carrier) {
		if (carrier.getHullStyleId().equals(fighter.getHullStyleId())) {
			return null;
		}
		String cat = null;
		SpriteAPI skin = null;
		if (carrier.getOwner() == 0 || carrier.getOriginalOwner() == 0) {
			cat = "fighterSkinsPlayerOnly";
			skin = getFighterSkin(cat, fighter, carrier);
		}
		if (skin != null) return skin;

		cat = "fighterSkinsPlayerAndNPC";
		skin = getFighterSkin(cat, fighter, carrier);
		return skin;
	}

	public static SpriteAPI getFighterSkin(String cat, ShipAPI fighter, ShipAPI carrier) {

		String exclude = "fighterSkinsExcludeFromSharing";
		String id = fighter.getHullSpec().getHullId();
		String style = carrier.getHullStyleId();

		List<String> skins = Global.getSettings().getSpriteKeys(cat);
		Set<String> noSharing = new LinkedHashSet<String>(Global.getSettings().getSpriteKeys(exclude));

		List<SpriteAPI> matching = new ArrayList<SpriteAPI>();
		for (String key : skins) {
			if (key.equals(id + "_" + style)) {
				return Global.getSettings().getSprite(cat, key);
			}
			if (key.startsWith(id) && !noSharing.contains(key)) {
				matching.add(Global.getSettings().getSprite(cat, key));
			}
		}

		if (!matching.isEmpty()) {
			SpriteAPI best = null;
			float minDist = Float.MAX_VALUE;

			for (SpriteAPI curr : matching) {
				float dist = Misc.getColorDist(carrier.getSpriteAPI().getAverageBrightColor(), curr.getAverageBrightColor());
				if (dist < minDist) {
					best = curr;
					minDist = dist;
				}
			}
			return best;
		}
		return null;
	}

	@Override
	public boolean shouldAddDescriptionToTooltip(HullSize hullSize, ShipAPI ship, boolean isForModSpec) {
		return false;
	}

	@Override
	public void addPostDescriptionSection(TooltipMakerAPI tooltip, HullSize hullSize, final ShipAPI ship, float width, boolean isForModSpec) {
		float pad = 3f;
		float opad = 10f;
		Color h = Misc.getHighlightColor();
		Color bad = Misc.getNegativeHighlightColor();

		tooltip.addPara("Converts the ship's standard shuttle hangar to house a fighter bay. "
				+ "The improvised flight deck, its crew, and the related machinery all function "
				+ "at a pace below that of a dedicated carrier.", opad);

		tooltip.addPara("Increases fighter refit time by %s, "
						+ "and the fighter replacement rate both decays and recovers %s more slowly. "
						+ "In addition, bombers returning to rearm (or fighters returning for repairs) "
						+ "take %s of their base refit time to relaunch, "
						+ "where normally it takes under a second. "
						+ "", opad, h,
				"" + Misc.getRoundedValueMaxOneAfterDecimal(REPLACEMENT_TIME_MULT) + Strings.X,
				"" + Misc.getRoundedValueMaxOneAfterDecimal(REPLACEMENT_TIME_MULT) + Strings.X,
				"" + (int) Math.round(REARM_TIME_FRACTION * 100f) + "%");

		tooltip.addPara("Increases the minimum crew by %s to account for pilots and flight crews. "
						+ "Increases the ship's deployment points and supply cost to recover "
						+ "from deployment by %s for every %s ordnance points spent on "
						+ "fighters, or by at least %s point. This comes with a proportional increase "
						+ "in combat readiness lost per deployment.", opad, h,
				"" + (int) CREW_REQ,
				"1",
				"" + (int) + FIGHTER_OP_PER_DP,
				"" + (int) + MIN_DP);

		if (isForModSpec || ship == null || ship.getMutableStats() == null) return;

		MutableShipStatsAPI stats = ship.getMutableStats();
		boolean hasWing = !getFighterWings(stats).isEmpty();

		if (!hasWing) {
			tooltip.addPara("No fighter wing equipped; no penalties or DP additions are currently active.", Misc.getPositiveHighlightColor(), opad);
			return;
		}

		boolean crewIncrease = stats.getDynamic().getMod(Stats.CONVERTED_HANGAR_NO_CREW_INCREASE).computeEffective(0f) <= 0;
		boolean rearmIncrease = stats.getDynamic().getMod(Stats.CONVERTED_HANGAR_NO_REARM_INCREASE).computeEffective(0f) <= 0;
		boolean dpIncrease = stats.getDynamic().getMod(Stats.CONVERTED_HANGAR_NO_DP_INCREASE).computeEffective(0f) <= 0;
		boolean refitPenalty = stats.getDynamic().getMod(Stats.CONVERTED_HANGAR_NO_REFIT_PENALTY).computeEffective(0f) <= 0;

		int dpMod = computeDPModifier(getFighterOPCost(stats));
		if (dpMod > 0) {
			if (dpIncrease) {
				tooltip.addPara("Deployment cost: %s", opad, h, "+" + dpMod);
			}

			float numW = 160f;
			float sizeW = width - numW - 10f;

			if (rearmIncrease) {
				tooltip.beginTable(Misc.getBasePlayerColor(), Misc.getDarkPlayerColor(), Misc.getBrightPlayerColor(),
						20f, true, true,
						new Object [] {"Wing", sizeW, "Seconds to relaunch", numW});

				for (String wingId : getFighterWings(stats)) {
					FighterWingSpecAPI spec = Global.getSettings().getFighterWingSpec(wingId);
					if (spec == null) continue;
					float refitPortion = spec.getRefitTime() *
							ship.getMutableStats().getDynamic().getValue(Stats.FIGHTER_REARM_TIME_EXTRA_FRACTION_OF_BASE_REFIT_TIME_MOD, 0f);

					Color c = Misc.getTextColor();
					tooltip.addRow(Alignment.MID, c, spec.getWingName(),
							Alignment.MID, h, Misc.getRoundedValueOneAfterDecimalIfNotWhole(refitPortion)
					);
				}
				tooltip.addTable("", 0, opad);
			}
		}

		List<String> negated = new ArrayList<String>();
		if (!refitPenalty) negated.add("refit time and rate recovery modifiers");
		if (!rearmIncrease) negated.add("relaunch delay");
		if (!crewIncrease) negated.add("increased crew requirement");
		if (!dpIncrease) negated.add("deployment cost increase");

		if (!negated.isEmpty()) {
			Color c = Misc.getPositiveHighlightColor();
			String isOrAre = "is";
			if (negated.size() > 1) isOrAre = "are";
			if (negated.size() >= 4) isOrAre += " all";
			tooltip.addPara("The " + Misc.getAndJoined(negated) + " " + isOrAre + " negated on this ship.", c, opad);
		}
	}

	@Override
	public String getSModDescriptionParam(int index, HullSize hullSize, ShipAPI ship) {
		if (index == 0) return "" + (int) SMOD_CRUISER + "%";
		if (index == 1) return "" + (int) SMOD_CAPITAL + "%";
		return null;
	}
}
