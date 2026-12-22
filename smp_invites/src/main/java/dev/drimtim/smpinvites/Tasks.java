package dev.drimtim.smpinvites;

import dev.drimtim.smpinvites.config.Configuration;
import dev.drimtim.smpinvites.config.MessageKey;
import dev.drimtim.smpinvites.storage.DatabaseExecutor;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.kyori.adventure.audience.Audience;
import org.bukkit.plugin.Plugin;

/** Moves work between the server's main thread and the database thread. */
public final class Tasks {

    private final Plugin plugin;
    private final DatabaseExecutor database;
    private final Configuration configuration;

    public Tasks(Plugin plugin, DatabaseExecutor database, Configuration configuration) {
        this.plugin = plugin;
        this.database = database;
        this.configuration = configuration;
    }

    public <T> CompletableFuture<T> query(Supplier<T> work) {
        return database.supply(work);
    }

    /**
     * Runs {@code work} on the database thread and hands the result to {@code then} on
     * the main thread. If it fails, the error is logged and {@code audience} is told.
     */
    public <T> void query(Audience audience, Supplier<T> work, Consumer<T> then) {
        query(work, then, () -> configuration.messages().send(audience, MessageKey.ERROR_STORAGE));
    }

    /** Same, running {@code onError} on the main thread if the work fails. */
    public <T> void query(Supplier<T> work, Consumer<T> then, Runnable onError) {
        database.supply(work).whenComplete((result, error) -> {
            if (error != null) {
                plugin.getSLF4JLogger().error("A database operation failed", error);
            }
            // The scheduler rejects tasks once the plugin is disabled.
            if (plugin.isEnabled()) {
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (error == null) {
                        then.accept(result);
                    } else {
                        onError.run();
                    }
                });
            }
        });
    }
}
