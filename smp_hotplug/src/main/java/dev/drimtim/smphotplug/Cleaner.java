package dev.drimtim.smphotplug;

import com.google.gson.TypeAdapterFactory;
import com.google.gson.reflect.TypeToken;
import com.mojang.brigadier.tree.CommandNode;
import io.papermc.paper.plugin.provider.classloader.ConfiguredPluginClassLoader;
import java.lang.management.ManagementFactory;
import java.lang.ref.Reference;
import java.lang.ref.SoftReference;
import java.lang.reflect.AnnotatedType;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import javax.management.JMException;
import javax.management.ObjectName;
import org.apache.logging.log4j.core.config.AppenderControl;
import org.apache.logging.log4j.core.config.LoggerConfig;

/**
 * Finds what still points to a removed plugin and undoes it.
 *
 * <p>{@link #find} takes a second or so and runs outside the main thread. {@link #apply}
 * runs on it, checks that each reference is still there and takes a few milliseconds.
 *
 * <p>It never empties a field it does not understand: doing so breaks the server later, in
 * places that have nothing to do with the plugin. Those are reported instead.
 */
final class Cleaner {

    /**
     * A reference to the plugin and the objects that lead to it, nearest first. Memorized is what
     * a snapshot has that leads there, when nothing else does.
     */
    record Finding(Object holder, int index, List<Object> path, Object memorized) {}


    /** What one pass did and what it had to leave. */
    record Result(int fixed, Set<String> left) {}

    private static final int DEPTH = 24;
    private static final int MAX_PATH = 9;
    private static final int MAX_KEY_DEPTH = 4;
    private static final String THREAD_LOCAL = "java.lang.ThreadLocal$ThreadLocalMap$Entry";

    private static final List<String> CALLBACKS = List.of("Listener", "Handler", "Hook", "Callback", "Provider", "Filter");

    private final Memory memory = new Memory();
    private final Ownership owner;
    private final Ownership gone;
    private final Snapshot snapshot;
    private final Collection<Snapshot> others;
    private final List<Object> substitutes;
    private final Map<String, Integer> actions = new TreeMap<>();
    private final Set<String> keepers = new TreeSet<>();
    private boolean isComplete = true;

    /**
     * The substitutes take the place of the plugin where a finished task cannot be empty. What
     * is gone are plugins removed before, whose classes may linger without anyone using them.
     */
    Cleaner(
            Ownership owner,
            Ownership gone,
            Snapshot snapshot,
            Collection<Snapshot> others,
            List<Object> substitutes) {
        this.owner = owner;
        this.gone = gone;
        this.snapshot = snapshot;
        this.others = others;
        this.substitutes = substitutes;
    }

    /** The running plugins that still have something of the ones that left. */
    Set<String> keepers() {
        return keepers;
    }

    void noteKeeper(Finding finding) {
        for (Object at : finding.path) {
            Class<?> type = at instanceof Class<?> itself ? itself : at.getClass();
            if (type.getClassLoader() instanceof ConfiguredPluginClassLoader loader) {
                keepers.add(loader.getConfiguration().getName());
            }
        }
    }

    Map<String, Integer> actions() {
        return actions;
    }

    List<Finding> find(Collection<?> roots) {
        return find(roots, false);
    }

    /** Whether the last search looked at everything there is. */
    boolean isComplete() {
        return isComplete;
    }

