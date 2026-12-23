package mcnet.plugin;

import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import java.io.IOException;
import java.nio.file.Path;

/** Puts the staged files in place before the server and the other plugins read them. */
@SuppressWarnings("UnstableApiUsage")
public final class McnetBootstrap implements PluginBootstrap {
    @Override
    public void bootstrap(BootstrapContext context) {
        if (LauncherClient.isPresent()) {
            return;
        }
        Path plugins = Path.of("plugins");
        try {
            int files = new Staging(Path.of(""), context.getDataDirectory(), plugins.resolve("update")).apply();
            if (files >= 0) {
                context.getLogger().info("Applied the last update ({} files)", files);
            }
        } catch (IOException e) {
            // What is staged stays there, so the next start tries again.
            context.getLogger().error("Could not apply the last update", e);
        }
    }
}
