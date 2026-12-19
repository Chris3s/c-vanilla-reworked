package data.weapons.plugins;

import java.util.HashMap;
import java.util.Map;

import com.fs.starfarer.api.impl.combat.threat.FragmentSwarmHullmod;
import com.fs.starfarer.api.impl.combat.threat.RoilingSwarmEffect;
import com.fs.starfarer.api.impl.combat.threat.RoilingSwarmEffect.RoilingSwarmParams;
import com.fs.starfarer.api.impl.combat.threat.SwarmLaunchingWeapon;
import com.fs.starfarer.api.impl.combat.threat.ThreatShipConstructionScript;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.GameState;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatFleetManagerAPI;
import com.fs.starfarer.api.combat.DamagingProjectileAPI;
import com.fs.starfarer.api.combat.EveryFrameWeaponEffectPlugin;
import com.fs.starfarer.api.combat.FighterWingAPI;
import com.fs.starfarer.api.combat.OnFireEffectPlugin;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.impl.campaign.ids.HullMods;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.util.Misc;

public class SwarmLauncherEffect implements OnFireEffectPlugin, EveryFrameWeaponEffectPlugin, SwarmLaunchingWeapon {

	public static String CONSTRUCTION_SWARM_WING = "construction_swarm_wing";
	public static String CONSTRUCTION_SWARM_VARIANT = "attack_swarm_Construction";
	public static String RECLAMATION_SWARM_WING = "reclamation_swarm_wing";
	public static String RECLAMATION_SWARM_VARIANT = "attack_swarm_Reclamation";

	public static String ATTACK_SWARM_HULL = "attack_swarm";
	public static String ATTACK_SWARM_WING = "attack_swarm_wing";
	public static String ATTACK_SWARM_VARIANT = "attack_swarm_Attack";
	public static String SWARM_LAUNCHER = "swarm_launcher";
	public static float IMPACT_VOLUME_MULT = 0.33f;

	public static float INITIAL_SPAWN_DELAY = 1f;

	public static Map<String, Integer> FRAGMENT_NUM = new HashMap<>();
	public static Map<String, Integer> SWARM_RADIUS = new HashMap<>();
	public static Map<String, Integer> WING_SIZE = new HashMap<>();
	public static Map<String, String> WING_IDS = new HashMap<>();

	static {
		FRAGMENT_NUM.put(ATTACK_SWARM_WING, 80);
		SWARM_RADIUS.put(ATTACK_SWARM_WING, 20);
		WING_SIZE.put(ATTACK_SWARM_WING, 2);
		WING_IDS.put(SWARM_LAUNCHER, ATTACK_SWARM_WING);

		FRAGMENT_NUM.put(CONSTRUCTION_SWARM_WING, 50);
		SWARM_RADIUS.put(CONSTRUCTION_SWARM_WING, 50);
	}

	protected FighterWingAPI currWing = null;
	protected boolean waitUntilOneLeft = false;
	protected float elapsed = 0f;

	public SwarmLauncherEffect() {

	}

	@Override
	public void advance(float amount, CombatEngineAPI engine, WeaponAPI weapon) {
		ShipAPI ship = weapon.getShip();
		if (ship == null) return;

		if (weapon.usesAmmo() && weapon.getAmmo() <= 0) return;

		elapsed += amount;
		if (elapsed < INITIAL_SPAWN_DELAY || ship.hasTag(ThreatShipConstructionScript.SHIP_UNDER_CONSTRUCTION)) {
			weapon.setForceDisabled(true);
			return;
		}

		RoilingSwarmEffect swarm = RoilingSwarmEffect.getSwarmFor(ship);
		int active = swarm == null ? 0 : swarm.getNumActiveMembers();
		int required = FRAGMENT_NUM.get(getWingId(weapon));
		boolean disable = active < required;
		//disable = false;
		int max = getWingSize(weapon);
		int swarmsActive = 0;
		if (currWing != null) swarmsActive = currWing.getWingMembers().size();
		waitUntilOneLeft |= currWing != null && swarmsActive >= max;
		if (currWing != null && currWing.getWingMembers().size() == 1 && currWing.getLeader() != null) {
			float dist = Misc.getDistance(currWing.getLeader().getLocation(), weapon.getLocation());
			if (dist > 1000f) {
				waitUntilOneLeft = true;
			}
		}
		if (waitUntilOneLeft) {
			if (currWing != null && ((swarmsActive <= 1 && max > 1) || swarmsActive <= 0 && max <= 1)) {
				waitUntilOneLeft = false;
				currWing = null;
			} else {
				disable = true;
			}
		}

		if (currWing == null && swarm != null) {
			int preferred = getPreferredNumFragmentsToFireConsideringAllWeapons(ship);
			RoilingSwarmParams params = swarm.getParams();
			if (params != null) {
				preferred = (int) Math.min(preferred, params.baseMembersToMaintain * 0.9f);
			}
			if (active < preferred ) {
				disable = true;
			}
		}

		weapon.setForceDisabled(disable);

		boolean playerShip = Global.getCurrentState() == GameState.COMBAT &&
				Global.getCombatEngine() != null && Global.getCombatEngine().getPlayerShip() == ship;
		if (playerShip) {
			Global.getCombatEngine().maintainStatusForPlayerShip(this,
					Global.getSettings().getSpriteName("ui", "icon_tactical_swarm_launcher"),
					weapon.getDisplayName(),
					"SWARMS ACTIVE: " + swarmsActive, // + " / " + max,
					swarmsActive <= 0);
		}

		weapon.setCustom(currWing);

		if (ship.getVariant().hasHullMod(HullMods.THREAT_HULLMOD)) {
			weapon.setAmmo(weapon.getMaxAmmo());
		}

		if (disable) {
			return;
		}

		weapon.setForceFireOneFrame(true);
	}

