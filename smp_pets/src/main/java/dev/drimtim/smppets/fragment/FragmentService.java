package dev.drimtim.smppets.fragment;

import static dev.drimtim.smppets.config.Messages.component;
import static dev.drimtim.smppets.config.Messages.text;

import dev.drimtim.smppets.Tasks;
import dev.drimtim.smppets.api.PetFragments;
import dev.drimtim.smppets.config.Configuration;
import dev.drimtim.smppets.config.MessageKey;
import dev.drimtim.smppets.config.Messages;
import dev.drimtim.smppets.pet.OwnerCache;
import dev.drimtim.smppets.storage.OwnerData;
import dev.drimtim.smppets.storage.PetRepository;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/** Moves fragments between items and balances. */
public final class FragmentService implements PetFragments {

    private final Plugin plugin;
    private final Configuration configuration;
    private final PetRepository repository;
    private final Tasks tasks;
    private final OwnerCache owners;
    private final FragmentItems items;

    public FragmentService(
            Plugin plugin,
            Configuration configuration,
            PetRepository repository,
            Tasks tasks,
            OwnerCache owners,
            FragmentItems items) {
        this.plugin = plugin;
        this.configuration = configuration;
        this.repository = repository;
        this.tasks = tasks;
        this.owners = owners;
        this.items = items;
    }

    /**
     * Turns fragments in the player's hand into balance. The items go first, so there is no
     * moment when they can be redeemed twice, and come back if saving fails.
     */
    public void redeem(Player player, ItemStack held, String typeId) {
        FragmentType type = configuration.catalog().fragments().get(typeId);
        if (type == null) {
            configuration.messages().send(player, MessageKey.FRAGMENTS_UNKNOWN_ITEM);
            return;
        }
        if (owners.of(player) == null) {
            configuration.messages().send(player, MessageKey.ERROR_LOADING);
            return;
        }
        boolean wholeStack = configuration.settings().redeemWholeStack() || player.isSneaking();
        int amount = wholeStack ? held.getAmount() : 1;
        ItemStack taken = held.asQuantity(amount);
        held.subtract(amount);

        UUID id = player.getUniqueId();
        tasks.query(() -> repository.addFragments(id, typeId, amount, "redeem"), data -> {
            owners.update(data);
            configuration.messages().send(player, MessageKey.FRAGMENTS_REDEEMED,
                    text("amount", amount),
                    component("fragment", Messages.format(type.name())),
                    text("balance", data.fragments(typeId)));
        }, () -> {
            player.give(taken);
            configuration.messages().send(player, MessageKey.ERROR_STORAGE);
        });
    }

    @Override
    public CompletableFuture<Integer> balance(UUID player, String fragment) {
        return requireType(fragment).thenCompose(type -> tasks.query(
                () -> repository.addFragments(player, type, 0, "").fragments(type)));
    }

    @Override
    public CompletableFuture<Integer> add(UUID player, String fragment, int amount, String reason) {
        return requireType(fragment).thenCompose(type -> tasks.query(() -> {
            OwnerData data = repository.addFragments(player, type, amount, reason);
            refresh(data);
            return data.fragments(type);
        }));
    }

    @Override
    public ItemStack item(String fragment, int amount) {
        FragmentType type = configuration.catalog().fragments().get(fragment);
        if (type == null) {
            throw new IllegalArgumentException("There is no fragment " + fragment);
        }
        ItemStack item = items.create(type);
        item.setAmount(Math.clamp(amount, 1, item.getMaxStackSize()));
        return item;
    }

    /** Hands over any amount, split in stacks. What doesn't fit drops at the player's feet. */
    public void giveItems(Player player, FragmentType type, int amount) {
        ItemStack item = items.create(type);
        for (int left = amount; left > 0; left -= item.getMaxStackSize()) {
            player.give(item.asQuantity(Math.min(left, item.getMaxStackSize())));
        }
        configuration.messages().send(player, MessageKey.FRAGMENTS_RECEIVED,
                text("amount", amount), component("fragment", Messages.format(type.name())));
    }

    public Component nameOf(String fragment) {
        FragmentType type = configuration.catalog().fragments().get(fragment);
        return type == null ? Component.text(fragment) : Messages.format(type.name());
    }

    private CompletableFuture<String> requireType(String fragment) {
        Set<String> known = configuration.catalog().fragments().keySet();
        return known.contains(fragment)
                ? CompletableFuture.completedFuture(fragment)
                : CompletableFuture.failedFuture(new IllegalArgumentException("There is no fragment " + fragment));
    }

    private void refresh(OwnerData data) {
        if (plugin.isEnabled()) {
            plugin.getServer().getScheduler().runTask(plugin, () -> owners.update(data));
        }
    }
}
