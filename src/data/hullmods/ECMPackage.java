package data.hullmods;

import java.util.HashMap;
import java.util.Map;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Stats;

public class ECMPackage extends BaseHullMod {

	// Base ECM rating contribution per hull size
	private static final Map<HullSize, Float> ECM_BASE = new HashMap<>();
	// S-mod ECM rating (restored to vanilla values)
	private static final Map<HullSize, Float> ECM_SMOD = new HashMap<>();
	// S-mod cap raise per hull size
	private static final Map<HullSize, Float> CAP_SMOD = new HashMap<>();

	static {
		ECM_BASE.put(HullSize.FRIGATE,       0.5f);
		ECM_BASE.put(HullSize.DESTROYER,     1.0f);
		ECM_BASE.put(HullSize.CRUISER,       1.5f);
		ECM_BASE.put(HullSize.CAPITAL_SHIP,  2.0f);

		ECM_SMOD.put(HullSize.FRIGATE,       1.0f);
		ECM_SMOD.put(HullSize.DESTROYER,     2.0f);
		ECM_SMOD.put(HullSize.CRUISER,       3.0f);
		ECM_SMOD.put(HullSize.CAPITAL_SHIP,  4.0f);

		CAP_SMOD.put(HullSize.FRIGATE,       0.15f);
		CAP_SMOD.put(HullSize.DESTROYER,     0.3f);
		CAP_SMOD.put(HullSize.CRUISER,       0.45f);
		CAP_SMOD.put(HullSize.CAPITAL_SHIP,  0.6f);
	}

	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		boolean sMod = isSMod(stats);
		Map<HullSize, Float> ecmMap = sMod ? ECM_SMOD : ECM_BASE;
		stats.getDynamic().getMod(Stats.ELECTRONIC_WARFARE_FLAT).modifyFlat(id, ecmMap.get(hullSize));
		if (sMod) {
			stats.getDynamic().getMod(Stats.ELECTRONIC_WARFARE_MAX).modifyFlat(id, CAP_SMOD.get(hullSize));
		}
	}

	private static String fmt(float v) {
		return v == (int) v ? "" + (int) v : "" + v;
	}

	public String getDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) return fmt(ECM_BASE.get(HullSize.FRIGATE));
		if (index == 1) return fmt(ECM_BASE.get(HullSize.DESTROYER));
		if (index == 2) return fmt(ECM_BASE.get(HullSize.CRUISER));
		if (index == 3) return fmt(ECM_BASE.get(HullSize.CAPITAL_SHIP));
		if (index == 4) return getFleetECMTotal();
		if (index == 5) return getFleetECMCap();
		return null;
	}

	public String getSModDescriptionParam(int index, HullSize hullSize, ShipAPI ship) {
		if (index == 0) return fmt(ECM_SMOD.get(HullSize.FRIGATE));
		if (index == 1) return fmt(ECM_SMOD.get(HullSize.DESTROYER));
		if (index == 2) return fmt(ECM_SMOD.get(HullSize.CRUISER));
		if (index == 3) return fmt(ECM_SMOD.get(HullSize.CAPITAL_SHIP));
		if (index == 4) return fmt(CAP_SMOD.get(HullSize.FRIGATE));
		if (index == 5) return fmt(CAP_SMOD.get(HullSize.DESTROYER));
		if (index == 6) return fmt(CAP_SMOD.get(HullSize.CRUISER));
		if (index == 7) return fmt(CAP_SMOD.get(HullSize.CAPITAL_SHIP));
		return null;
	}

	private static String getFleetECMTotal() {
		if (Global.getSector() == null || Global.getSector().getPlayerFleet() == null) return "0%";
		float total = 0f;
		for (FleetMemberAPI member : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) {
			if (member.isMothballed()) continue;
			if (member.isFighterWing()) continue;
			total += member.getStats().getDynamic().getValue(Stats.ELECTRONIC_WARFARE_FLAT, 0f);
		}
		if (Global.getSector().getPlayerPerson() != null) {
			total += Global.getSector().getPlayerPerson().getStats().getDynamic().getValue(
					Stats.ELECTRONIC_WARFARE_FLAT, 0f);
		}
		return (int) Math.round(total) + "%";
	}

	private static String getFleetECMCap() {
		if (Global.getSector() == null || Global.getSector().getPlayerFleet() == null) return "10%";
		float cap = com.fs.starfarer.api.impl.campaign.skills.ElectronicWarfareScript.BASE_MAXIMUM;
		if (Global.getSector().getPlayerPerson() != null) {
			cap += Global.getSector().getPlayerPerson().getStats().getDynamic().getValue(
					Stats.ELECTRONIC_WARFARE_MAX, 0f);
		}
		for (FleetMemberAPI member : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) {
			if (member.isMothballed()) continue;
			if (member.isFighterWing()) continue;
			cap += member.getStats().getDynamic().getValue(Stats.ELECTRONIC_WARFARE_MAX, 0f);
		}
		cap = com.fs.starfarer.api.impl.campaign.skills.ElectronicWarfareScript.applySoftCap(cap);
		return (int) Math.round(cap) + "%";
	}

}