package dev.drimtim.smppets.api;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/** A player is about to unlock a pet. Cancelling it costs them nothing. */
public final class PetUnlockEvent extends PlayerEvent implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String pet;
    private boolean cancelled;

    public PetUnlockEvent(Player player, String pet) {
        super(player);
        this.pet = pet;
    }

    /** The name of the pet's file, without the extension. */
    public String getPet() {
        return pet;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
