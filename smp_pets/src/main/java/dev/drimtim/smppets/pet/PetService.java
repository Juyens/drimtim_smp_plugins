package dev.drimtim.smppets.pet;

import static dev.drimtim.smppets.config.Messages.component;
import static dev.drimtim.smppets.config.Messages.text;

import dev.drimtim.smppets.Tasks;
import dev.drimtim.smppets.api.PetRideEvent;
import dev.drimtim.smppets.api.PetUnlockEvent;
import dev.drimtim.smppets.config.Configuration;
import dev.drimtim.smppets.config.MessageKey;
import dev.drimtim.smppets.config.Messages;
import dev.drimtim.smppets.fragment.Cost;
import dev.drimtim.smppets.model.MountMode;
import dev.drimtim.smppets.storage.Outcome;
import dev.drimtim.smppets.storage.OwnedPet;
import dev.drimtim.smppets.storage.OwnerData;
import dev.drimtim.smppets.storage.PetRepository;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/** What players can do with their pets, shared by the menus and the commands. */
public final class PetService {

    private static final String COLORS_PERMISSION = "smppets.rename.colors";

    /** Followed by the id of the pet. */
    private static final String UNLOCK_PERMISSION = "smppets.unlock.";

    private final Configuration configuration;
    private final PetRepository repository;
    private final Tasks tasks;
    private final OwnerCache owners;
    private final PetAccess access;
    private final ActivePets pets;
    private final NamePrompt prompt;
    private final Logger logger;

    /** Players waiting for the database, who can't start anything else meanwhile. */
    private final Set<UUID> busy = new HashSet<>();

    public PetService(
            Configuration configuration,
            PetRepository repository,
            Tasks tasks,
            OwnerCache owners,
            PetAccess access,
            ActivePets pets,
            NamePrompt prompt,
            Logger logger) {
        this.configuration = configuration;
        this.repository = repository;
        this.tasks = tasks;
        this.owners = owners;
        this.access = access;
        this.pets = pets;
        this.prompt = prompt;
        this.logger = logger;
    }

    /** The player's data, or null after telling them it is still loading. */
    public @Nullable OwnerData dataOf(Player player) {
        OwnerData data = owners.of(player);
        if (data == null) {
            send(player, MessageKey.ERROR_LOADING);
        }
        return data;
    }

    public void summon(Player player, PetType type) {
        OwnerData data = dataOf(player);
        if (data == null) {
            return;
        }
        OwnedPet owned = access.find(player, data, type.id());
        if (owned == null) {
            send(player, MessageKey.ERROR_NOT_OWNED);
            return;
        }
        if (configuration.settings().disabledWorlds().contains(player.getWorld().getName())) {
            send(player, MessageKey.ERROR_BAD_WORLD);
            return;
        }
        // Choosing the one that is already out brings it back to its owner.
        pets.remove(player);
        save(player, () -> {
            repository.borrow(data.id(), type.id());
            return repository.setActive(data.id(), type.id());
        }, changed -> send(
                player, MessageKey.PET_SUMMONED, component("pet", ActivePets.displayName(type, owned))));
    }

    public void dismiss(Player player) {
        OwnerData data = dataOf(player);
        if (data == null) {
            return;
        }
        if (data.active() == null) {
            send(player, MessageKey.ERROR_NO_ACTIVE_PET);
            return;
        }
        PetType type = configuration.catalog().pets().get(data.active());
        Component name = type == null ? Component.text(data.active()) : ActivePets.displayName(type, data.pets().get(type.id()));
        save(player, () -> repository.setActive(data.id(), null),
                changed -> send(player, MessageKey.PET_DISMISSED, component("pet", name)));
    }

    public void unlock(Player player, PetType type) {
        OwnerData data = dataOf(player);
        if (data == null || PetAccess.isUnlocked(data, type.id()) || !canPay(player, data, type.unlock())) {
            return;
        }
        if (configuration.settings().unlockPermissions()
                && !player.hasPermission(UNLOCK_PERMISSION + type.id())) {
            send(player, MessageKey.ERROR_NO_PERMISSION);
            return;
        }
        PetUnlockEvent event = new PetUnlockEvent(player, type.id());
        if (!event.callEvent()) {
            return;
        }
        attempt(player, () -> repository.unlock(data.id(), type.id(), type.unlock()), () -> {
            logger.info("{} unlocked the pet {}", player.getName(), type.id());
            send(player, MessageKey.PET_UNLOCKED, component("pet", Messages.format(type.name())));
        });
    }

    public void levelUp(Player player, PetType type) {
        OwnerData data = dataOf(player);
        OwnedPet owned = data == null ? null : access.find(player, data, type.id());
        if (data == null || owned == null) {
            return;
        }
        Cost cost = type.nextLevelCost(owned.level());
        if (cost == null) {
            send(player, MessageKey.PET_MAX_LEVEL);
            return;
        }
        if (canPay(player, data, cost)) {
            attempt(player, () -> repository.levelUp(data.id(), type.id(), owned.level(), cost), () -> send(
                    player, MessageKey.PET_LEVELED_UP,
                    component("pet", ActivePets.displayName(type, owned)),
                    text("level", owned.level() + 1)));
        }
    }

