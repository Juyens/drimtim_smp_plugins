package dev.drimtim.smppets.pet;

import dev.drimtim.smppets.ability.AbilityEngine;
import dev.drimtim.smppets.ability.EffectTools;
import dev.drimtim.smppets.ability.Trigger;
import dev.drimtim.smppets.api.PetDespawnEvent;
import dev.drimtim.smppets.api.PetSpawnEvent;
import dev.drimtim.smppets.config.Configuration;
import dev.drimtim.smppets.config.MessageKey;
import dev.drimtim.smppets.config.Messages;
import dev.drimtim.smppets.frame.Frame;
import dev.drimtim.smppets.frame.LetterWidths;
import dev.drimtim.smppets.model.Look;
import dev.drimtim.smppets.model.PetModel;
import dev.drimtim.smppets.model.PetModels;
import dev.drimtim.smppets.storage.OwnedPet;
import dev.drimtim.smppets.storage.OwnerData;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Pig;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/**
 * Keeps the world in step with what each player has chosen.
 *
 * <p>Instead of reacting to everything that can take a pet away (changing worlds, dying,
 * unloaded chunks, a BetterModel reload), it compares what should be there with what is,
 * a few times per second, and fixes the difference.
 */
public final class ActivePets {

    private static final int PERIOD_TICKS = 5;
    private static final int TICKS_PER_SECOND = 20;
    private static final int PASSIVE_TICKS = 100;
    private static final int RETRY_TICKS = 100;

    /** Pixels between the name and the ends of its frame, counting both sides. */
    private static final int FRAME_PADDING = 6;

    /** On average. */
    private static final int AMBIENT_SECONDS = 12;

    private final Plugin plugin;
    private final Configuration configuration;
    private final OwnerCache owners;
    private final PetAccess access;
    private final PetBodies bodies;
    private final PetModels models;
    private final AbilityEngine abilities;
    private final LetterWidths letters = LetterWidths.load();
    private final Map<UUID, ActivePet> pets = new HashMap<>();
    private final Map<UUID, Integer> retryAt = new HashMap<>();
    private final Set<String> reportedModels = new HashSet<>();
    private Consumer<Player> onClick = player -> { };
    private int ticks;

    public ActivePets(
            Plugin plugin, Configuration configuration, OwnerCache owners, PetAccess access, PetBodies bodies,
            PetModels models, EffectTools tools) {
        this.plugin = plugin;
        this.configuration = configuration;
        this.owners = owners;
        this.access = access;
        this.bodies = bodies;
        this.models = models;
        this.abilities = new AbilityEngine(plugin, this, tools);
    }