    List<Finding> find(Collection<?> roots, boolean worlds) {
        List<Object> all = Walker.staticRoots(Jvm.loadedClasses(), type -> !owner.owns(type) && !gone.owns(type));
        all.addAll(roots);
        Set<Object> memorized = Collections.newSetFromMap(new IdentityHashMap<>());
        List<Object[]> hits = new ArrayList<>();
        Walker walker = new Walker(memory, worlds);
        Walker.Visitor visitor = (holder, index, value) -> {
            if (!owner.owns(value)) {
                return true;
            }
            hits.add(new Object[] {holder, index});
            return false;
        };
        Map<Object, Object> parents = walker.walk(all, DEPTH, Integer.MAX_VALUE, visitor);
        if (hits.isEmpty()) {
            // Only matters once the server itself is clean, and it takes as long as the rest.
            List<Snapshot> snapshots = new ArrayList<>(others);
            snapshots.add(snapshot);
            for (Snapshot one : snapshots) {
                if (walker.isComplete()) {
                    one.keepOnly(parents);
                }
                memorized.addAll(one.values());
            }
            walker.walk(memorized, DEPTH, Integer.MAX_VALUE, visitor, parents);
        }
        isComplete = walker.isComplete();
        List<Finding> findings = new ArrayList<>(hits.size());
        for (Object[] hit : hits) {
            List<Object> path = new ArrayList<>();
            for (Object at = hit[0]; path.size() < MAX_PATH; at = parents.get(at)) {
                if (path.isEmpty() || !Walker.isNode(at)) {
                    path.add(at);
                }
                if (parents.get(at) == at) {
                    break;
                }
            }
            Object first = memory.read(hit[0], (int) hit[1]);
            Object root = hit[0];
            while (parents.get(root) != root) {
                first = root;
                root = parents.get(root);
            }
            boolean isMemorized = memorized.contains(root);
            findings.add(new Finding(
                    hit[0], (int) hit[1], path, isMemorized ? first : null));
        }
        return findings;
    }

    Set<String> describe(List<Finding> findings) {
        Set<String> names = new TreeSet<>();
        findings.forEach(finding -> names.add(describe(finding)));
        return names;
    }

    Result apply(List<Finding> findings) {
        int fixed = forgetMemorized(findings);
        Set<String> left = new TreeSet<>();
        keepers.clear();
        for (Finding finding : findings) {
            if (finding.memorized != null) {
                continue;
            }
            Object value = memory.read(finding.holder, finding.index);
            // The server may have dropped it by itself, or an earlier fix covered it.
            if (!owner.owns(value)) {
                continue;
            }
            if (forget(finding)
                    || leaveNetwork(finding, value)
                    || leaveManagement(finding)
                    || leaveLog(finding, value)
                    || forgetLocal(finding)
                    || leaveClass(finding)
                    || finishCleanup(finding)
                    || unwrap(finding, value)
                    || restore(finding, value)
                    || copy(finding, value)
                    || removeEntry(finding, value)
                    || imitate(finding)
                    || release(finding)) {
                fixed++;
            } else {
                left.add(describe(finding));
                noteKeeper(finding);
            }
        }
        return new Result(fixed, left);
    }

    /** What a snapshot remembers cannot go back anyway if it leads to a plugin that is gone. */
    private int forgetMemorized(List<Finding> findings) {
        Set<Object> useless = Collections.newSetFromMap(new IdentityHashMap<>());
        findings.stream().filter(finding -> finding.memorized != null).forEach(finding -> useless.add(finding.memorized));
        if (useless.isEmpty()) {
            return 0;
        }
        // The same thing is remembered once for each place that had it.
        List<Snapshot> all = new ArrayList<>(others);
        all.add(snapshot);
        int forgotten = 0;
        for (Snapshot one : all) {
            for (Object[] values : one.values()) {
                for (int i = 0; i < values.length; i++) {
                    if (values[i] != null && useless.contains(values[i])) {
                        values[i] = null;
                        forgotten++;
                    }
                }
            }
        }
        return forgotten;
    }

    /** Whoever uses a soft reference has to expect it empty at any moment. */
    private boolean forget(Finding finding) {
        for (Object at : finding.path) {
            if (at instanceof SoftReference<?> reference) {
                reference.clear();
                did("forgot", finding);
                return true;
            }
        }
        return false;
    }

    private boolean leaveNetwork(Finding finding, Object value) {
        boolean isDone = Network.release(finding.path, value);
        if (isDone) {
            did("removed", finding);
        }
        return isDone;
    }

    /** The plugin put its own object around the one that was there: leave only the inner one. */
    private boolean unwrap(Finding finding, Object value) {
        Object before = snapshot.before(finding.holder, finding.index);
        if (finding.holder instanceof Object[] || value instanceof Class<?> || value instanceof ClassLoader) {
            return false;
        }
        Class<?> type = memory.type(finding.holder, finding.index);
        if (type == Object.class || type.getName().startsWith("java.")) {
            return false;
        }
        Object inner = null;
        for (Object candidate : memory.values(value)) {
            if (type.isInstance(candidate) && !owner.owns(candidate)) {
                // With several candidates there is no telling which one was there.
                if (inner != null && inner != candidate) {
                    return false;
                }
                inner = candidate;
            }
        }
        if (inner == null || (before != null && before.getClass() != inner.getClass())) {
            return false;
        }
        memory.write(finding.holder, finding.index, inner);
        did("unwrapped", finding);
        return true;
    }

