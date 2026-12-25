package dev.drimtim.smphotplug;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.papermc.paper.plugin.configuration.PluginMeta;
import java.io.StringReader;
import java.util.List;
import java.util.Set;
import org.bukkit.plugin.PluginDescriptionFile;
import org.junit.jupiter.api.Test;

class DependenciesTest {

    private static PluginMeta plugin(String name, String more) {
        try {
            return new PluginDescriptionFile(new StringReader("name: " + name + "\nversion: 1\nmain: a." + name + "\n" + more));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> missing(Set<String> running, List<PluginMeta> available, PluginMeta... chosen) {
        return new Dependencies(available, running::contains)
                .missing(List.of(chosen)).stream().map(PluginMeta::getName).toList();
    }

    @Test
    void bringsWhatIsNeededAndWhatThatNeeds() {
        List<PluginMeta> available = List.of(plugin("B", "depend: [C]"), plugin("C", ""), plugin("D", ""));

        assertEquals(List.of("B", "C"), missing(Set.of(), available, plugin("A", "depend: [B]\nsoftdepend: [D]")));
    }

    @Test
    void bringsNothingThatIsThereAlready() {
        List<PluginMeta> available = List.of(plugin("B", ""), plugin("C", ""));

        assertEquals(List.of(), missing(Set.of("B"), available, plugin("A", "depend: [B]")));
        assertEquals(List.of(), missing(Set.of(), available, plugin("A", "depend: [B]"), plugin("B", "")));
    }

    @Test
    void acceptsAPluginThatReplacesAnother() {
        assertEquals(List.of("X"), missing(Set.of(), List.of(plugin("X", "provides: [B]")), plugin("A", "depend: [B]")));
    }

    @Test
    void bringsNothingForAPluginThatWouldNotStart() {
        List<PluginMeta> available = List.of(plugin("B", ""));

        assertEquals(List.of(), missing(Set.of(), available, plugin("A", "depend: [B, Nowhere]")));
        assertEquals(List.of("B"), missing(Set.of(), available, plugin("A", "depend: [Nowhere]"), plugin("E", "depend: [B]")));
    }

    @Test
    void findsTheOptionalOnesThatAreThere() {
        List<PluginMeta> available = List.of(plugin("B", "depend: [C]"), plugin("C", ""), plugin("D", ""));
        PluginMeta plugin = plugin("A", "softdepend: [B, D, Nowhere]");

        List<PluginMeta> found = new Dependencies(available, "D"::equals).optional(List.of(plugin));

        assertEquals(List.of("B", "C"), found.stream().map(PluginMeta::getName).toList());
    }

    @Test
    void endsWhenTwoNeedEachOther() {
        assertEquals(List.of("B"), missing(Set.of(), List.of(plugin("B", "depend: [A]")), plugin("A", "depend: [B]")));
    }
}
