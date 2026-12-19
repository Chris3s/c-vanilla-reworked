package data.hullmods;

import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.combat.listeners.AdvanceableListener;
import com.fs.starfarer.api.impl.campaign.ids.HullMods;
import com.fs.starfarer.api.impl.campaign.ids.Strings;

public class PhaseAnchor extends BaseHullMod {

	public static float PHASE_DISSIPATION_MULT = 2f;
	public static float PHASE_DISSIPATION_MULT_SMOD = 1.5f;
	public static float ACTIVATION_COST_MULT = 0f;

	public static class PhaseAnchorScript implements AdvanceableListener {
		public ShipAPI ship;
		public boolean sMod;
		public PhaseAnchorScript(ShipAPI ship, boolean sMod) {
			this.ship = ship;
			this.sMod = sMod;
		}

		public void advance(float amount) {
			String id = "phase_anchor_modifier";
			float mult = sMod ? PHASE_DISSIPATION_MULT_SMOD : PHASE_DISSIPATION_MULT;

			boolean phased = ship.isPhased();
			if (ship.getPhaseCloak() != null && ship.getPhaseCloak().isChargedown()) {
				phased = false;
			}

			MutableShipStatsAPI stats = ship.getMutableStats();
			if (phased) {
				stats.getFluxDissipation().modifyMult(id, mult);
				stats.getBallisticRoFMult().modifyMult(id, mult);
				stats.getEnergyRoFMult().modifyMult(id, mult);
				stats.getMissileRoFMult().modifyMult(id, mult);
				stats.getBallisticAmmoRegenMult().modifyMult(id, mult);
				stats.getEnergyAmmoRegenMult().modifyMult(id, mult);
				stats.getMissileAmmoRegenMult().modifyMult(id, mult);
			} else {
				stats.getFluxDissipation().unmodifyMult(id);
				stats.getBallisticRoFMult().unmodifyMult(id);
				stats.getEnergyRoFMult().unmodifyMult(id);
				stats.getMissileRoFMult().unmodifyMult(id);
				stats.getBallisticAmmoRegenMult().unmodifyMult(id);
				stats.getEnergyAmmoRegenMult().unmodifyMult(id);
				stats.getMissileAmmoRegenMult().unmodifyMult(id);
			}
		}
	}

	@Override
	public void applyEffectsAfterShipCreation(ShipAPI ship, String id) {
		boolean sMod = isSMod(ship);
		ship.addListener(new PhaseAnchorScript(ship, sMod));
	}

	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		stats.getPhaseCloakActivationCostBonus().modifyMult(id, 0f);
	}

	public String getDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) return "zero";
		if (index == 1) return "" + PHASE_DISSIPATION_MULT + Strings.X;
		return null;
	}

	public String getSModDescriptionParam(int index, HullSize hullSize, ShipAPI ship) {
		if (index == 0) return PHASE_DISSIPATION_MULT_SMOD + Strings.X;
		return null;
	}

	@Override
	public boolean isApplicableToShip(ShipAPI ship) {
		if (ship.getVariant().hasHullMod(HullMods.ADAPTIVE_COILS)) return false;
		return ship.getHullSpec().isPhase();
	}

	@Override
	public String getUnapplicableReason(ShipAPI ship) {
		if (ship.getVariant().hasHullMod(HullMods.ADAPTIVE_COILS)) {
			return "Incompatible with Adaptive Phase Coils";
		}
		if (!ship.getHullSpec().isPhase()) {
			return "Can only be installed on phase ships";
		}
		return super.getUnapplicableReason(ship);
	}
}