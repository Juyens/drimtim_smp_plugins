package dev.drimtim.smphotplug;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.Plugin;

/** Remembers which plugin registered each permission, which Paper does not. */
final class PermissionLedger {

    /** The server's list of permissions, which also notes who adds to it. */
    static final class Watched extends HashMap<String, Permission> {

        private static final long serialVersionUID = 1L;

        private final transient PermissionLedger ledger;

        private Watched(PermissionLedger ledger, Map<String, Permission> permissions) {
            super(permissions);
            this.ledger = ledger;
        }

        @Override
        public Permission put(String name, Permission permission) {
            Callers.names().forEach(plugin -> ledger.byPlugin
                    .computeIfAbsent(plugin, key -> new HashSet<>())
                    .add(permission.getName()));
            return super.put(name, permission);
        }
    }

    private final Map<String, Set<String>> byPlugin = new HashMap<>();

    /** Starts noting. Call it before any other plugin does something. */
    void watch() {
        Object manager = ServerPlugins.permissions();
        Memory memory = new Memory();
        boolean isWatching = watch(manager, memory);
        // Paper may only wrap the one that has the list.
        for (Object inner : memory.values(manager)) {
            isWatching |= inner != null && watch(inner, memory);
        }
        if (!isWatching) {
            throw new IllegalStateException("This Paper build keeps its permissions elsewhere");
        }
    }

    private boolean watch(Object holder, Memory memory) {
        Object[] values = memory.values(holder);
        for (int i = 0; i < values.length; i++) {
            if (memory.name(holder, i).equals("permissions") && values[i] instanceof Map<?, ?>) {
                @SuppressWarnings("unchecked")
                Map<String, Permission> permissions = (Map<String, Permission>) values[i];
                memory.write(holder, i, new Watched(this, permissions));
                return true;
            }
        }
        return false;
    }

    /** The permissions of a plugin, which stop being tracked. */
    Set<String> take(Plugin plugin) {
        Set<String> names = new HashSet<>();
        plugin.getPluginMeta().getPermissions().forEach(permission -> names.add(permission.getName()));
        Set<String> added = byPlugin.remove(plugin.getName());
        if (added != null) {
            names.addAll(added);
        }
        // Some register theirs before anyone could look, but under their own name.
        String prefix = plugin.getName().toLowerCase(Locale.ROOT) + ".";
        Bukkit.getPluginManager().getPermissions().stream()
                .map(Permission::getName)
                .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix))
                .forEach(names::add);
        return names;
    }
}
