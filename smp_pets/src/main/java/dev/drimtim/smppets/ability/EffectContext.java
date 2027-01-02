package dev.drimtim.smppets.ability;

import dev.drimtim.smppets.pet.ActivePet;
import java.util.Set;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.entity.EntityDamageEvent;
import org.jspecify.annotations.Nullable;

/**
 * The situation an ability runs in.
 *
 * @param ability unique per pet and ability, to name the attribute changes it makes
 * @param other whoever the owner is fighting, if anyone
 * @param event what set it off, if it came from the game
 */
public record EffectContext(
        Player owner,
        ActivePet pet,
        String ability,
        int level,
        boolean passive,
        @Nullable LivingEntity other,
        @Nullable Event event) {

    /** The hit that set it off, if it was one. */
    public @Nullable EntityDamageEvent damage() {
        return event instanceof EntityDamageEvent hit ? hit : null;
    }

    public static final Set<String> VARIABLES = Set.of(
            "level", "damage", "combo", "health", "max_health", "food", "y", "sneaking", "sprinting", "flying", "gliding",
            "in_water", "burning", "night", "other_health", "other_max_health", "other_distance");

    public double variable(String name) {
        return switch (name) {
            case "level" -> level;
            case "damage" -> event instanceof EntityDamageEvent hit ? hit.getDamage() : 0;
            case "combo" -> pet.combo();
            case "health" -> owner.getHealth();
            case "max_health" -> maxHealth(owner);
            case "food" -> owner.getFoodLevel();
            case "y" -> owner.getY();
            case "sneaking" -> flag(owner.isSneaking());
            case "sprinting" -> flag(owner.isSprinting());
            case "flying" -> flag(owner.isFlying());
            case "gliding" -> flag(owner.isGliding());
            case "in_water" -> flag(owner.isInWater());
            case "burning" -> flag(owner.getFireTicks() > 0);
            case "night" -> flag(!owner.getWorld().isDayTime());
            case "other_health" -> other == null ? 0 : other.getHealth();
            case "other_max_health" -> other == null ? 0 : maxHealth(other);
            case "other_distance" -> other == null || !other.getWorld().equals(owner.getWorld())
                    ? 0
                    : other.getLocation().distance(owner.getLocation());
            default -> throw new IllegalArgumentException("Unknown variable " + name);
        };
    }

    public double evaluate(Expression expression) {
        return expression.evaluate(this::variable);
    }

    private static double flag(boolean value) {
        return value ? 1 : 0;
    }

    private static double maxHealth(LivingEntity entity) {
        AttributeInstance attribute = entity.getAttribute(Attribute.MAX_HEALTH);
        return attribute == null ? 0 : attribute.getValue();
    }
}