    /** Whether a player can put a skin on without paying. */
    public static boolean canWear(Player player, OwnedPet owned, PetSkin skin) {
        return hasPermission(player, skin) && (skin.cost().isFree() || owned.skins().contains(skin.id()));
    }

    public static boolean hasPermission(Player player, PetSkin skin) {
        return skin.permission() == null || player.hasPermission(skin.permission());
    }

    /** Puts a skin on, paying for it if needed. A null skin is the pet's own look. */
    public void chooseSkin(Player player, PetType type, @Nullable PetSkin skin) {
        OwnerData data = dataOf(player);
        OwnedPet owned = data == null ? null : access.find(player, data, type.id());
        if (data == null || owned == null) {
            return;
        }
        if (skin == null || canWear(player, owned, skin)) {
            save(player, () -> repository.selectSkin(data.id(), type.id(), skin == null ? null : skin.id()),
                    changed -> send(player, MessageKey.PET_SKIN_CHANGED));
        } else if (!hasPermission(player, skin)) {
            send(player, MessageKey.ERROR_NO_PERMISSION);
        } else if (canPay(player, data, skin.cost())) {
            attempt(player, () -> repository.unlockSkin(data.id(), type.id(), skin.id(), skin.cost()), () -> send(
                    player, MessageKey.PET_SKIN_UNLOCKED, component("skin", Messages.format(skin.name()))));
        }
    }

    public void toggleSitting(Player player) {
        ActivePet pet = activePet(player);
        if (pet != null) {
            pet.setSitting(!pet.isSitting());
            send(player, pet.isSitting() ? MessageKey.PET_SITTING : MessageKey.PET_FOLLOWING);
        }
    }

    public void ride(Player player) {
        ActivePet pet = activePet(player);
        if (pet == null) {
            return;
        }
        if (pet.isMounted()) {
            pet.dismount();
        } else if (pet.type().mount() == MountMode.NONE
                || new PetRideEvent(player, pet.type().id()).callEvent() && !pet.mount()) {
            send(player, MessageKey.ERROR_CANNOT_RIDE);
        }
    }

    /** Asks for the new name in the chat. */
    public void promptRename(Player player) {
        if (activePet(player) != null) {
            prompt.ask(player);
            send(player, MessageKey.PET_RENAME_PROMPT);
        }
    }

    public void answerRename(Player player, String answer) {
        if (answer.equalsIgnoreCase("cancel")) {
            send(player, MessageKey.PET_RENAME_CANCELLED);
        } else {
            rename(player, answer);
        }
    }

    /** @param input what the player typed, or null to go back to the pet's own name */
    public void rename(Player player, @Nullable String input) {
        ActivePet pet = activePet(player);
        if (pet == null) {
            return;
        }
        UUID id = player.getUniqueId();
        String type = pet.type().id();
        if (input == null) {
            save(player, () -> repository.rename(id, type, null), changed -> send(player, MessageKey.PET_NAME_RESET));
            return;
        }
        String name = Messages.cleanPetName(input.strip(), player.hasPermission(COLORS_PERMISSION));
        Component shown = Messages.petName(name);
        String visible = PlainTextComponentSerializer.plainText().serialize(shown);
        int limit = configuration.settings().maxNameLength();
        if (visible.isBlank() || visible.length() > limit || name.length() > limit * 10) {
            send(player, MessageKey.PET_NAME_TOO_LONG, text("max", limit));
            return;
        }
        String comparable = visible.toLowerCase(Locale.ROOT);
        if (configuration.settings().blockedWords().stream().anyMatch(comparable::contains)) {
            send(player, MessageKey.PET_NAME_BLOCKED);
            return;
        }
        save(player, () -> repository.rename(id, type, name),
                changed -> send(player, MessageKey.PET_RENAMED, component("pet", shown)));
    }

    private @Nullable ActivePet activePet(Player player) {
        ActivePet pet = pets.of(player);
        if (pet == null) {
            send(player, MessageKey.ERROR_NO_ACTIVE_PET);
        }
        return pet;
    }

    private boolean canPay(Player player, OwnerData data, Cost cost) {
        if (cost.isCoveredBy(data.fragments())) {
            return true;
        }
        send(player, MessageKey.PET_NOT_ENOUGH);
        return false;
    }

    private void attempt(Player player, Supplier<Outcome> change, Runnable onSuccess) {
        save(player, change, outcome -> {
            switch (outcome.status()) {
                case SUCCESS -> onSuccess.run();
                case NOT_ENOUGH_FRAGMENTS -> send(player, MessageKey.PET_NOT_ENOUGH);
                case OUTDATED -> { }
            }
        }, Outcome::data);
    }

    private void save(Player player, Supplier<OwnerData> change, Consumer<OwnerData> then) {
        save(player, change, then, data -> data);
    }

    private <T> void save(
            Player player, Supplier<T> change, Consumer<T> then, Function<T, OwnerData> data) {
        UUID id = player.getUniqueId();
        if (!busy.add(id)) {
            return;
        }
        tasks.query(change, result -> {
            busy.remove(id);
            owners.update(data.apply(result));
            then.accept(result);
        }, () -> {
            busy.remove(id);
            send(player, MessageKey.ERROR_STORAGE);
        });
    }

    private void send(
            Player player, MessageKey key, TagResolver... values) {
        configuration.messages().send(player, key, values);
    }
}
