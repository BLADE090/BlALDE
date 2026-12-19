package com.brawler;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Spirit meter, cooldowns, a tiny tick scheduler and all six moves. */
public final class Abilities {
	public static final int MAX_SPIRIT = 100;

	private static int tick = 0;
	private static final Map<UUID, Integer> SPIRIT = new HashMap<>();
	private static final Map<UUID, Map<Ability, Integer>> READY_AT = new HashMap<>();
	private static final List<Scheduled> TASKS = new ArrayList<>();

	private record Scheduled(int runAt, Runnable task) {
	}

	private static final List<Holder<MobEffect>> CLEANSE = List.of(
			MobEffects.POISON, MobEffects.WITHER, MobEffects.SLOWNESS, MobEffects.WEAKNESS,
			MobEffects.NAUSEA, MobEffects.BLINDNESS, MobEffects.HUNGER, MobEffects.MINING_FATIGUE);

	private Abilities() {
	}

	// ------------------------------------------------------------------ core

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			tick++;
			List<Scheduled> due = new ArrayList<>();
			for (Iterator<Scheduled> it = TASKS.iterator(); it.hasNext();) {
				Scheduled s = it.next();
				if (s.runAt() <= tick) {
					due.add(s);
					it.remove();
				}
			}
			for (Scheduled s : due) {
				try {
					s.task().run();
				} catch (Exception e) {
					BrawlerMod.LOGGER.error("Ability task failed", e);
				}
			}
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				tickPlayer(p);
			}
		});
	}

	private static void later(int delay, Runnable task) {
		TASKS.add(new Scheduled(tick + Math.max(0, delay), task));
	}

	public static void refill(ServerPlayer p) {
		SPIRIT.put(p.getUUID(), MAX_SPIRIT);
		READY_AT.remove(p.getUUID());
	}

	private static int readyAt(UUID id, Ability a) {
		return READY_AT.computeIfAbsent(id, k -> new EnumMap<>(Ability.class)).getOrDefault(a, 0);
	}

	private static void tickPlayer(ServerPlayer p) {
		UUID id = p.getUUID();
		int spirit = SPIRIT.getOrDefault(id, MAX_SPIRIT);
		if (spirit < MAX_SPIRIT && tick % 3 == 0) {
			spirit++;
			SPIRIT.put(id, spirit);
		}
		if (p.getMainHandItem().getItem() instanceof AbilityItem item && p.level() instanceof ServerLevel level) {
			if (tick % 4 == 0) {
				showHud(p, item.ability(), spirit);
			}
			if (tick % 3 == 0) {
				aura(level, p, item.ability());
			}
		}
	}

	private static void showHud(ServerPlayer p, Ability a, int spirit) {
		int cd = readyAt(p.getUUID(), a) - tick;
		int bars = Math.round(spirit / 10f);
		String bar = "\u25AE".repeat(bars) + "\u25AF".repeat(10 - bars);
		MutableComponent c = Component.literal(a.displayName + "  ").withColor(a.color)
				.append(Component.literal(bar).withColor(0x55CCFF))
				.append(Component.literal(" " + spirit + "/" + MAX_SPIRIT + "  ").withColor(0xAAAAAA));
		if (cd > 0) {
			c.append(Component.literal(String.format("cooldown %.1fs", cd / 20.0)).withColor(0xFF5555));
		} else {
			c.append(Component.literal("READY").withColor(0x55FF55));
		}
		p.displayClientMessage(c, true);
	}

	/** Idle aura: a slow double spiral around the feet while holding any ability item. */
	private static void aura(ServerLevel l, ServerPlayer p, Ability a) {
		DustParticleOptions dust = new DustParticleOptions(a.color, 0.8f);
		double ang = tick * 0.35;
		for (int i = 0; i < 2; i++) {
			double t = ang + i * Math.PI;
			l.sendParticles(dust, p.getX() + Math.cos(t) * 0.7, p.getY() + 0.08 + (tick % 24) * 0.03,
					p.getZ() + Math.sin(t) * 0.7, 1, 0, 0, 0, 0);
		}
	}

	public static void tryCast(ServerLevel l, ServerPlayer p, Ability a) {
		UUID id = p.getUUID();
		int cd = readyAt(id, a) - tick;
		if (cd > 0) {
			msg(p, String.format("%s is recharging (%.1fs)", a.displayName, cd / 20.0), 0xFF5555);
			return;
		}
		int spirit = SPIRIT.getOrDefault(id, MAX_SPIRIT);
		if (spirit < a.cost) {
			msg(p, "Not enough spirit (" + a.cost + " needed)", 0xFF5555);
			sound(l, p, SoundEvents.DISPENSER_FAIL, 0.8f, 1.0f);
			return;
		}
		SPIRIT.put(id, spirit - a.cost);
		READY_AT.computeIfAbsent(id, k -> new EnumMap<>(Ability.class)).put(a, tick + a.cooldownTicks);

		boolean ok = switch (a) {
			case RENEWAL_FLOW -> renewalFlow(l, p);
			case RUSH_STRIKE -> rushStrike(l, p);
			case GROUND_BREAKER -> groundBreaker(l, p);
			case GALE_FIST -> galeFist(l, p);
			case REBOUND_GUARD -> reboundGuard(l, p);
			case SPIRIT_BARRAGE -> spiritBarrage(l, p);
		};
		if (!ok) { // move fizzled (no target): refund
			SPIRIT.put(id, spirit);
			READY_AT.get(id).put(a, tick);
		}
	}

	// ----------------------------------------------------------------- moves

	/** 1. Self-heal: instant heal, regen, cleanse, rising double helix. */
	private static boolean renewalFlow(ServerLevel l, ServerPlayer p) {
		p.heal(10f);
		p.clearFire();
		for (Holder<MobEffect> e : CLEANSE) {
			p.removeEffect(e);
		}
		p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 2));
		sound(l, p, SoundEvents.BEACON_ACTIVATE, 1.0f, 1.6f);

		DustParticleOptions green = new DustParticleOptions(0x55FF77, 1.2f);
		for (int t = 0; t < 24; t++) {
			final int tt = t;
			later(t, () -> {
				for (int strand = 0; strand < 2; strand++) {
					double ang = tt * 0.6 + strand * Math.PI;
					double x = p.getX() + Math.cos(ang) * 0.9;
					double y = p.getY() + tt * 0.08;
					double z = p.getZ() + Math.sin(ang) * 0.9;
					l.sendParticles(green, x, y, z, 2, 0.03, 0.03, 0.03, 0);
					l.sendParticles(ParticleTypes.HAPPY_VILLAGER, x, y, z, 1, 0.05, 0.05, 0.05, 0);
				}
			});
		}
		later(24, () -> {
			l.sendParticles(ParticleTypes.HEART, p.getX(), p.getY() + 1.2, p.getZ(), 10, 0.5, 0.6, 0.5, 0);
			l.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1.0, p.getZ(), 25, 0.4, 0.7, 0.4, 0.08);
			sound(l, p, SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f, 1.2f);
		});
		return true;
	}

	/** 2. Dash: burst forward leaving a red afterimage trail, hitting everything on the path once. */
	private static boolean rushStrike(ServerLevel l, ServerPlayer p) {
		Vec3 look = p.getLookAngle();
		Vec3 dir = new Vec3(look.x, Math.max(look.y * 0.35, 0.0), look.z).normalize();
		p.setDeltaMovement(dir.scale(2.3).add(0, 0.12, 0));
		p.hurtMarked = true;
		sound(l, p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.2f, 0.7f);
		sound(l, p, SoundEvents.ENDER_DRAGON_FLAP, 1.0f, 1.4f);
		l.sendParticles(ParticleTypes.POOF, p.getX(), p.getY() + 0.2, p.getZ(), 14, 0.3, 0.1, 0.3, 0.06);

		DustParticleOptions red = new DustParticleOptions(0xFF3030, 1.4f);
		Set<UUID> struck = new HashSet<>();
		for (int t = 0; t < 8; t++) {
			later(t, () -> {
				double x = p.getX(), y = p.getY(), z = p.getZ();
				for (double h = 0; h <= 1.8; h += 0.3) {
					l.sendParticles(red, x, y + h, z, 2, 0.15, 0.05, 0.15, 0);
				}
				l.sendParticles(ParticleTypes.CLOUD, x, y + 0.9, z, 3, 0.2, 0.3, 0.2, 0.02);
				l.sendParticles(ParticleTypes.CRIT, x, y + 1.0, z, 6, 0.3, 0.4, 0.3, 0.2);
				for (LivingEntity e : near(l, p, p.getBoundingBox().inflate(1.3))) {
					if (struck.add(e.getUUID())) {
						strike(l, p, e, 9f);
						launch(e, dir.scale(0.8).add(0, 0.35, 0));
						Vec3 c = e.getBoundingBox().getCenter();
						l.sendParticles(ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 1, 0, 0, 0, 0);
						l.sendParticles(ParticleTypes.CRIT, c.x, c.y, c.z, 14, 0.4, 0.4, 0.4, 0.4);
						sound(l, e, SoundEvents.PLAYER_ATTACK_STRONG, 1.0f, 0.8f);
					}
				}
			});
		}
		return true;
	}

	/** 3. Leap, then dive. On landing: expanding shockwave rings of debris. */
	private static boolean groundBreaker(ServerLevel l, ServerPlayer p) {
		p.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 80, 4, false, false)); // no fall damage
		Vec3 v = p.getDeltaMovement();
		p.setDeltaMovement(v.x * 0.3, 1.15, v.z * 0.3);
		p.hurtMarked = true;
		sound(l, p, SoundEvents.ENDER_DRAGON_FLAP, 1.0f, 0.8f);
		l.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY(), p.getZ(), 12, 0.4, 0.1, 0.4, 0.05);
		later(9, () -> {
			p.setDeltaMovement(0, -2.6, 0);
			p.hurtMarked = true;
			awaitLanding(l, p, 0);
		});
		return true;
	}

	private static void awaitLanding(ServerLevel l, ServerPlayer p, int n) {
		DustParticleOptions orange = new DustParticleOptions(0xFFAA00, 1.5f);
		l.sendParticles(orange, p.getX(), p.getY() + 0.5, p.getZ(), 6, 0.3, 0.5, 0.3, 0);
		l.sendParticles(ParticleTypes.FLAME, p.getX(), p.getY() + 0.8, p.getZ(), 3, 0.2, 0.4, 0.2, 0.01);
		if (p.onGround() || n > 30 || !p.isAlive()) {
			shockwave(l, p);
			return;
		}
		later(1, () -> awaitLanding(l, p, n + 1));
	}

	private static void shockwave(ServerLevel l, ServerPlayer p) {
		double cx = p.getX(), cy = p.getY(), cz = p.getZ();
		BlockState under = l.getBlockState(p.blockPosition().below());
		BlockState debris = under.isAir() ? Blocks.STONE.defaultBlockState() : under;
		ParticleOptions chunk = new BlockParticleOption(ParticleTypes.BLOCK, debris);
		DustParticleOptions orange = new DustParticleOptions(0xFFAA00, 1.6f);

		sound(l, p, SoundEvents.ANVIL_LAND, 1.4f, 0.6f);
		sound(l, p, SoundEvents.LIGHTNING_BOLT_IMPACT, 1.0f, 1.3f);
		l.sendParticles(ParticleTypes.EXPLOSION, cx, cy + 0.3, cz, 4, 1.5, 0.2, 1.5, 0);
		l.sendParticles(chunk, cx, cy + 0.3, cz, 80, 1.5, 0.3, 1.5, 0.25);

		for (LivingEntity e : near(l, p, new AABB(cx - 7, cy - 2, cz - 7, cx + 7, cy + 3, cz + 7))) {
			if (e.distanceToSqr(cx, cy, cz) <= 49) {
				strike(l, p, e, 14f);
				Vec3 away = e.position().subtract(cx, cy, cz).multiply(1, 0, 1).normalize();
				launch(e, away.scale(0.6).add(0, 0.9, 0));
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 2));
			}
		}
		for (int r = 1; r <= 7; r++) {
			final int radius = r;
			later(r - 1, () -> {
				ring(l, cx, cy + 0.15, cz, radius, radius * 10, 0, chunk);
				ring(l, cx, cy + 0.2, cz, radius, radius * 8, 0.2, orange);
				ring(l, cx, cy + 0.4, cz, radius, radius * 6, 0.1, ParticleTypes.CRIT);
			});
		}
	}

	/** 4. Ranged force wave that flies up to 14 blocks and detonates on the first target. */
	private static boolean galeFist(ServerLevel l, ServerPlayer p) {
		Vec3 dir = p.getLookAngle().normalize();
		Vec3 start = p.getEyePosition().add(dir.scale(0.8)).subtract(0, 0.2, 0);
		sound(l, p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.2f, 0.5f);
		sound(l, p, SoundEvents.TRIDENT_THROW.value(), 1.0f, 0.7f);
		l.sendParticles(ParticleTypes.SONIC_BOOM, start.x, start.y, start.z, 1, 0, 0, 0, 0);
		galeStep(l, p, start, dir, 0);
		return true;
	}

	private static void galeStep(ServerLevel l, ServerPlayer p, Vec3 pos, Vec3 dir, int n) {
		DustParticleOptions cyan = new DustParticleOptions(0x55FFFF, 1.5f);
		Vec3 cur = pos;
		for (int i = 0; i < 2; i++) {
			cur = cur.add(dir);
			l.sendParticles(cyan, cur.x, cur.y, cur.z, 6, 0.25, 0.25, 0.25, 0);
			l.sendParticles(ParticleTypes.CLOUD, cur.x, cur.y, cur.z, 2, 0.15, 0.15, 0.15, 0.01);
			l.sendParticles(ParticleTypes.END_ROD, cur.x, cur.y, cur.z, 1, 0.1, 0.1, 0.1, 0.02);

			List<LivingEntity> hits = near(l, p, new AABB(cur, cur).inflate(1.0));
			if (!hits.isEmpty()) {
				for (LivingEntity e : near(l, p, new AABB(cur, cur).inflate(2.2))) {
					strike(l, p, e, 11f);
					launch(e, dir.scale(1.5).add(0, 0.4, 0));
				}
				l.sendParticles(ParticleTypes.EXPLOSION, cur.x, cur.y, cur.z, 2, 0.5, 0.5, 0.5, 0);
				l.sendParticles(ParticleTypes.SWEEP_ATTACK, cur.x, cur.y, cur.z, 3, 0.8, 0.5, 0.8, 0);
				l.sendParticles(cyan, cur.x, cur.y, cur.z, 40, 1.0, 1.0, 1.0, 0.1);
				l.playSound(null, cur.x, cur.y, cur.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 1.0f, 1.6f);
				return;
			}
			BlockPos bp = BlockPos.containing(cur);
			if (!l.getBlockState(bp).getCollisionShape(l, bp).isEmpty()) {
				l.sendParticles(ParticleTypes.POOF, cur.x, cur.y, cur.z, 12, 0.3, 0.3, 0.3, 0.05);
				return;
			}
		}
		if (n < 7) {
			final Vec3 next = cur;
			later(1, () -> galeStep(l, p, next, dir, n + 1));
		}
	}

	/** 5. Guard: shove nearby enemies away, gain resistance + absorption, pulsing purple barrier. */
	private static boolean reboundGuard(ServerLevel l, ServerPlayer p) {
		p.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 70, 2));
		p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 120, 1));
		sound(l, p, SoundEvents.SHIELD_BLOCK, 1.2f, 0.8f);
		sound(l, p, SoundEvents.BEACON_POWER_SELECT, 1.0f, 1.3f);

		for (LivingEntity e : near(l, p, p.getBoundingBox().inflate(4))) {
			strike(l, p, e, 3f);
			Vec3 away = e.position().subtract(p.position()).multiply(1, 0, 1).normalize();
			launch(e, away.scale(1.1).add(0, 0.35, 0));
		}
		l.sendParticles(ParticleTypes.EXPLOSION, p.getX(), p.getY() + 1, p.getZ(), 1, 0, 0, 0, 0);

		DustParticleOptions purple = new DustParticleOptions(0xAA66FF, 1.3f);
		for (int t = 0; t < 35; t++) {
			final int tt = t;
			later(t * 2, () -> {
				for (double h = 0.2; h <= 1.9; h += 0.85) {
					ring(l, p.getX(), p.getY() + h, p.getZ(), 1.3, 14, tt * 0.4, purple);
				}
				l.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1, p.getZ(), 2, 0.8, 0.8, 0.8, 0.01);
			});
		}
		return true;
	}

	/** 6. Lock onto the nearest enemy ahead and unleash ten rapid hits ending in a launcher. */
	private static boolean spiritBarrage(ServerLevel l, ServerPlayer p) {
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle();
		LivingEntity target = null;
		double best = Double.MAX_VALUE;
		for (LivingEntity e : near(l, p, p.getBoundingBox().inflate(5))) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double dist = to.length();
			if (dist < 0.1) {
				continue;
			}
			if (to.normalize().dot(look) > 0.5 && dist < best) {
				best = dist;
				target = e;
			}
		}
		if (target == null) {
			msg(p, "No target in front of you", 0xFFAA00);
			return false;
		}
		final LivingEntity tgt = target;
		final Vec3 flat = new Vec3(look.x, 0, look.z).normalize();
		DustParticleOptions gold = new DustParticleOptions(0xFFE055, 1.2f);
		sound(l, p, SoundEvents.PLAYER_ATTACK_STRONG, 1.0f, 0.6f);

		for (int i = 0; i < 10; i++) {
			final int hit = i;
			final boolean last = i == 9;
			later(i * 2, () -> {
				if (!tgt.isAlive() || p.isRemoved()) {
					return;
				}
				Vec3 c = tgt.getBoundingBox().getCenter();
				tgt.invulnerableTime = 0; // allow rapid hits
				strike(l, p, tgt, last ? 8f : 2.5f);
				if (last) {
					launch(tgt, flat.scale(1.8).add(0, 0.6, 0));
					l.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 2, 0.3, 0.3, 0.3, 0);
					l.sendParticles(ParticleTypes.SONIC_BOOM, c.x, c.y, c.z, 1, 0, 0, 0, 0);
					l.sendParticles(gold, c.x, c.y, c.z, 50, 0.8, 0.8, 0.8, 0.15);
					l.playSound(null, c.x, c.y, c.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 1.0f, 1.4f);
				} else {
					launch(tgt, new Vec3(0, 0.02, 0));
					l.sendParticles(ParticleTypes.SWEEP_ATTACK, c.x, c.y + 0.2, c.z, 1, 0.4, 0.3, 0.4, 0);
					l.sendParticles(ParticleTypes.CRIT, c.x, c.y, c.z, 10, 0.4, 0.4, 0.4, 0.3);
					l.sendParticles(gold, c.x, c.y, c.z, 8, 0.5, 0.5, 0.5, 0);
					l.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.9f, 0.8f + hit * 0.06f);
				}
			});
		}
		return true;
	}

	// --------------------------------------------------------------- helpers

	private static List<LivingEntity> near(ServerLevel l, ServerPlayer p, AABB box) {
		return l.getEntitiesOfClass(LivingEntity.class, box, e -> e != p && e.isAlive() && !e.isSpectator());
	}

	private static void strike(ServerLevel l, ServerPlayer p, LivingEntity target, float damage) {
		target.hurtServer(l, l.damageSources().playerAttack(p), damage);
	}

	private static void launch(LivingEntity e, Vec3 velocity) {
		e.setDeltaMovement(velocity);
		e.hurtMarked = true;
	}

	private static void ring(ServerLevel l, double cx, double cy, double cz, double radius, int points,
			double phase, ParticleOptions particle) {
		for (int i = 0; i < points; i++) {
			double a = phase + (Math.PI * 2 * i) / points;
			l.sendParticles(particle, cx + Math.cos(a) * radius, cy, cz + Math.sin(a) * radius, 1, 0, 0, 0, 0);
		}
	}

	private static void sound(ServerLevel l, net.minecraft.world.entity.Entity at, SoundEvent s, float vol, float pitch) {
		l.playSound(null, at.getX(), at.getY(), at.getZ(), s, SoundSource.PLAYERS, vol, pitch);
	}

	private static void msg(ServerPlayer p, String text, int color) {
		p.displayClientMessage(Component.literal(text).withColor(color), true);
	}
}
