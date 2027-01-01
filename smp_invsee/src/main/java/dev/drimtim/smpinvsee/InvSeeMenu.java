package dev.drimtim.smpinvsee;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.bukkit.craftbukkit.inventory.CraftInventory;
import org.bukkit.craftbukkit.inventory.CraftInventoryView;
import org.bukkit.inventory.InventoryView;

/** The window itself: what can be taken and what each slot accepts. */
final class InvSeeMenu extends AbstractContainerMenu {

    private static final int HOTBAR = 36;
    private static final int TOTAL = InvSeeContainer.SIZE + 36;

    private final InvSeeContainer container;
    private final InventoryView view;
    private final boolean editable;
    private final Runnable onClosed;

    InvSeeMenu(int id, Inventory viewer, Inventory target, boolean editable, Runnable onClosed) {
        super(MenuType.GENERIC_9x5, id);
        this.container = new InvSeeContainer(target);
        this.view = new CraftInventoryView<>(viewer.player.getBukkitEntity(), new CraftInventory(container), this);
        this.editable = editable;
        this.onClosed = onClosed;
        // The target can be anywhere, or offline.
        this.checkReachable = false;

        for (int position = 0; position < InvSeeContainer.SIZE; position++) {
            addSlot(new TargetSlot(container, position, target.player, editable));
        }
        addStandardInventorySlots(viewer, 8, 104);
        container.startOpen(viewer.player);
    }

    @Override
    public InventoryView getBukkitView() {
        return view;
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        container.stopOpen(player);
        onClosed.run();
    }

    // Shift+click.
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        // Merging into an existing stack skips mayPlace, so view only has to stop here.
        if (!editable || !slot.hasItem() || !slot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }

        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        boolean moved = index < InvSeeContainer.SIZE
                ? moveItemStackTo(stack, InvSeeContainer.SIZE, TOTAL, true)
                // Armor goes on first; the rest to the main inventory and then the hotbar.
                : moveItemStackTo(stack, 0, 4, false) || moveItemStackTo(stack, 9, HOTBAR, false)
                        || moveItemStackTo(stack, HOTBAR, InvSeeContainer.SIZE, false);
        if (!moved) {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY, before);
        } else {
            slot.setChanged();
        }
        if (stack.getCount() == before.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.onTake(player, stack);
        return before;
    }

    private static final class TargetSlot extends Slot {

        private final Player target;
        private final EquipmentSlot armor;
        private final boolean usable;

        TargetSlot(InvSeeContainer container, int position, Player target, boolean editable) {
            super(container, position, 0, 0);
            int slot = InvSeeContainer.slotAt(position);
            EquipmentSlot equipment = Inventory.EQUIPMENT_SLOT_MAPPING.get(slot);
            this.target = target;
            this.armor = equipment == EquipmentSlot.OFFHAND ? null : equipment;
            this.usable = editable && slot != InvSeeContainer.FILLER;
        }

        @Override
        public boolean mayPickup(Player player) {
            return usable;
        }

        @Override
        public boolean mayPlace(ItemStack item) {
            return usable && (armor == null || target.isEquippableInSlot(item, armor));
        }

        @Override
        public int getMaxStackSize() {
            return armor == null ? super.getMaxStackSize() : 1;
        }
    }
}