	public String getWingId(WeaponAPI weapon) {
		//String wingId = WING_IDS.get(SWARM_LAUNCHER);
		String wingId = WING_IDS.get(weapon.getId());
		if (wingId != null) return wingId;
		return ATTACK_SWARM_WING;
	}

	public int getWingSize(WeaponAPI weapon) {
		float wingSize = WING_SIZE.get(getWingId(weapon));
		if (weapon.getShip() != null) {
			wingSize = weapon.getShip().getMutableStats().getDynamic().getValue(
					Stats.SWARM_LAUNCHER_WING_SIZE_MOD, wingSize);
		}
		//wingSize = 20;
		//wingSize = 1;
		return (int) Math.round(wingSize);
	}

	public void onFire(DamagingProjectileAPI projectile, WeaponAPI weapon, CombatEngineAPI engine) {

		//FighterWingSpecAPI spec = Global.getSettings().getFighterWingSpec(ATTACK_SWARM_WING);

		CombatFleetManagerAPI manager = engine.getFleetManager(projectile.getOwner());
		manager.setSuppressDeploymentMessages(true);
		ShipAPI leader = manager.spawnShipOrWing(getWingId(weapon),
				projectile.getLocation(), projectile.getFacing(), 0f, null);
		leader.getWing().setSourceShip(projectile.getSource());
		manager.setSuppressDeploymentMessages(false);

		Vector2f takeoffVel = Misc.getUnitVectorAtDegreeAngle(projectile.getFacing());
		takeoffVel.scale(leader.getMaxSpeed() * 1f);

		//Global.getSoundPlayer().playSound("threat_swarm_launched", 1f, 1f, projectile.getLocation(), takeoffVel);

		for (ShipAPI curr : leader.getWing().getWingMembers()) {
			curr.setDoNotRender(true);
			curr.setExplosionScale(0f);
			curr.setHulkChanceOverride(0f);
			curr.setImpactVolumeMult(IMPACT_VOLUME_MULT);
			curr.getArmorGrid().clearComponentMap(); // no damage to weapons/engines

			if (currWing != null) {
				if (curr.getWing() != null) {
					curr.getWing().removeMember(curr);
					// really important, otherwise this doesn't get cleaned up
					manager.removeDeployed(curr.getWing(), false);
				}
				curr.setWing(currWing);
				currWing.addMember(curr);
			}

			Vector2f.add(curr.getVelocity(), takeoffVel, curr.getVelocity());
		}

		currWing = leader.getWing();

		RoilingSwarmEffect sourceSwarm = RoilingSwarmEffect.getSwarmFor(weapon.getShip());
		if (sourceSwarm != null) {
			RoilingSwarmEffect swarm = FragmentSwarmHullmod.createSwarmFor(leader);

			int required = FRAGMENT_NUM.get(getWingId(weapon));
			int transfer = required;

			if (transfer > 0) {
				Vector2f loc = new Vector2f(takeoffVel);
				loc.scale(0.5f);
				Vector2f.add(loc, leader.getLocation(), loc);
				sourceSwarm.transferMembersTo(swarm, transfer, loc, 100f);
			}

		}

//		if (currWing.getWingMembers().size() >= getWingSize(weapon)) {
//			currWing = null;
//		}

		engine.removeEntity(projectile);
	}

	public int getPreferredNumFragmentsToFireConsideringAllWeapons(ShipAPI ship) {
		RoilingSwarmEffect swarm = RoilingSwarmEffect.getSwarmFor(ship);
		if (swarm == null) return 0;

		int req = 0;
		for (WeaponAPI w : ship.getAllWeapons()) {
			if (w.getEffectPlugin() instanceof SwarmLaunchingWeapon) {
				if (w.isFiring()) continue;
				SwarmLaunchingWeapon effect = (SwarmLaunchingWeapon) w.getEffectPlugin();
				req += effect.getPreferredNumFragmentsToFire(w);
			}
		}
		return req;
	}

	@Override
	public int getPreferredNumFragmentsToFire(WeaponAPI weapon) {
		Integer required = FRAGMENT_NUM.get(getWingId(weapon));
		if (required == null) return 0;
		int wingSize = getWingSize(weapon);
		int num = Math.min(wingSize, 2);
		return required * num;
	}
}