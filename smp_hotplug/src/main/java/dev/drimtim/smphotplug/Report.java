package dev.drimtim.smphotplug;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How a removal went. Clean means that nothing of the plugins was found afterwards. The keepers
 * are other plugins that still remember them, and the worlds those whose terrain they make.
 */
record Report(
        List<String> plugins,
        PluginThreads.Outcome threads,
        Set<String> left,
        Set<String> keepers,
        List<String> worlds,
        Map<String, Integer> actions) {


    boolean isClean() {
        return left.isEmpty() && worlds.isEmpty() && threads.alive().isEmpty();
    }
}
