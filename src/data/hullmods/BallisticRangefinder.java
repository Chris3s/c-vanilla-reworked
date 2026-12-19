package data.hullmods;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.combat.WeaponAPI.AIHints;
import com.fs.starfarer.api.combat.WeaponAPI.WeaponSize;
import com.fs.starfarer.api.combat.WeaponAPI.WeaponType;
import com.fs.starfarer.api.combat.listeners.WeaponBaseRangeModifier;
import com.fs.starfarer.api.loading.WeaponSlotAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

import java.awt.*;

public class BallisticRangefinder extends BaseHullMod {

	public static float BONUS_MAX_1 = 800f;
	public static float BONUS_MAX_2 = 1000f;
	public static float BONUS_MAX_3 = 1200f;

	// Regular Ballistic Bonuses
	public static float BONUS_SMALL_1 = 50f;
	public static float BONUS_SMALL_2 = 100f;
	public static float BONUS_MEDIUM_2 = 50f;
	public static float BONUS_SMALL_3 = 200f;
	public static float BONUS_MEDIUM_3 = 100f;
	public static float BONUS_LARGE_3 = 50f;

	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
	}

	public static WeaponSize getLargestBallisticHybridOrCompositeSlot(ShipAPI ship) {
		if (ship == null) return null;
		WeaponSize largest = null;
		for (WeaponSlotAPI slot : ship.getHullSpec().getAllWeaponSlotsCopy()) {
			if (slot.isDecorative()) continue;
			WeaponType type = slot.getWeaponType();
			if (type == WeaponType.BALLISTIC || type == WeaponType.HYBRID || type == WeaponType.COMPOSITE) {
				if (largest == null || largest.ordinal() < slot.getSlotSize().ordinal()) {
					largest = slot.getSlotSize();
				}
			}
		}
		return largest;
	}

	@Override
	public void applyEffectsAfterShipCreation(ShipAPI ship, String id) {
		WeaponSize largest = getLargestBallisticHybridOrCompositeSlot(ship);
		if (largest == null) return;

		boolean isSMod = isSMod(ship);
		ship.addListener(new RangefinderRangeModifier(largest, isSMod));
	}

	public static class RangefinderRangeModifier implements WeaponBaseRangeModifier {
		public WeaponSize largest;
		public boolean isSMod;

		public RangefinderRangeModifier(WeaponSize largest, boolean isSMod) {
			this.largest = largest;
			this.isSMod = isSMod;
		}

		public float getWeaponBaseRangePercentMod(ShipAPI ship, WeaponAPI weapon) {
			return 0;
		}
		public float getWeaponBaseRangeMultMod(ShipAPI ship, WeaponAPI weapon) {
			return 1f;
		}
		public float getWeaponBaseRangeFlatMod(ShipAPI ship, WeaponAPI weapon) {
			if (weapon.getSpec() == null) {
				return 0f;
			}

			WeaponType mountType = weapon.getSpec().getMountType();
			if (mountType != WeaponType.BALLISTIC &&
					mountType != WeaponType.HYBRID &&
					mountType != WeaponType.COMPOSITE) {
				return 0f;
			}

			if (!isSMod && weapon.hasAIHint(AIHints.PD)) {
				return 0f;
			}

			float bonus = 0f;
			float max = 0f;

			boolean isMultiType = (mountType == WeaponType.HYBRID || mountType == WeaponType.COMPOSITE);

			switch (largest) {
				case SMALL:
					max = BONUS_MAX_1;
					if (weapon.getSize() == WeaponSize.SMALL) bonus = BONUS_SMALL_1;
					break;
				case MEDIUM:
					max = BONUS_MAX_2;
					if (weapon.getSize() == WeaponSize.SMALL) bonus = BONUS_SMALL_2;
					else if (weapon.getSize() == WeaponSize.MEDIUM) bonus = BONUS_MEDIUM_2;
					break;
				case LARGE:
					max = BONUS_MAX_3;
					if (weapon.getSize() == WeaponSize.SMALL) bonus = BONUS_SMALL_3;
					else if (weapon.getSize() == WeaponSize.MEDIUM) bonus = BONUS_MEDIUM_3;
					else if (weapon.getSize() == WeaponSize.LARGE) bonus = BONUS_LARGE_3;
					break;
			}

			if (isMultiType) {
				bonus *= 2f;
			}

			if (bonus <= 0f) return 0f;

			float base = weapon.getSpec().getMaxRange();
			if (base + bonus > max) {
				bonus = max - base;
			}
			if (bonus < 0) bonus = 0;
			return bonus;
		}
	}

	public String getDescriptionParam(int index, HullSize hullSize) {
		return null;
	}

	@Override
	public boolean shouldAddDescriptionToTooltip(HullSize hullSize, ShipAPI ship, boolean isForModSpec) {
		return false;
	}

	@Override
	public void addPostDescriptionSection(TooltipMakerAPI tooltip, HullSize hullSize, ShipAPI ship, float width, boolean isForModSpec) {
		float opad = 10f;
		Color h = Misc.getHighlightColor();
		Color g = Misc.getGrayColor();

		WeaponSize largest = getLargestBallisticHybridOrCompositeSlot(ship);

		tooltip.addPara("Utilizes targeting data from the ship's largest ballistic, hybrid, or composite slot "
						+ "to benefit certain weapons, extending the base range of "
						+ "ballistic, hybrid, and composite weapons. "
						+ "Point-defense weapons are unaffected unless S-Modded.",
				opad, h, "largest ballistic, hybrid, or composite slot", "base range", "S-Modded");

		tooltip.addPara("The range bonus is based on the size of the largest slot, "
				+ "and the increased base range is capped, but still subject to other modifiers.", opad);

		tooltip.addSectionHeading("Weapon Range Bonus", Alignment.MID, opad);

		float col1W = 120;
		float colW = (int) ((width - col1W - 12f) / 4f);
		float lastW = colW;

		tooltip.beginTable(Misc.getBasePlayerColor(), Misc.getDarkPlayerColor(), Misc.getBrightPlayerColor(),
				20f, true, true,
				new Object [] {"Largest slot", col1W, "Small", colW, "Medium", colW, "Large", colW, "Range cap", lastW});

		if (Global.CODEX_TOOLTIP_MODE) {
			g = h;
		}

		Color c = null;

		// Small Slot Row
		if (largest == WeaponSize.SMALL) c = h;
		else c = g;
		tooltip.addRow(Alignment.MID, c, "Small",
				Alignment.MID, c, "+" + (int) BONUS_SMALL_1,
				Alignment.MID, g, "---",
				Alignment.MID, g, "---",
				Alignment.MID, c, "" + (int) BONUS_MAX_1);

		// Medium Slot Row
		if (largest == WeaponSize.MEDIUM) c = h;
		else c = g;
		tooltip.addRow(Alignment.MID, c, "Medium",
				Alignment.MID, c, "+" + (int) BONUS_SMALL_2,
				Alignment.MID, c, "+" + (int) BONUS_MEDIUM_2,
				Alignment.MID, g, "---",
				Alignment.MID, c, "" + (int) BONUS_MAX_2);

		// Large Slot Row
		if (largest == WeaponSize.LARGE) c = h;
		else c = g;
		tooltip.addRow(Alignment.MID, c, "Large",
				Alignment.MID, c, "+" + (int) BONUS_SMALL_3,
				Alignment.MID, c, "+" + (int) BONUS_MEDIUM_3,
				Alignment.MID, c, "+" + (int) BONUS_LARGE_3,
				Alignment.MID, c, "" + (int) BONUS_MAX_3);

		tooltip.addTable("", 0, opad);

		tooltip.addPara("Hybrid and Composite weapons receive double the listed range bonus, but remain subject to the same range caps.", opad, h, "Hybrid and Composite", "double");

		tooltip.addSectionHeading("Interactions with other modifiers", Alignment.MID, opad + 7f);
		tooltip.addPara("Since the base range is increased, this modifier "
				+ "- unlike most other flat modifiers - "
				+ "is increased by percentage modifiers from other hullmods and skills.", opad);
	}

	public float getTooltipWidth() {
		return 412f;
	}

	@Override
	public boolean isApplicableToShip(ShipAPI ship) {
		WeaponSize largest = getLargestBallisticHybridOrCompositeSlot(ship);
		if (ship != null && largest == null) {
			return false;
		}
		return getUnapplicableReason(ship) == null;
	}

	public String getUnapplicableReason(ShipAPI ship) {
		WeaponSize largest = getLargestBallisticHybridOrCompositeSlot(ship);
		if (ship != null && largest == null) {
			return "Ship has no ballistic, hybrid, or composite weapon slots";
		}
		return null;
	}
}