    /** The server had something else there before the plugin came: put it back. */
    private boolean restore(Finding finding, Object value) {
        if (!snapshot.knows(finding.holder, finding.index)) {
            return false;
        }
        Object before = snapshot.before(finding.holder, finding.index);
        boolean isPlain = before != null && before.getClass().getName().startsWith("java.util.");
        // The old collection would lack what was added since, so copying the current one is better.
        if (owner.owns(before) || (isPlain && (value instanceof Map || value instanceof Collection))) {
            return false;
        }
        memory.write(finding.holder, finding.index, before);
        did("restored", finding);
        return true;
    }

    /** The plugin's own kind of collection: keep the data in a normal one. */
    private boolean copy(Finding finding, Object value) {
        Object copy;
        try {
            copy = plainCopy(value);
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
        if (copy == null || !memory.type(finding.holder, finding.index).isInstance(copy)) {
            return false;
        }
        memory.write(finding.holder, finding.index, copy);
        did("copied", finding);
        return true;
    }

    static Object plainCopy(Object value) {
        return switch (value) {
            case SortedMap<?, ?> map -> new TreeMap<>(map);
            case java.util.concurrent.ConcurrentMap<?, ?> map -> new ConcurrentHashMap<>(map);
            case Map<?, ?> map -> new LinkedHashMap<>(map);
            case SortedSet<?> set -> new TreeSet<>(set);
            case Set<?> set -> new LinkedHashSet<>(set);
            // Lists of the server are read from several threads, such as its connections.
            case List<?> list -> Collections.synchronizedList(new ArrayList<>(list));
            case Deque<?> deque -> new ConcurrentLinkedDeque<>(deque);
            case Queue<?> queue -> new ConcurrentLinkedQueue<>(queue);
            default -> null;
        };
    }

    /** An entry of a map or a list: take it out through the collection itself. */
    private boolean removeEntry(Finding finding, Object value) {
        Object child = value;
        for (Object at : finding.path) {
            Object entry = child;
            int removed = switch (at) {
                case Map<?, ?> map -> removeFrom(
                        map.entrySet(), e -> holds(e.getKey(), entry) || holds(e.getValue(), entry));
                case Collection<?> collection -> removeFrom(collection, e -> holds(e, entry));
                default -> 0;
            };
            if (removed > 0) {
                did("removed", finding);
                return true;
            }
            boolean isAdapter = at == finding.holder && isAdapter(at);
            if (at instanceof Map || at instanceof Collection || !(isPlumbing(at) || isAdapter)) {
                break;
            }
            // From here up, the entry to remove is the task or listener that carries it.
            if (isCarrier(at) || isAdapter) {
                child = at;
            }
        }
        return shrinkArray(finding) || removeByKey(finding);
    }

    /** Whatever a map knows about something of the plugin is of no use without it. */
    private boolean removeByKey(Finding finding) {
        for (Object at : finding.path) {
            if (at instanceof Map<?, ?> map && removeFrom(map.entrySet(), e -> isAbout(e.getKey(), 0)) > 0) {
                did("removed", finding);
                return true;
            }
        }
        return false;
    }

    /** Whether a key names something of the plugin, perhaps inside a description of it. */
    private boolean isAbout(Object key, int depth) {
        if (key == null || owner.owns(key)) {
            return key != null;
        }
        String name = key.getClass().getSimpleName();
        boolean isDescription = key instanceof Object[]
                || key instanceof Type && !(key instanceof Class<?>)
                || key instanceof AnnotatedType
                || key instanceof Record
                || name.endsWith("Key")
                || name.endsWith("Type")
                || name.endsWith("Token");
        if (!isDescription || depth == MAX_KEY_DEPTH) {
            return false;
        }
        return Arrays.stream(memory.values(key)).anyMatch(part -> isAbout(part, depth + 1));
    }

    /** Plugins that send errors to a website listen to the log of the whole server. */
    private boolean leaveLog(Finding finding, Object value) {
        if (!(finding.holder instanceof AppenderControl control) || value != control.getAppender()) {
            return false;
        }
        for (Object at : finding.path) {
            if (at instanceof LoggerConfig config) {
                config.removeAppender(control.getAppenderName());
                did("removed", finding);
                return true;
            }
        }
        return false;
    }

    /** Takes out what a plugin attached to a class of the server through a {@link ClassValue}. */
    private boolean leaveClass(Finding finding) {
        for (Object at : finding.path) {
            if (at.getClass() != ClassValues.MAP) {
                continue;
            }
            boolean isDone = false;
            for (Object entry : ((Map<?, ?>) at).values().toArray()) {
                boolean isOurs = finding.path.contains(entry)
                        || entry != null && Arrays.stream(memory.values(entry)).anyMatch(owner::owns);
                isDone |= isOurs && ClassValues.remove(at, entry);
            }
            if (isDone) {
                did("removed", finding);
            }
            return isDone;
        }
        return false;
    }

    /**
     * Java waits until nobody uses a pool or a web client to close it, but what it keeps to do so
     * leads to the plugin, which uses it. Neither would ever leave, so it is done now.
     */
    private boolean finishCleanup(Finding finding) {
        for (Object at : finding.path) {
            if (!at.getClass().getName().equals("jdk.internal.ref.CleanerImpl$PhantomCleanableRef")) {
                continue;
            }
            Object action = null;
            Object[] held = memory.values(at);
            for (int i = 0; i < held.length; i++) {
                if (memory.name(at, i).equals("action")) {
                    action = held[i];
                }
            }
            if (owner.owns(action)) {
                // The plugin is off, so its own code does not run any more.
                ((Reference<?>) at).clear();
            } else {
                ((java.lang.ref.Cleaner.Cleanable) at).clean();
            }
            did("finished", finding);
            return true;
        }
        return false;
    }

    /** What this thread keeps for itself is made again when it is needed. */
    private boolean forgetLocal(Finding finding) {
        boolean isMine = finding.path.contains(Thread.currentThread());
        for (Object at : finding.path) {
            if (isMine
                    && at != finding.holder
                    && at.getClass().getName().equals(THREAD_LOCAL)
                    && ((Reference<?>) at).get() instanceof ThreadLocal<?> local) {
                local.remove();
                did("released", finding);
                return true;
            }
        }
        return false;
    }

    /** Java lists the objects that can be managed from outside, by name. */
    private boolean leaveManagement(Finding finding) {
        for (Object at : finding.path) {
            if (!at.getClass().getName().equals("com.sun.jmx.mbeanserver.NamedObject")) {
                continue;
            }
            for (Object held : memory.values(at)) {
                if (held instanceof ObjectName name) {
                    try {
                        ManagementFactory.getPlatformMBeanServer().unregisterMBean(name);
                        did("removed", finding);
                        return true;
                    } catch (JMException e) {
                        return false;
                    }
                }
            }
        }
        return false;
    }

    /** The plugin changed one of several equal things: leave it as the others are. */
    private boolean imitate(Finding finding) {
        if (finding.holder instanceof Object[]) {
            return false;
        }
        Object parent = finding.path.stream()
                .skip(1)
                .filter(at -> !(at instanceof Object[]))
                .findFirst()
                .orElse(null);
        Collection<?> siblings =
                switch (parent) {
                    case Map<?, ?> map -> new ArrayList<>(map.values());
                    case Collection<?> collection -> new ArrayList<>(collection);
                    case null, default -> List.of();
                };
        Object model = null;
        int count = 0;
        for (Object sibling : siblings) {
            if (sibling == null || sibling == finding.holder || sibling.getClass() != finding.holder.getClass()) {
                continue;
            }
            Object held = memory.read(sibling, finding.index);
            if (owner.owns(held)) {
                continue;
            }
            if (held == null || (model != null && !isSame(held, model))) {
                return false;
            }
            model = held;
            count++;
        }
        // One alone could be the exception instead of the rule.
        if (count < 2) {
            return false;
        }
        memory.write(finding.holder, finding.index, model);
        did("restored", finding);
        return true;
    }

    /** Two lambdas written in the same place do the same if they work on the same objects. */
    private boolean isSame(Object one, Object other) {
        if (one == other) {
            return true;
        }
        if (one.getClass() != other.getClass() || !one.getClass().isHidden()) {
            return false;
        }
        for (Field field : one.getClass().getDeclaredFields()) {
            if (field.getType().isPrimitive()) {
                return false;
            }
        }
        Object[] values = memory.values(one);
        Object[] others = memory.values(other);
        for (int i = 0; i < values.length; i++) {
            if (values[i] != others[i]) {
                return false;
            }
        }
        return true;
    }

    /** An object written in place, as a lambda, to pass on to something of the plugin. */
    private static boolean isAdapter(Object object) {
        Class<?> type = object.getClass();
        String name = type.getName();
        return type.isHidden() || Character.isDigit(name.charAt(name.length() - 1)) && name.contains("$");
    }

    private boolean isAdapterToPlugin(Object element) {
        return isAdapter(element) && Arrays.stream(memory.values(element)).anyMatch(owner::owns);
    }

    private boolean holds(Object element, Object entry) {
        return element == entry || owner.owns(element);
    }

    private static <T> int removeFrom(Collection<T> collection, java.util.function.Predicate<? super T> filter) {
        try {
            int size = collection.size();
            collection.removeIf(filter);
            return size - collection.size();
        } catch (RuntimeException e) {
            // Unmodifiable, or changing right now: another pass or another way will do.
            return 0;
        }
    }

    /** Things between a reference and its collection: arrays, nodes and what carries a plugin. */
    private static boolean isPlumbing(Object object) {
        return object instanceof Object[]
                || object instanceof Map.Entry
                || Walker.isNode(object)
                || isCarrier(object);
    }

    /** Server objects that exist only for a plugin, so they can go with it. */
    static boolean isCarrier(Object object) {
        if (object instanceof Thread thread) {
            return !thread.isAlive();
        }
        // The key of caches about generic types, such as those of Gson.
        if (object instanceof AnnotatedType || object instanceof Type && !(object instanceof Class<?>)) {
            return true;
        }
        // Plugins add converters of their own to those the server has for texts.
        if (object instanceof TypeAdapterFactory || object instanceof TypeToken<?>) {
            return true;
        }
        String name = object.getClass().getName();
        return name.equals("java.lang.Thread$FieldHolder")
                || name.equals("com.mojang.brigadier.tree.LiteralCommandNode")
                || name.equals("com.mojang.brigadier.tree.ArgumentCommandNode")
                || name.equals("io.papermc.paper.command.brigadier.PluginVanillaCommandWrapper")
                || name.equals("org.bukkit.help.GenericCommandHelpTopic")
                || name.equals("org.bukkit.craftbukkit.help.CommandAliasHelpTopic")
                || name.startsWith("org.bukkit.craftbukkit.scheduler.Craft") && name.endsWith("Task")
                || name.startsWith("io.papermc.paper.threadedregions.scheduler.") && name.endsWith("Task")
                || name.equals("org.bukkit.plugin.RegisteredListener")
                || name.equals("org.bukkit.permissions.PermissionAttachment")
                || name.equals("java.sql.DriverInfo")
                || name.equals("java.util.concurrent.Executors$RunnableAdapter")
                || name.equals("java.util.concurrent.FutureTask")
                || name.equals("java.util.concurrent.ScheduledThreadPoolExecutor$ScheduledFutureTask")
                || name.equals("sun.management.NotificationEmitterSupport$ListenerInfo")
                || name.equals("org.bukkit.plugin.messaging.PluginMessageListenerRegistration");
    }

    /** An array that belongs to a field and not to a collection: replace it with a shorter one. */
    private boolean shrinkArray(Finding finding) {
        int at = isAdapter(finding.holder) ? 1 : 0;
        if (finding.path.size() < at + 2 || !(finding.path.get(at) instanceof Object[] array)) {
            return false;
        }
        Object parent = finding.path.get(at + 1);
        if (parent instanceof Collection
                || parent instanceof Map
                || parent instanceof Object[]
                || countsElements(parent.getClass())
                || !isListOfCallbacks(array.getClass().getComponentType())) {
            return false;
        }
        Object[] held = memory.values(parent);
        for (int i = 0; i < held.length; i++) {
            if (held[i] == array) {
                List<Object> kept = new ArrayList<>();
                for (Object element : array) {
                    // A gap means the slots have a meaning, so the array cannot shrink.
                    if (element == null) {
                        return false;
                    }
                    if (!owner.owns(element) && !isAdapterToPlugin(element)) {
                        kept.add(element);
                    }
                }
                Object[] shorter = (Object[]) Array.newInstance(array.getClass().getComponentType(), kept.size());
                memory.write(parent, i, kept.toArray(shorter));
                did("removed", finding);
                return true;
            }
        }
        return false;
    }

    /** A number next to the array may be how many it has, which would no longer be true. */
    private static boolean countsElements(Class<?> type) {
        for (Class<?> level = type; level != null; level = level.getSuperclass()) {
            for (Field field : level.getDeclaredFields()) {
                if (field.getType() == int.class && !Modifier.isStatic(field.getModifiers())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** In other arrays the position of each element may mean something. */
    private static boolean isListOfCallbacks(Class<?> element) {
        return CALLBACKS.stream().anyMatch(element.getSimpleName()::contains);
    }

    /** Places known to be safe to empty: thread locals, stack traces and tasks that already ran. */
    private boolean release(Finding finding) {
        if (releaseTrace(finding)) {
            return true;
        }
        // Java keeps some finished pools, and with them whoever made their threads.
        if (finding.holder instanceof ThreadPoolExecutor pool && pool.isTerminated()) {
            pool.setThreadFactory(Executors.defaultThreadFactory());
            pool.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
            did("released", finding);
            return true;
        }
        String name = finding.holder.getClass().getName();
        if (name.equals("java.util.logging.Logger$ConfigurationData")
                && memory.name(finding.holder, finding.index).equals("filter")) {
            memory.write(finding.holder, finding.index, null);
            did("released", finding);
            return true;
        }
        boolean isTask = name.startsWith("org.bukkit.craftbukkit.scheduler.")
                || name.startsWith("io.papermc.paper.threadedregions.scheduler.");
        if (!isTask && !name.equals(THREAD_LOCAL)) {
            return false;
        }
        Class<?> type = memory.type(finding.holder, finding.index);
        Object substitute = null;
        for (Object candidate : isTask && type != Object.class ? substitutes : List.of()) {
            if (type.isInstance(candidate)) {
                substitute = candidate;
            }
        }
        memory.write(finding.holder, finding.index, substitute);
        did("released", finding);
        return true;
    }

    /** Errors created once and thrown many times remember the classes that were running. */
    private boolean releaseTrace(Finding finding) {
        for (Object at : finding.path) {
            // The JVM has a few of its own prepared, which it cannot find empty.
            if (at instanceof Throwable error && !(at instanceof VirtualMachineError)) {
                Object[] held = memory.values(error);
                for (int i = 0; i < held.length; i++) {
                    if (memory.name(error, i).equals("backtrace")) {
                        memory.write(error, i, null);
                        did("released", finding);
                        return true;
                    }
                }
            }
            if (!(at instanceof Object[])) {
                return false;
            }
        }
        return false;
    }

    private void did(String what, Finding finding) {
        actions.merge(what + " " + describe(finding), 1, Integer::sum);
    }

    /** Names where the reference is, skipping the insides of collections. */
    private String describe(Finding finding) {
        StringJoiner names = new StringJoiner(" in ");
        Object child = null;
        for (Object at : finding.path) {
            if (at instanceof Object[] || Walker.isNode(at)) {
                child = child == null ? at : child;
                continue;
            }
            Class<?> type = at instanceof Class<?> owner ? owner : at.getClass();
            String field = names.length() == 0 ? field(at, child, finding.index) : "";
            String own =
                    switch (at) {
                        case Thread thread -> " \"" + thread.getName() + "\"";
                        case CommandNode<?> command -> " \"" + command.getName() + "\"";
                        default -> "";
                    };
            names.add(type.getName() + field + own);
        }
        return names.toString();
    }

    private String field(Object at, Object child, int index) {
        if (child == null) {
            return "." + memory.name(at, index);
        }
        Object[] held = memory.values(at);
        for (int i = 0; i < held.length; i++) {
            if (held[i] == child) {
                return "." + memory.name(at, i);
            }
        }
        return "";
    }
}
