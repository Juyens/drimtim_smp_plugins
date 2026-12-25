package dev.drimtim.smphotplug;

import io.papermc.paper.plugin.configuration.PluginMeta;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.bukkit.plugin.PluginLoadOrder;

/** Puts plugins that load together in the order they ask for, as the server does at startup. */
final class LoadOrder {

    private LoadOrder() {}

    /** Those with nothing to say about it stay as they were given. */
    static List<PluginMeta> sort(List<PluginMeta> plugins) {
        List<PluginMeta> early = new ArrayList<>(plugins);
        early.sort(Comparator.comparing(plugin -> plugin.getLoadOrder() != PluginLoadOrder.STARTUP));
        List<PluginMeta> sorted = new ArrayList<>();
        Set<PluginMeta> seen = new HashSet<>();
        early.forEach(plugin -> add(plugin, early, sorted, seen));
        return sorted;
    }

    private static void add(PluginMeta plugin, List<PluginMeta> all, List<PluginMeta> sorted, Set<PluginMeta> seen) {
        // Two that ask for each other would never end.
        if (!seen.add(plugin)) {
            return;
        }
        for (PluginMeta other : all) {
            if (other != plugin && goesBefore(other, plugin)) {
                add(other, all, sorted, seen);
            }
        }
        sorted.add(plugin);
    }

    private static boolean goesBefore(PluginMeta first, PluginMeta second) {
        Set<String> names = new HashSet<>(first.getProvidedPlugins());
        names.add(first.getName());
        return second.getPluginDependencies().stream().anyMatch(names::contains)
                || second.getPluginSoftDependencies().stream().anyMatch(names::contains)
                || first.getLoadBeforePlugins().contains(second.getName());
    }
}
