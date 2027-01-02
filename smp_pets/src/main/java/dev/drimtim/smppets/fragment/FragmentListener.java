package dev.drimtim.smppets.fragment;

import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Redeems fragments on right click, and keeps them from being used as their material. */
public final class FragmentListener implements Listener {

    private final FragmentItems items;
    private final FragmentService fragments;

    public FragmentListener(FragmentItems items, FragmentService fragments) {
        this.items = items;
        this.fragments = fragments;
    }

    /** Cancels it in either hand, so heads are never placed and lose what they are. */
    @EventHandler(priority = EventPriority.LOW)
    public void onClick(PlayerInteractEvent event) {
        ItemStack held = event.getItem();
        String type = items.typeOf(held);
        if (held == null || type == null || !event.getAction().isRightClick()) {
            return;
        }
        event.setUseItemInHand(Event.Result.DENY);
        event.setUseInteractedBlock(Event.Result.DENY);
        if (event.getHand() == EquipmentSlot.HAND) {
            fragments.redeem(event.getPlayer(), held, type);
        }
    }

    @EventHandler
    public void onCraft(PrepareItemCraftEvent event) {
        for (ItemStack ingredient : event.getInventory().getMatrix()) {
            if (items.typeOf(ingredient) != null) {
                event.getInventory().setResult(null);
                return;
            }
        }
    }
}
