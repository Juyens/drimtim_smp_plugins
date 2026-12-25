package dev.drimtim.smphotplug;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import org.bukkit.plugin.java.JavaPlugin;

public final class HotplugPlugin extends JavaPlugin {

    private volatile Thread worker;
    private Snapshot startup;
    private final CommandLedger commands = new CommandLedger();
    private final PermissionLedger permissions = new PermissionLedger();
    private Hotplug hotplug;

    @Override
    public void onLoad() {
        try {
            Jvm.load(getDataPath().resolve("native"));
        } catch (IOException e) {
            throw new IllegalStateException("The native library does not load here", e);
        }
        saveDefaultConfig();
        if (getConfig().getBoolean("track-work")) {
            try {
                WorkTracking.install(getName(), getLogger());
            } catch (IOException | IllegalStateException e) {
                getLogger().log(Level.WARNING, "Plugins will not be followed", e);
            }
        }
        // Before other plugins start changing the server.
        commands.watch();
        permissions.watch();
        startup = Snapshot.take(
                new ServerPlugins(getLogger()).roots(), ServerPlugins.serverLoader(), true);
    }

    @Override
    public void onEnable() {
        if (startup == null) {
            throw new IllegalStateException("It could not get ready, see the error above");
        }
        saveDefaultConfig();
        RecipeLedger recipes = new RecipeLedger();
        getServer().getPluginManager().registerEvents(recipes, this);
        commands.watch();
        getServer().getPluginManager().registerEvents(commands, this);
        hotplug = new Hotplug(
                this,
                startup,
                permissions,
                commands,
                recipes,
                Duration.ofSeconds(Math.max(0, getConfig().getInt("grace-seconds"))),
                getConfig().getBoolean("force-stop"));
        Set<String> untouchable = new HashSet<>(Set.of(getName().toLowerCase(Locale.ROOT)));
        getConfig().getStringList("protected").forEach(name -> untouchable.add(name.toLowerCase(Locale.ROOT)));
        HotplugCommand command = new HotplugCommand(hotplug, this::start, untouchable, getLogger());
        getLifecycleManager()
                .registerEventHandler(
                        LifecycleEvents.COMMANDS,
                        event -> event.registrar()
                                .register(command.node(), "Loads and removes plugins without a restart.", List.of()));
    }

    @Override
    public void onDisable() {
        if (worker != null) {
            worker.interrupt();
        }
    }

    /** A thread for each order: one of a pool would keep what it ran, see {@link PluginThreads#renewIdle}. */
    private void start(Runnable order) {
        worker = Thread.ofPlatform().name("SMPHotplug").daemon().start(order);
    }

    Hotplug hotplug() {
        return hotplug;
    }
}
