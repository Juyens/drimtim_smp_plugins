package dev.drimtim.smphotplug;

import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import io.papermc.paper.command.brigadier.ApiMirrorRootNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.PaperCommands;
import io.papermc.paper.command.brigadier.ShadowBrigNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.event.server.ServerLoadEvent;

/**
 * Remembers the commands that plugins take away or replace, to give them back without them.
 *
 * <p>Plugins do it whenever they want, so it looks at who is changing the server's list.
 */
final class CommandLedger implements Listener {

    /** What a command was before some plugins changed it, null when there was none. */
    private static final class Change {

        private final Set<String> plugins;
        private CommandNode<CommandSourceStack> before;

        private Change(Set<String> plugins, CommandNode<CommandSourceStack> before) {
            this.plugins = plugins;
            this.before = before;
        }
    }

    /** The server's list of commands, which also tells about its changes. */
    static final class Watched extends LinkedHashMap<String, CommandNode<Object>> {

        private static final long serialVersionUID = 1L;

        private final transient CommandLedger ledger;

        private Watched(CommandLedger ledger, Map<String, CommandNode<Object>> commands) {
            this.ledger = ledger;
            commands.forEach(super::put);
        }

        @Override
        public CommandNode<Object> put(String name, CommandNode<Object> node) {
            CommandNode<Object> before = super.put(name, node);
            ledger.added(name, before, node);
            return before;
        }

        @Override
        public CommandNode<Object> remove(Object name) {
            CommandNode<Object> before = super.remove(name);
            if (before != null) {
                ledger.removed((String) name, before);
            }
            return before;
        }
    }

    private final Map<String, List<Change>> changes = new HashMap<>();
    /** Taken out by the server itself, perhaps to put another in its place. */
    private final Map<String, CommandNode<CommandSourceStack>> replaced = new HashMap<>();

    /** Starts watching the list, again if the server made a new one with all of its commands. */
    void watch() {
        Object list = serverList();
        Memory memory = new Memory();
        Object[] values = memory.values(list);
        for (int i = 0; i < values.length; i++) {
            if (memory.name(list, i).equals("children") && !(values[i] instanceof Watched)) {
                @SuppressWarnings("unchecked")
                Map<String, CommandNode<Object>> commands = (Map<String, CommandNode<Object>>) values[i];
                changes.clear();
                replaced.clear();
                memory.write(list, i, new Watched(this, commands));
            }
        }
    }

    /** What plugins see is only a view of the server's own list. */
    private static CommandNode<?> serverList() {
        return root() instanceof ApiMirrorRootNode view ? view.getDispatcher().getRoot() : root();
    }

    /** The command as plugins see it, the same that the server's view gives. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static CommandNode<CommandSourceStack> view(CommandNode<?> node) {
        if (node == null) {
            return null;
        }
        if (node.wrappedCached == null) {
            node.wrappedCached = new ShadowBrigNode((CommandNode) node);
        }
        return node.wrappedCached;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onEnable(PluginEnableEvent event) {
        watch();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onServerLoad(ServerLoadEvent event) {
        watch();
    }

    private void removed(String name, CommandNode<?> before) {
        Set<String> plugins = Callers.names();
        if (plugins.isEmpty()) {
            replaced.put(name, view(before));
        } else {
            changed(name, view(before), plugins);
        }
    }

    private void added(String name, CommandNode<?> before, CommandNode<?> node) {
        Set<String> plugins = Callers.names();
        String owner = ServerPlugins.commandOwner(view(node));
        if (owner != null) {
            plugins.add(owner);
        }
        // The server takes the old one out first, and it does so by itself for most plugins.
        CommandNode<CommandSourceStack> last = replaced.remove(name);
        if (!plugins.isEmpty()) {
            changed(name, before == null ? last : view(before), plugins);
        }
    }

    void changed(String name, CommandNode<CommandSourceStack> before, Set<String> plugins) {
        List<Change> history = changes.computeIfAbsent(name, key -> new ArrayList<>());
        // Of several changes in a row by the same ones, what matters is how it was at first.
        if (history.isEmpty() || !history.getLast().plugins.equals(plugins)) {
            history.add(new Change(plugins, before));
        }
    }

    /**
     * Forgets what a plugin that is going away did.
     *
     * @param isGone whether a command belongs to the plugin
     * @return the commands to give back, which others have not changed since
     */
    Map<String, CommandNode<CommandSourceStack>> undo(
            String plugin, Predicate<CommandNode<CommandSourceStack>> isGone) {
        replaced.clear();
        Map<String, CommandNode<CommandSourceStack>> back = new LinkedHashMap<>();
        for (String name : new HashSet<>(changes.keySet())) {
            List<Change> history = changes.get(name);
            CommandNode<CommandSourceStack> alive = null;
            for (int i = 0; i < history.size(); i++) {
                Change change = history.get(i);
                if (change.before != null && isGone.test(change.before)) {
                    // The plugin was under this change, so what was under the plugin is now.
                    change.before = alive;
                } else {
                    alive = change.before;
                }
            }
            boolean isLast = history.getLast().plugins.contains(plugin);
            for (int i = history.size() - 1; i >= 0; i--) {
                if (!history.get(i).plugins.contains(plugin)) {
                    continue;
                }
                if (i + 1 < history.size()) {
                    history.get(i + 1).before = history.get(i).before;
                } else {
                    alive = history.get(i).before;
                }
                history.remove(i);
            }
            if (isLast && alive != null) {
                back.put(name, alive);
            }
            if (history.isEmpty()) {
                changes.remove(name);
            }
        }
        return back;
    }

    static RootCommandNode<CommandSourceStack> root() {
        return PaperCommands.INSTANCE.getDispatcherInternal().getRoot();
    }
}
