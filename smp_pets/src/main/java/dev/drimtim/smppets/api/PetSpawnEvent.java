package dev.drimtim.smppets.api;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/** A player's pet has appeared in the world. */
public final class PetSpawnEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String pet;
    private final Entity entity;

    public PetSpawnEvent(Player player, String pet, Entity entity) {
        super(player);
        this.pet = pet;
        this.entity = entity;
    }

    /** The name of the pet's file, without the extension. */
    public String getPet() {
        return pet;
    }

    /** The mob under the model. */
    public Entity getEntity() {
        return entity;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
