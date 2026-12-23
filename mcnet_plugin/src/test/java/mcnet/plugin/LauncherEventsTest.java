package mcnet.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.junit.jupiter.api.Test;

class LauncherEventsTest {
    @Test
    void readsTheTitleOfTheLauncher() {
        Title title = LauncherEvents.parseTitle(
                """
                {"title":["",{"text":"5","color":"red","bold":true}],"subtitle":["",{"text":"Se reinicia en ","color":"gray"},{"text":"5","color":"white"}]}
                """);

        Component number = title.title().children().getFirst();
        assertEquals(NamedTextColor.RED, number.color());
        assertEquals("5", PlainTextComponentSerializer.plainText().serialize(title.title()));
        assertEquals("Se reinicia en 5", PlainTextComponentSerializer.plainText().serialize(title.subtitle()));
    }

    @Test
    void acceptsAnEmptySubtitle() {
        Title title = LauncherEvents.parseTitle("{\"title\":[\"\",{\"text\":\"5\"}],\"subtitle\":[\"\"]}");

        assertEquals("", PlainTextComponentSerializer.plainText().serialize(title.subtitle()));
    }
}
