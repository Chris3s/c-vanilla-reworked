package data.hullmods;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.combat.WeaponAPI.WeaponSize;
import com.fs.starfarer.api.combat.WeaponAPI.WeaponType;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

public class ExpandedMissileRacks extends BaseHullMod {

	public static final float BASE_AMMO_BONUS = 100.0f;    // Base +100% capacity modifier for all missile mounts
	public static final float BASE_REFIRE_PENALTY = 1.0f;  // Base +1s refire penalty for Med/Large and 5th+ Small

	public static final float SMOD_ROF_PENALTY = 20.0f;     // % reduce RoF for regen missiles
	public static final float SMOD_HP_PENALTY = 15.0f;      // % reduce HP for non-regen missiles
	public static final float SMOD_DAMAGE_PENALTY = 5.0f;   // % reduce damage for non-regen missiles

	@Override
	public void applyEffectsBeforeShipCreation(ShipAPI.HullSize hullSize, MutableShipStatsAPI stats, String id) {
		// Baseline Ammo Bonus (+100%) for all missile mounts
		stats.getMissileAmmoBonus().modifyPercent(id, BASE_AMMO_BONUS);
	}

	@Override
	public void applyEffectsAfterShipCreation(ShipAPI ship, String id) {
		if (ship == null) return;

		MutableShipStatsAPI stats = ship.getMutableStats();
		// Fetch ONLY non-regenerating small missiles for count-based scaling
		List<WeaponAPI> smallNonRegenMissiles = getSmallNonRegenMissiles(ship);
		int count = smallNonRegenMissiles.size();

		if (count <= 0) return;

		float totalHullmodPercent = getTableTotalPercentForCount(ship.getHullSize(), count);
		float extraSmallPercent = totalHullmodPercent - BASE_AMMO_BONUS;

		if (extraSmallPercent == 0f) return;

		float finalSmallPercentMult = 1.0f + ((stats.getMissileAmmoBonus().getPercentMod() + extraSmallPercent) / 100.0f);

		// Apply additional ammo ONLY to small non-regenerating missiles
		for (WeaponAPI weapon : smallNonRegenMissiles) {
			int baseSpecAmmo = weapon.getSpec().getMaxAmmo();
			if (baseSpecAmmo <= 0) continue;

			int targetAmmo = Math.round(baseSpecAmmo * finalSmallPercentMult);
			weapon.setMaxAmmo(targetAmmo);
			weapon.setAmmo(targetAmmo);
		}
	}

	@Override
	public void advanceInCombat(ShipAPI ship, float amount) {
		super.advanceInCombat(ship, amount);
		if (ship == null || !ship.isAlive()) return;

		List<WeaponAPI> smallNonRegenMissiles = getSmallNonRegenMissiles(ship);
		int count = smallNonRegenMissiles.size();
		float smallDelayPenalty = getRefirePenaltyForCount(count);

		for (WeaponAPI weapon : ship.getAllWeapons()) {
			// Apply refire delay strictly to SMALL weapons that DO NOT regenerate ammo
			if (weapon.getType() == WeaponType.MISSILE
					&& weapon.getSize() == WeaponSize.SMALL
					&& !isRegeneratingMissile(weapon)) {
				checkAndExtendPostBurstCooldown(ship, weapon, smallDelayPenalty);
			}
		}
	}

	private boolean isRegeneratingMissile(WeaponAPI weapon) {
		if (weapon == null) return false;
		return weapon.getAmmoPerSecond() > 0f
				|| (weapon.getSpec() != null && weapon.getSpec().getAmmoPerSecond() > 0f);
	}

	/**
	 * Retrieves small missile weapons that DO NOT regenerate ammo.
	 * Regenerating missiles are excluded from count calculation and scaling.
	 */
	private List<WeaponAPI> getSmallNonRegenMissiles(ShipAPI ship) {
		List<WeaponAPI> smallMissiles = new ArrayList<>();
		for (WeaponAPI weapon : ship.getAllWeapons()) {
			if (weapon.getType() == WeaponType.MISSILE
					&& weapon.getSize() == WeaponSize.SMALL
					&& !isRegeneratingMissile(weapon)) {
				if (weapon.getSlot() != null && !weapon.getSlot().isSystemSlot() && !weapon.isDecorative()) {
					smallMissiles.add(weapon);
				}
			}
		}
		return smallMissiles;
	}

	private void checkAndExtendPostBurstCooldown(ShipAPI ship, WeaponAPI weapon, float smallDelayPenalty) {
		if (weapon == null) return;

		String burstKey = "emr_was_bursting_" + weapon.hashCode();
		String appliedKey = "emr_burst_applied_" + weapon.hashCode();

		Boolean wasBursting = (Boolean) ship.getCustomData().get(burstKey);
		Boolean penaltyApplied = (Boolean) ship.getCustomData().get(appliedKey);

		if (wasBursting == null) wasBursting = false;
		if (penaltyApplied == null) penaltyApplied = false;

		boolean isFiring = weapon.isFiring() || weapon.isInBurst();
		float cdRemaining = weapon.getCooldownRemaining();

		// 1. Mark active state while weapon is actively launching projectiles
		if (isFiring) {
			ship.getCustomData().put(burstKey, true);
			return;
		}

		// 2. Single edge-trigger: Salvo complete, penalty not yet applied
		if (wasBursting && !isFiring && !penaltyApplied) {
			weapon.setRemainingCooldownTo(cdRemaining + smallDelayPenalty);

			ship.getCustomData().put(burstKey, false);
			ship.getCustomData().put(appliedKey, true);
			return;
		}

		// 3. Reset lock once full cooldown cleanly finishes
		if (cdRemaining <= 0f && !isFiring) {
			ship.getCustomData().put(appliedKey, false);
			ship.getCustomData().put(burstKey, false);
		}
	}

