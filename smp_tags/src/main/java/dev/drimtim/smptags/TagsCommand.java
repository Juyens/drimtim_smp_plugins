package dev.drimtim.smptags;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.entity.Player;

/** {@code /tags}, which opens the menu, and {@code /tags reload}. */
final class TagsCommand {

    private static final String USE = "smptags.use";
    private static final String ADMIN = "smptags.admin";

    private final Configuration configuration;
    private final TagsMenu menu;

    TagsCommand(Configuration configuration, TagsMenu menu) {
        this.configuration = configuration;
        this.menu = menu;
    }

    LiteralCommandNode<CommandSourceStack> build() {
        return Commands.literal("tags")
                .requires(source -> source.getSender().hasPermission(USE) || source.getSender().hasPermission(ADMIN))
                .executes(context -> {
                    if (context.getSource().getExecutor() instanceof Player player) {
                        menu.open(player);
                        return Command.SINGLE_SUCCESS;
                    }
                    context.getSource().getSender().sendPlainMessage("Only players can open the menu.");
                    return 0;
                })
                .then(Commands.literal("reload")
                        .requires(source -> source.getSender().hasPermission(ADMIN))
                        .executes(context -> {
                            boolean loaded = configuration.reload();
                            configuration.messages().send(
                                    context.getSource().getSender(),
                                    loaded ? MessageKey.CHAT_RELOADED : MessageKey.CHAT_RELOAD_FAILED);
                            return loaded ? Command.SINGLE_SUCCESS : 0;
                        }))
                .build();
    }
}
