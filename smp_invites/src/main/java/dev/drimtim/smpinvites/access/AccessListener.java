package dev.drimtim.smpinvites.access;

import static dev.drimtim.smpinvites.config.Messages.text;

import dev.drimtim.smpinvites.Tasks;
import dev.drimtim.smpinvites.config.Configuration;
import dev.drimtim.smpinvites.config.MessageKey;
import dev.drimtim.smpinvites.config.Settings;
import dev.drimtim.smpinvites.invite.AccessDecision;
import dev.drimtim.smpinvites.invite.InviteService;
import dev.drimtim.smpinvites.invite.JoinResult;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

/**
 * Keeps out anyone who was not invited. When in doubt, such as a database error, the
 * player is turned away.
 */
public final class AccessListener implements Listener {

    private static final long LOOKUP_TIMEOUT_SECONDS = 5;

    private final Plugin plugin;
    private final Configuration configuration;
    private final InviteService invites;
    private final Tasks tasks;

    public AccessListener(Plugin plugin, Configuration configuration, InviteService invites, Tasks tasks) {
        this.plugin = plugin;
        this.configuration = configuration;
        this.invites = invites;
        this.tasks = tasks;
    }

    /** Runs off the main thread, so waiting for the database here does not cause lag. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        Settings.Access access = configuration.settings().access();
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED || !access.enforce()) {
            return;
        }
        String name = event.getName();
        try {
            AccessDecision decision =
                    tasks.query(() -> invites.checkAccess(name)).get(LOOKUP_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            boolean operator = access.allowOperators()
                    && plugin.getServer().getOfflinePlayer(event.getUniqueId()).isOp();
            if (!decision.isAllowed() && !operator) {
                deny(event, denialMessage(decision, name));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            deny(event, configuration.messages().get(MessageKey.KICK_STORAGE));
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            plugin.getSLF4JLogger().error("Could not check the invite of {}, turning them away", name, e);
            deny(event, configuration.messages().get(MessageKey.KICK_STORAGE));
        }
    }

    /**
     * Uses up the invite. Access is checked again because it may have been revoked while
     * the player was connecting.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Settings.Access access = configuration.settings().access();
        boolean openAccess = !access.enforce() || (access.allowOperators() && player.isOp());
        tasks.query(
                () -> invites.recordJoin(player.getName(), openAccess),
                result -> handleJoin(player, result),
                () -> player.kick(configuration.messages().get(MessageKey.KICK_STORAGE)));
    }

    private void handleJoin(Player player, JoinResult result) {
        if (!result.access().isAllowed()) {
            player.kick(denialMessage(result.access(), player.getName()));
            return;
        }
        String inviterKey = result.inviterKey();
        if (inviterKey == null) {
            return;
        }
        plugin.getSLF4JLogger().info("{} joined with an invite from {}", player.getName(), inviterKey);
        if (configuration.settings().invites().notifyInviter()) {
            Player inviter = plugin.getServer().getPlayerExact(inviterKey);
            if (inviter != null) {
                configuration.messages()
                        .send(inviter, MessageKey.INVITE_FRIEND_JOINED, text("player", player.getName()));
            }
        }
    }

    private Component denialMessage(AccessDecision decision, String name) {
        String expectedName = decision.expectedName();
        return expectedName == null
                ? configuration.messages().get(MessageKey.KICK_NOT_INVITED, text("player", name))
                : configuration.messages().get(MessageKey.KICK_WRONG_CASE, text("expected", expectedName));
    }

    private static void deny(AsyncPlayerPreLoginEvent event, Component message) {
        event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_WHITELIST, message);
    }
}
