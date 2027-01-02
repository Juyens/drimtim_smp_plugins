package dev.drimtim.smppets.ability;

import java.util.List;
import java.util.function.UnaryOperator;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

/** What a block or a mob is about to leave behind. */
interface Drops {

    /** Changes each item. An empty one is not dropped. */
    void replace(UnaryOperator<ItemStack> change);

    /** Whether this item is the broken block itself. */
    boolean isSource(ItemStack item);

    static @Nullable Drops of(@Nullable Event event) {
        return switch (event) {
            case BlockDropItemEvent block -> new BlockDrops(block.getItems(), block.getBlockState().getType());
            // What a player drops is theirs, and has to come out exactly as it was.
            case EntityDeathEvent death when !(death.getEntity() instanceof Player) -> new MobDrops(death.getDrops());
            case null, default -> null;
        };
    }

    record BlockDrops(List<Item> items, Material source) implements Drops {

        @Override
        public void replace(UnaryOperator<ItemStack> change) {
            items.removeIf(entity -> {
                ItemStack changed = change.apply(entity.getItemStack());
                if (!changed.isEmpty()) {
                    entity.setItemStack(changed);
                }
                return changed.isEmpty();
            });
        }

        @Override
        public boolean isSource(ItemStack item) {
            return item.getType() == source;
        }
    }

    record MobDrops(List<ItemStack> items) implements Drops {

        @Override
        public void replace(UnaryOperator<ItemStack> change) {
            List<ItemStack> changed = items.stream().map(change).filter(item -> !item.isEmpty()).toList();
            items.clear();
            items.addAll(changed);
        }

        @Override
        public boolean isSource(ItemStack item) {
            return false;
        }
    }
}
