package dev.drimtim.smppets.ability;

import dev.drimtim.smppets.config.ConfigException;
import dev.drimtim.smppets.config.Messages;
import dev.drimtim.smppets.config.Yaml;
import dev.drimtim.smppets.item.ItemSpec;
import io.papermc.paper.registry.RegistryKey;
import java.time.Duration;
import java.util.Map;
import java.util.TreeMap;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/** Every effect abilities can use. To add one, write its factory and put it in the table. */
final class Effects {

    /** Marks effects that only make sense while the hit is being resolved. */
    interface ChangesDamage extends Effect {
    }

    @FunctionalInterface
    private interface Factory {
        Effect create(EffectConfig config) throws ConfigException;
    }

    /**
     * Passive potions are renewed before they run out instead of lasting forever, so none
     * is left behind if the server crashes. Night vision flickers under ten seconds.
     */
    private static final int PASSIVE_POTION_TICKS = 400;

    private static final double MAX_SPEED = 4;

    private static final Map<String, Factory> FACTORIES = new TreeMap<>(Map.ofEntries(
            Map.entry("potion", Effects::potion),
            Map.entry("cure", Effects::cure),
            Map.entry("attribute", Effects::attribute),
            Map.entry("heal", Effects::heal),
            Map.entry("damage", Effects::damage),
            Map.entry("change-damage", Effects::changeDamage),
            Map.entry("cancel-damage", Effects::cancelDamage),
            Map.entry("burn", Effects::burn),
            Map.entry("extinguish", config -> (context, target) -> target.setFireTicks(0)),
            Map.entry("freeze", Effects::freeze),
            Map.entry("lightning", Effects::lightning),
            Map.entry("explode", Effects::explode),
            Map.entry("push", config -> knockback(config, 1)),
            Map.entry("pull", config -> knockback(config, -1)),
            Map.entry("launch", Effects::launch),
            Map.entry("teleport-behind", config -> (context, target) -> teleportBehind(context, target)),
            Map.entry("invulnerable", Effects::invulnerable),
            Map.entry("feed", Effects::feed),
            Map.entry("air", Effects::air),
            Map.entry("experience", Effects::experience),
            Map.entry("repair", Effects::repair),
            Map.entry("give-item", Effects::giveItem),
            Map.entry("particle", Effects::particle),
            Map.entry("sound", Effects::sound),
            Map.entry("message", Effects::message),
            Map.entry("action-bar", Effects::actionBar),
            Map.entry("title", Effects::title),
            Map.entry("command", Effects::command),
            Map.entry("animation", Effects::animation)));

    private Effects() {
    }

    static Effect create(String type, EffectConfig config) throws ConfigException {
        Factory factory = FACTORIES.get(type);
        if (factory == null) {
            throw new ConfigException(config.path("type") + ": there is no effect \"" + type + "\", use one of "
                    + FACTORIES.keySet() + " or wait");
        }
        if (config.isPassive() && !type.equals("potion") && !type.equals("attribute")) {
            throw new ConfigException(config.path("type") + ": passive abilities can only use potion and attribute");
        }
        return factory.create(config);
    }

    private static Effect potion(EffectConfig config) throws ConfigException {
        PotionEffectType type = config.registered("effect", RegistryKey.MOB_EFFECT);
        Expression amplifier = config.formula("amplifier", 0);
        Expression duration = config.isPassive()
                ? Expression.constant(PASSIVE_POTION_TICKS)
                : config.formula("ticks");
        boolean particles = config.flag("particles", !config.isPassive());
        return new Effect() {
            @Override
            public void apply(EffectContext context, LivingEntity target) {
                int ticks = ticks(context, duration);
                if (ticks > 0) {
                    int strength = (int) Math.clamp(context.evaluate(amplifier), 0, 255);
                    target.addPotionEffect(new PotionEffect(type, ticks, strength, context.passive(), particles));
                }
            }

            @Override
            public void revert(EffectContext context, LivingEntity target) {
                // Anything longer came from somewhere else, such as a beacon or a potion.
                PotionEffect current = target.getPotionEffect(type);
                if (current != null && current.isAmbient() && !current.isInfinite()
                        && current.getDuration() <= PASSIVE_POTION_TICKS) {
                    target.removePotionEffect(type);
                }
            }
        };
    }

