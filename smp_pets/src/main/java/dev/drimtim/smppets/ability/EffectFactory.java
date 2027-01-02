package dev.drimtim.smppets.ability;

import dev.drimtim.smppets.config.ConfigException;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Builds an effect from its entry in a pet's file. */
@FunctionalInterface
interface EffectFactory {

    Effect create(EffectConfig config) throws ConfigException;

    @FunctionalInterface
    interface PlayerEffect {
        void apply(EffectContext context, Player player);
    }

    /** An effect that does nothing to mobs. */
    static Effect forPlayers(PlayerEffect effect) {
        return (context, target) -> {
            if (target instanceof Player player) {
                effect.apply(context, player);
            }
        };
    }

    /** At most an hour. */
    static int ticks(EffectContext context, Expression duration) {
        return (int) Math.clamp(context.evaluate(duration), 0, 20 * 60 * 60);
    }

    static int amount(EffectContext context, Expression amount, int max) {
        return (int) Math.clamp(context.evaluate(amount), 0, max);
    }

    static Material item(EffectConfig config) throws ConfigException {
        String name = config.string("material");
        Material material = Material.matchMaterial(name);
        if (material == null || !material.isItem() || material.isAir()) {
            throw new ConfigException(config.path("material") + ": \"" + name + "\" is not an item");
        }
        return material;
    }
}
