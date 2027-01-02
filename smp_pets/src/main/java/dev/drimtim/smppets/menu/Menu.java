package dev.drimtim.smppets.menu;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** A chest menu for one player. It is recognized by this class and not by its title. */
abstract class Menu implements InventoryHolder {

    private final Player viewer;
    private final Inventory inventory;
    private final Map<Integer, Consumer<ClickType>> buttons = new HashMap<>();

    Menu(Player viewer, int rows, Component title) {
        this.viewer = viewer;
        this.inventory = viewer.getServer().createInventory(this, rows * 9, title);
    }

    /** Places every button. Called again whenever the player's data changes. */
    abstract void draw();

    final void open() {
        redraw();
        viewer.openInventory(inventory);
    }

    final void redraw() {
        inventory.clear();
        buttons.clear();
        draw();
    }

    final boolean hasButton(int slot) {
        return buttons.containsKey(slot);
    }

    final void click(int slot, ClickType type) {
        Consumer<ClickType> button = buttons.get(slot);
        if (button != null) {
            button.accept(type);
        }
    }

    final void button(int slot, ItemStack icon, Consumer<ClickType> onClick) {
        inventory.setItem(slot, icon);
        buttons.put(slot, onClick);
    }

    final void icon(int slot, ItemStack icon) {
        inventory.setItem(slot, icon);
    }

    final Player viewer() {
        return viewer;
    }

    @Override
    public final Inventory getInventory() {
        return inventory;
    }
}
