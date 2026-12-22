package dev.drimtim.smpinvites.command;

import static dev.drimtim.smpinvites.config.Messages.text;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.drimtim.smpinvites.Tasks;
import dev.drimtim.smpinvites.config.Configuration;
import dev.drimtim.smpinvites.config.MessageKey;
import dev.drimtim.smpinvites.config.Settings;
import dev.drimtim.smpinvites.invite.InviteResult;
import dev.drimtim.smpinvites.invite.InviteService;
import dev.drimtim.smpinvites.invite.Member;
import dev.drimtim.smpinvites.tree.InviteTree;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.slf4j.Logger;

/** {@code /invites}, for staff. Every change is logged with who made it. */
public final class InvitesAdminCommand {

    private static final String PERMISSION = "smpinvites.admin";
    private static final List<String> ACTIONS = List.of("add", "remove", "give", "tree", "reload");
    private static final String PLAYER = "player";
    private static final String AMOUNT = "amount";
    private static final String PAGE = "page";
    private static final int MAX_AMOUNT = 1000;

    private final Server server;
    private final Configuration configuration;
    private final InviteService invites;
    private final Tasks tasks;
    private final Logger logger;

    public InvitesAdminCommand(
            Server server, Configuration configuration, InviteService invites, Tasks tasks, Logger logger) {
        this.server = server;
        this.configuration = configuration;
        this.invites = invites;
        this.tasks = tasks;
        this.logger = logger;
    }

    public LiteralCommandNode<CommandSourceStack> build() {
        return Commands.literal("invites")
                .requires(source -> ACTIONS.stream().anyMatch(action -> isAllowed(source, action)))
                .executes(this::help)
                .then(action("add", "add")
                        .then(Commands.argument(PLAYER, StringArgumentType.word()).executes(this::add)))
                .then(action("remove", "remove").then(member().executes(this::remove)))
                .then(action("give", "give")
                        .then(member()
                                .then(Commands.argument(AMOUNT, IntegerArgumentType.integer(1, MAX_AMOUNT))
                                        .executes(this::give))))
                .then(action("tree", "tree")
                        .executes(context -> roots(context, 1))
                        .then(member()
                                .executes(context -> tree(context, 1))
                                .then(page().executes(context ->
                                        tree(context, IntegerArgumentType.getInteger(context, PAGE))))))
                .then(action("roots", "tree")
                        .executes(context -> roots(context, 1))
                        .then(page().executes(context ->
                                roots(context, IntegerArgumentType.getInteger(context, PAGE)))))
                .then(action("reload", "reload").executes(this::reload))
                .build();
    }

    private static LiteralArgumentBuilder<CommandSourceStack> action(String literal, String permission) {
        return Commands.literal(literal).requires(source -> isAllowed(source, permission));
    }

