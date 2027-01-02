package dev.drimtim.smppets.ability;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.EntityBlockFormEvent;
import org.bukkit.inventory.CookingRecipe;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.jspecify.annotations.Nullable;

/** What effects need from the server beyond a single call, and everything they have to undo later. */
public final class EffectTools {

    private static final List<EquipmentSlot> ARMOR =
            List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
    private static final int HOTBAR = 9;

    private final Plugin plugin;
    private final NamespacedKey harmless;
    private final NamespacedKey helper;
    private final Map<UUID, Integer> disabledUntil = new HashMap<>();
    private final Map<UUID, Integer> stillUntil = new HashMap<>();
    private final Map<UUID, Map<String, PermissionAttachment>> permissions = new HashMap<>();
    private final Set<UUID> flying = new HashSet<>();
    private final Map<Block, BlockState> temporary = new HashMap<>();
    private @Nullable Map<Material, ItemStack> smelted;
    private boolean quiet;
    private boolean breaking;

    public EffectTools(Plugin plugin) {
        this.plugin = plugin;
        this.harmless = new NamespacedKey(plugin, "harmless");
        this.helper = new NamespacedKey(plugin, "helper");
    }

    private int now() {
        return plugin.getServer().getCurrentTick();
    }

    void nextTick(Runnable work) {
        plugin.getServer().getScheduler().runTask(plugin, work);
    }

    /** @param work returns whether to go on */
    void repeat(int period, int duration, BooleanSupplier work) {
        int end = now() + duration;
        new BukkitRunnable() {
            @Override
            public void run() {
                if (now() > end || !work.getAsBoolean()) {
                    cancel();
                }
            }
        }.runTaskTimer(plugin, period, period);
    }

    /** Runs something without setting off more abilities. */
    void quietly(Runnable work) {
        boolean before = quiet;
        quiet = true;
        try {
            work.run();
        } finally {
            quiet = before;
        }
    }

    boolean isQuiet() {
        return quiet;
    }

    /** Blocks that an ability breaks don't make it break even more. Their drops do count. */
    boolean isBreaking() {
        return breaking;
    }

    void removeLater(Entity entity, int ticks) {
        plugin.getServer().getScheduler().runTaskLater(plugin, entity::remove, ticks);
    }

    // Marks that the listener looks at.

    /** For things that explode: they hurt, but leave the blocks alone. */
    void markHarmless(Entity entity) {
        entity.getPersistentDataContainer().set(harmless, PersistentDataType.BOOLEAN, true);
    }

    boolean isHarmless(Entity entity) {
        return entity.getPersistentDataContainer().has(harmless);
    }

    void markHelper(Entity entity, Player owner) {
        entity.getPersistentDataContainer().set(helper, PersistentDataType.STRING, owner.getUniqueId().toString());
    }

    boolean isHelper(Entity entity) {
        return entity.getPersistentDataContainer().has(helper);
    }

    boolean isHelperOf(Entity entity, Entity owner) {
        return owner.getUniqueId().toString().equals(
                entity.getPersistentDataContainer().get(helper, PersistentDataType.STRING));
    }

    void holdStill(LivingEntity entity) {
        stillUntil.put(entity.getUniqueId(), now());
    }

    boolean isHeldStill(Entity entity) {
        return stillUntil.getOrDefault(entity.getUniqueId(), -1) >= now();
    }

    void disableAbilities(Player player, int ticks) {
        disabledUntil.merge(player.getUniqueId(), now() + ticks, Math::max);
    }

    boolean areDisabled(Player player) {
        return disabledUntil.getOrDefault(player.getUniqueId(), -1) > now();
    }

    // Inventories. Nothing here drops or deletes an item, it only moves them.

    void disarm(Player player) {
        PlayerInventory inventory = player.getInventory();
        int free = freeBackpackSlot(inventory);
        int held = inventory.getHeldItemSlot();
        if (free >= 0) {
            inventory.setItem(free, inventory.getItem(held));
            inventory.setItem(held, null);
        }
    }

