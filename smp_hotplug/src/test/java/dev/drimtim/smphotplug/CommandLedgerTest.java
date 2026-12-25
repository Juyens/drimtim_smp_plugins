package dev.drimtim.smphotplug;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CommandLedgerTest {

    private final CommandNode<CommandSourceStack> original = node(1);
    private final CommandNode<CommandSourceStack> first = node(2);
    private final CommandNode<CommandSourceStack> second = node(3);
    private final CommandLedger ledger = new CommandLedger();

    private static CommandNode<CommandSourceStack> node(int result) {
        // Without a command of its own, every node would be equal.
        return LiteralArgumentBuilder.<CommandSourceStack>literal("ban")
                .executes(context -> result)
                .build();
    }

    @Test
    void givesBackWhatWasThereBeforeAllItsChanges() {
        ledger.changed("ban", original, Set.of("First"));
        ledger.changed("ban", first, Set.of("First"));

        assertEquals(Map.of("ban", original), ledger.undo("First", node -> node == first));
        assertEquals(Map.of(), ledger.undo("First", node -> node == first));
    }

    @Test
    void goesBackOnePluginAtATime() {
        ledger.changed("ban", original, Set.of("First"));
        ledger.changed("ban", first, Set.of("Second"));

        assertEquals(Map.of("ban", first), ledger.undo("Second", node -> node == second));
        assertEquals(Map.of("ban", original), ledger.undo("First", node -> node == first));
    }

    @Test
    void skipsThePluginInTheMiddle() {
        ledger.changed("ban", original, Set.of("First"));
        ledger.changed("ban", first, Set.of("Second"));

        assertEquals(Map.of(), ledger.undo("First", node -> node == first));
        assertEquals(Map.of("ban", original), ledger.undo("Second", node -> node == second));
    }

    @Test
    void doesNotBringBackACommandWhosePluginLeft() {
        ledger.changed("shop", first, Set.of("Second"));

        assertEquals(Map.of(), ledger.undo("First", node -> node == first));
        assertEquals(Map.of(), ledger.undo("Second", node -> node == second));
    }
}
