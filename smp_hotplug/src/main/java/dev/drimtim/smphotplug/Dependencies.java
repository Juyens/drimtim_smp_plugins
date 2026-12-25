package dev.drimtim.smphotplug;

import io.papermc.paper.plugin.configuration.PluginMeta;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;

/** Finds the plugins that others need and that are not running yet. */
final class Dependencies {

    private final Collection<PluginMeta> available;
    private final Predicate<String> isRunning;

    /** Available are the plugins that could be loaded. */
    Dependencies(Collection<PluginMeta> available, Predicate<String> isRunning) {
        this.available = available;
        this.isRunning = isRunning;
    }

    /**
     * What has to be loaded along with the chosen ones. A plugin that would not start anyway,
     * because something it needs is nowhere, brings nothing.
     */
    List<PluginMeta> missing(List<PluginMeta> chosen) {
        List<PluginMeta> together = new ArrayList<>(chosen);
        for (PluginMeta plugin : chosen) {
            List<PluginMeta> withIts = new ArrayList<>(together);
            if (complete(plugin, withIts)) {
                together = withIts;
            }
        }
        return together.subList(chosen.size(), together.size());
    }

    /** What the chosen ones say they use if it is there, with what that needs. */
    List<PluginMeta> optional(List<PluginMeta> chosen) {
        List<PluginMeta> found = new ArrayList<>();
        for (PluginMeta plugin : chosen) {
            for (String name : plugin.getPluginSoftDependencies()) {
                PluginMeta other = isRunning.test(name) || find(name, chosen) != null ? null : find(name, available);
                if (other != null && !found.contains(other)) {
                    found.add(other);
                }
            }
        }
        List<PluginMeta> all = new ArrayList<>(found);
        all.addAll(missing(found));
        return all;
    }

    private boolean complete(PluginMeta plugin, List<PluginMeta> together) {
        for (String need : plugin.getPluginDependencies()) {
            if (isRunning.test(need) || find(need, together) != null) {
                continue;
            }
            PluginMeta found = find(need, available);
            if (found == null) {
                return false;
            }
            together.add(found);
            if (!complete(found, together)) {
                return false;
            }
        }
        return true;
    }

    private static PluginMeta find(String name, Collection<PluginMeta> plugins) {
        // The one with that name goes before others that only replace it.
        for (PluginMeta plugin : plugins) {
            if (plugin.getName().equals(name)) {
                return plugin;
            }
        }
        for (PluginMeta plugin : plugins) {
            if (plugin.getProvidedPlugins().contains(name)) {
                return plugin;
            }
        }
        return null;
    }
}