	private float getTableTotalPercentForCount(ShipAPI.HullSize hullSize, int count) {
		float[] tableArray;
		switch (hullSize) {
			case FRIGATE:     tableArray = new float[]{300.0f, 100.0f, 100.0f, 100.0f}; break;
			case DESTROYER:   tableArray = new float[]{500.0f, 200.0f, 100.0f, 100.0f}; break;
			case CRUISER:     tableArray = new float[]{700.0f, 300.0f, 200.0f, 100.0f}; break;
			case CAPITAL_SHIP:tableArray = new float[]{1100.0f, 500.0f, 300.0f, 200.0f}; break;
			default:          tableArray = new float[]{300.0f, 100.0f, 100.0f, 100.0f}; break;
		}

		int index = Math.min(count - 1, tableArray.length - 1);
		if (index < 0) index = 0;
		return tableArray[index];
	}

	private float getRefirePenaltyForCount(int count) {
		float[] delayArray = new float[]{5.0f, 4.0f, 3.0f, 2.0f, 1.0f};
		int index = Math.min(count - 1, delayArray.length - 1);
		if (index < 0) index = 0;
		return delayArray[index];
	}

	@Override
	public boolean shouldAddDescriptionToTooltip(ShipAPI.HullSize hullSize, ShipAPI ship, boolean isForModSpec) {
		return false;
	}

	@Override
	public void addPostDescriptionSection(TooltipMakerAPI tooltip, ShipAPI.HullSize hullSize, ShipAPI ship, float width, boolean isForModSpec) {
		float opad = 10f;
		Color h = Misc.getHighlightColor();

		tooltip.addPara("Increases ammo capacity for missile weapons by %s (small non-regenerating missile weapons gain additional ammo based on the total number of non-regenerating small missile weapons installed and the hull size).",
				opad, h, (int) BASE_AMMO_BONUS + "%");

		tooltip.addPara("Small %s gain a refire delay penalty depending on the total number of non-regenerating small missile weapons installed.",
				opad, h, "non-regenerating missile weapons");

		tooltip.addSectionHeading("Additional Missile Ammo Bonus (Non-Regen Small)", Alignment.MID, opad);

		float col1W = 85f;
		float colW = (float) Math.floor((width - col1W - 8f) / 4f);

		int smallCount = 0;
		if (ship != null) {
			smallCount = getSmallNonRegenMissiles(ship).size();
		}

		// --- Table 1: Ammo Capacity Yields ---
		tooltip.beginTable(Misc.getBasePlayerColor(), Misc.getDarkPlayerColor(), Misc.getBrightPlayerColor(),
				20f, true, true,
				new Object[]{"S. non-regen", col1W, "Frigate", colW, "Destroyer", colW, "Cruiser", colW, "Capital", colW});

		String[][] table1Data = new String[][]{
				{"1", "+200%", "+400%", "+600%", "+1000%"},
				{"2", "",      "+100%", "+200%", "+400%"},
				{"3", "",      "",      "+100%", "+200%"},
				{"4+", "",     "",      "",      "+100%"}
		};

		for (int i = 0; i < table1Data.length; i++) {
			int rowNum = i + 1;
			boolean isHighlighted = false;

			if (ship != null && !Global.CODEX_TOOLTIP_MODE && smallCount > 0) {
				if (rowNum == 4) {
					isHighlighted = (smallCount >= 4);
				} else {
					isHighlighted = (smallCount == rowNum);
				}
			}

			Color c = isHighlighted ? Misc.getHighlightColor() : Misc.getGrayColor();
			String[] row = table1Data[i];

			tooltip.addRow(Alignment.MID, c, row[0],
					Alignment.MID, c, row[1],
					Alignment.MID, c, row[2],
					Alignment.MID, c, row[3],
					Alignment.MID, c, row[4]);
		}

		tooltip.addTable("", 0, opad);

		tooltip.addSectionHeading("Refire Delay Penalty (Non-Regen Small)", Alignment.MID, opad + 7f);

		// --- Table 2: Refire Delay Penalty ---
		float penCol1W = 105f;
		float penColW = (float) Math.floor((width - penCol1W - 10f) / 5f);

		tooltip.beginTable(Misc.getBasePlayerColor(), Misc.getDarkPlayerColor(), Misc.getBrightPlayerColor(),
				20f, true, true,
				new Object[]{"S. non-regen", penCol1W, "1", penColW, "2", penColW, "3", penColW, "4", penColW, "5+", penColW});

		tooltip.addRow(Alignment.MID, h, "Refire Delay",
				Alignment.MID, h, "+5s",
				Alignment.MID, h, "+4s",
				Alignment.MID, h, "+3s",
				Alignment.MID, h, "+2s",
				Alignment.MID, h, "+1s");

		tooltip.addTable("", 0, opad);
	}

	@Override
	public boolean isSModEffectAPenalty() {
		return true;
	}

	@Override
	public String getSModDescriptionParam(int index, ShipAPI.HullSize hullSize) {
		if (index == 0) return (int) SMOD_ROF_PENALTY + "%";
		if (index == 1) return (int) SMOD_HP_PENALTY + "%";
		if (index == 2) return (int) SMOD_DAMAGE_PENALTY + "%";
		return null;
	}

	@Override
	public String getDescriptionParam(int index, ShipAPI.HullSize hullSize) {
		return null;
	}
}