    private static Effect cure(EffectConfig config) throws ConfigException {
        PotionEffectType type = config.registered("effect", RegistryKey.MOB_EFFECT);
        return (context, target) -> target.removePotionEffect(type);
    }

    private static Effect attribute(EffectConfig config) throws ConfigException {
        Attribute attribute = config.registered("attribute", RegistryKey.ATTRIBUTE);
        Expression amount = config.formula("amount");
        AttributeModifier.Operation operation =
                config.constant("operation", AttributeModifier.Operation.class, AttributeModifier.Operation.ADD_NUMBER);
        if (!config.isPassive()) {
            throw new ConfigException(config.path("type") + ": attribute only works in passive abilities");
        }
        return new Effect() {
            @Override
            public void apply(EffectContext context, LivingEntity target) {
                AttributeInstance instance = target.getAttribute(attribute);
                if (instance != null) {
                    NamespacedKey key = key(context);
                    instance.removeModifier(key);
                    // Transient modifiers are not saved with the player, so a crash can't make them permanent.
                    instance.addTransientModifier(new AttributeModifier(key, context.evaluate(amount), operation));
                }
            }

            @Override
            public void revert(EffectContext context, LivingEntity target) {
                AttributeInstance instance = target.getAttribute(attribute);
                if (instance != null) {
                    instance.removeModifier(key(context));
                }
            }

            private NamespacedKey key(EffectContext context) {
                return new NamespacedKey("smppets", context.ability() + "/" + attribute.getKey().getKey());
            }
        };
    }

    private static Effect heal(EffectConfig config) throws ConfigException {
        Expression amount = config.formula("amount");
        return (context, target) -> {
            double value = context.evaluate(amount);
            if (value > 0 && !target.isDead()) {
                target.heal(value);
            }
        };
    }

    private static Effect damage(EffectConfig config) throws ConfigException {
        Expression amount = config.formula("amount");
        return (context, target) -> {
            double value = context.evaluate(amount);
            if (value <= 0) {
                return;
            }
            // Credited to the owner, so protections, loot and death messages work as usual.
            if (target.equals(context.owner())) {
                target.damage(value);
            } else {
                target.damage(value, context.owner());
            }
        };
    }

    private static Effect changeDamage(EffectConfig config) throws ConfigException {
        config.requireDamage("change-damage");
        Expression multiply = config.formula("multiply", 1);
        Expression add = config.formula("add", 0);
        return (ChangesDamage) (context, target) -> {
            if (context.damage() != null) {
                double value = context.damage().getDamage() * context.evaluate(multiply) + context.evaluate(add);
                context.damage().setDamage(Math.max(0, value));
            }
        };
    }

    private static Effect cancelDamage(EffectConfig config) throws ConfigException {
        config.requireDamage("cancel-damage");
        return (ChangesDamage) (context, target) -> {
            if (context.damage() != null) {
                context.damage().setCancelled(true);
            }
        };
    }

    private static Effect burn(EffectConfig config) throws ConfigException {
        Expression duration = config.formula("ticks");
        return (context, target) -> target.setFireTicks(Math.max(target.getFireTicks(), ticks(context, duration)));
    }

    private static Effect freeze(EffectConfig config) throws ConfigException {
        Expression duration = config.formula("ticks");
        // Freezing only hurts past the maximum, and then it thaws two ticks at a time.
        return (context, target) -> target.setFreezeTicks(
                Math.max(target.getFreezeTicks(), target.getMaxFreezeTicks() + ticks(context, duration) * 2));
    }

