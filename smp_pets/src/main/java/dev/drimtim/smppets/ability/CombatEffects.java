package dev.drimtim.smppets.ability;

import static dev.drimtim.smppets.ability.EffectFactory.amount;
import static dev.drimtim.smppets.ability.EffectFactory.forPlayers;
import static dev.drimtim.smppets.ability.EffectFactory.ticks;

import dev.drimtim.smppets.config.ConfigException;
import dev.drimtim.smppets.config.Yaml;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.EntityEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/** Effects for fights. */
final class CombatEffects {

    private static final int BLEED_PERIOD_TICKS = 20;
    private static final int MAX_HELPERS = 5;

    private CombatEffects() {
    }

    static Map<String, EffectFactory> all(EffectTools tools) {
        return Map.ofEntries(
                Map.entry("bleed", config -> bleed(config, tools)),
                Map.entry("steal-health", CombatEffects::stealHealth),
                Map.entry("steal-experience", CombatEffects::stealExperience),
                Map.entry("ignore-armor", CombatEffects::ignoreArmor),
                Map.entry("no-knockback", config -> (context, target) -> tools.holdStill(target)),
                Map.entry("totem", CombatEffects::totem),
                Map.entry("kill", config -> (context, target) -> kill(context, target)),
                Map.entry("disarm", config -> forPlayers((context, player) -> tools.disarm(player))),
                Map.entry("remove-armor", config -> forPlayers((context, player) -> tools.removeArmor(player))),
                Map.entry("shuffle-hotbar", config -> forPlayers((context, player) -> {
                    List<ItemStack> hotbar = tools.hotbar(player);
                    Collections.shuffle(hotbar);
                    tools.setHotbar(player, hotbar);
                })),
                Map.entry("blind-with-pumpkin", config -> pumpkin(config, tools)),
                Map.entry("disable-abilities", config -> disable(config, tools)),
                Map.entry("projectile", config -> projectile(config, tools)),
                Map.entry("arrow-rain", config -> arrowRain(config, tools)),
                Map.entry("tnt", config -> tnt(config, tools)),
                Map.entry("spawn-helpers", config -> helpers(config, tools)));
    }

    private static Effect bleed(EffectConfig config, EffectTools tools) throws ConfigException {
        Expression duration = config.formula("ticks");
        Expression damage = config.formula("amount", 1);
        return (context, target) -> {
            double amount = context.evaluate(damage);
            if (amount <= 0 || target.equals(context.owner())) {
                return;
            }
            tools.repeat(BLEED_PERIOD_TICKS, ticks(context, duration), () -> {
                if (!target.isValid() || target.isDead()) {
                    return false;
                }
                tools.quietly(() -> target.damage(amount, context.owner()));
                target.getWorld().spawnParticle(Particle.BLOCK, target.getLocation().add(0, target.getHeight() / 2, 0),
                        12, 0.2, 0.3, 0.2, 0, Material.REDSTONE_BLOCK.createBlockData());
                return true;
            });
        };
    }

    private static Effect stealHealth(EffectConfig config) throws ConfigException {
        Expression amount = config.formula("amount");
        return (context, target) -> {
            double value = Math.min(context.evaluate(amount), target.getHealth());
            if (value > 0 && !target.equals(context.owner())) {
                target.damage(value, context.owner());
                if (!context.owner().isDead()) {
                    context.owner().heal(value);
                }
            }
        };
    }

    private static Effect stealExperience(EffectConfig config) throws ConfigException {
        Expression amount = config.formula("amount");
        return forPlayers((context, player) -> {
            int value = Math.min(amount(context, amount, 10_000), player.calculateTotalExperiencePoints());
            if (value > 0 && !player.equals(context.owner())) {
                player.setExperienceLevelAndProgress(player.calculateTotalExperiencePoints() - value);
                context.owner().giveExp(value);
            }
        });
    }

    /** Raises the hit by what the armor takes away from it. */
    private static Effect ignoreArmor(EffectConfig config) throws ConfigException {
        config.requireDamage("ignore-armor");
        Expression percent = config.formula("percent", 100);
        return (context, target) -> {
            if (context.damage() == null || context.damage().getFinalDamage() <= 0) {
                return;
            }
            double raw = context.damage().getDamage();
            double lost = raw - context.damage().getFinalDamage();
            double ignored = Math.clamp(context.evaluate(percent), 0, 100) / 100;
            if (lost > 0) {
                context.damage().setDamage(raw * (raw - lost * (1 - ignored)) / (raw - lost));
            }
        };
    }

    /** Survives the hit as if holding a totem. */
    private static Effect totem(EffectConfig config) throws ConfigException {
        config.requireDamage("totem");
        Expression health = config.formula("health", 1);
        return (context, target) -> {
            if (context.damage() == null) {
                return;
            }
            context.damage().setCancelled(true);
            AttributeInstance max = target.getAttribute(Attribute.MAX_HEALTH);
            target.setHealth(Math.clamp(context.evaluate(health), 0.5, max == null ? 20 : max.getValue()));
            target.setFireTicks(0);
            target.playEffect(EntityEffect.PROTECTED_FROM_DEATH);
        };
    }

