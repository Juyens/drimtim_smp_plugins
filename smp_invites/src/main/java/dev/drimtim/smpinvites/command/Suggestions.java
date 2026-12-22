package dev.drimtim.smpinvites.command;

import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.drimtim.smpinvites.Tasks;
import dev.drimtim.smpinvites.invite.InviteService;
import dev.drimtim.smpinvites.invite.Member;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.List;

/** Tab completion for player names. If the lookup fails there are just no suggestions. */
final class Suggestions {

    private static final int LIMIT = 50;

    private Suggestions() {
    }

    static SuggestionProvider<CommandSourceStack> members(Tasks tasks, InviteService invites) {
        return (context, builder) -> tasks
                .query(() -> invites.namesStartingWith(builder.getRemaining(), LIMIT))
                .exceptionally(error -> List.of())
                .thenApply(names -> {
                    names.forEach(builder::suggest);
                    return builder.build();
                });
    }

    static SuggestionProvider<CommandSourceStack> ownPendingInvites(Tasks tasks, InviteService invites) {
        return (context, builder) -> {
            String sender = context.getSource().getSender().getName();
            String prefix = Member.keyOf(builder.getRemaining());
            return tasks.query(() -> invites.pendingInviteesOf(sender))
                    .exceptionally(error -> List.of())
                    .thenApply(names -> {
                        names.stream()
                                .filter(name -> Member.keyOf(name).startsWith(prefix))
                                .forEach(builder::suggest);
                        return builder.build();
                    });
        };
    }
}