    private static Effect lightning(EffectConfig config) throws ConfigException {
        Expression amount = config.formula("damage", 0);
        return (context, target) -> {
            target.getWorld().strikeLightningEffect(target.getLocation());
            double value = context.evaluate(amount);
            if (value > 0 && !target.equals(context.owner())) {
                target.damage(value, context.owner());
            }
        };
    }

    private static Effect explode(EffectConfig config) throws ConfigException {
        Expression power = config.formula("power", 2);
        // Never breaks blocks or starts fires, builds are not part of the fight.
        return (context, target) -> target.getWorld().createExplosion(
                target.getLocation(), (float) Math.clamp(context.evaluate(power), 0, 6), false, false, context.owner());
    }

    private static Effect knockback(EffectConfig config, int direction) throws ConfigException {
        Expression strength = config.formula("strength", 1);
        return (context, target) -> {
            if (target.equals(context.owner())) {
                return;
            }
            Vector away = target.getLocation().toVector().subtract(context.owner().getLocation().toVector()).setY(0);
            if (away.lengthSquared() < 1.0E-4) {
                return;
            }
            double speed = Math.clamp(context.evaluate(strength), 0, MAX_SPEED);
            target.setVelocity(away.normalize().multiply(speed * direction).setY(0.3));
        };
    }

    private static Effect launch(EffectConfig config) throws ConfigException {
        Expression up = config.formula("up", 0.5);
        Expression forward = config.formula("forward", 0);
        return (context, target) -> {
            Vector ahead = target.getLocation().getDirection().setY(0);
            if (ahead.lengthSquared() > 1.0E-4) {
                ahead.normalize().multiply(Math.clamp(context.evaluate(forward), -MAX_SPEED, MAX_SPEED));
            }
            target.setVelocity(ahead.setY(Math.clamp(context.evaluate(up), -MAX_SPEED, MAX_SPEED)));
        };
    }

    private static void teleportBehind(EffectContext context, LivingEntity target) {
        if (target.equals(context.owner())) {
            return;
        }
        Location behind = target.getLocation();
        behind.setPitch(0);
        behind.subtract(behind.getDirection());
        boolean free = behind.getBlock().isPassable() && behind.clone().add(0, 1, 0).getBlock().isPassable();
        if (free) {
            context.owner().teleport(behind);
        }
    }

    private static Effect invulnerable(EffectConfig config) throws ConfigException {
        Expression duration = config.formula("ticks");
        return (context, target) -> {
            int ticks = ticks(context, duration);
            // Hits are ignored while over half of the maximum is left.
            target.setNoDamageTicks(Math.max(target.getNoDamageTicks(), ticks + target.getMaximumNoDamageTicks() / 2));
        };
    }

    private static Effect feed(EffectConfig config) throws ConfigException {
        Expression food = config.formula("food", 0);
        Expression saturation = config.formula("saturation", 0);
        return forPlayers((context, player) -> {
            int level = Math.clamp(player.getFoodLevel() + Math.round(context.evaluate(food)), 0, 20);
            player.setFoodLevel(level);
            player.setSaturation((float) Math.clamp(player.getSaturation() + context.evaluate(saturation), 0, level));
        });
    }

    private static Effect air(EffectConfig config) throws ConfigException {
        Expression ticks = config.formula("ticks");
        return (context, target) -> target.setRemainingAir(
                Math.clamp((long) target.getRemainingAir() + ticks(context, ticks), 0, target.getMaximumAir()));
    }

    private static Effect experience(EffectConfig config) throws ConfigException {
        Expression amount = config.formula("amount");
        return forPlayers((context, player) -> {
            int points = (int) Math.clamp(context.evaluate(amount), 0, 10_000);
            if (points > 0) {
                player.giveExp(points);
            }
        });
    }

