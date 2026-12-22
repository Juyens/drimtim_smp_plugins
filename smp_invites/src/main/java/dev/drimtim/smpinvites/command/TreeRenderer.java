package dev.drimtim.smpinvites.command;

import static dev.drimtim.smpinvites.config.Messages.text;

import dev.drimtim.smpinvites.config.MessageKey;
import dev.drimtim.smpinvites.config.Messages;
import dev.drimtim.smpinvites.config.Settings;
import dev.drimtim.smpinvites.invite.Member;
import dev.drimtim.smpinvites.tree.InviteTree;
import dev.drimtim.smpinvites.tree.Page;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import org.jspecify.annotations.Nullable;

/** Draws an {@link InviteTree} in chat, with names that open their own tree when clicked. */
final class TreeRenderer {

    private final Settings settings;
    private final Messages messages;

    TreeRenderer(Settings settings, Messages messages) {
        this.settings = settings;
        this.messages = messages;
    }

    Component render(InviteTree tree, int requestedPage) {
        Page<InviteTree.Line> page = Page.of(tree.lines(), requestedPage, settings.tree().pageSize());
        Map<String, Member> shown = tree.lines().stream()
                .map(InviteTree.Line::member)
                .collect(Collectors.toMap(Member::key, Function.identity()));
        Member root = tree.root();
        List<Component> rows = new ArrayList<>();
        rows.add(title(tree));
        if (page.items().isEmpty()) {
            rows.add(messages.get(MessageKey.TREE_EMPTY));
        }
        for (InviteTree.Line line : page.items()) {
            rows.add(row(line, inviterName(line.member(), root, shown)));
        }
        if (page.count() > 1) {
            rows.add(navigation(root == null ? "/invites roots " : "/invites tree " + root.name() + " ", page));
        }
        return Component.join(JoinConfiguration.newlines(), rows);
    }

    private Component title(InviteTree tree) {
        Member root = tree.root();
        if (root == null) {
            return messages.get(MessageKey.TREE_ROOTS_TITLE, text("total", tree.total()));
        }
        Component title =
                messages.get(MessageKey.TREE_TITLE, text("player", root.name()), text("total", tree.total()));
        Member inviter = tree.inviter();
        return inviter == null
                ? title
                : title.append(messages.get(MessageKey.TREE_UP, text("player", inviter.name()))
                        .clickEvent(openTree(inviter)));
    }

    private Component row(InviteTree.Line line, @Nullable String inviterName) {
        Member member = line.member();
        Component name = messages
                .get(member.hasJoined() ? MessageKey.TREE_JOINED : MessageKey.TREE_PENDING, text("player", member.name()))
                .append(line.hidden() == 0
                        ? Component.empty()
                        : messages.get(MessageKey.TREE_HIDDEN, text("count", line.hidden())))
                .hoverEvent(hover(line, inviterName))
                .clickEvent(openTree(member));
        // The empty parent keeps the guides out of the name's hover and click.
        return Component.empty()
                .append(messages.get(MessageKey.TREE_GUIDES, text("guides", guides(line))))
                .append(name);
    }

    private String guides(InviteTree.Line line) {
        Settings.Symbols symbols = settings.tree().symbols();
        StringBuilder guides = new StringBuilder();
        for (boolean continues : line.guides()) {
            guides.append(continues ? symbols.vertical() : symbols.empty());
        }
        return guides.append(line.last() ? symbols.last() : symbols.branch()).toString();
    }

    private Component hover(InviteTree.Line line, @Nullable String inviterName) {
        Member member = line.member();
        List<Component> rows = new ArrayList<>();
        rows.add(inviterName == null
                ? messages.get(MessageKey.TREE_HOVER_NO_INVITER)
                : messages.get(MessageKey.TREE_HOVER_INVITER, text("inviter", inviterName)));
        rows.add(messages.get(MessageKey.TREE_HOVER_INVITED, text("date", format(member.invitedAt()))));
        Instant joinedAt = member.joinedAt();
        if (joinedAt != null) {
            rows.add(messages.get(MessageKey.TREE_HOVER_JOINED, text("date", format(joinedAt))));
        }
        rows.add(messages.get(MessageKey.TREE_HOVER_ALLOWANCE,
                text("used", line.allowance().used()), text("limit", line.allowance().limit())));
        rows.add(messages.get(MessageKey.TREE_HOVER_OPEN));
        return Component.join(JoinConfiguration.newlines(), rows);
    }

    private Component navigation(String command, Page<?> page) {
        Component navigation = Component.empty();
        if (page.hasPrevious()) {
            navigation = navigation.append(messages.get(MessageKey.TREE_PREVIOUS)
                    .clickEvent(ClickEvent.runCommand(command + (page.number() - 1))));
        }
        navigation = navigation.append(
                messages.get(MessageKey.TREE_PAGE, text("page", page.number()), text("pages", page.count())));
        if (page.hasNext()) {
            navigation = navigation.append(messages.get(MessageKey.TREE_NEXT)
                    .clickEvent(ClickEvent.runCommand(command + (page.number() + 1))));
        }
        return navigation;
    }

    /** The inviter is always the root or another line, since lines hang from one another. */
    private static @Nullable String inviterName(Member member, @Nullable Member root, Map<String, Member> shown) {
        String key = member.inviterKey();
        if (key == null) {
            return null;
        }
        if (root != null && root.key().equals(key)) {
            return root.name();
        }
        Member inviter = shown.get(key);
        return inviter == null ? key : inviter.name();
    }

    private String format(Instant instant) {
        return settings.dateFormat().format(instant);
    }

    private static ClickEvent<?> openTree(Member member) {
        return ClickEvent.runCommand("/invites tree " + member.name());
    }
}
