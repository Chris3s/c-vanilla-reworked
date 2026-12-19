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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MissileAutoloader extends BaseHullMod {

	public static final float REGEN_INTERVAL = 30.0f;        // 30-second cycle pulse interval
	public static final float BASE_300S_YIELD = 0.10f;       // Standard 10% per pulse for Medium/Large mounts

	public static final float BASE_REGEN_BONUS = 50.0f;     // Base passive +50% ammo regen speed
	public static final float SMOD_REGEN_BONUS = -25.0f;     // S-Mod penalty: reduces bonus down to +25%

	@Override
	public void applyEffectsBeforeShipCreation(ShipAPI.HullSize hullSize, MutableShipStatsAPI stats, String id) {
		boolean isSMod = checkIsSMod(stats);
		float totalBonus = BASE_REGEN_BONUS + (isSMod ? SMOD_REGEN_BONUS : 0.0f);

		stats.getMissileAmmoRegenMult().modifyPercent(id, totalBonus);
	}

	@Override
	public void advanceInCombat(ShipAPI ship, float amount) {
		super.advanceInCombat(ship, amount);
		if (ship == null || !ship.isAlive() || ship.isPiece()) return;

		String timerKey = "missile_autoloader_timer_" + ship.getId();
		String accumKey = "missile_autoloader_accum_" + ship.getId();

		Float timer = (Float) ship.getCustomData().get(timerKey);
		if (timer == null) timer = 0.0f;

		@SuppressWarnings("unchecked")
		Map<WeaponAPI, Float> partialAmmoMap = (Map<WeaponAPI, Float>) ship.getCustomData().get(accumKey);
		if (partialAmmoMap == null) {
			partialAmmoMap = new HashMap<>();
			ship.setCustomData(accumKey, partialAmmoMap);
		}

		timer += amount;

		if (timer >= REGEN_INTERVAL) {
			timer -= REGEN_INTERVAL;

			List<WeaponAPI> smallMissiles = new ArrayList<>();
			List<WeaponAPI> otherMissiles = new ArrayList<>();

			for (WeaponAPI weapon : ship.getAllWeapons()) {
				if (weapon.getType() == WeaponType.MISSILE
						&& weapon.usesAmmo()
						&& !(weapon.getAmmoPerSecond() > 0f)) {
					if (weapon.getSlot() != null && !weapon.getSlot().isSystemSlot() && !weapon.isDecorative()) {
						if (weapon.getSize() == WeaponSize.SMALL) {
							smallMissiles.add(weapon);
						} else {
							otherMissiles.add(weapon);
						}
					}
				}
			}

			int smallCount = smallMissiles.size();
			if (smallCount > 0) {
				float uniformSmallYield = getYieldForCount(ship.getHullSize(), smallCount);

				for (WeaponAPI weapon : smallMissiles) {
					if (weapon.getAmmo() >= weapon.getMaxAmmo()) continue;
					applyRegenToWeapon(weapon, uniformSmallYield, partialAmmoMap);
				}
			}

			for (WeaponAPI weapon : otherMissiles) {
				if (weapon.getAmmo() >= weapon.getMaxAmmo()) continue;
				applyRegenToWeapon(weapon, BASE_300S_YIELD, partialAmmoMap);
			}
		}

		ship.setCustomData(timerKey, timer);
	}

	private void applyRegenToWeapon(WeaponAPI weapon, float regenPercent, Map<WeaponAPI, Float> partialAmmoMap) {
		float partialToAdd = weapon.getMaxAmmo() * regenPercent;
		float currentAccumulated = partialAmmoMap.getOrDefault(weapon, 0.0f) + partialToAdd;

		int burstSize = Math.max(1, weapon.getSpec().getBurstSize());
		int missingAmmo = weapon.getMaxAmmo() - weapon.getAmmo();
		int threshold = Math.min(burstSize, missingAmmo);

		if (currentAccumulated >= threshold) {
			int ammoToGrant = (int) currentAccumulated;
			if (ammoToGrant > missingAmmo) {
				ammoToGrant = missingAmmo;
			}

			weapon.setAmmo(weapon.getAmmo() + ammoToGrant);
			currentAccumulated -= ammoToGrant;
		}

		partialAmmoMap.put(weapon, currentAccumulated);
	}

	private float getYieldForCount(ShipAPI.HullSize hullSize, int count) {
		float[] yieldArray;
		switch (hullSize) {
			case FRIGATE:     yieldArray = new float[]{0.20f, 0.10f, 0.10f, 0.10f, 0.10f}; break;
			case DESTROYER:   yieldArray = new float[]{0.30f, 0.15f, 0.10f, 0.10f, 0.10f}; break;
			case CRUISER:     yieldArray = new float[]{0.40f, 0.20f, 0.13333333f, 0.10f, 0.10f}; break;
			case CAPITAL_SHIP:yieldArray = new float[]{0.60f, 0.30f, 0.20f, 0.15f, 0.10f}; break;
			default:          yieldArray = new float[]{0.20f, 0.10f, 0.10f, 0.10f, 0.10f}; break;
		}

		int index = Math.min(count - 1, yieldArray.length - 1);
		if (index < 0) index = 0;
		return yieldArray[index];
	}

	private boolean checkIsSMod(MutableShipStatsAPI stats) {
		if (stats == null || stats.getEntity() == null) return false;
		if (stats.getEntity() instanceof ShipAPI) {
			return isSMod((ShipAPI) stats.getEntity());
		}
		return false;
	}

	@Override
	public boolean shouldAddDescriptionToTooltip(ShipAPI.HullSize hullSize, ShipAPI ship, boolean isForModSpec) {
		return false;
	}

	@Override
	public void addPostDescriptionSection(TooltipMakerAPI tooltip, ShipAPI.HullSize hullSize, ShipAPI ship, float width, boolean isForModSpec) {
		float opad = 10f;
		float smallPad = 3f;
		Color h = Misc.getHighlightColor();

		tooltip.addPara("Installs automated combat ordnance conveyors and assembly feeds for installed missile weapons.", opad);

		tooltip.addPara("Increases the ammo regeneration rate for missile weapons by %s.",
				opad, h, (int) BASE_REGEN_BONUS + "%");

		tooltip.addPara("Every %s, all non-regenerating missile weapons reload %s of their maximum ammo (small missiles gain additional ammo based on the number of missile weapons installed and the hull size).",
				opad, h, (int) REGEN_INTERVAL + " seconds", (int) (BASE_300S_YIELD * 100f) + "%");

		tooltip.addSectionHeading("Additional Reload Amount", Alignment.MID, opad);

		float col1W = 120;
		float colW = (int) ((width - col1W - 12f) / 4f);

		int smallCount = 0;
		if (ship != null) {
			for (WeaponAPI w : ship.getAllWeapons()) {
				if (w.getType() == WeaponType.MISSILE && w.getSize() == WeaponSize.SMALL) {
					if (w.getSlot() != null && !w.getSlot().isSystemSlot() && !w.isDecorative()) {
						smallCount++;
					}
				}
			}
		}

		// --- Reload Yields Table with Row Highlighting ---
		tooltip.beginTable(Misc.getBasePlayerColor(), Misc.getDarkPlayerColor(), Misc.getBrightPlayerColor(),
				20f, true, true,
				new Object[]{"S. missiles", col1W, "Frigate", colW, "Destroyer", colW, "Cruiser", colW, "Capital", colW});

		String[][] yieldTableData = new String[][]{
				{"1",  "10%", "20%", "30%",    "50%"},
				{"2",  "", "5%", "10%",    "20%"},
				{"3",  "", "", "3.33%", "10%"},
				{"4",  "", "", "",    "5%"},
				{"5+", "", "", "",    ""}
		};

		for (int i = 0; i < yieldTableData.length; i++) {
			int rowNum = i + 1;
			boolean isHighlighted = false;

			if (ship != null && !Global.CODEX_TOOLTIP_MODE && smallCount > 0) {
				if (rowNum == 5) {
					isHighlighted = (smallCount >= 5);
				} else {
					isHighlighted = (smallCount == rowNum);
				}
			}

			Color c = isHighlighted ? Misc.getHighlightColor() : Misc.getGrayColor();
			String[] row = yieldTableData[i];

			tooltip.addRow(Alignment.MID, c, row[0],
					Alignment.MID, c, row[1],
					Alignment.MID, c, row[2],
					Alignment.MID, c, row[3],
					Alignment.MID, c, row[4]);
		}

		tooltip.addTable("", 0, opad);

		tooltip.addPara("Ammunition is granted only once accumulated progress equals or exceeds the weapon's burst size.", smallPad);
	}

	@Override
	public boolean isSModEffectAPenalty() {
		return true;
	}

	@Override
	public String getDescriptionParam(int index, ShipAPI.HullSize hullSize) {
		return null;
	}

	@Override
	public String getSModDescriptionParam(int index, ShipAPI.HullSize hullSize) {
		if (index == 0) return Math.abs((int) SMOD_REGEN_BONUS) + "%";
		return null;
	}
}