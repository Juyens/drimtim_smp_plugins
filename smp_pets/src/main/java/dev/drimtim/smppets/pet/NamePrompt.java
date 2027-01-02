package dev.drimtim.smppets.pet;

import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

/** Takes the next thing a player writes in the chat as an answer, without showing it to anyone. */
public final class NamePrompt implements Listener {

    private final Plugin plugin;
    /** Read from the chat thread too. */
    private final Set<UUID> waiting = ConcurrentHashMap.newKeySet();
    private BiConsumer<Player, String> onAnswer = (player, answer) -> { };

    public NamePrompt(Plugin plugin) {
        this.plugin = plugin;
    }

    /** @param onAnswer runs on the main thread */
    public void onAnswer(BiConsumer<Player, String> onAnswer) {
        this.onAnswer = onAnswer;
    }

    void ask(Player player) {
        waiting.add(player.getUniqueId());
    }

    /** Goes before the chat plugins, which would send the message. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (waiting.remove(player.getUniqueId())) {
            event.setCancelled(true);
            String answer = event.signedMessage().message();
            plugin.getServer().getScheduler().runTask(plugin, () -> onAnswer.accept(player, answer));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        waiting.remove(event.getPlayer().getUniqueId());
    }
}
