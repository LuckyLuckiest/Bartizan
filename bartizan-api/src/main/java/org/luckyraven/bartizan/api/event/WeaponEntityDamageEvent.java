package org.luckyraven.bartizan.api.event;

import lombok.AccessLevel;
import lombok.Getter;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.bartizan.api.weapon.BodyZone;
import org.luckyraven.bartizan.api.weapon.Weapon;

import java.util.Objects;

/**
 * Fired when a weapon's damage lands on an entity, for a player shooter only. A living victim gets it once the hit has
 * landed. A non-living entity in a blast (a minecart car, a boat) gets one {@link DamageKind#EXPLOSION}
 * event with the blast's falloff and nothing else: it has no health, so a listener such as {@code CarDamageListener}
 * applies the damage itself. A bullet on a non-living entity fires {@code WeaponRaytraceImpactEvent} instead.
 * {@code Owner_Immunity} and {@code Ignore_Teams} do not cover an object, so a player's own blast fires it for their
 * own car too. Bartizan's player stats ignore this event for a non-living entity and for an armor stand:
 * a hit on an object counts nothing.
 *
 * <p>{@link #weaponName()} / {@link #kind()} replace the old {@code ThrowableAction} static maps
 * ({@code pendingKillerWeapon}, {@code pendingVehicleExplosionDamage} - bartizan.md §1.6(3)): the firing action
 * stamps both at construction time, so a listener never has to look up a short-lived side table keyed by entity
 * UUID.
 */
@Getter
public class WeaponEntityDamageEvent extends WeaponEvent {

	private static final HandlerList HANDLERS = new HandlerList();

	private final Entity entity;
	private final double damage;
	private final Player shooter;

	/** Where the hit landed, when the firing action knows (gate {@code HK}) — {@code null} otherwise. */
	@Nullable
	private final BodyZone zone;

	/** Distance from the shooter's origin to the impact point (gate {@code HK}); {@code 0} when not carried. */
	private final double distance;

	@Getter(AccessLevel.NONE)
	private final String weaponName;

	@Getter(AccessLevel.NONE)
	private final DamageKind kind;

	public WeaponEntityDamageEvent(Weapon weapon, Entity entity, double damage, Player shooter, String weaponName,
	                               DamageKind kind) {
		this(weapon, entity, damage, shooter, weaponName, kind, null, 0);
	}

	/**
	 * Full constructor (gate {@code HK}, §1): also carries the hit zone/distance, so a listener (e.g.
	 * {@code stats.StatsService}) can bucket headshots/damage without recomputing them itself.
	 */
	public WeaponEntityDamageEvent(Weapon weapon, Entity entity, double damage, Player shooter, String weaponName,
	                               DamageKind kind, @Nullable BodyZone zone, double distance) {
		super(weapon);
		this.entity     = entity;
		this.damage     = damage;
		this.shooter    = shooter;
		this.weaponName = Objects.requireNonNull(weaponName, "weaponName");
		this.kind       = Objects.requireNonNull(kind, "kind");
		this.zone       = zone;
		this.distance   = distance;
	}

	public static HandlerList getHandlerList() {
		return HANDLERS;
	}

	/** The firing weapon's name, stamped at construction. Never {@code null}. */
	public String weaponName() {
		return weaponName;
	}

	/** What kind of hit this was - the firing action decides, the raytracer/entity-damage path cannot infer it. */
	public DamageKind kind() {
		return kind;
	}

	@Override
	@NotNull
	public HandlerList getHandlers() {
		return HANDLERS;
	}

	public enum DamageKind {
		DIRECT,
		EXPLOSION,
		FIRE,
		BIOLOGICAL,
		MELEE
	}

}
