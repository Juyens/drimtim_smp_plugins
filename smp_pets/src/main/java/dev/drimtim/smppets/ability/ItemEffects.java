package dev.drimtim.smppets.ability;

import static dev.drimtim.smppets.ability.EffectFactory.amount;
import static dev.drimtim.smppets.ability.EffectFactory.forPlayers;

import dev.drimtim.smppets.config.ConfigException;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.SkullMeta;

/** Effects on items, drops and blocks. */
final class ItemEffects {

    private static final List<EquipmentSlot> ARMOR =
            List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

    private ItemEffects() {
    }

    static Map<String, EffectFactory> all(EffectTools tools) {
        return Map.ofEntries(
                Map.entry("drop-item", ItemEffects::dropItem),
                Map.entry("drop-head", config -> (context, target) -> dropHead(target)),
                Map.entry("repair-armor", ItemEffects::repairArmor),
                Map.entry("consume-held-item", config -> forPlayers((context, player) ->
                        player.getInventory().getItemInMainHand().subtract())),
                Map.entry("multiply-drops", ItemEffects::multiplyDrops),
                Map.entry("smelt-drops", config -> drops(config, "smelt-drops", drops -> drops.replace(tools::smelt))),
                Map.entry("collect-drops", ItemEffects::collectDrops),
                Map.entry("replant", config -> {
                    config.requireTrigger("replant", Trigger.BLOCK_DROPS);
                    return (context, target) -> tools.replant(context);
                }),
                Map.entry("break-tree", config -> {
                    config.requireTrigger("break-tree", Trigger.MINE);
                    Expression max = config.formula("max", 64);
                    return forPlayers((context, player) -> tools.breakTree(context, player, amount(context, max, 256)));
                }),
                Map.entry("break-area", config -> {
                    config.requireTrigger("break-area", Trigger.MINE);
                    Expression radius = config.formula("radius", 1);
                    return forPlayers((context, player) -> tools.breakArea(context, player, amount(context, radius, 3)));
                }),
                Map.entry("keep-inventory", ItemEffects::keepInventory));
    }

    private static Effect dropItem(EffectConfig config) throws ConfigException {
        Material material = EffectFactory.item(config);
        Expression amount = config.formula("amount", 1);
        return (context, target) -> {
            int count = amount(context, amount, 64);
            if (count > 0) {
                target.getWorld().dropItemNaturally(target.getLocation(), ItemStack.of(material, count));
            }
        };
    }

    private static void dropHead(LivingEntity target) {
        ItemStack head = switch (target.getType()) {
            case PLAYER -> ItemStack.of(Material.PLAYER_HEAD);
            case ZOMBIE -> ItemStack.of(Material.ZOMBIE_HEAD);
            case SKELETON -> ItemStack.of(Material.SKELETON_SKULL);
            case WITHER_SKELETON -> ItemStack.of(Material.WITHER_SKELETON_SKULL);
            case CREEPER -> ItemStack.of(Material.CREEPER_HEAD);
            case PIGLIN -> ItemStack.of(Material.PIGLIN_HEAD);
            default -> ItemStack.empty();
        };
        if (head.isEmpty()) {
            return;
        }
        if (target instanceof Player player) {
            head.editMeta(SkullMeta.class, meta -> meta.setPlayerProfile(player.getPlayerProfile()));
        }
        target.getWorld().dropItemNaturally(target.getLocation(), head);
    }

    private static Effect repairArmor(EffectConfig config) throws ConfigException {
        Expression amount = config.formula("amount");
        return forPlayers((context, player) -> {
            int points = amount(context, amount, 10_000);
            for (EquipmentSlot slot : ARMOR) {
                player.getInventory().getItem(slot).editMeta(Damageable.class,
                        meta -> meta.setDamage(Math.max(0, meta.getDamage() - points)));
            }
        });
    }

    /** Leaves out blocks that drop themselves, or placing and breaking one would copy it. */
    private static Effect multiplyDrops(EffectConfig config) throws ConfigException {
        config.requireDrops("multiply-drops");
        Expression factor = config.formula("multiply", 2);
        return (context, target) -> {
            Drops drops = Drops.of(context.event());
            double value = Math.clamp(context.evaluate(factor), 0, 10);
            if (drops != null) {
                drops.replace(item -> {
                    if (drops.isSource(item) || item.getMaxStackSize() == 1) {
                        return item;
                    }
                    return item.asQuantity(Math.clamp(Math.round(item.getAmount() * value), 1, item.getMaxStackSize()));
                });
            }
        };
    }

    private static Effect collectDrops(EffectConfig config) throws ConfigException {
        config.requireDrops("collect-drops");
        return (context, target) -> {
            Drops drops = Drops.of(context.event());
            if (drops != null) {
                drops.replace(item -> {
                    Map<Integer, ItemStack> left = context.owner().getInventory().addItem(item);
                    return left.isEmpty() ? ItemStack.empty() : left.values().iterator().next();
                });
            }
        };
    }

    private static Effect drops(EffectConfig config, String name, Consumer<Drops> change)
            throws ConfigException {
        config.requireDrops(name);
        return (context, target) -> {
            Drops drops = Drops.of(context.event());
            if (drops != null) {
                change.accept(drops);
            }
        };
    }

    private static Effect keepInventory(EffectConfig config) throws ConfigException {
        config.requireTrigger("keep-inventory", Trigger.DEATH);
        boolean experience = config.flag("experience", true);
        return (context, target) -> {
            if (context.event() instanceof PlayerDeathEvent death && !death.getKeepInventory()) {
                death.setKeepInventory(true);
                death.getDrops().clear();
                if (experience) {
                    death.setKeepLevel(true);
                    death.setDroppedExp(0);
                }
            }
        };
    }
}