    public void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> tick(), PERIOD_TICKS, PERIOD_TICKS);
        owners.onChange(data -> {
            Player player = plugin.getServer().getPlayer(data.id());
            if (player != null) {
                retryAt.remove(data.id());
                sync(player);
            }
        });
    }

    /** Whether an entity belongs to the model of any pet. */
    boolean isModel(Entity entity) {
        return pets.values().stream().anyMatch(pet -> pet.isPart(entity));
    }

    /** @param onClick receives each owner who clicks their own pet */
    public void onClick(Consumer<Player> onClick) {
        this.onClick = onClick;
    }

    public AbilityEngine abilities() {
        return abilities;
    }

    public @Nullable ActivePet of(Player player) {
        return pets.get(player.getUniqueId());
    }

    public void remove(Player player) {
        ActivePet pet = pets.remove(player.getUniqueId());
        if (pet != null) {
            abilities.stopPassives(pet);
            pet.remove();
            new PetDespawnEvent(player, pet.type().id()).callEvent();
        }
        retryAt.remove(player.getUniqueId());
    }

    /** Takes every pet away. The ones still chosen come back on the next tick. */
    public void removeAll() {
        List.copyOf(pets.values()).forEach(pet -> remove(pet.owner()));
        reportedModels.clear();
    }

    private void tick() {
        ticks += PERIOD_TICKS;
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            try {
                sync(player);
                ActivePet pet = of(player);
                if (pet != null) {
                    tick(pet);
                }
            } catch (RuntimeException e) {
                plugin.getSLF4JLogger().error("The pet of {} failed", player.getName(), e);
                remove(player);
                retryAt.put(player.getUniqueId(), ticks + RETRY_TICKS);
            }
        }
    }

    private void tick(ActivePet pet) {
        pet.tick(configuration.settings().follow());
        if (ticks % PASSIVE_TICKS == 0) {
            abilities.refreshPassives(pet);
        }
        if (ticks % TICKS_PER_SECOND == 0) {
            abilities.fire(Trigger.REPEATING, pet.owner());
            if (ThreadLocalRandom.current().nextInt(AMBIENT_SECONDS) == 0) {
                pet.playAmbient();
            }
        }
    }

    private void sync(Player player) {
        OwnerData owner = owners.of(player);
        OwnedPet chosen = owner == null || !canAppear(player) ? null : access.active(player, owner);
        PetType type = chosen == null ? null : configuration.catalog().pets().get(chosen.pet());

        ActivePet current = of(player);
        Location waiting = null;
        if (current != null && (type == null || !type.equals(current.type())
                || !Objects.equals(chosen.skin(), current.data().skin()) || !current.isIntact())) {
            // A new skin or a BetterModel reload replaces the pet, which should not make it stand up.
            waiting = type != null && type.id().equals(current.type().id()) ? current.waitingSpot() : null;
            remove(player);
            current = null;
        }
        if (type == null) {
            return;
        }
        if (current == null) {
            summon(player, type, chosen, waiting);
        } else if (!chosen.equals(current.data())) {
            show(current, chosen);
            abilities.refreshPassives(current);
        }
    }

    /** @param waiting where it was sitting, if it was */
    private void summon(Player player, PetType type, OwnedPet data, @Nullable Location waiting) {
        if (retryAt.getOrDefault(player.getUniqueId(), 0) > ticks) {
            return;
        }
        Location near = waiting == null ? SafeSpot.near(player) : waiting;
        Location spot = near == null ? player.getLocation() : near;
        Look look = type.look(data.skin());
        Pig body = bodies.spawnBody(player, spot, type.speed());
        PetModel model = body.isValid() ? models.attach(body, look, clicker -> click(player.getUniqueId(), clicker)) : null;
        if (model == null) {
            body.remove();
            // BetterModel may still be loading, so this is not an error until it stays that way.
            retryAt.put(player.getUniqueId(), ticks + RETRY_TICKS);
            if (ticks > RETRY_TICKS && reportedModels.add(look.model())) {
                plugin.getSLF4JLogger().warn(
                        "Could not show the pet {}: BetterModel has no model \"{}\", or something blocks the spawn",
                        type.id(), look.model());
            }
            return;
        }
        boolean framed = configuration.frameOf(type) != null;
        ActivePet pet = new ActivePet(player, type, data, body, bodies.spawnLabel(player, spot, framed), model);
        pets.put(player.getUniqueId(), pet);
        show(pet, data);
        pet.setSitting(waiting != null);
        abilities.refreshPassives(pet);
        abilities.fire(Trigger.SUMMON, player);
        new PetSpawnEvent(player, type.id(), body).callEvent();
    }

    /** Clicks can reach either the model or the mob under it, whichever the player's aim finds first. */
    void click(UUID owner, Player clicker) {
        if (clicker.getUniqueId().equals(owner) && (!configuration.settings().sneakToOpen() || clicker.isSneaking())) {
            play(clicker, configuration.settings().petSound());
            onClick.accept(clicker);
        }
    }

    private static void play(Player player, @Nullable Sound sound) {
        if (sound != null) {
            player.playSound(sound);
        }
    }

    private void show(ActivePet pet, OwnedPet data) {
        PetType type = pet.type();
        Component own = displayName(type, data);
        Component name = configuration.messages().get(MessageKey.PET_LABEL,
                Messages.text("owner", pet.owner().getName()),
                Messages.component("pet", type.nameColor() == null ? own : own.colorIfAbsent(type.nameColor())),
                Messages.text("level", data.level()));
        Frame frame = configuration.frameOf(type);
        pet.update(data, name, frame == null ? null : frame.draw(letters.of(name) + FRAME_PADDING));
    }

    /** The name its owner gave it, or the pet's own. */
    public static Component displayName(PetType type, @Nullable OwnedPet data) {
        return data == null || data.name() == null ? Messages.format(type.name()) : Messages.petName(data.name());
    }

    private boolean canAppear(Player player) {
        return !player.isDead()
                && player.getGameMode() != GameMode.SPECTATOR
                && !configuration.settings().disabledWorlds().contains(player.getWorld().getName())
                && !isVanished(player);
    }

    /**
     * Vanish plugins share this mark. A pet with nobody next to it would give staff away.
     * The API is deprecated, but there is no other one that they all agree on.
     */
    @SuppressWarnings("deprecation")
    private static boolean isVanished(Player player) {
        return player.getMetadata("vanished").stream().anyMatch(value -> value.asBoolean());
    }
}
