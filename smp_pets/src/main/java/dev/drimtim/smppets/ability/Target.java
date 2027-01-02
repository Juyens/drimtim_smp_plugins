package dev.drimtim.smppets.ability;

import java.util.List;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/** Who an effect is applied to. */
public enum Target {
    OWNER,
    /** Whoever the owner is fighting. */
    OTHER,
    /** Every mob around the owner. */
    NEARBY_MOBS,
    /** Every other player around the owner. */
    NEARBY_PLAYERS;

    List<LivingEntity> find(EffectContext context, double radius) {
        Player owner = context.owner();
        return switch (this) {
            case OWNER -> List.of(owner);
            case OTHER -> context.other() == null ? List.of() : List.of(context.other());
            case NEARBY_MOBS -> List.copyOf(owner.getWorld().getNearbyLivingEntities(
                    owner.getLocation(), radius,
                    entity -> !(entity instanceof Player) && !(entity instanceof ArmorStand)
                            && !entity.isInvulnerable()));
            case NEARBY_PLAYERS -> List.copyOf(owner.getWorld().getNearbyPlayers(
                    owner.getLocation(), radius, player -> !player.equals(owner) && owner.canSee(player)));
        };
    }
}
