package dev.drimtim.smppets.api;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.inventory.ItemStack;

/**
 * Lets other plugins hand out fragments. Get it from Bukkit's {@code ServicesManager}.
 *
 * <p>Futures complete on the database thread. They fail if the player has never joined or
 * the fragment does not exist.
 */
public interface PetFragments {

    CompletableFuture<Integer> balance(UUID player, String fragment);

    /**
     * Adds fragments to a player's balance, or removes them if {@code amount} is negative.
     *
     * @param reason kept in the history, such as {@code "boss ferryman"}
     * @return the balance after it
     */
    CompletableFuture<Integer> add(UUID player, String fragment, int amount, String reason);

    /**
     * The physical item, for drops and rewards. Call it from the main thread.
     *
     * @throws IllegalArgumentException if the fragment does not exist
     */
    ItemStack item(String fragment, int amount);
}
