package dev.drimtim.smppack;

import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.event.connection.configuration.AsyncPlayerConnectionConfigureEvent;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.resource.ResourcePackStatus;
import net.kyori.adventure.text.Component;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.RegisteredListener;
import org.jspecify.annotations.Nullable;

/** Asks for the pack before the player enters the world, and lets in only those who load it. */
final class PackGate implements Listener {

    /** The one ResourcePackManager uses, so a pack it sends later replaces this one. */
    private static final UUID PACK_ID = UUID.fromString("a1b2c3d4-e5f6-4a5b-8c9d-0e1f2a3b4c5d");

    /** Nobody reads the question and says no this fast: the game answered by itself. */
    private static final Duration AUTOMATIC_ANSWER = Duration.ofSeconds(1);

    private final SmpPackPlugin plugin;
    private final BuildTimes buildTimes;

    PackGate(SmpPackPlugin plugin) {
        this.plugin = plugin;
        this.buildTimes = new BuildTimes(plugin.getDataPath().resolve("last-build-seconds.txt"));
    }

    /** Paper runs this off the main thread and the player waits until it returns. */
    @EventHandler
    void onConfigure(AsyncPlayerConnectionConfigureEvent event) throws InterruptedException {
        PlayerConfigurationConnection connection = event.getConnection();
        Settings settings = plugin.settings();
        stopAskingAfterJoining();
        waitForChanges(connection, settings);
        if (!connection.isConnected()) {
            return;
        }
        long deadline = System.nanoTime() + settings.maxWait().toNanos();

        int port = plugin.getServer().getPort();
        String hash = settings.pack().readyHash(port);
        while (hash == null && connection.isConnected() && System.nanoTime() < deadline) {
            Thread.sleep(500);
            hash = settings.pack().readyHash(port);
        }
        if (hash == null) {
            plugin.getSLF4JLogger().warn("The pack is not ready: nobody can join until it can be downloaded.");
            connection.disconnect(settings.notReady());
            return;
        }

        InetSocketAddress address = connection.getVirtualHost();
        String url = address == null
                ? settings.pack().url("127.0.0.1", port, hash)
                : settings.pack().url(address.getHostString(), address.getPort(), hash);
        ResourcePackInfo pack = ResourcePackInfo.resourcePackInfo(PACK_ID, URI.create(url), hash);

        long askedAt = System.nanoTime();
        ResourcePackStatus answer = ask(connection, pack, settings.prompt(), false, deadline);
        // After a first no, the game refuses by itself. Only a required pack makes it ask again.
        if (answer == ResourcePackStatus.DECLINED
                && System.nanoTime() - askedAt < AUTOMATIC_ANSWER.toNanos()) {
            answer = ask(connection, pack, settings.prompt(), true, deadline);
        }
        if (answer != ResourcePackStatus.SUCCESSFULLY_LOADED) {
            connection.disconnect(answer == ResourcePackStatus.DECLINED ? settings.declined() : settings.failed());
        }
    }

    /** The button of the waiting window. */
    @EventHandler
    void onCancel(PlayerCustomClickEvent event) {
        if (event.getIdentifier().equals(WaitingScreen.CANCEL)
                && event.getCommonConnection() instanceof PlayerConfigurationConnection connection) {
            connection.disconnect(plugin.settings().notReady());
        }
    }

    /** An outdated pack is better than a server nobody can join, so this gives up at some point. */
    private void waitForChanges(PlayerConfigurationConnection connection, Settings settings)
            throws InterruptedException {
        PackFile pack = settings.pack();
        if (pack.isCurrent()) {
            return;
        }
        long deadline = System.nanoTime() + settings.maxBuild().toNanos();
        Duration expected = buildTimes.expected();
        while (!pack.isCurrent()) {
            if (!connection.isConnected()) {
                return;
            }
            if (System.nanoTime() >= deadline) {
                plugin.getSLF4JLogger().warn("The pack still lacks the last changes, so players get the previous one.");
                connection.getAudience().closeDialog();
                return;
            }
            settings.waiting().show(connection, sinceTheChange(pack), expected);
            Thread.sleep(1000);
        }
        connection.getAudience().closeDialog();
        try {
            buildTimes.record(pack.changedAt(), pack.builtAt());
        } catch (IOException e) {
            plugin.getSLF4JLogger().warn("Could not save how long the pack took", e);
        }
    }

    private static Duration sinceTheChange(PackFile pack) {
        try {
            return Duration.between(pack.changedAt(), Instant.now());
        } catch (IOException _) {
            return Duration.ZERO;
        }
    }

    /** The final answer, or null if the player left or took too long. */
    private static @Nullable ResourcePackStatus ask(
            PlayerConfigurationConnection connection, ResourcePackInfo pack, Component prompt, boolean required,
            long deadline) throws InterruptedException {
        CompletableFuture<ResourcePackStatus> answer = new CompletableFuture<>();
        connection.getAudience().sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                .packs(pack).prompt(prompt).required(required)
                .callback((_, status, _) -> {
                    if (!status.intermediate()) {
                        answer.complete(status);
                    }
                }).build());
        while (connection.isConnected() && System.nanoTime() < deadline) {
            try {
                return answer.get(500, TimeUnit.MILLISECONDS);
            } catch (TimeoutException _) {
                // Still reading, downloading or loading.
            } catch (ExecutionException e) {
                throw new IllegalStateException(e);
            }
        }
        return null;
    }

    /** ResourcePackManager has no setting to serve the pack without also asking once inside. */
    private static void stopAskingAfterJoining() {
        HandlerList joins = PlayerJoinEvent.getHandlerList();
        for (RegisteredListener listener : joins.getRegisteredListeners()) {
            if (listener.getPlugin().getName().equals("ResourcePackManager")
                    && listener.getListener().getClass().getSimpleName().equals("PlayerManager")) {
                joins.unregister(listener);
            }
        }
    }
}
