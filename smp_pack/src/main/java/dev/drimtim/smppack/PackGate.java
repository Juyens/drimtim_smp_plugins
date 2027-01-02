package dev.drimtim.smppack;

import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.event.connection.configuration.AsyncPlayerConnectionConfigureEvent;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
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
    private volatile @Nullable BuildProgress progress;
    private final Instant startedAt = Instant.now();
    /** Those looking at the waiting window, completed when they click its button. */
    private final Map<PlayerConfigurationConnection, CompletableFuture<Void>> waiting = new ConcurrentHashMap<>();

    PackGate(SmpPackPlugin plugin) {
        this.plugin = plugin;
    }

    /** Runs every second, off the main thread. */
    void followBuild() {
        PackFile pack = plugin.settings().pack();
        BuildProgress current = progress;
        try {
            if (current == null) {
                current = new BuildProgress(pack.file(), plugin.getDataPath().resolve("last-build-seconds.txt"));
                progress = current;
            }
            current.sample(began(pack), Instant.now());
        } catch (IOException _) {
            // The pack is being written right now. The next second it is tried again.
        }
    }

    /** The server can also be what was off since the last change. */
    private Instant began(PackFile pack) throws IOException {
        Instant changed = pack.changedAt();
        return changed.isAfter(startedAt) ? changed : startedAt;
    }

    private void showWaiting(PlayerConfigurationConnection connection, Settings settings) {
        Instant now = Instant.now();
        Instant began;
        try {
            began = began(settings.pack());
        } catch (IOException _) {
            began = startedAt;
        }
        BuildProgress current = progress;
        Duration left = current == null ? Duration.ZERO : current.left(began, now);
        settings.waiting().show(connection, Duration.between(began, now), left);
    }

    /** Paper runs this off the main thread and the player waits until it returns. */
    @EventHandler
    void onConfigure(AsyncPlayerConnectionConfigureEvent event) throws InterruptedException {
        PlayerConfigurationConnection connection = event.getConnection();
        Settings settings = plugin.settings();
        stopAskingAfterJoining();
        int port = plugin.getServer().getPort();
        CompletableFuture<Void> cancelled = new CompletableFuture<>();
        String hash = null;
        waiting.put(connection, cancelled);
        try {
            waitForChanges(connection, settings, cancelled);
            if (!cancelled.isDone()) {
                hash = waitUntilServed(connection, settings, port, cancelled);
            }
        } finally {
            waiting.remove(connection);
        }
        if (cancelled.isDone()) {
            connection.disconnect(settings.notReady());
            return;
        }
        if (!connection.isConnected()) {
            return;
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
        long deadline = askedAt + settings.maxWait().toNanos();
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

    /**
     * The button of the waiting window. Whoever shows the window has to close it before
     * disconnecting: while it is open, the game doesn't notice that the connection ended.
     */
    @EventHandler
    void onCancel(PlayerCustomClickEvent event) {
        if (event.getIdentifier().equals(WaitingScreen.CANCEL)
                && event.getCommonConnection() instanceof PlayerConfigurationConnection connection) {
            CompletableFuture<Void> cancelled = waiting.get(connection);
            if (cancelled != null) {
                cancelled.complete(null);
            }
        }
    }

    /** Waits a second, or less if the player clicks the button. */
    private static void pause(CompletableFuture<Void> cancelled) throws InterruptedException {
        try {
            cancelled.get(1, TimeUnit.SECONDS);
        } catch (TimeoutException _) {
            // Still waiting.
        } catch (ExecutionException e) {
            throw new IllegalStateException(e);
        }
    }

    /** An outdated pack is better than a server nobody can join, so this gives up at some point. */
    private void waitForChanges(
            PlayerConfigurationConnection connection, Settings settings, CompletableFuture<Void> cancelled)
            throws InterruptedException {
        PackFile pack = settings.pack();
        if (pack.isCurrent()) {
            return;
        }
        long deadline = System.nanoTime() + settings.maxBuild().toNanos();
        while (!pack.isCurrent()) {
            if (!connection.isConnected()) {
                return;
            }
            if (System.nanoTime() >= deadline) {
                plugin.getSLF4JLogger().warn("The pack still lacks the last changes, so players get the previous one.");
                connection.getAudience().closeDialog();
                return;
            }
            showWaiting(connection, settings);
            pause(cancelled);
            if (cancelled.isDone()) {
                connection.getAudience().closeDialog();
                return;
            }
        }
        connection.getAudience().closeDialog();
    }

    /**
     * If the server stopped in the middle of a build, the pack can't be downloaded after the next
     * start until it is built again, even if nothing changed.
     *
     * @return the hash of the pack, or null if the player left or it took too long
     */
    private @Nullable String waitUntilServed(
            PlayerConfigurationConnection connection, Settings settings, int port, CompletableFuture<Void> cancelled)
            throws InterruptedException {
        String hash = settings.pack().readyHash(port);
        if (hash != null) {
            return hash;
        }
        long deadline = System.nanoTime() + settings.maxWait().toNanos();
        while (hash == null && !cancelled.isDone() && connection.isConnected() && System.nanoTime() < deadline) {
            showWaiting(connection, settings);
            pause(cancelled);
            hash = cancelled.isDone() ? null : settings.pack().readyHash(port);
        }
        connection.getAudience().closeDialog();
        return hash;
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
