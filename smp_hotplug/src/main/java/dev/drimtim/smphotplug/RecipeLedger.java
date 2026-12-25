package dev.drimtim.smphotplug;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeMap;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.Plugin;

/** Remembers the recipes of each plugin: the server refuses to have the same one again. */
final class RecipeLedger implements Listener {

    private final Map<String, Set<ResourceKey<Recipe<?>>>> byPlugin = new HashMap<>();
    private Set<ResourceKey<Recipe<?>>> known = current();

    @EventHandler(priority = EventPriority.MONITOR)
    void onEnable(PluginEnableEvent event) {
        Set<ResourceKey<Recipe<?>>> now = current();
        Set<ResourceKey<Recipe<?>>> added = new HashSet<>(now);
        added.removeAll(known);
        known = now;
        byPlugin.computeIfAbsent(event.getPlugin().getName(), name -> new HashSet<>())
                .addAll(added);
    }

    /** What is new until now belongs to nobody. */
    void ignoreNew() {
        known = current();
    }

    void remove(Plugin plugin, CraftServer server) {
        Set<ResourceKey<Recipe<?>>> own = new HashSet<>();
        Set<ResourceKey<Recipe<?>>> noted = byPlugin.remove(plugin.getName());
        if (noted != null) {
            own.addAll(noted);
        }
        String space = plugin.getName().toLowerCase(Locale.ROOT);
        recipes().byKey.keySet().stream()
                .filter(key -> key.identifier().getNamespace().equals(space))
                .forEach(own::add);
        boolean isChanged = false;
        for (ResourceKey<Recipe<?>> key : own) {
            isChanged |= recipes().removeRecipe(key);
        }
        if (isChanged) {
            server.updateRecipes();
        }
        known = current();
    }

    private static Set<ResourceKey<Recipe<?>>> current() {
        return new HashSet<>(recipes().byKey.keySet());
    }

    private static RecipeMap recipes() {
        return MinecraftServer.getServer().getRecipeManager().recipes;
    }
}