    private static Effect repair(EffectConfig config) throws ConfigException {
        Expression amount = config.formula("amount");
        EquipmentSlot slot = config.constant("slot", EquipmentSlot.class, EquipmentSlot.HAND);
        return forPlayers((context, player) -> {
            ItemStack item = player.getInventory().getItem(slot);
            if (!item.isEmpty()) {
                int points = (int) Math.clamp(context.evaluate(amount), 0, 10_000);
                item.editMeta(Damageable.class,
                        meta -> meta.setDamage(Math.max(0, meta.getDamage() - points)));
            }
        });
    }

    private static Effect giveItem(EffectConfig config) throws ConfigException {
        String name = config.string("material");
        Material material = Material.matchMaterial(name);
        if (material == null || !material.isItem() || material.isAir()) {
            throw new ConfigException(config.path("material") + ": \"" + name + "\" is not an item");
        }
        Expression amount = config.formula("amount", 1);
        ItemSpec spec = ItemSpec.of(material);
        return forPlayers((context, player) -> {
            int count = (int) Math.clamp(context.evaluate(amount), 0, 64);
            if (count > 0) {
                player.give(ItemStack.of(spec.material(), count));
            }
        });
    }

    private static Effect particle(EffectConfig config) throws ConfigException {
        Particle particle = Yaml.constant(Particle.class, config.string("particle"), config.path("particle"));
        if (particle.getDataType() != Void.class) {
            throw new ConfigException(config.path("particle") + ": that particle needs extra data, use another one");
        }
        Expression count = config.formula("count", 10);
        Expression spread = config.formula("spread", 0.4);
        return (context, target) -> {
            double size = context.evaluate(spread);
            Location center = target.getLocation().add(0, target.getHeight() / 2, 0);
            target.getWorld().spawnParticle(
                    particle, center, (int) Math.clamp(context.evaluate(count), 0, 200), size, size, size, 0);
        };
    }

    private static Effect sound(EffectConfig config) throws ConfigException {
        Key key = Yaml.key(config.string("sound"), config.path("sound"));
        Expression volume = config.formula("volume", 1);
        Expression pitch = config.formula("pitch", 1);
        return (context, target) -> target.getWorld().playSound(
                Sound.sound(key, Sound.Source.NEUTRAL,
                        (float) Math.clamp(context.evaluate(volume), 0, 4),
                        (float) Math.clamp(context.evaluate(pitch), 0.5, 2)),
                target.getX(), target.getY(), target.getZ());
    }

    private static Effect message(EffectConfig config) throws ConfigException {
        String text = config.string("text");
        return forPlayers((context, player) -> player.sendMessage(Messages.format(text)));
    }

    private static Effect actionBar(EffectConfig config) throws ConfigException {
        String text = config.string("text");
        return forPlayers((context, player) -> player.sendActionBar(Messages.format(text)));
    }

    private static Effect title(EffectConfig config) throws ConfigException {
        String title = config.string("title", "");
        String subtitle = config.string("subtitle", "");
        Title.Times times = Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(1500), Duration.ofMillis(250));
        return forPlayers((context, player) -> player.showTitle(
                Title.title(Messages.format(title), Messages.format(subtitle), times)));
    }

    private static Effect command(EffectConfig config) throws ConfigException {
        String command = config.string("command");
        // Player names can't contain spaces or symbols, so they can't add arguments of their own.
        return forPlayers((context, player) -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command
                .replace("{owner}", context.owner().getName())
                .replace("{target}", player.getName())
                .replace("{level}", Integer.toString(context.level()))));
    }

    private static Effect animation(EffectConfig config) throws ConfigException {
        String name = config.string("animation");
        return (context, target) -> context.pet().animate(name);
    }

    @FunctionalInterface
    private interface PlayerEffect {
        void apply(EffectContext context, Player player);
    }

    private static Effect forPlayers(PlayerEffect effect) {
        return (context, target) -> {
            if (target instanceof Player player) {
                effect.apply(context, player);
            }
        };
    }

    private static int ticks(EffectContext context, Expression duration) {
        return (int) Math.clamp(context.evaluate(duration), 0, 20 * 60 * 60);
    }
}
