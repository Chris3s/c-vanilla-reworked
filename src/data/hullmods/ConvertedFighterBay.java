package data.hullmods;

import java.util.HashMap;
import java.util.Map;

import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;

public class ConvertedFighterBay extends BaseHullMod {

	public static int CREW_REQ_PER_BAY = 20;
	public static int MAX_CREW = 80;

	// Rebalanced: flat 50 cargo/bay is now tiered by hull size (50/100/200/400),
	// same progression as the other logistics mods.
	private static Map<HullSize, Integer> CARGO_PER_BAY = new HashMap<>();
	static {
		CARGO_PER_BAY.put(HullSize.FRIGATE, 50);
		CARGO_PER_BAY.put(HullSize.DESTROYER, 100);
		CARGO_PER_BAY.put(HullSize.CRUISER, 200);
		CARGO_PER_BAY.put(HullSize.CAPITAL_SHIP, 400);
	}

	public static float SMOD_MAINT_PER_BAY = 15f;

	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		int bays = (int) Math.round(stats.getNumFighterBays().getBaseValue());
		stats.getNumFighterBays().modifyFlat(id, -bays);

		int crewReduction = CREW_REQ_PER_BAY * bays;
		if (crewReduction > MAX_CREW) crewReduction = MAX_CREW;

		Integer cargoPerBay = CARGO_PER_BAY.get(hullSize);
		if (cargoPerBay == null) cargoPerBay = CARGO_PER_BAY.get(HullSize.FRIGATE);
		int cargo = cargoPerBay * bays;

		stats.getMinCrewMod().modifyPercent(id, -crewReduction);
		stats.getCargoMod().modifyFlat(id, cargo);

		boolean sMod = isSMod(stats);
		if (sMod && bays > 0) {
			float bonus = bays * (SMOD_MAINT_PER_BAY * 0.01f);
			if (bonus > 1f) bonus = 1f;
			stats.getSuppliesPerMonth().modifyMult(id, 1f - bonus);
		}

	}

	// Rebalanced: works on ANY fighter bay, not just built-in-only wings, so the
	// old "bays <= builtIn" restriction is dropped - just require the hull to
	// actually have bays to convert.
	public boolean isApplicableToShip(ShipAPI ship) {
		int bays = (int) Math.round(ship.getMutableStats().getNumFighterBays().getBaseValue());
		return bays > 0;
	}

	public String getUnapplicableReason(ShipAPI ship) {
		return "Requires at least one fighter bay";
	}

	public String getSModDescriptionParam(int index, HullSize hullSize, ShipAPI ship) {
		if (index == 0) return "" + (int) SMOD_MAINT_PER_BAY + "%";
		return null;
	}

	public String getDescriptionParam(int index, HullSize hullSize, ShipAPI ship) {
		if (index == 0) return "" + CARGO_PER_BAY.get(HullSize.FRIGATE);
		if (index == 1) return "" + CARGO_PER_BAY.get(HullSize.DESTROYER);
		if (index == 2) return "" + CARGO_PER_BAY.get(HullSize.CRUISER);
		if (index == 3) return "" + CARGO_PER_BAY.get(HullSize.CAPITAL_SHIP);
		if (index == 4) return "" + CREW_REQ_PER_BAY + "%";
		if (index == 5) return "" + MAX_CREW + "%";
		return null;
	}

}
