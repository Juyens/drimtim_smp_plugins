package dev.drimtim.smppets.api;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/** A player's pet has left the world, be it for a moment or for good. */
public final class PetDespawnEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String pet;

    public PetDespawnEvent(Player player, String pet) {
        super(player);
        this.pet = pet;
    }

    /** The name of the pet's file, without the extension. */
    public String getPet() {
        return pet;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