    private static boolean isAllowed(CommandSourceStack source, String action) {
        return source.getSender().hasPermission(PERMISSION + "." + action);
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> member() {
        return Commands.argument(PLAYER, StringArgumentType.word()).suggests(Suggestions.members(tasks, invites));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, Integer> page() {
        return Commands.argument(PAGE, IntegerArgumentType.integer(1));
    }

    private int help(CommandContext<CommandSourceStack> context) {
        configuration.messages().send(context.getSource().getSender(), MessageKey.ADMIN_HELP);
        return Command.SINGLE_SUCCESS;
    }

    private int add(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        String name = StringArgumentType.getString(context, PLAYER);
        change(sender, name, () -> invites.add(name), result -> {
            logger.info("{} added {}", sender.getName(), name);
            configuration.messages().send(sender, MessageKey.ADMIN_ADDED, text("player", name));
        });
        return Command.SINGLE_SUCCESS;
    }

    private int remove(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        String name = StringArgumentType.getString(context, PLAYER);
        change(sender, name, () -> invites.remove(name), result -> {
            logger.info("{} removed {}", sender.getName(), name);
            configuration.messages().send(sender, MessageKey.ADMIN_REMOVED, text("player", name));
            kickIfOnline(name);
        });
        return Command.SINGLE_SUCCESS;
    }

    private int give(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        String name = StringArgumentType.getString(context, PLAYER);
        int amount = IntegerArgumentType.getInteger(context, AMOUNT);
        change(sender, name, () -> invites.give(name, amount), result -> {
            logger.info("{} gave {} invites to {}", sender.getName(), amount, name);
            configuration.messages().send(sender, MessageKey.ADMIN_GAVE,
                    text("player", name), text("amount", amount), text("remaining", result.remaining()));
            Player player = server.getPlayerExact(name);
            if (player != null) {
                configuration.messages().send(player, MessageKey.ADMIN_RECEIVED,
                        text("amount", amount), text("remaining", result.remaining()));
            }
        });
        return Command.SINGLE_SUCCESS;
    }

    private int tree(CommandContext<CommandSourceStack> context, int page) {
        CommandSender sender = context.getSource().getSender();
        String name = StringArgumentType.getString(context, PLAYER);
        Settings settings = configuration.settings();
        Supplier<Optional<InviteTree>> lookup = () -> InviteTree.of(
                invites.allMembers(), Member.keyOf(name), settings.tree().depth(), settings.invites().defaultAmount());
        tasks.query(sender, lookup, found -> found.ifPresentOrElse(
                tree -> show(sender, settings, tree, page),
                () -> configuration.messages().send(sender, MessageKey.ADMIN_NOT_FOUND, text("player", name))));
        return Command.SINGLE_SUCCESS;
    }

    private int roots(CommandContext<CommandSourceStack> context, int page) {
        CommandSender sender = context.getSource().getSender();
        Settings settings = configuration.settings();
        tasks.query(sender,
                () -> InviteTree.ofRoots(invites.allMembers(), settings.invites().defaultAmount()),
                tree -> show(sender, settings, tree, page));
        return Command.SINGLE_SUCCESS;
    }

    private void show(CommandSender sender, Settings settings, InviteTree tree, int page) {
        sender.sendMessage(new TreeRenderer(settings, configuration.messages()).render(tree, page));
    }

    private int reload(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        boolean reloaded = configuration.reload();
        configuration.messages()
                .send(sender, reloaded ? MessageKey.ADMIN_RELOADED : MessageKey.ADMIN_RELOAD_FAILED);
        return reloaded ? Command.SINGLE_SUCCESS : 0;
    }

    /** Runs a change and reports why it was refused, or calls {@code onSuccess}. */
    private void change(
            CommandSender sender,
            String name,
            Supplier<InviteResult> work,
            Consumer<InviteResult> onSuccess) {
        tasks.query(sender, work, result -> {
            MessageKey failure = switch (result.status()) {
                case SUCCESS -> null;
                case INVALID_NAME -> MessageKey.ERROR_INVALID_NAME;
                case ALREADY_MEMBER -> MessageKey.INVITE_ALREADY_MEMBER;
                case NOT_FOUND, NOT_A_MEMBER -> MessageKey.ADMIN_NOT_FOUND;
                case ALREADY_JOINED, NO_INVITES_LEFT ->
                    throw new IllegalStateException("Unexpected result " + result.status());
            };
            if (failure == null) {
                onSuccess.accept(result);
            } else {
                configuration.messages().send(sender, failure, text("player", name));
            }
        });
    }

    /** Compares keys because offline mode allows several spellings of a name at once. */
    private void kickIfOnline(String name) {
        String key = Member.keyOf(name);
        List<? extends Player> targets = server.getOnlinePlayers().stream()
                .filter(player -> Member.keyOf(player.getName()).equals(key))
                .toList();
        targets.forEach(player -> player.kick(configuration.messages().get(MessageKey.KICK_REMOVED)));
    }
}
