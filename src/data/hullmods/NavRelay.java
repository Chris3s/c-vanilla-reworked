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

public class NavRelay extends BaseHullMod {

	// Base nav rating contribution per hull size
	private static final Map<HullSize, Float> NAV_BASE = new HashMap<>();
	// S-mod nav rating (restored to vanilla values)
	private static final Map<HullSize, Float> NAV_SMOD = new HashMap<>();
	// S-mod cap raise per hull size
	private static final Map<HullSize, Float> CAP_SMOD = new HashMap<>();

	static {
		NAV_BASE.put(HullSize.FRIGATE,       0.8f);
		NAV_BASE.put(HullSize.DESTROYER,     1.2f);
		NAV_BASE.put(HullSize.CRUISER,       1.6f);
		NAV_BASE.put(HullSize.CAPITAL_SHIP,  2.0f);

		NAV_SMOD.put(HullSize.FRIGATE,       2.0f);
		NAV_SMOD.put(HullSize.DESTROYER,     3.0f);
		NAV_SMOD.put(HullSize.CRUISER,       4.0f);
		NAV_SMOD.put(HullSize.CAPITAL_SHIP,  5.0f);

		CAP_SMOD.put(HullSize.FRIGATE,       0.25f);
		CAP_SMOD.put(HullSize.DESTROYER,     0.5f);
		CAP_SMOD.put(HullSize.CRUISER,       0.75f);
		CAP_SMOD.put(HullSize.CAPITAL_SHIP,  1.0f);
	}

	public void applyEffectsBeforeShipCreation(HullSize hullSize, MutableShipStatsAPI stats, String id) {
		boolean sMod = isSMod(stats);
		Map<HullSize, Float> navMap = sMod ? NAV_SMOD : NAV_BASE;
		stats.getDynamic().getMod(Stats.COORDINATED_MANEUVERS_FLAT).modifyFlat(id, navMap.get(hullSize));
		if (sMod) {
			stats.getDynamic().getMod(Stats.COORDINATED_MANEUVERS_MAX).modifyFlat(id, CAP_SMOD.get(hullSize));
		}
	}

	private static String fmt(float v) {
		return v == (int) v ? "" + (int) v : "" + v;
	}

	public String getDescriptionParam(int index, HullSize hullSize) {
		if (index == 0) return fmt(NAV_BASE.get(HullSize.FRIGATE));
		if (index == 1) return fmt(NAV_BASE.get(HullSize.DESTROYER));
		if (index == 2) return fmt(NAV_BASE.get(HullSize.CRUISER));
		if (index == 3) return fmt(NAV_BASE.get(HullSize.CAPITAL_SHIP));
		if (index == 4) return getFleetNavTotal();
		if (index == 5) return getFleetNavCap();
		return null;
	}

	public String getSModDescriptionParam(int index, HullSize hullSize, ShipAPI ship) {
		if (index == 0) return fmt(NAV_SMOD.get(HullSize.FRIGATE));
		if (index == 1) return fmt(NAV_SMOD.get(HullSize.DESTROYER));
		if (index == 2) return fmt(NAV_SMOD.get(HullSize.CRUISER));
		if (index == 3) return fmt(NAV_SMOD.get(HullSize.CAPITAL_SHIP));
		if (index == 4) return fmt(CAP_SMOD.get(HullSize.FRIGATE));
		if (index == 5) return fmt(CAP_SMOD.get(HullSize.DESTROYER));
		if (index == 6) return fmt(CAP_SMOD.get(HullSize.CRUISER));
		if (index == 7) return fmt(CAP_SMOD.get(HullSize.CAPITAL_SHIP));
		return null;
	}

	private static String getFleetNavTotal() {
		if (Global.getSector() == null || Global.getSector().getPlayerFleet() == null) return "0%";
		float total = 0f;
		for (FleetMemberAPI member : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) {
			if (member.isMothballed()) continue;
			if (member.isFighterWing()) continue;
			total += member.getStats().getDynamic().getValue(Stats.COORDINATED_MANEUVERS_FLAT, 0f);
		}
		// add player CoordinatedManeuvers skill bonus
		if (Global.getSector().getPlayerPerson() != null) {
			total += Global.getSector().getPlayerPerson().getStats().getDynamic().getValue(
					Stats.COORDINATED_MANEUVERS_FLAT, 0f);
		}
		return (int) Math.round(total) + "%";
	}

	private static String getFleetNavCap() {
		if (Global.getSector() == null || Global.getSector().getPlayerFleet() == null) return "20%";
		float cap = com.fs.starfarer.api.impl.campaign.skills.CoordinatedManeuversScript.BASE_MAXIMUM;
		// commander skill bonus
		if (Global.getSector().getPlayerPerson() != null) {
			cap += Global.getSector().getPlayerPerson().getStats().getDynamic().getValue(
					Stats.COORDINATED_MANEUVERS_MAX, 0f);
		}
		// s-mod cap raises from fleet ships
		for (FleetMemberAPI member : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) {
			if (member.isMothballed()) continue;
			if (member.isFighterWing()) continue;
			cap += member.getStats().getDynamic().getValue(Stats.COORDINATED_MANEUVERS_MAX, 0f);
		}
		cap = com.fs.starfarer.api.impl.campaign.skills.CoordinatedManeuversScript.applySoftCap(cap);
		return (int) Math.round(cap) + "%";
	}

}