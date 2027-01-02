package dev.drimtim.smppets.fragment;

import dev.drimtim.smppets.config.Messages;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/**
 * Creates and recognizes fragment items. They are told apart by a hidden tag and never by
 * their looks, so a renamed item or a head with the same skin is worth nothing.
 */
public final class FragmentItems {

    private final NamespacedKey key;

    public FragmentItems(Plugin plugin) {
        this.key = new NamespacedKey(plugin, "fragment");
    }

    public ItemStack create(FragmentType type) {
        ItemStack item = type.item().create(
                Messages.format(type.name()), type.lore().stream().map(Messages::format).toList());
        item.editPersistentDataContainer(data -> data.set(key, PersistentDataType.STRING, type.id()));
        return item;
    }

    /** The fragment this item is, which may no longer exist in fragments.yml. */
    public @Nullable String typeOf(@Nullable ItemStack item) {
        return item == null || item.isEmpty()
                ? null
                : item.getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }
}