    void removeArmor(Player player) {
        PlayerInventory inventory = player.getInventory();
        List<EquipmentSlot> worn = ARMOR.stream().filter(slot -> !inventory.getItem(slot).isEmpty()).toList();
        int free = freeBackpackSlot(inventory);
        if (!worn.isEmpty() && free >= 0) {
            EquipmentSlot slot = worn.get(ThreadLocalRandom.current().nextInt(worn.size()));
            inventory.setItem(free, inventory.getItem(slot));
            inventory.setItem(slot, null);
        }
    }

    private static int freeBackpackSlot(PlayerInventory inventory) {
        for (int slot = HOTBAR; slot < inventory.getStorageContents().length; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item == null || item.isEmpty()) {
                return slot;
            }
        }
        return -1;
    }

    List<ItemStack> hotbar(Player player) {
        List<ItemStack> items = new ArrayList<>();
        for (int slot = 0; slot < HOTBAR; slot++) {
            ItemStack item = player.getInventory().getItem(slot);
            items.add(item == null ? ItemStack.empty() : item);
        }
        return items;
    }

    void setHotbar(Player player, List<ItemStack> items) {
        for (int slot = 0; slot < HOTBAR; slot++) {
            player.getInventory().setItem(slot, items.get(slot));
        }
    }

    /** Only their client sees it, so the real helmet is never touched. */
    void showPumpkin(Player player, int ticks) {
        player.sendEquipmentChange(player, EquipmentSlot.HEAD, ItemStack.of(Material.CARVED_PUMPKIN));
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                player.sendEquipmentChange(player, EquipmentSlot.HEAD, player.getInventory().getItem(EquipmentSlot.HEAD));
            }
        }, Math.max(1, ticks));
    }

    // Passive effects.

    void allowFlight(Player player) {
        if (!player.getAllowFlight()) {
            player.setAllowFlight(true);
            flying.add(player.getUniqueId());
        }
    }

    /** Only takes away what it gave, so /fly and creative mode are left alone. */
    void stopFlight(Player player) {
        if (flying.remove(player.getUniqueId())
                && player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
            player.setFallDistance(0);
            player.setFlying(false);
            player.setAllowFlight(false);
        }
    }

    void givePermission(Player player, String permission) {
        permissions.computeIfAbsent(player.getUniqueId(), id -> new HashMap<>())
                .computeIfAbsent(permission, name -> player.addAttachment(plugin, name, true));
    }

    void takePermission(Player player, String permission) {
        Map<String, PermissionAttachment> given = permissions.get(player.getUniqueId());
        PermissionAttachment attachment = given == null ? null : given.remove(permission);
        if (attachment != null) {
            attachment.remove();
        }
    }

    // Blocks. Every change goes through an event, so protected regions have the last word.

    /** What a furnace would make of it, or the item itself. */
    ItemStack smelt(ItemStack item) {
        ItemStack result = smelted().get(item.getType());
        return result == null ? item : result.asQuantity(Math.min(item.getAmount(), result.getMaxStackSize()));
    }

    private Map<Material, ItemStack> smelted() {
        Map<Material, ItemStack> found = smelted;
        if (found == null) {
            found = new HashMap<>();
            for (Iterator<Recipe> recipes = plugin.getServer().recipeIterator(); recipes.hasNext(); ) {
                if (recipes.next() instanceof FurnaceRecipe recipe) {
                    for (Material material : inputs(recipe)) {
                        found.putIfAbsent(material, recipe.getResult());
                    }
                }
            }
            smelted = found;
        }
        return found;
    }

    private static List<Material> inputs(CookingRecipe<?> recipe) {
        return recipe.getInputChoice() instanceof RecipeChoice.MaterialChoice choice
                ? choice.getChoices()
                : List.of();
    }

    void breakTree(EffectContext context, Player player, int max) {
        if (context.event() instanceof BlockBreakEvent event && Tag.LOGS.isTagged(event.getBlock().getType())) {
            Material log = event.getBlock().getType();
            Set<Block> seen = new HashSet<>(Set.of(event.getBlock()));
            Deque<Block> pending = new ArrayDeque<>(seen);
            List<Block> logs = new ArrayList<>();
            while (!pending.isEmpty() && logs.size() < max) {
                Block block = pending.poll();
                for (int x = -1; x <= 1; x++) {
                    for (int y = 0; y <= 1; y++) {
                        for (int z = -1; z <= 1; z++) {
                            Block next = block.getRelative(x, y, z);
                            if (next.getType() == log && seen.add(next)) {
                                pending.add(next);
                                logs.add(next);
                            }
                        }
                    }
                }
            }
            breakAll(player, logs);
        }
    }

    /** A square facing the player. Only blocks the tool is good for, and no harder than the first. */
    void breakArea(EffectContext context, Player player, int radius) {
        if (!(context.event() instanceof BlockBreakEvent event) || radius < 1) {
            return;
        }
        Block center = event.getBlock();
        float hardness = center.getType().getHardness();
        var face = player.getTargetBlockFace(6);
        boolean flat = face == null || face.getModY() != 0;
        boolean alongX = face != null && face.getModX() != 0;
        List<Block> blocks = new ArrayList<>();
        for (int a = -radius; a <= radius; a++) {
            for (int b = -radius; b <= radius; b++) {
                Block block = flat ? center.getRelative(a, 0, b)
                        : alongX ? center.getRelative(0, a, b) : center.getRelative(a, b, 0);
                float other = block.getType().getHardness();
                if (!block.equals(center) && !block.isEmpty() && !block.isLiquid() && other >= 0 && other <= hardness
                        && !(block.getState(false) instanceof TileState)
                        && block.isPreferredTool(player.getInventory().getItemInMainHand())) {
                    blocks.add(block);
                }
            }
        }
        breakAll(player, blocks);
    }

    private void breakAll(Player player, List<Block> blocks) {
        // After the first one is done, each as if the player broke it: protections, drops and wear included.
        nextTick(() -> {
            breaking = true;
            try {
                for (Block block : blocks) {
                    if (player.isOnline() && !player.getInventory().getItemInMainHand().isEmpty()) {
                        player.breakBlock(block);
                    }
                }
            } finally {
                breaking = false;
            }
        });
    }

    /** Puts the crop back, paying with one of its seeds. */
    void replant(EffectContext context) {
        if (!(context.event() instanceof BlockDropItemEvent event)
                || !(event.getBlockState().getBlockData() instanceof Ageable crop)
                || crop.getAge() < crop.getMaximumAge()) {
            return;
        }
        Material seed = event.getBlockState().getBlockData().getPlacementMaterial();
        Block block = event.getBlock();
        for (var item : event.getItems()) {
            ItemStack stack = item.getItemStack();
            if (stack.getType() == seed) {
                if (stack.getAmount() > 1) {
                    item.setItemStack(stack.asQuantity(stack.getAmount() - 1));
                } else {
                    event.getItems().remove(item);
                }
                Ageable young = (Ageable) crop.clone();
                young.setAge(0);
                nextTick(() -> {
                    if (block.isEmpty() && young.isSupported(block)) {
                        block.setBlockData(young);
                    }
                });
                return;
            }
        }
    }

    void placeTemporary(Player player, Material replaced, Material material, int radius, int ticks) {
        Block under = player.getLocation().getBlock().getRelative(0, -1, 0);
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                Block block = under.getRelative(x, 0, z);
                boolean source = !(block.getBlockData() instanceof Levelled level) || level.getLevel() == 0;
                if (block.getType() != replaced || !source || !block.getRelative(0, 1, 0).isEmpty()
                        || x * x + z * z > radius * radius + 1) {
                    continue;
                }
                BlockState before = block.getState();
                BlockState after = block.getState();
                after.setType(material);
                if (new EntityBlockFormEvent(player, block, after).callEvent()) {
                    temporary.put(block, before);
                    block.setType(material, false);
                    plugin.getServer().getScheduler().runTaskLater(plugin, () -> restore(block, material), ticks);
                }
            }
        }
    }

    boolean isTemporary(Block block) {
        return temporary.containsKey(block);
    }

    private void restore(Block block, Material material) {
        BlockState before = temporary.remove(block);
        if (before != null && block.getType() == material) {
            before.update(true, false);
        }
    }

    void forget(Player player) {
        UUID id = player.getUniqueId();
        stopFlight(player);
        disabledUntil.remove(id);
        stillUntil.remove(id);
        permissions.remove(id);
    }

    /** Before the plugin goes away, nobody else would put these back. */
    public void restoreAll() {
        List.copyOf(temporary.entrySet()).forEach(entry -> restore(entry.getKey(), entry.getKey().getType()));
    }
}