    private static void kill(EffectContext context, LivingEntity target) {
        if (!target.equals(context.owner())) {
            target.damage(target.getHealth() * 1000, context.owner());
        }
    }

    private static Effect pumpkin(EffectConfig config, EffectTools tools) throws ConfigException {
        Expression duration = config.formula("ticks");
        return forPlayers((context, player) -> tools.showPumpkin(player, ticks(context, duration)));
    }

    private static Effect disable(EffectConfig config, EffectTools tools) throws ConfigException {
        Expression duration = config.formula("ticks");
        return forPlayers((context, player) -> tools.disableAbilities(player, ticks(context, duration)));
    }

    private static Effect projectile(EffectConfig config, EffectTools tools) throws ConfigException {
        EntityType type = Yaml.constant(EntityType.class, config.string("projectile"), config.path("projectile"));
        Class<? extends Entity> entity = type.getEntityClass();
        if (entity == null || !Projectile.class.isAssignableFrom(entity) || type == EntityType.FISHING_BOBBER) {
            throw new ConfigException(config.path("projectile") + ": " + type + " is not a projectile");
        }
        Class<? extends Projectile> projectile = entity.asSubclass(Projectile.class);
        Expression speed = config.formula("speed", 1.5);
        return (context, target) -> {
            Vector direction = context.owner().getEyeLocation().getDirection();
            if (!target.equals(context.owner())) {
                direction = target.getEyeLocation().toVector()
                        .subtract(context.owner().getEyeLocation().toVector());
            }
            if (direction.lengthSquared() > 1.0E-4) {
                tools.markHarmless(context.owner().launchProjectile(
                        projectile, direction.normalize().multiply(Math.clamp(context.evaluate(speed), 0.1, 4))));
            }
        };
    }

    private static Effect arrowRain(EffectConfig config, EffectTools tools) throws ConfigException {
        Expression amount = config.formula("amount", 8);
        Expression damage = config.formula("damage", 2);
        return (context, target) -> {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            for (int i = amount(context, amount, 40); i > 0; i--) {
                Location from = target.getLocation().add(random.nextDouble(-2, 2), 8, random.nextDouble(-2, 2));
                if (!from.getBlock().isPassable()) {
                    return;
                }
                Arrow arrow = target.getWorld().spawnArrow(from, new Vector(0, -1, 0), 1.2F, 2);
                arrow.setShooter(context.owner());
                arrow.setDamage(Math.max(0, context.evaluate(damage)));
                arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                arrow.setPersistent(false);
                tools.removeLater(arrow, 100);
            }
        };
    }

    private static Effect tnt(EffectConfig config, EffectTools tools) throws ConfigException {
        Expression fuse = config.formula("ticks", 40);
        Expression power = config.formula("power", 3);
        return (context, target) -> target.getWorld().spawn(target.getLocation(), TNTPrimed.class, tnt -> {
            tnt.setFuseTicks(Math.max(1, ticks(context, fuse)));
            tnt.setYield((float) Math.clamp(context.evaluate(power), 0, 6));
            tnt.setIsIncendiary(false);
            tnt.setSource(context.owner());
            tnt.setPersistent(false);
            tools.markHarmless(tnt);
        });
    }

    /** Mobs that fight for the owner for a while. They drop nothing. */
    private static Effect helpers(EffectConfig config, EffectTools tools) throws ConfigException {
        EntityType type = Yaml.constant(EntityType.class, config.string("entity"), config.path("entity"));
        Class<? extends Entity> entity = type.getEntityClass();
        if (entity == null || !Mob.class.isAssignableFrom(entity) || type == EntityType.ENDER_DRAGON
                || type == EntityType.WITHER) {
            throw new ConfigException(config.path("entity") + ": " + type + " can't be a helper");
        }
        Class<? extends Mob> mob = entity.asSubclass(Mob.class);
        Expression amount = config.formula("amount", 1);
        Expression duration = config.formula("ticks", 200);
        return (context, target) -> {
            LivingEntity enemy = context.other();
            for (int i = amount(context, amount, MAX_HELPERS); i > 0; i--) {
                Mob helper = context.owner().getWorld().spawn(
                        context.owner().getLocation(), mob, CreatureSpawnEvent.SpawnReason.CUSTOM, false, created -> {
                            created.setPersistent(false);
                            tools.markHelper(created, context.owner());
                        });
                if (enemy != null) {
                    helper.setTarget(enemy);
                }
                tools.removeLater(helper, Math.max(1, ticks(context, duration)));
            }
        };
    }
}
