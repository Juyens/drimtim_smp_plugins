package dev.drimtim.smppets.ability;

import static dev.drimtim.smppets.ability.EffectFactory.forPlayers;
import static dev.drimtim.smppets.ability.EffectFactory.ticks;

import dev.drimtim.smppets.config.ConfigException;
import dev.drimtim.smppets.config.Messages;
import dev.drimtim.smppets.config.Yaml;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.EntityEffect;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Firework;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.MenuType;
import org.bukkit.util.Vector;
import org.jspecify.annotations.Nullable;

/** Effects on the owner and what surrounds them. */
final class PlayerEffects {

    private PlayerEffects() {
    }

    static Map<String, EffectFactory> all(EffectTools tools) {
        return Map.ofEntries(
                Map.entry("cancel", PlayerEffects::cancel),
                Map.entry("broadcast", PlayerEffects::broadcast),
                Map.entry("player-command", PlayerEffects::playerCommand),
                Map.entry("open-crafting-table", config -> forPlayers((context, player) ->
                        MenuType.CRAFTING.builder().checkReachable(false).build(player).open())),
                Map.entry("open-ender-chest", config -> forPlayers((context, player) ->
                        player.openInventory(player.getEnderChest()))),
                Map.entry("fly", config -> fly(config, tools)),
                Map.entry("permission", config -> permission(config, tools)),
                Map.entry("blink", PlayerEffects::blink),
                Map.entry("firework", config -> firework(config, tools)),
                Map.entry("particle-line", PlayerEffects::particleLine),
                Map.entry("entity-effect", PlayerEffects::entityEffect),
                Map.entry("temporary-blocks", config -> temporaryBlocks(config, tools)),
                Map.entry("catch-time", PlayerEffects::catchTime),
                Map.entry("auto-reel", config -> {
                    config.requireTrigger("auto-reel", Trigger.FISH_BITE);
                    return (context, target) -> {
                        if (context.event() instanceof PlayerFishEvent event && event.getHand() != null) {
                            tools.nextTick(() -> {
                                if (event.getHook().isValid()) {
                                    event.getHook().retrieve(event.getHand());
                                }
                            });
                        }
                    };
                }));
    }

    /** Stops whatever set the ability off. */
    private static Effect cancel(EffectConfig config) throws ConfigException {
        config.requireCancellable("cancel");
        return (context, target) -> {
            if (context.event() instanceof Cancellable event) {
                event.setCancelled(true);
            }
        };
    }

    private static Effect broadcast(EffectConfig config) throws ConfigException {
        String text = config.string("text");
        String permission = config.optional("permission");
        return (context, target) -> {
            var message = Messages.format(text, Messages.text("owner", context.owner().getName()),
                    Messages.component("other", context.other() == null
                            ? Component.empty()
                            : context.other().name()));
            if (permission == null) {
                Bukkit.broadcast(message);
            } else {
                Bukkit.broadcast(message, permission);
            }
        };
    }

    private static Effect playerCommand(EffectConfig config) throws ConfigException {
        String command = config.string("command");
        return forPlayers((context, player) -> player.performCommand(command.replace("{owner}", player.getName())));
    }

    private static Effect fly(EffectConfig config, EffectTools tools) throws ConfigException {
        config.requirePassive("fly");
        return new Effect() {
            @Override
            public void apply(EffectContext context, LivingEntity target) {
                tools.allowFlight((Player) target);
            }

            @Override
            public void revert(EffectContext context, LivingEntity target) {
                tools.stopFlight((Player) target);
            }
        };
    }

    private static Effect permission(EffectConfig config, EffectTools tools) throws ConfigException {
        config.requirePassive("permission");
        String permission = config.string("permission");
        return new Effect() {
            @Override
            public void apply(EffectContext context, LivingEntity target) {
                tools.givePermission((Player) target, permission);
            }

            @Override
            public void revert(EffectContext context, LivingEntity target) {
                tools.takePermission((Player) target, permission);
            }
        };
    }

