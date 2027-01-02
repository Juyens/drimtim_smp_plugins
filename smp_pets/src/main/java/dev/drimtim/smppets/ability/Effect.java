package dev.drimtim.smppets.ability;

import org.bukkit.entity.LivingEntity;

/** Something an ability does to each of its targets. */
@FunctionalInterface
public interface Effect {

    void apply(EffectContext context, LivingEntity target);

    /** Undoes what a passive ability left on, when the pet goes away. */
    default void revert(EffectContext context, LivingEntity target) {
    }
}
