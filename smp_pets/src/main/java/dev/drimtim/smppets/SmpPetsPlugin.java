package dev.drimtim.smppets;

import dev.drimtim.smppets.ability.EffectListener;
import dev.drimtim.smppets.ability.EffectTools;
import dev.drimtim.smppets.ability.Effects;
import dev.drimtim.smppets.ability.TriggerListener;
import dev.drimtim.smppets.api.ActivePetLookup;
import dev.drimtim.smppets.api.PetFragments;
import dev.drimtim.smppets.command.PetCommand;
import dev.drimtim.smppets.config.Configuration;
import dev.drimtim.smppets.fragment.FragmentItems;
import dev.drimtim.smppets.fragment.FragmentListener;
import dev.drimtim.smppets.fragment.FragmentService;
import dev.drimtim.smppets.menu.Menus;
import dev.drimtim.smppets.model.BetterModelPets;
import dev.drimtim.smppets.model.BundledModels;
import dev.drimtim.smppets.model.PetModels;
import dev.drimtim.smppets.pet.ActivePets;
import dev.drimtim.smppets.pet.Displays;
import dev.drimtim.smppets.pet.NamePrompt;
import dev.drimtim.smppets.pet.OwnerCache;
import dev.drimtim.smppets.pet.OwnerListener;
import dev.drimtim.smppets.pet.PetAccess;
import dev.drimtim.smppets.pet.PetBodies;
import dev.drimtim.smppets.pet.PetLookup;
import dev.drimtim.smppets.pet.PetProtection;
import dev.drimtim.smppets.pet.PetService;
import dev.drimtim.smppets.storage.DatabaseExecutor;
import dev.drimtim.smppets.storage.PetRepository;
import dev.drimtim.smppets.storage.StorageException;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Clock;
import java.util.List;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;

/** Entry point: builds the pieces and connects them to the server. */
public final class SmpPetsPlugin extends JavaPlugin {

    private static final String DATABASE_FILE = "pets.db";

    private @Nullable PetRepository repository;
    private @Nullable DatabaseExecutor database;
    private @Nullable ActivePets pets;
    private @Nullable EffectTools tools;

    @Override
    public void onEnable() {
        EffectTools effectTools = new EffectTools(this);
        tools = effectTools;
        Configuration configuration = new Configuration(this, new Effects(effectTools));
        configuration.reload();

        PetRepository opened;
        try {
            Files.createDirectories(getDataPath());
            opened = PetRepository.open(getDataPath().resolve(DATABASE_FILE), Clock.systemUTC());
        } catch (IOException | StorageException e) {
            getSLF4JLogger().error("Could not open the database, so pets are off until this is fixed", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        repository = opened;
        DatabaseExecutor executor = new DatabaseExecutor();
        database = executor;

        Tasks tasks = new Tasks(this, executor, configuration);
        OwnerCache owners = new OwnerCache();
        PetAccess access = new PetAccess(configuration);
        PetBodies bodies = new PetBodies(this);
        BundledModels.register(this);
        PetModels models = new BetterModelPets();
        ActivePets active = new ActivePets(this, configuration, owners, access, bodies, models, effectTools);
        pets = active;
        NamePrompt prompt = new NamePrompt(this);
        PetService service =
                new PetService(configuration, opened, tasks, owners, access, active, prompt, getSLF4JLogger());
        prompt.onAnswer(service::answerRename);
        FragmentItems items = new FragmentItems(this);
        FragmentService fragments = new FragmentService(this, configuration, opened, tasks, owners, items);
        Menus menus = new Menus(this, configuration, owners, service, access, fragments);
        OwnerListener ownerListener = new OwnerListener(configuration, opened, tasks, owners, active);

        PluginManager events = getServer().getPluginManager();
        List.of(
                ownerListener,
                prompt,
                new PetProtection(bodies, active),
                new TriggerListener(active, bodies),
                new EffectListener(effectTools),
                new FragmentListener(items, fragments)).forEach(listener -> events.registerEvents(listener, this));
        active.onClick(menus::openPet);
        active.start();
        menus.start();
        getServer().getServicesManager().register(PetFragments.class, fragments, this, ServicePriority.Normal);
        getServer().getServicesManager().register(
                ActivePetLookup.class, new PetLookup(active, bodies), this, ServicePriority.Normal);

        PetCommand command = new PetCommand(getServer(), configuration, opened, tasks, owners, service, fragments,
                menus, new Displays(this, models), () -> {
            menus.closeAll();
            active.removeAll();
        }, getSLF4JLogger());
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register(command.build(), "Your pets and fragments", List.of("pets")));

        // Only when the plugin is loaded on a running server.
        getServer().getOnlinePlayers().forEach(ownerListener::load);
    }

    @Override
    public void onDisable() {
        if (pets != null) {
            pets.removeAll();
        }
        if (tools != null) {
            tools.restoreAll();
        }
        // The executor goes first, since queued work still needs the connection.
        if (database != null) {
            database.close();
        }
        if (repository != null) {
            repository.close();
        }
    }
}
