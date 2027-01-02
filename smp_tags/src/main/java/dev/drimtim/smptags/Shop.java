package dev.drimtim.smptags;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.slf4j.Logger;

/** Sells tags. Everything here runs on the main thread. */
final class Shop {

    enum Result {
        BOUGHT,
        NOT_ENOUGH_MONEY,
        FAILED
    }

    private final Economy economy;
    private final Permissions permissions;
    private final Executor mainThread;
    private final Logger logger;
    private final Set<UUID> buying = new HashSet<>();

    Shop(Economy economy, Permissions permissions, Executor mainThread, Logger logger) {
        this.economy = economy;
        this.permissions = permissions;
        this.mainThread = mainThread;
        this.logger = logger;
    }

    double balance(Player player) {
        return economy.getBalance(player);
    }

    /**
     * Charges the player and gives them the tag, or gives the money back if that fails.
     * While a purchase is being saved any other one is ignored, so a double click pays once.
     */
    void buy(Player player, String tag, double price, Consumer<Result> whenDone) {
        UUID id = player.getUniqueId();
        if (!buying.add(id)) {
            return;
        }
        if (price > 0) {
            if (!economy.has(player, price)) {
                buying.remove(id);
                whenDone.accept(Result.NOT_ENOUGH_MONEY);
                return;
            }
            if (!economy.withdrawPlayer(player, price).transactionSuccess()) {
                buying.remove(id);
                whenDone.accept(Result.FAILED);
                return;
            }
        }
        permissions.set(id, Nameplates.permission(tag), true).whenCompleteAsync((done, error) -> {
            buying.remove(id);
            if (error == null) {
                logger.info("{} bought the tag {} for {}", player.getName(), tag, price);
                whenDone.accept(Result.BOUGHT);
            } else {
                logger.error("Could not give the tag {} to {}", tag, player.getName(), error);
                refund(player, price);
                whenDone.accept(Result.FAILED);
            }
        }, mainThread);
    }

    private void refund(OfflinePlayer player, double price) {
        if (price > 0 && !economy.depositPlayer(player, price).transactionSuccess()) {
            logger.error("Could not give {} back to {}. Do it by hand", price, player.getName());
        }
    }
}