    /** Moves forward without going through walls. */
    private static Effect blink(EffectConfig config) throws ConfigException {
        Expression distance = config.formula("distance", 5);
        return forPlayers((context, player) -> {
            Vector step = player.getLocation().getDirection().setY(0);
            if (step.lengthSquared() < 1.0E-4) {
                return;
            }
            step.normalize().multiply(0.5);
            Location spot = player.getLocation();
            for (double moved = 0; moved < Math.min(context.evaluate(distance), 20); moved += 0.5) {
                Location next = spot.clone().add(step);
                if (!next.getBlock().isPassable() || !next.clone().add(0, 1, 0).getBlock().isPassable()) {
                    break;
                }
                spot = next;
            }
            player.teleport(spot);
        });
    }

    private static Effect firework(EffectConfig config, EffectTools tools) throws ConfigException {
        String name = config.string("color", "#ff5555");
        if (!name.matches("#[0-9a-fA-F]{6}")) {
            throw new ConfigException(config.path("color") + " must look like #ff5555");
        }
        Color color = Color.fromRGB(Integer.parseInt(name.substring(1), 16));
        return (context, target) -> {
            Firework firework = target.getWorld().spawn(target.getLocation(), Firework.class, created -> {
                var meta = created.getFireworkMeta();
                meta.addEffect(FireworkEffect.builder().withColor(color).trail(true).build());
                created.setFireworkMeta(meta);
                created.setPersistent(false);
                tools.markHarmless(created);
            });
            firework.setShooter(context.owner());
        };
    }

    private static Effect particleLine(EffectConfig config) throws ConfigException {
        Particle particle = Yaml.constant(Particle.class, config.string("particle"), config.path("particle"));
        if (particle.getDataType() != Void.class) {
            throw new ConfigException(config.path("particle") + ": that particle needs extra data, use another one");
        }
        return (context, target) -> {
            Location from = context.owner().getEyeLocation().subtract(0, 0.4, 0);
            Vector line = target.getLocation().add(0, target.getHeight() / 2, 0).toVector().subtract(from.toVector());
            int points = (int) Math.min(line.length() * 3, 100);
            for (int i = 0; i < points; i++) {
                from.getWorld().spawnParticle(
                        particle, from.clone().add(line.clone().multiply((double) i / points)), 1, 0, 0, 0, 0);
            }
        };
    }

    private static Effect entityEffect(EffectConfig config) throws ConfigException {
        EntityEffect effect = Yaml.constant(EntityEffect.class, config.string("effect"), config.path("effect"));
        return (context, target) -> {
            if (effect.isApplicableTo(target)) {
                target.playEffect(effect);
            }
        };
    }

    /** Blocks under the feet that go back to what they were, to walk on water or lava. */
    private static Effect temporaryBlocks(EffectConfig config, EffectTools tools) throws ConfigException {
        Material replaced = block(config, "replace");
        Material block = block(config, "block");
        Expression radius = config.formula("radius", 2);
        Expression duration = config.formula("ticks", 60);
        return forPlayers((context, player) -> tools.placeTemporary(player, replaced, block,
                EffectFactory.amount(context, radius, 4), Math.max(1, ticks(context, duration))));
    }

    private static Material block(EffectConfig config, String key) throws ConfigException {
        Material material = Material.matchMaterial(config.string(key));
        if (material == null || !material.isBlock()) {
            throw new ConfigException(config.path(key) + " is not a block");
        }
        return material;
    }

    private static Effect catchTime(EffectConfig config) throws ConfigException {
        config.requireTrigger("catch-time", Trigger.FISH_CAST);
        Expression percent = config.formula("percent", 50);
        return (context, target) -> {
            @Nullable FishHook hook = context.event() instanceof PlayerFishEvent event ? event.getHook() : null;
            if (hook != null) {
                double factor = Math.clamp(context.evaluate(percent), 1, 100) / 100;
                hook.setWaitTime(Math.max(1, (int) (hook.getMinWaitTime() * factor)),
                        Math.max(2, (int) (hook.getMaxWaitTime() * factor)));
            }
        };
    }
}
