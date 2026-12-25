package dev.drimtim.smphotplug;

import io.papermc.paper.plugin.provider.classloader.ConfiguredPluginClassLoader;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

/** Tells which plugins led to the code that is running now. */
final class Callers {

    private static final StackWalker STACK = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

    private Callers() {}

    static Set<String> names() {
        ClassLoader self = Callers.class.getClassLoader();
        return STACK.walk(frames -> frames.map(frame -> frame.getDeclaringClass().getClassLoader())
                .filter(loader -> loader != self)
                .filter(ConfiguredPluginClassLoader.class::isInstance)
                .map(loader ->
                        ((ConfiguredPluginClassLoader) loader).getConfiguration().getName())
                .collect(Collectors.toCollection(HashSet::new)));
    }
}
