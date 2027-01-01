package dev.drimtim.smpinvsee;

import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TooltipDisplay;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.craftbukkit.entity.CraftHumanEntity;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.HumanEntity;
import org.bukkit.inventory.InventoryHolder;

/**
 * Shows an inventory in another order. It holds no items of its own: every slot reads and
 * writes the real one, so nothing can be duplicated or lost between the two.
 */
final class InvSeeContainer implements Container {

    static final int SIZE = 45;
    static final int FILLER = -1;

    /** Slots of the player inventory in the first row: armor from head to feet and the off hand. */
    private static final int[] FIRST_ROW = {39, 38, 37, 36, FILLER, Inventory.SLOT_OFFHAND, FILLER, FILLER, FILLER};

    private final Inventory target;

    InvSeeContainer(Inventory target) {
        this.target = target;
    }

    /** The slot of the player inventory shown at a position, or FILLER. */
    static int slotAt(int position) {
        if (position < 9) {
            return FIRST_ROW[position];
        }
        // The main inventory keeps its place and the hotbar (slots 0 to 8) goes last.
        return position < 36 ? position : position - 36;
    }

    private static ItemStack filler() {
        ItemStack glass = CraftItemStack.asNMSCopy(new org.bukkit.inventory.ItemStack(Material.GRAY_STAINED_GLASS_PANE));
        glass.set(DataComponents.TOOLTIP_DISPLAY, new TooltipDisplay(true, TooltipDisplay.DEFAULT.hiddenComponents()));
        glass.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return glass;
    }

    @Override
    public int getContainerSize() {
        return SIZE;
    }

    @Override
    public boolean isEmpty() {
        return false;
    }

    @Override
    public ItemStack getItem(int position) {
        int slot = slotAt(position);
        return slot == FILLER ? filler() : target.getItem(slot);
    }

    @Override
    public ItemStack removeItem(int position, int amount) {
        int slot = slotAt(position);
        return slot == FILLER ? ItemStack.EMPTY : target.removeItem(slot, amount);
    }

    @Override
    public ItemStack removeItemNoUpdate(int position) {
        int slot = slotAt(position);
        return slot == FILLER ? ItemStack.EMPTY : target.removeItemNoUpdate(slot);
    }

    @Override
    public void setItem(int position, ItemStack item) {
        int slot = slotAt(position);
        if (slot != FILLER) {
            target.setItem(slot, item);
        }
    }

    @Override
    public int getMaxStackSize() {
        return target.getMaxStackSize();
    }

    @Override
    public void setMaxStackSize(int size) {
        target.setMaxStackSize(size);
    }

    @Override
    public void setChanged() {
        target.setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return target.stillValid(player);
    }

    @Override
    public void startOpen(ContainerUser user) {
        target.startOpen(user);
    }

    @Override
    public void stopOpen(ContainerUser user) {
        target.stopOpen(user);
    }

    @Override
    public List<ItemStack> getContents() {
        return IntStream.range(0, SIZE).mapToObj(this::getItem).toList();
    }

    @Override
    public void onOpen(CraftHumanEntity viewer) {
        target.onOpen(viewer);
    }

    // SunLight saves offline players here.
    @Override
    public void onClose(CraftHumanEntity viewer) {
        target.onClose(viewer);
    }

    @Override
    public List<HumanEntity> getViewers() {
        return target.getViewers();
    }

    @Override
    public InventoryHolder getOwner() {
        return target.getOwner();
    }

    @Override
    public Location getLocation() {
        return target.getLocation();
    }

    @Override
    public void clearContent() {
        target.clearContent();
    }
}
