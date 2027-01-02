package dev.drimtim.smppets.menu;

import static dev.drimtim.smppets.config.Messages.component;
import static dev.drimtim.smppets.config.Messages.text;

import dev.drimtim.smppets.config.Configuration;
import dev.drimtim.smppets.config.MessageKey;
import dev.drimtim.smppets.fragment.Cost;
import dev.drimtim.smppets.fragment.FragmentService;
import dev.drimtim.smppets.item.ItemSpec;
import dev.drimtim.smppets.pet.ActivePets;
import dev.drimtim.smppets.pet.OwnerCache;
import dev.drimtim.smppets.pet.PetService;
import dev.drimtim.smppets.pet.PetType;
import dev.drimtim.smppets.storage.OwnerData;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/** Opens the menus, handles their clicks and keeps them up to date. */
public final class Menus implements Listener {

    private final Plugin plugin;
    private final Configuration configuration;
    private final OwnerCache owners;
    private final PetService service;
    private final ActivePets pets;
    private final FragmentService fragments;

    public Menus(
            Plugin plugin,
            Configuration configuration,
            OwnerCache owners,
            PetService service,
            ActivePets pets,
            FragmentService fragments) {
        this.plugin = plugin;
        this.configuration = configuration;
        this.owners = owners;
        this.service = service;
        this.pets = pets;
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

    public void openCollection(Player player) {
        openCollection(player, 0);
    }

    void openCollection(Player player, int page) {
        if (service.dataOf(player) != null) {
            new CollectionMenu(this, player, page).open();
        }
    }

    /** Opens the options of the pet that is out. */
    public void openActive(Player player) {
        OwnerData data = service.dataOf(player);
        if (data == null) {
            return;
        }
        PetType type = data.active() == null ? null : configuration.catalog().pets().get(data.active());
        if (type == null) {
            configuration.messages().send(player, MessageKey.ERROR_NO_ACTIVE_PET);
        } else {
            openPet(player, type);
        }
    }

    void openPet(Player player, PetType type) {
        new PetMenu(this, player, type).open();
    }

    void openSkins(Player player, PetType type, int page) {
        new SkinsMenu(this, player, type, page).open();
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
                if (menuOf(menu.viewer()) == menu) {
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

    PetService service() {
        return service;
    }

    ActivePets pets() {
        return pets;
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

    ItemStack item(Material material, MessageKey name, Component... lore) {
        return ItemSpec.of(material).create(get(name), List.of(lore));
    }

    /** One line per type of fragment, with how many the player has of those needed. */
    void addProgress(List<Component> lore, OwnerData data, Cost cost) {
        cost.amounts().forEach((type, needed) -> {
            int owned = data.fragments(type);
            lore.add(get(owned >= needed ? MessageKey.MENU_PROGRESS_DONE : MessageKey.MENU_PROGRESS,
                    component("fragment", fragments.nameOf(type)),
                    text("owned", Math.min(owned, needed)),
                    text("needed", needed)));
        });
    }

    /** Arrows at both ends of the last row, only where there is somewhere to go. */
    void addPages(Menu menu, int lastRow, int page, int pages, Consumer<Integer> open) {
        if (page > 0) {
            menu.button(lastRow, item(Material.ARROW, MessageKey.MENU_PREVIOUS), click -> open.accept(page - 1));
        }
        if (page < pages - 1) {
            menu.button(lastRow + 8, item(Material.ARROW, MessageKey.MENU_NEXT), click -> open.accept(page + 1));
        }
    }
}
