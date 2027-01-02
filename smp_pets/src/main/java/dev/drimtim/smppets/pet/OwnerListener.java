package dev.drimtim.smppets.pet;

import dev.drimtim.smppets.Tasks;
import dev.drimtim.smppets.config.Configuration;
import dev.drimtim.smppets.config.MessageKey;
import dev.drimtim.smppets.storage.OwnerData;
import dev.drimtim.smppets.storage.PetRepository;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Loads players' data when they join and puts their pets away when they leave. */
public final class OwnerListener implements Listener {

    private final Configuration configuration;
    private final PetRepository repository;
    private final Tasks tasks;
    private final OwnerCache owners;
    private final ActivePets pets;

    public OwnerListener(
            Configuration configuration,
            PetRepository repository,
            Tasks tasks,
            OwnerCache owners,
            ActivePets pets) {
        this.configuration = configuration;
        this.repository = repository;
        this.tasks = tasks;
        this.owners = owners;
        this.pets = pets;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        load(event.getPlayer());
    }

    public void load(Player player) {
        UUID id = player.getUniqueId();
        String name = player.getName();
        boolean summon = configuration.settings().summonOnJoin();
        tasks.query(() -> summon ? repository.join(id, name) : joinWithoutPet(id, name), data -> {
            if (player.isOnline()) {
                owners.start(data);
            }
        }, () -> configuration.messages().send(player, MessageKey.ERROR_STORAGE));
    }

    private OwnerData joinWithoutPet(UUID id, String name) {
        repository.join(id, name);
        return repository.setActive(id, null);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        pets.remove(event.getPlayer());
        owners.forget(event.getPlayer());
    }
}
