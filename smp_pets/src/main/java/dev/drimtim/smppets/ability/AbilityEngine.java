package dev.drimtim.smppets.ability;

import dev.drimtim.smppets.pet.ActivePet;
import dev.drimtim.smppets.pet.ActivePets;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/** Runs the abilities of the pets that are out. */
public final class AbilityEngine {

    private final Plugin plugin;
    private final ActivePets pets;
    private final EffectTools tools;
    private final Cooldowns cooldowns = new Cooldowns(Clock.systemUTC());

    /** Damage dealt by an ability must not set off more abilities, or two pets could loop forever. */
    private boolean running;

    public AbilityEngine(Plugin plugin, ActivePets pets, EffectTools tools) {
        this.plugin = plugin;
        this.pets = pets;
        this.tools = tools;
    }

    public void fire(Trigger trigger, Player owner) {
        fire(trigger, owner, null, null);
    }

    public void fire(
            Trigger trigger, Player owner, @Nullable LivingEntity other, @Nullable Event event) {
        ActivePet pet = pets.of(owner);
        if (pet == null || running || tools.isQuiet() || tools.areDisabled(owner)
                || trigger == Trigger.MINE && tools.isBreaking()) {
            return;
        }
        for (Ability ability : pet.type().abilities()) {
            if (ability.triggers().contains(trigger) && isAllowed(ability, pet) && matchesCommand(ability, event)) {
                attempt(ability, context(ability, pet, other, event));
            }
        }
    }

    private static boolean matchesCommand(Ability ability, @Nullable Event event) {
        return !(event instanceof PlayerCommandPreprocessEvent command)
                || command.getMessage().substring(1).equalsIgnoreCase(ability.command());
    }

    private void attempt(Ability ability, EffectContext context) {
        String cooldown = context.owner().getUniqueId() + "/" + context.ability();
        if (!cooldowns.isReady(cooldown)
                || !ability.condition().test(context::variable)
                || ThreadLocalRandom.current().nextDouble(100) >= context.evaluate(ability.chance())) {
            return;
        }
        cooldowns.start(cooldown, context.evaluate(ability.cooldown()));
        if (context.event() instanceof PlayerCommandPreprocessEvent command) {
            // It is not a real command, so the server would say that it does not exist.
            command.setCancelled(true);
        }
        for (Ability.Step step : ability.steps()) {
            if (step.delayTicks() == 0) {
                run(ability, step, context);
            } else {
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> runLater(ability, step, context),
                        step.delayTicks());
            }
        }
    }

    private void runLater(Ability ability, Ability.Step step, EffectContext context) {
        LivingEntity other = context.other();
        boolean gone = other != null && !other.isValid();
        if (context.owner().isOnline() && pets.of(context.owner()) == context.pet()
                && !(gone && step.target() == Target.OTHER)) {
            run(ability, step, context);
        }
    }

    private void run(Ability ability, Ability.Step step, EffectContext context) {
        boolean nested = running;
        running = true;
        try {
            List<LivingEntity> targets = step.target().find(context, context.evaluate(step.radius()));
            for (LivingEntity target : targets) {
                step.effect().apply(context, target);
            }
        } catch (RuntimeException e) {
            plugin.getSLF4JLogger().error("The ability {} failed", context.ability(), e);
        } finally {
            running = nested;
        }
    }

    /** Turns on the passive abilities that apply right now and turns off the rest. */
    public void refreshPassives(ActivePet pet) {
        for (Ability ability : pet.type().abilities()) {
            if (!ability.triggers().contains(Trigger.PASSIVE)) {
                continue;
            }
            EffectContext context = context(ability, pet, null, null);
            if (isAllowed(ability, pet) && ability.condition().test(context::variable)) {
                ability.steps().forEach(step -> step.effect().apply(context, pet.owner()));
                pet.passives().add(ability.id());
            } else {
                stopPassive(ability, pet, context);
            }
        }
    }

    public void stopPassives(ActivePet pet) {
        for (Ability ability : pet.type().abilities()) {
            stopPassive(ability, pet, context(ability, pet, null, null));
        }
    }

    private static void stopPassive(Ability ability, ActivePet pet, EffectContext context) {
        if (pet.passives().remove(ability.id())) {
            ability.steps().forEach(step -> step.effect().revert(context, pet.owner()));
        }
    }

    private static boolean isAllowed(Ability ability, ActivePet pet) {
        return pet.data().level() >= ability.minLevel()
                && !ability.disabledWorlds().contains(pet.owner().getWorld().getName());
    }

    private static EffectContext context(
            Ability ability, ActivePet pet, @Nullable LivingEntity other, @Nullable Event event) {
        return new EffectContext(
                pet.owner(),
                pet,
                pet.type().id() + "/" + ability.id(),
                pet.data().level(),
                ability.triggers().contains(Trigger.PASSIVE),
                other,
                event);
    }
}
