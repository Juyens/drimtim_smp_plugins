package mcnet.plugin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.time.Duration;
import java.util.logging.Level;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/** Shows the players what the launcher announces, such as the countdown of a restart. */
final class LauncherEvents {
    // Longer than the second between two titles, so that the countdown does not blink.
    private static final Title.Times TIMES =
            Title.Times.times(Duration.ZERO, Duration.ofMillis(1500), Duration.ofMillis(250));

    private final Plugin plugin;

    LauncherEvents(Plugin plugin) {
        this.plugin = plugin;
    }

    /** Keeps listening until the server stops, which closes the connection. */
    void listen() {
        Thread.ofPlatform().name("mcnet-events").daemon().start(() -> {
            try {
                LauncherClient.send("events", this::show);
            } catch (IOException e) {
                plugin.getLogger().log(Level.WARNING, "The countdown of the restarts will not be shown", e);
            }
        });
    }

    private void show(String event) {
        // A launcher without events answers with text.
        if (!event.startsWith("{")) {
            return;
        }
        try {
            Title title = parseTitle(event);
            if (plugin.isEnabled()) {
                Bukkit.getScheduler().runTask(plugin, () -> Bukkit.getServer().showTitle(title));
            }
        } catch (JsonParseException | IllegalStateException e) {
            plugin.getLogger().log(Level.WARNING, "Could not show what the launcher sent", e);
        }
    }

    static Title parseTitle(String event) {
        JsonObject json = JsonParser.parseString(event).getAsJsonObject();
        GsonComponentSerializer serializer = GsonComponentSerializer.gson();
        return Title.title(
                serializer.deserializeFromTree(json.get("title")),
                serializer.deserializeFromTree(json.get("subtitle")),
                TIMES);
    }
}
