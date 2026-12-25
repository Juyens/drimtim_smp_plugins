package dev.drimtim.smphotplug;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.papermc.paper.plugin.configuration.PluginMeta;
import java.io.StringReader;
import java.util.List;
import java.util.stream.Stream;
import org.bukkit.plugin.PluginDescriptionFile;
import org.junit.jupiter.api.Test;

class LoadOrderTest {

    private static PluginMeta plugin(String name, String more) {
        try {
            return new PluginDescriptionFile(new StringReader("name: " + name + "\nversion: 1\nmain: a." + name + "\n" + more));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> sorted(PluginMeta... plugins) {
        return LoadOrder.sort(Stream.of(plugins).toList()).stream().map(PluginMeta::getName).toList();
    }

    @Test
    void keepsTheGivenOrderWhenNobodyMinds() {
        assertEquals(List.of("B", "A"), sorted(plugin("B", ""), plugin("A", "")));
    }

    @Test
    void putsFirstWhatOthersNeedOrAsksForIt() {
        assertEquals(List.of("A", "B"), sorted(plugin("B", "depend: [A]"), plugin("A", "")));
        assertEquals(List.of("A", "B"), sorted(plugin("B", "softdepend: [A]"), plugin("A", "")));
        assertEquals(List.of("A", "B"), sorted(plugin("B", ""), plugin("A", "loadbefore: [B]")));
        assertEquals(List.of("A", "B"), sorted(plugin("B", ""), plugin("A", "load: STARTUP")));
    }

    @Test
    void endsWhenTwoAskForEachOther() {
        assertEquals(2, sorted(plugin("A", "softdepend: [B]"), plugin("B", "softdepend: [A]")).size());
    }
}
