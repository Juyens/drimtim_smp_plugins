package dev.drimtim.smpinvites.command;

import static dev.drimtim.smpinvites.config.Messages.text;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.drimtim.smpinvites.Tasks;
import dev.drimtim.smpinvites.config.Configuration;
import dev.drimtim.smpinvites.config.MessageKey;
import dev.drimtim.smpinvites.config.Messages;
import dev.drimtim.smpinvites.invite.InviteResult;
import dev.drimtim.smpinvites.invite.InviteService;
import dev.drimtim.smpinvites.invite.InviteSummary;
import dev.drimtim.smpinvites.invite.Member;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.slf4j.Logger;

/** {@code /invite}, for players to manage their own invites. */
public final class InviteCommand {

    private static final String PERMISSION = "smpinvites.use";
    private static final String PLAYER = "player";

    private final Configuration configuration;
    private final InviteService invites;
    private final Tasks tasks;
    private final Logger logger;
    private final Cooldowns cooldowns = new Cooldowns(Clock.systemUTC());

    public InviteCommand(Configuration configuration, InviteService invites, Tasks tasks, Logger logger) {
        this.configuration = configuration;
        this.invites = invites;
        this.tasks = tasks;
        this.logger = logger;
    }

    public LiteralCommandNode<CommandSourceStack> build() {
        return Commands.literal("invite")
                .requires(source -> source.getSender() instanceof Player player && player.hasPermission(PERMISSION))
                .executes(this::help)
                .then(Commands.literal("list").executes(this::list))
                .then(Commands.literal("cancel")
                        .then(Commands.argument(PLAYER, StringArgumentType.word())
                                .suggests(Suggestions.ownPendingInvites(tasks, invites))
                                .executes(this::cancel)))
                .then(Commands.argument(PLAYER, StringArgumentType.word()).executes(this::invite))
                .build();
    }

    private int help(CommandContext<CommandSourceStack> context) {
        configuration.messages().send(context.getSource().getSender(), MessageKey.INVITE_HELP);
        return Command.SINGLE_SUCCESS;
    }

    private int invite(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        String name = StringArgumentType.getString(context, PLAYER);
        if (isOnCooldown(sender)) {
            return 0;
        }
        tasks.query(sender, () -> invites.invite(sender.getName(), name), result -> {
            if (result.status() == InviteResult.Status.SUCCESS) {
                logger.info("{} invited {}", sender.getName(), name);
            }
            reply(sender, name, result, MessageKey.INVITE_SENT);
        });
        return Command.SINGLE_SUCCESS;
    }

    private int cancel(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        String name = StringArgumentType.getString(context, PLAYER);
        if (isOnCooldown(sender)) {
            return 0;
        }
        tasks.query(sender, () -> invites.cancel(sender.getName(), name), result -> {
            if (result.status() == InviteResult.Status.SUCCESS) {
                logger.info("{} cancelled the invite for {}", sender.getName(), name);
            }
            reply(sender, name, result, MessageKey.INVITE_CANCELLED);
        });
        return Command.SINGLE_SUCCESS;
    }

    private int list(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        tasks.query(sender, () -> invites.summaryOf(sender.getName()), summary -> summary.ifPresentOrElse(
                found -> sendSummary(sender, found),
                () -> configuration.messages().send(sender, MessageKey.ERROR_NOT_A_MEMBER)));
        return Command.SINGLE_SUCCESS;
    }

    private void sendSummary(CommandSender sender, InviteSummary summary) {
        Messages messages = configuration.messages();
        messages.send(sender, MessageKey.LIST_SUMMARY,
                text("remaining", summary.allowance().remaining()),
                text("limit", summary.allowance().limit()));
        messages.send(sender, MessageKey.LIST_PENDING, Placeholder.component("names",
                joinNames(messages, summary.pending(), member -> cancellableName(messages, member))));
        messages.send(sender, MessageKey.LIST_JOINED, Placeholder.component("names",
                joinNames(messages, summary.joined(), member -> name(messages, member))));
    }

    private static Component joinNames(
            Messages messages, List<Member> members, Function<Member, Component> format) {
        if (members.isEmpty()) {
            return messages.get(MessageKey.LIST_NONE);
        }
        return Component.join(
                JoinConfiguration.separator(messages.get(MessageKey.LIST_SEPARATOR)),
                members.stream().map(format).toList());
    }

    private static Component name(Messages messages, Member member) {
        return messages.get(MessageKey.LIST_NAME, text("player", member.name()));
    }

    /** Only fills in the command, so a stray click doesn't cancel anything. */
    private static Component cancellableName(Messages messages, Member member) {
        return name(messages, member)
                .hoverEvent(messages.get(MessageKey.LIST_CANCEL_HOVER))
                .clickEvent(ClickEvent.suggestCommand("/invite cancel " + member.name()));
    }

    private void reply(CommandSender sender, String name, InviteResult result, MessageKey success) {
        MessageKey key = switch (result.status()) {
            case SUCCESS -> success;
            case INVALID_NAME -> MessageKey.ERROR_INVALID_NAME;
            case NOT_A_MEMBER -> MessageKey.ERROR_NOT_A_MEMBER;
            case ALREADY_MEMBER -> MessageKey.INVITE_ALREADY_MEMBER;
            case ALREADY_JOINED -> MessageKey.INVITE_ALREADY_JOINED;
            case NOT_FOUND -> MessageKey.INVITE_NOT_YOURS;
            case NO_INVITES_LEFT -> MessageKey.INVITE_NONE_LEFT;
        };
        configuration.messages()
                .send(sender, key, text("player", name), text("remaining", result.remaining()));
    }

    private boolean isOnCooldown(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            return false;
        }
        Duration left = cooldowns.tryUse(player.getUniqueId(), configuration.settings().invites().cooldown());
        if (left.isZero()) {
            return false;
        }
        configuration.messages()
                .send(sender, MessageKey.ERROR_COOLDOWN, text("seconds", left.plusMillis(999).toSeconds()));
        return true;
    }
}
