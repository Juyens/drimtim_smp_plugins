package dev.drimtim.smppets.menu;

import static dev.drimtim.smppets.config.Messages.component;
import static dev.drimtim.smppets.config.Messages.text;

import dev.drimtim.smppets.config.Configuration;
import dev.drimtim.smppets.config.MessageKey;
import dev.drimtim.smppets.config.Messages;
import dev.drimtim.smppets.fragment.Cost;
import dev.drimtim.smppets.fragment.FragmentService;
import dev.drimtim.smppets.pet.OwnerCache;
import dev.drimtim.smppets.pet.PetAccess;
import dev.drimtim.smppets.pet.PetService;
import dev.drimtim.smppets.pet.PetType;
import dev.drimtim.smppets.storage.OwnedPet;
import dev.drimtim.smppets.storage.OwnerData;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/** Opens the menus, handles their clicks and keeps them up to date. */
public final class Menus implements Listener {

    private final Plugin plugin;
    private final Configuration configuration;
    private final OwnerCache owners;
    private final PetService service;
    private final PetAccess access;
    private final FragmentService fragments;

    public Menus(
            Plugin plugin,
            Configuration configuration,
            OwnerCache owners,
            PetService service,
            PetAccess access,
            FragmentService fragments) {
        this.plugin = plugin;
        this.configuration = configuration;
        this.owners = owners;
        this.service = service;
        this.access = access;
        this.fragments = fragments;
    }

    public void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        owners.onChange(data -> {
            Player player = plugin.getServer().getPlayer(data.id());
            if (player != null) {
                refresh(player);
            }
        });
    }

    public void openMain(Player player) {
        if (service.dataOf(player) != null) {
            new MainMenu(this, player).open();
        }
    }

    public void openUnlock(Player player) {
        if (service.dataOf(player) != null) {
            new UnlockMenu(this, player).open();
        }
    }

    /** Opens the options of the pet that is out. */
    public void openPet(Player player) {
        withActive(player, type -> new PetMenu(this, player, type).open());
    }

    private void openSkins(Player player) {
        withActive(player, type -> {
            if (type.skins().isEmpty()) {
                configuration.messages().send(player, MessageKey.PET_NO_SKINS);
            } else {
                new SkinsMenu(this, player, type).open();
            }
        });
    }

    private void openLevels(Player player) {
        withActive(player, type -> {
            if (type.maxLevel() == 1) {
                configuration.messages().send(player, MessageKey.PET_MAX_LEVEL);
            } else {
                new LevelsMenu(this, player, type).open();
            }
        });
    }

    private void withActive(Player player, Consumer<PetType> then) {
        OwnerData data = service.dataOf(player);
        if (data == null) {
            return;
        }
        PetType type = access.active(player, data) == null
                ? null
                : configuration.catalog().pets().get(data.active());
        if (type == null) {
            configuration.messages().send(player, MessageKey.ERROR_NO_ACTIVE_PET);
        } else {
            then.accept(type);
        }
    }

    /** What the fixed buttons do, except for turning pages. */
    void run(Player player, Action action) {
        switch (action) {
            case MAIN_MENU -> openMain(player);
            case PET_MENU -> openPet(player);
            case UNLOCK_MENU -> openUnlock(player);
            case SKINS_MENU -> openSkins(player);
            case LEVELS_MENU -> openLevels(player);
            case CLOSE, PREVIOUS_PAGE, NEXT_PAGE -> player.closeInventory();
            case REMOVE -> {
                player.closeInventory();
                service.dismiss(player);
            }
            case RIDE -> {
                player.closeInventory();
                service.ride(player);
            }
            case RENAME -> {
                player.closeInventory();
                service.promptRename(player);
            }
            case SIT -> {
                player.closeInventory();
                service.toggleSitting(player);
            }
        }
    }

    /** After a reload the open menus may show pets that no longer exist. */
    public void closeAll() {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (menuOf(player) != null) {
                player.closeInventory();
            }
        }
    }

    static void refresh(Player player) {
        Menu menu = menuOf(player);
        if (menu != null) {
            menu.redraw();
        }
    }

    private static @Nullable Menu menuOf(Player player) {
        return player.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu menu ? menu : null;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Menu menu)) {
            return;
        }
        event.setCancelled(true);
        // A double click arrives after the two clicks it is made of.
        if (event.getClickedInventory() == event.getView().getTopInventory()
                && event.getClick() != ClickType.DOUBLE_CLICK) {
            // Opening or closing inventories inside this event is not allowed.
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (menuOf(menu.viewer()) == menu && menu.hasButton(event.getSlot())) {
                    Sound sound = configuration.settings().menuSound();
                    if (sound != null) {
                        menu.viewer().playSound(sound);
                    }
                    menu.click(event.getSlot(), event.getClick());
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Menu) {
            event.setCancelled(true);
        }
    }

    Configuration configuration() {
        return configuration;
    }

    /** The pet as the player has it, or null if they can't use it. */
    @Nullable OwnedPet pet(Player player, OwnerData data, PetType type) {
        return access.find(player, data, type.id());
    }

    PetService service() {
        return service;
    }

    /** Never null for whoever has a menu open, since leaving closes it. */
    OwnerData data(Player player) {
        OwnerData data = owners.of(player);
        if (data == null) {
            throw new IllegalStateException("No data for " + player.getName());
        }
        return data;
    }

    Component get(MessageKey key, TagResolver... placeholders) {
        return configuration.messages().get(key, placeholders);
    }

    /** One line per type of fragment, with how many the player has of those needed. */
    List<Component> progress(OwnerData data, Cost cost) {
        List<Component> lines = new ArrayList<>();
        cost.amounts().forEach((type, needed) -> {
            int owned = data.fragments(type);
            lines.add(get(owned >= needed ? MessageKey.MENU_PROGRESS_DONE : MessageKey.MENU_PROGRESS,
                    component("fragment", fragments.nameOf(type)),
                    text("owned", Math.min(owned, needed)),
                    text("needed", needed)));
        });
        return lines;
    }

    /** One line per ability, as it is at a level. The ones that need a higher level say which. */
    List<Component> abilities(PetType type, int level) {
        if (type.abilities().isEmpty()) {
            return List.of(get(MessageKey.MENU_NO_ABILITIES));
        }
        return type.abilities().stream()
                .map(ability -> get(
                        level >= ability.minLevel() ? MessageKey.MENU_ABILITY : MessageKey.MENU_ABILITY_LOCKED,
                        component("ability", Messages.format(
                                ability.description().at(Math.max(level, ability.minLevel())))),
                        text("level", ability.minLevel())))
                .toList();
    }
}
