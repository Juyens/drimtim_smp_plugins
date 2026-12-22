package dev.drimtim.smpinvites;

import dev.drimtim.smpinvites.access.AccessListener;
import dev.drimtim.smpinvites.access.LockdownListener;
import dev.drimtim.smpinvites.command.InviteCommand;
import dev.drimtim.smpinvites.command.InvitesAdminCommand;
import dev.drimtim.smpinvites.config.Configuration;
import dev.drimtim.smpinvites.invite.InviteService;
import dev.drimtim.smpinvites.storage.DatabaseExecutor;
import dev.drimtim.smpinvites.storage.MemberRepository;
import dev.drimtim.smpinvites.storage.StorageException;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Clock;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;

/** Entry point: builds the pieces and connects them to the server. */
public final class SmpInvitesPlugin extends JavaPlugin {

    private static final String DATABASE_FILE = "invites.db";

    private @Nullable MemberRepository members;
    private @Nullable DatabaseExecutor database;

    @Override
    public void onEnable() {
        Configuration configuration = new Configuration(this);
        configuration.reload();

        MemberRepository openedMembers;
        try {
            Files.createDirectories(getDataPath());
            openedMembers = MemberRepository.open(getDataPath().resolve(DATABASE_FILE));
        } catch (IOException | StorageException e) {
            getSLF4JLogger().error("Could not open the database. Nobody can join until this is fixed.", e);
            getServer().getPluginManager().registerEvents(new LockdownListener(configuration), this);
            return;
        }
        members = openedMembers;
        DatabaseExecutor executor = new DatabaseExecutor();
        database = executor;

        InviteService invites = new InviteService(openedMembers, configuration::settings, Clock.systemUTC());
        Tasks tasks = new Tasks(this, executor, configuration);
        getServer().getPluginManager()
                .registerEvents(new AccessListener(this, configuration, invites, tasks), this);

        InviteCommand invite = new InviteCommand(configuration, invites, tasks, getSLF4JLogger());
        InvitesAdminCommand admin =
                new InvitesAdminCommand(getServer(), configuration, invites, tasks, getSLF4JLogger());
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(invite.build(), "Invite your friends to the server");
            event.registrar().register(admin.build(), "Manage who can join the server");
        });

        if (!configuration.settings().access().enforce()) {
            getSLF4JLogger().warn("access.enforce is false, so anyone can join without an invite");
        }
    }

    @Override
    public void onDisable() {
        // The executor goes first, since queued work still needs the connection.
        if (database != null) {
            database.close();
        }
        if (members != null) {
            members.close();
        }
    }
}
